#!/usr/bin/env python3
"""Patch only verified graphical resources in the public SHAD 4.0.1 candidate.

This deliberately does not decode/rebuild DEX, the manifest, native code, or assets.
The input is pinned by SHA-256. The unsigned ZIP copy preserves original compressed
bytes for unchanged entries, removes only the original signing entries, and aligns
stored entries at four bytes. Use Android apksigner separately for an installable APK.
"""
from __future__ import annotations

import argparse
from dataclasses import dataclass
import hashlib
import json
from pathlib import Path
import re
import struct
import sys
import zipfile
import zlib

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_INPUT = ROOT / "evidence/artifacts/public-acquisition/shad-farsroid.apk"
BASELINE_SHA256 = "eafe62d291f0df78ae1a2e92c458f6adec94dae93bf13d7f24934df0b66bf45e"
BASELINE_ARSC_SHA256 = "26c2fdbc87b46f99b12577b4211b627301e8861b4fc715e719b373897d099d71"
BASELINE_MANIFEST_SHA256 = "7f1085efc6bfe9e55b9fa51371fa053eb7875fb49794ff05e549a7a84726baa1"
PACKAGE = "ir.medu.shad"
ANDROID_NS = "http://schemas.android.com/apk/res/android"
APP_NS = "http://schemas.android.com/apk/res-auto"
NO_INDEX = 0xFFFFFFFF
TYPE_REFERENCE = 1
TYPE_STRING = 3
TYPE_DIMENSION = 5
TYPE_COLOR_RGB8 = 0x1D


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def file_sha256(path: Path) -> str:
    with path.open("rb") as handle:
        return hashlib.file_digest(handle, "sha256").hexdigest()


def u16(data: bytes, offset: int) -> int:
    return struct.unpack_from("<H", data, offset)[0]


def u32(data: bytes, offset: int) -> int:
    return struct.unpack_from("<I", data, offset)[0]


def require(condition: bool, message: str) -> None:
    if not condition:
        raise ValueError(message)


def chunk(data: bytes, offset: int, limit: int) -> tuple[int, int, int]:
    require(offset + 8 <= limit, f"truncated chunk at {offset}")
    kind, header_size, size = struct.unpack_from("<HHI", data, offset)
    require(header_size >= 8 and size >= header_size and offset + size <= limit,
            f"invalid chunk {kind:#x} at {offset}: header={header_size}, size={size}, limit={limit}")
    return kind, header_size, size


def read_utf8_length(data: bytes, offset: int) -> tuple[int, int]:
    first = data[offset]
    if first & 0x80:
        return ((first & 0x7F) << 8) | data[offset + 1], offset + 2
    return first, offset + 1


def read_utf16_length(data: bytes, offset: int) -> tuple[int, int]:
    first = u16(data, offset)
    if first & 0x8000:
        return ((first & 0x7FFF) << 16) | u16(data, offset + 2), offset + 4
    return first, offset + 2


class StringPool:
    """Lazy Android ResStringPool decoder (UTF-8 and UTF-16)."""

    def __init__(self, data: bytes, offset: int, limit: int):
        self.data = data
        kind, header_size, size = chunk(data, offset, limit)
        require(kind == 1 and header_size == 28, f"invalid string pool at {offset}")
        self.offset = offset
        self.end = offset + size
        self.count = u32(data, offset + 8)
        self.flags = u32(data, offset + 16)
        self.strings_start = offset + u32(data, offset + 20)
        self.index_start = offset + header_size
        self.cache: dict[int, str] = {}
        require(self.index_start + self.count * 4 <= self.end, f"invalid string offsets at {offset}")

    def get(self, index: int) -> str:
        if index == NO_INDEX:
            return ""
        require(0 <= index < self.count, f"invalid string index {index} (pool {self.offset})")
        if index in self.cache:
            return self.cache[index]
        position = self.strings_start + u32(self.data, self.index_start + index * 4)
        require(position < self.end, f"invalid string position for index {index}")
        if self.flags & 0x100:
            _, position = read_utf8_length(self.data, position)
            length, position = read_utf8_length(self.data, position)
            end = position + length
            require(end < self.end and self.data[end] == 0, f"invalid UTF-8 string {index}")
            value = self.data[position:end].decode("utf-8", "replace")
        else:
            length, position = read_utf16_length(self.data, position)
            end = position + 2 * length
            require(end + 2 <= self.end and u16(self.data, end) == 0, f"invalid UTF-16 string {index}")
            value = self.data[position:end].decode("utf-16le", "replace")
        self.cache[index] = value
        return value


@dataclass(frozen=True)
class ResourceEntry:
    id: int
    name: str
    config: bytes
    data_type: int
    data: int
    data_offset: int
    path: str | None


class ResourceTable:
    def __init__(self, data: bytes):
        self.data = data
        kind, header_size, size = chunk(data, 0, len(data))
        require(kind == 2 and header_size == 12 and size == len(data), "invalid resources.arsc root")
        self.packages = u32(data, 8)
        self.pool = None
        self.entries: dict[int, list[ResourceEntry]] = {}
        self.package_names = []
        position = header_size
        while position < size:
            kind, _, chunk_size = chunk(data, position, size)
            if kind == 1:
                require(self.pool is None, "multiple global resource string pools")
                self.pool = StringPool(data, position, size)
            elif kind == 0x200:
                self._package(position, position + chunk_size)
            position += chunk_size
        require(self.pool is not None and len(self.package_names) == self.packages, "incomplete resource table")

    def _package(self, start: int, end: int) -> None:
        data = self.data
        _, header_size, _ = chunk(data, start, end)
        require(header_size >= 284, f"invalid package header at {start}")
        package_id = u32(data, start + 8)
        name = data[start + 12:start + 268].decode("utf-16le", "replace").split("\0", 1)[0]
        self.package_names.append(name)
        if name != PACKAGE:
            return
        require(self.pool is not None, "resource package preceded global string pool")
        type_offset = u32(data, start + 268)
        key_offset = u32(data, start + 276)
        require(key_offset and type_offset, "missing package string pools")
        type_pool = StringPool(data, start + type_offset, end)
        key_pool = StringPool(data, start + key_offset, end)
        position = start + header_size
        while position < end:
            kind, inner_header, chunk_size = chunk(data, position, end)
            if kind == 0x201:
                type_id = data[position + 8]
                flags = data[position + 9]
                entry_count = u32(data, position + 12)
                entries_start = u32(data, position + 16)
                config_size = u32(data, position + 20)
                require(config_size >= 28 and 20 + config_size <= inner_header, f"invalid resource config at {position}")
                config = data[position + 20:position + 20 + config_size]
                require(flags in (0, 1, 2), f"unsupported resource table flags {flags} at {position}")
                type_name = type_pool.get(type_id - 1)
                if type_name not in {"color", "drawable", "layout"}:
                    position += chunk_size
                    continue
                index_start = position + inner_header
                base = position + entries_start
                if flags & 1:
                    require(index_start + 8 <= base, "invalid sparse resource index")
                    sparse_count = u32(data, index_start)
                    require(index_start + 4 + sparse_count * 8 <= base, "invalid sparse resource index length")
                    indexes = ((u32(data, index_start + 4 + i * 8), u32(data, index_start + 8 + i * 8)) for i in range(sparse_count))
                elif flags & 2:
                    require(index_start + entry_count * 2 <= base, "invalid 16-bit resource index")
                    indexes = ((i, u16(data, index_start + i * 2) * 4) for i in range(entry_count) if u16(data, index_start + i * 2) != 0xFFFF)
                else:
                    require(index_start + entry_count * 4 <= base, "invalid 32-bit resource index")
                    indexes = ((i, u32(data, index_start + i * 4)) for i in range(entry_count) if u32(data, index_start + i * 4) != NO_INDEX)
                for index, entry_offset in indexes:
                    if (type_name, index) not in {("color", 0x1F), ("drawable", 0x2E9), ("drawable", 0x2EC), ("layout", 0x9F), ("layout", 0xA0), ("layout", 0xF2)}:
                        continue
                    entry_start = base + entry_offset
                    require(entry_start + 8 <= position + chunk_size, f"invalid resource entry at {entry_start}")
                    entry_size = u16(data, entry_start)
                    entry_flags = u16(data, entry_start + 2)
                    key_index = u32(data, entry_start + 4)
                    require(entry_size == 8 and entry_flags == 0, f"unsupported targeted resource entry at {entry_start}")
                    key = key_pool.get(key_index)
                    require(u16(data, entry_start + entry_size) == 8 and data[entry_start + entry_size + 2] == 0,
                            f"invalid value header at {entry_start}")
                    value_type = data[entry_start + entry_size + 3]
                    data_offset = entry_start + entry_size + 4
                    value = u32(data, data_offset)
                    path = self.pool.get(value) if value_type == TYPE_STRING else None
                    res_id = (package_id << 24) | (type_id << 16) | index
                    self.entries.setdefault(res_id, []).append(ResourceEntry(res_id, key, config, value_type, value, data_offset, path))
            position += chunk_size

    def get(self, res_id: int, name: str) -> list[ResourceEntry]:
        result = self.entries.get(res_id, [])
        require(result and all(item.name == name for item in result), f"resource mismatch for {res_id:#x}: {name}")
        return result


@dataclass(frozen=True)
class Attribute:
    tag: str
    name: str
    namespace: str
    data_type: int
    data: int
    offset: int


def xml_attributes(data: bytes) -> list[Attribute]:
    kind, header_size, size = chunk(data, 0, len(data))
    require(kind == 3 and header_size == 8 and size == len(data), "invalid binary XML root")
    pool = None
    result = []
    position = header_size
    while position < size:
        kind, inner_header, chunk_size = chunk(data, position, size)
        if kind == 1:
            require(pool is None, "multiple binary XML string pools")
            pool = StringPool(data, position, size)
        elif kind == 0x102:
            require(pool is not None and inner_header == 16, f"invalid XML start tag at {position}")
            tag = pool.get(u32(data, position + 20))
            attr_start = u16(data, position + 24)
            attr_size = u16(data, position + 26)
            attr_count = u16(data, position + 28)
            require(attr_start >= 20 and attr_size >= 20 and inner_header + attr_start + attr_count * attr_size <= chunk_size,
                    f"invalid XML attribute layout at {position}")
            for i in range(attr_count):
                start = position + inner_header + attr_start + i * attr_size
                namespace = pool.get(u32(data, start))
                name = pool.get(u32(data, start + 4)).replace(":", "_")
                data_type = data[start + 15]
                value = u32(data, start + 16)
                result.append(Attribute(tag, name, namespace, data_type, value, start + 16))
        position += chunk_size
    require(pool is not None, "binary XML string pool missing")
    return result


def dp(value: int) -> int:
    # Android complex dimension: integer mantissa, radix 23, unit DIP (1).
    return (value << 8) | 1


@dataclass(frozen=True)
class Edit:
    tag: str
    name: str
    namespace: str
    data_type: int
    old: int
    new: int
    optional: bool = False


XML_EDITS = {
    "main_tab_fragment": [Edit("org.rbmain.ui.Components.RecyclerListView", "background", ANDROID_NS, TYPE_REFERENCE, 0x7F0602CD, 0x7F06001F)],
    "home_main_tab_fragment": [
        Edit("ir.appp.ui.view.TabLayoutWrapper", "layout_height", ANDROID_NS, TYPE_DIMENSION, dp(64), dp(68)),
        Edit("ir.appp.ui.view.TabLayoutWrapper", "layout_marginLeft", ANDROID_NS, TYPE_DIMENSION, dp(16), dp(18)),
        Edit("ir.appp.ui.view.TabLayoutWrapper", "layout_marginRight", ANDROID_NS, TYPE_DIMENSION, dp(16), dp(18)),
        Edit("ir.appp.ui.view.TabLayoutWrapper", "layout_marginBottom", ANDROID_NS, TYPE_DIMENSION, dp(4), dp(10)),
        Edit("ir.appp.ui.view.TabLayoutWrapper", "paddingLeft", ANDROID_NS, TYPE_DIMENSION, dp(8), dp(10)),
        Edit("ir.appp.ui.view.TabLayoutWrapper", "paddingRight", ANDROID_NS, TYPE_DIMENSION, dp(8), dp(10)),
        Edit("ir.appp.ui.view.TabLayoutWrapper", "paddingHorizontal", ANDROID_NS, TYPE_DIMENSION, dp(8), dp(10), optional=True),
    ],
    "home_page_parallax_row": [
        Edit("androidx.cardview.widget.CardView", "layout_marginLeft", ANDROID_NS, TYPE_DIMENSION, dp(8), dp(12)),
        Edit("androidx.cardview.widget.CardView", "layout_marginRight", ANDROID_NS, TYPE_DIMENSION, dp(8), dp(12)),
        Edit("androidx.cardview.widget.CardView", "layout_marginTop", ANDROID_NS, TYPE_DIMENSION, dp(16), dp(12)),
        Edit("androidx.cardview.widget.CardView", "layout_marginBottom", ANDROID_NS, TYPE_DIMENSION, dp(16), dp(12)),
        Edit("androidx.cardview.widget.CardView", "layout_marginHorizontal", ANDROID_NS, TYPE_DIMENSION, dp(8), dp(12), optional=True),
        Edit("androidx.cardview.widget.CardView", "cardCornerRadius", APP_NS, TYPE_DIMENSION, dp(8), dp(16)),
        Edit("androidx.cardview.widget.CardView", "cardElevation", APP_NS, TYPE_DIMENSION, dp(5), dp(3)),
    ],
    "home_bg_rectangle_white_rounded": [Edit("corners", "radius", ANDROID_NS, TYPE_DIMENSION, dp(8), dp(16))],
    "home_bg_rectangle_light_grey_rounded": [
        Edit("corners", "radius", ANDROID_NS, TYPE_DIMENSION, dp(8), dp(12)),
        Edit("solid", "color", ANDROID_NS, TYPE_COLOR_RGB8, 0xFFF0F0F0, 0xFFEAF4EE),
    ],
}

EXPECTED_PATHS = {
    "main_tab_fragment": {"res/xnP.xml"},
    "home_main_tab_fragment": {"res/YjR.xml", "res/1SR.xml", "res/WFd.xml"},
    "home_page_parallax_row": {"res/2y2.xml", "res/INR.xml"},
    "home_bg_rectangle_white_rounded": {"res/BcW.xml"},
    "home_bg_rectangle_light_grey_rounded": {"res/lPI.xml"},
}
RESOURCE_IDS = {
    "main_tab_fragment": 0x7F0D00F2,
    "home_main_tab_fragment": 0x7F0D009F,
    "home_page_parallax_row": 0x7F0D00A0,
    "home_bg_rectangle_white_rounded": 0x7F0802EC,
    "home_bg_rectangle_light_grey_rounded": 0x7F0802E9,
}


def patch_xml(data: bytes, name: str) -> tuple[bytes, list[dict]]:
    attrs = xml_attributes(data)
    out = bytearray(data)
    edits = []
    for spec in XML_EDITS[name]:
        matches = [attr for attr in attrs if attr.tag == spec.tag and attr.name == spec.name and attr.namespace == spec.namespace]
        if not matches and spec.optional:
            continue
        require(len(matches) == 1, f"{name}: expected one {spec.tag}/{spec.name}, got {len(matches)}")
        attr = matches[0]
        require(attr.data_type == spec.data_type and attr.data == spec.old,
                f"{name}: {spec.tag}/{spec.name}: expected type {spec.data_type}, data {spec.old:#x}; got {attr.data_type}, {attr.data:#x}")
        struct.pack_into("<I", out, attr.offset, spec.new)
        edits.append({"tag": spec.tag, "attribute": spec.name, "offset": attr.offset, "old": spec.old, "new": spec.new, "type": spec.data_type})
    require(len(out) == len(data), f"{name}: XML size changed")
    return bytes(out), edits


def graphics_changes(archive: zipfile.ZipFile) -> tuple[dict[str, bytes], dict[str, list[dict]]]:
    original = archive.read("resources.arsc")
    require(sha256(original) == BASELINE_ARSC_SHA256, "resources.arsc does not match the pinned baseline")
    table = ResourceTable(original)
    require(PACKAGE in table.package_names, f"package {PACKAGE} missing from resource table")
    color = table.get(0x7F06001F, "backgroundColorGrey")
    require(len(color) == 1 and color[0].data_type == TYPE_COLOR_RGB8 and color[0].data == 0xFFF5F5F5,
            "unexpected backgroundColorGrey configurations or value")
    require(not any(color[0].config[4:]), "backgroundColorGrey is not the default configuration")
    changed_arsc = bytearray(original)
    struct.pack_into("<I", changed_arsc, color[0].data_offset, 0xFFF5F8F6)
    replacements = {"resources.arsc": bytes(changed_arsc)}
    edits = {"resources.arsc": [{"resource": "backgroundColorGrey", "id": 0x7F06001F, "offset": color[0].data_offset, "old": 0xFFF5F5F5, "new": 0xFFF5F8F6, "type": TYPE_COLOR_RGB8}]}
    for name, res_id in RESOURCE_IDS.items():
        entries = table.get(res_id, name)
        paths = {entry.path for entry in entries}
        require(paths == EXPECTED_PATHS[name] and all(entry.data_type == TYPE_STRING for entry in entries), f"unexpected paths for {name}: {paths}")
        for entry in entries:
            require(entry.path not in replacements, f"duplicate resource path: {entry.path}")
            replacements[entry.path], edits[entry.path] = patch_xml(archive.read(entry.path), name)
    return replacements, edits


SIGNATURE = re.compile(r"^META-INF/(?:MANIFEST\.MF|[^/]+\.(?:SF|RSA|DSA|EC))$", re.IGNORECASE)


def is_signature(name: str) -> bool:
    return bool(SIGNATURE.match(name))


def raw_payload(handle, info: zipfile.ZipInfo) -> tuple[bytes, bytes, bytes]:
    handle.seek(info.header_offset)
    local = handle.read(30)
    require(len(local) == 30 and local[:4] == b"PK\x03\x04", f"invalid local header: {info.filename}")
    name_size, extra_size = struct.unpack_from("<HH", local, 26)
    name = handle.read(name_size)
    extra = handle.read(extra_size)
    require(name.decode("utf-8" if info.flag_bits & 0x800 else "cp437") == info.filename, f"local filename mismatch: {info.filename}")
    return local, extra, handle.read(info.compress_size)


def deflate(data: bytes) -> bytes:
    compressor = zlib.compressobj(9, zlib.DEFLATED, -15)
    return compressor.compress(data) + compressor.flush()


def padding(extra: bytes, position: int, name_size: int) -> bytes:
    pad = (-(position + 30 + name_size + len(extra))) % 4
    if pad:
        if pad < 4:
            pad += 4
        return extra + struct.pack("<HH", 0xD935, pad - 4) + bytes(pad - 4)
    return extra


def write_unsigned(source: Path, output: Path, replacements: dict[str, bytes]) -> None:
    output.parent.mkdir(parents=True, exist_ok=True)
    temporary = output.with_name(output.name + ".tmp")
    try:
        with zipfile.ZipFile(source) as archive, source.open("rb") as raw, temporary.open("wb") as target:
            infos = archive.infolist()
            require(len(infos) < 0xFFFF and not archive.comment, "unsupported ZIP64 or archive comment")
            require(infos and infos[0].header_offset <= 4096, "unexpected APK prefix")
            require(not any(info.flag_bits & 9 for info in infos), "encrypted/data-descriptor ZIP entries are unsupported")
            require(not any(info.compress_type not in (0, 8) for info in infos), "unsupported ZIP compression")
            require(len({info.filename for info in infos}) == len(infos), "duplicate ZIP names")
            raw.seek(0)
            target.write(raw.read(infos[0].header_offset))
            central_offset = archive.start_dir
            central = []
            for info in infos:
                raw.seek(central_offset)
                central_header = raw.read(46)
                require(len(central_header) == 46 and central_header[:4] == b"PK\x01\x02", f"invalid central header: {info.filename}")
                name_size, extra_size, comment_size = struct.unpack_from("<HHH", central_header, 28)
                central_name = raw.read(name_size)
                central_extra = raw.read(extra_size)
                central_comment = raw.read(comment_size)
                central_offset += 46 + name_size + extra_size + comment_size
                require(central_name.decode("utf-8" if info.flag_bits & 0x800 else "cp437") == info.filename, f"central filename mismatch: {info.filename}")
                if is_signature(info.filename):
                    continue
                local, local_extra, payload = raw_payload(raw, info)
                local = bytearray(local)
                central_header = bytearray(central_header)
                crc, compressed_size, uncompressed_size = info.CRC, info.compress_size, info.file_size
                if info.filename in replacements:
                    data = replacements[info.filename]
                    payload = data if info.compress_type == 0 else deflate(data)
                    crc, compressed_size, uncompressed_size = zlib.crc32(data) & 0xFFFFFFFF, len(payload), len(data)
                    struct.pack_into("<III", local, 14, crc, compressed_size, uncompressed_size)
                    struct.pack_into("<III", central_header, 16, crc, compressed_size, uncompressed_size)
                if info.compress_type == 0:
                    local_extra = padding(local_extra, target.tell(), name_size)
                    central_extra = padding(central_extra, target.tell(), name_size)
                struct.pack_into("<H", local, 28, len(local_extra))
                struct.pack_into("<H", central_header, 30, len(central_extra))
                struct.pack_into("<I", central_header, 42, target.tell())
                target.write(local)
                target.write(central_name)
                target.write(local_extra)
                target.write(payload)
                central.append(bytes(central_header) + central_name + central_extra + central_comment)
            directory_start = target.tell()
            for entry in central:
                target.write(entry)
            directory_size = target.tell() - directory_start
            require(directory_size < 0xFFFFFFFF and directory_start < 0xFFFFFFFF, "output requires ZIP64")
            target.write(struct.pack("<4s4H2IH", b"PK\x05\x06", 0, 0, len(central), len(central), directory_size, directory_start, 0))
        temporary.replace(output)
    finally:
        if temporary.exists():
            temporary.unlink()


def audit_archive(source: Path, output: Path, strict_raw: bool = False) -> dict:
    require(file_sha256(source) == BASELINE_SHA256, "input APK does not match the pinned SHAD 4.0.1 candidate")
    with zipfile.ZipFile(source) as original, zipfile.ZipFile(output) as patched, source.open("rb") as raw_original, output.open("rb") as raw_patched:
        replacements, expected_edits = graphics_changes(original)
        before = {i.filename: i for i in original.infolist()}
        after = {i.filename: i for i in patched.infolist()}
        require(len(before) == len(original.infolist()) and len(after) == len(patched.infolist()), "duplicate ZIP names")
        original_signatures = {name for name in before if is_signature(name)}
        patched_signatures = {name for name in after if is_signature(name)}
        require(original_signatures == {"META-INF/CERT.SF", "META-INF/CERT.RSA", "META-INF/MANIFEST.MF"}, f"unexpected original signatures: {original_signatures}")
        require(not patched_signatures.intersection(original_signatures - {"META-INF/MANIFEST.MF"}), "original signer files still present")
        require(patched_signatures <= {"META-INF/MANIFEST.MF", "META-INF/SHADGFX.SF", "META-INF/SHADGFX.RSA"}, f"unexpected output signatures: {patched_signatures}")
        require(set(before) - original_signatures == set(after) - patched_signatures, "non-signature ZIP names differ")
        require(not patched.testzip(), "output ZIP CRC check failed")
        require(sha256(original.read("AndroidManifest.xml")) == BASELINE_MANIFEST_SHA256, "original manifest hash mismatch")
        require(original.read("AndroidManifest.xml") == patched.read("AndroidManifest.xml"), "AndroidManifest.xml changed")
        changed = []
        preserved = 0
        raw_preserved = 0
        dex = []
        native = []
        assets = 0
        stored = 0
        unaligned = []
        for name, info in before.items():
            if is_signature(name):
                continue
            original_data = original.read(name)
            patched_data = patched.read(name)
            if name in replacements:
                require(patched_data == replacements[name], f"unexpected data for {name}")
                require(len(original_data) == len(patched_data), f"length changed for {name}")
                changed_positions = [i for i, (a, b) in enumerate(zip(original_data, patched_data)) if a != b]
                allowed = set()
                for edit in expected_edits[name]:
                    allowed.update(edit["offset"] + i for i in range(4) if (edit["old"] ^ edit["new"]) & (0xFF << (8 * i)))
                require(set(changed_positions) == allowed, f"unexpected byte changes for {name}: {changed_positions} != {sorted(allowed)}")
                changed.append({"name": name, "original_sha256": sha256(original_data), "patched_sha256": sha256(patched_data), "changed_bytes": len(changed_positions), "edits": expected_edits[name]})
            else:
                require(original_data == patched_data, f"unapproved entry changed: {name}")
                preserved += 1
                if info.compress_type == after[name].compress_type and raw_payload(raw_original, info)[2] == raw_payload(raw_patched, after[name])[2]:
                    raw_preserved += 1
                elif strict_raw:
                    raise ValueError(f"raw compressed entry changed: {name}")
            if name.startswith("classes") and name.endswith(".dex"):
                dex.append({"name": name, "sha256": sha256(patched_data)})
            elif name.startswith("lib/") and name.endswith(".so"):
                native.append({"name": name, "sha256": sha256(patched_data)})
            elif name.startswith("assets/"):
                assets += 1
            if after[name].compress_type == 0:
                stored += 1
                _, local_extra, _ = raw_payload(raw_patched, after[name])
                data_offset = after[name].header_offset + 30 + len(name.encode("utf-8" if after[name].flag_bits & 0x800 else "cp437")) + len(local_extra)
                if data_offset % 4:
                    unaligned.append(name)
        require(len(dex) == 6 and len(native) == 4 and assets > 0, "missing DEX/native/assets in output")
        require(len(changed) == len(replacements), "not all graphical edits were present")
        require(not unaligned, f"unaligned stored entries: {unaligned[:10]}")
        return {
            "package": PACKAGE, "baseline_sha256": BASELINE_SHA256, "baseline_size": source.stat().st_size,
            "output_sha256": file_sha256(output), "output_size": output.stat().st_size,
            "manifest_sha256": BASELINE_MANIFEST_SHA256, "manifest_unchanged": True,
            "dex": dex, "native": native, "assets_unchanged": assets, "unchanged_entries": preserved,
            "raw_compressed_unchanged": raw_preserved, "strict_raw": strict_raw,
            "changed_entries": changed, "removed_original_signatures": sorted(original_signatures),
            "output_signing_entries": sorted(patched_signatures), "stored_entries_aligned_4": stored,
            "zip_crc": "passed", "network_constants_modified": False,
        }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=Path, default=DEFAULT_INPUT)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--report", type=Path)
    parser.add_argument("--verify", action="store_true", help="audit an existing unsigned or signed output without rewriting it")
    parser.add_argument("--strict-raw", action="store_true", help="also require original compressed bytes for unchanged entries")
    args = parser.parse_args()
    require(args.input.resolve() != args.output.resolve(), "input and output must differ")
    require(file_sha256(args.input) == BASELINE_SHA256, "input APK does not match the pinned SHAD 4.0.1 candidate")
    if not args.verify:
        with zipfile.ZipFile(args.input) as archive:
            replacements, _ = graphics_changes(archive)
        write_unsigned(args.input, args.output, replacements)
    report = audit_archive(args.input, args.output, strict_raw=args.strict_raw or not args.verify)
    if args.report:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(json.dumps({"output": str(args.output), "sha256": report["output_sha256"], "size": report["output_size"], "changed_entries": len(report["changed_entries"]), "unchanged_entries": report["unchanged_entries"], "raw_compressed_unchanged": report["raw_compressed_unchanged"], "dex": len(report["dex"]), "native": len(report["native"]), "assets": report["assets_unchanged"]}, indent=2))
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (OSError, ValueError, zipfile.BadZipFile, struct.error) as exc:
        print(f"patch_graphics: {exc}", file=sys.stderr)
        sys.exit(1)
