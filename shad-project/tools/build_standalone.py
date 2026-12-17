#!/usr/bin/env python3
"""Build a separately installable SHAD 4.0.1 graphical APK from the pinned baseline.

This script preserves the original ZIP entries except the graphics, manifest/resource
package and three DEX files. It also redirects invalid baseline drawable XML stubs
to same-resource PNG alternatives. It intentionally keeps the original API package
value and store-rating links; Android installation identity and provider authorities
use ir.medu.shad.graphics. The separate package is allowed through the client
signature gate and does not open the official app's forced updater. Sign separately
with the existing key; this script is unsigned.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import struct
import subprocess
import sys
import zipfile

import patch_graphics as graphics

ROOT = Path(__file__).resolve().parents[1]
TOOLS = Path(__file__).resolve().parent
SNIPPETS = TOOLS / 'standalone'
BASELINE = ROOT / 'evidence/artifacts/public-acquisition/shad-farsroid.apk'
OLD_PACKAGE = 'ir.medu.shad'
PACKAGE = 'ir.medu.shad.graphics'
LABEL = 'شاد گرافیکی'
DEX = {'classes.dex', 'classes4.dex', 'classes5.dex'}
UNCHANGED_DEX = {'classes2.dex', 'classes3.dex', 'classes6.dex'}
PLACEHOLDER_XML_SHA = '31794062cf1f8af54f47f64425cdf4da3ddc380f91d7c63bc68bbbb55b663540'


def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def require(ok: bool, message: str) -> None:
    if not ok:
        raise ValueError(message)


def replace_once(text: str, old: str, new: str, context: str) -> str:
    require(text.count(old) == 1, f'{context}: expected one match, got {text.count(old)}')
    return text.replace(old, new, 1)


def method(text: str, name: str, replacement: str) -> str:
    pattern = re.compile(r'^\.method [^\n]*\b' + re.escape(name) + r'\([^\n]*\n.*?^\.end method$', re.M | re.S)
    matches = list(pattern.finditer(text))
    require(len(matches) == 1, f'{name}: expected one method, got {len(matches)}')
    return text[:matches[0].start()] + replacement.strip() + text[matches[0].end():]


def snippet(name: str) -> str:
    return (SNIPPETS / name).read_text(encoding='utf-8')


def write(path: Path, text: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding='utf-8')


def patch_smali(project: Path) -> dict:
    changed = {}
    def file(relative: str, transform) -> None:
        path = project / relative
        before = path.read_text(encoding='utf-8')
        after = transform(before)
        require(before != after, f'no change in {relative}')
        write(path, after)
        changed[relative] = {'before': sha(before.encode()), 'after': sha(after.encode())}

    def main(text: str) -> str:
        text = method(text, 'getShortcuts', snippet('getShortcuts.smali'))
        text = method(text, 'showRetry', snippet('showRetry.smali'))
        text = method(text, 'lambda$selectPosition$4', snippet('selectPosition.smali'))
        text = method(text, 'lambda$getShortcuts$3', snippet('initialSelection.smali'))
        text = replace_once(text, 'if-gt p2, v0, :cond_3', 'if-ge p2, v0, :cond_3', 'shortcut off-by-one')
        text = method(text, 'isMessengerTabsSelected', snippet('messengerSelected.smali'))
        text = method(text, 'getBulletinTopMargin', snippet('bulletinMargin.smali'))
        start = text.index('.method private onTabSelected(')
        end = text.index('.end method', start)
        selected = text[start:end]
        selected = replace_once(selected, '    .locals 3\n', '    .locals 4\n', 'onTabSelected locals')
        old = '''    const/4 v0, -0x1

    const/4 v2, 0x1

    if-eq p2, v0, :cond_2

    if-ne p2, v2, :cond_4
'''
        new = '''    const/4 v0, -0x1

    const/4 v2, 0x1

    if-eq p2, v0, :cond_2

    iget-object v0, p1, LandroidMessenger/model/Shortcut;->type:LandroidMessenger/model/Shortcut$Type;
    sget-object v3, LandroidMessenger/model/Shortcut$Type;->Static:LandroidMessenger/model/Shortcut$Type;
    if-ne v0, v3, :cond_4
    iget-object v0, p1, LandroidMessenger/model/Shortcut;->static_code:LandroidMessenger/model/Shortcut$StaticCode;
    sget-object v3, LandroidMessenger/model/Shortcut$StaticCode;->Social:LandroidMessenger/model/Shortcut$StaticCode;
    if-ne v0, v3, :cond_4
'''
        selected = replace_once(selected, old, new, 'username gate')
        telemetry = '    invoke-direct {p0, v0, p2}, Lir/resaneh1/iptv/activity/MainTabFragment;->sendFirebaseEvents(Landroid/content/Context;I)V'
        guarded = '''    :try_start_standalone_telemetry
    invoke-direct {p0, v0, p2}, Lir/resaneh1/iptv/activity/MainTabFragment;->sendFirebaseEvents(Landroid/content/Context;I)V
    :try_end_standalone_telemetry
    .catch Ljava/lang/Exception; {:try_start_standalone_telemetry .. :try_end_standalone_telemetry} :standalone_telemetry_error
    goto :standalone_telemetry_done
    :standalone_telemetry_error
    move-exception v3
    :standalone_telemetry_done'''
        selected = replace_once(selected, telemetry, guarded, 'optional telemetry guard')
        return text[:start] + selected + text[end:]

    file('smali_classes4/ir/resaneh1/iptv/activity/MainTabFragment.smali', main)
    file('smali_classes4/ir/resaneh1/iptv/activity/MainTabFragment$8.smali', replace_on_next)
    file('smali_classes4/ir/resaneh1/iptv/activity/MainTabFragment$TabsAdapter.smali', lambda text: method(text, 'isEnabled', snippet('tabsEnabled.smali')))
    file('smali_classes4/ir/resaneh1/iptv/apiMessanger/ApiRequestMessangerRx.smali', lambda text: method(text, 'isSigntureOk', snippet('signatureGate.smali')))

    def standalone_update(text: str) -> str:
        old = '''    iget-object v2, p1, LandroidMessenger/model/UpdateObject2;->latest_version:Ljava/lang/String;

    invoke-static {v1, v2}, Lir/resaneh1/iptv/appUpdate/UpdateUtils;->versionCompare(Ljava/lang/String;Ljava/lang/String;)I

    move-result v1

    if-gez v1, :cond_2'''
        return replace_once(text, old, '    goto :cond_2', 'standalone official update prompt')
    file('smali_classes5/org/rbmain/ui/LaunchActivity$10.smali', standalone_update)

    def item(text: str) -> str:
        start = text.index('    .line 106\n', text.index('.method public setData('))
        end = text.index('    iget-object v0, p1, LandroidMessenger/model/Shortcut;->badge_info', start)
        return text[:start] + snippet('itemIcon.smali').rstrip() + '\n' + text[end:]
    file('smali_classes4/ir/resaneh1/iptv/activity/ItemTabView.smali', item)

    for folder in ('smali', 'smali_classes2', 'smali_classes3', 'smali_classes4', 'smali_classes5', 'smali_classes6'):
        for path in sorted((project / folder).rglob('*.smali')):
            text = path.read_text(encoding='utf-8')
            new = text
            for suffix in ('.provider', '.notification_image_provider', '.call_sound_provider', '.firebaseinitprovider', '.androidx-startup'):
                new = new.replace(f'"{OLD_PACKAGE}{suffix}"', f'"{PACKAGE}{suffix}"')
            relative = str(path.relative_to(project))
            if relative in {'smali/org/rbmain/messenger/ApplicationLoader.smali', 'smali_classes4/org/rbmain/messenger/BuildConfig.smali', 'smali_classes4/ir/resaneh1/iptv/helper/BetterLinkMovementMethod.smali'}:
                new = new.replace(f'"{OLD_PACKAGE}"', f'"{PACKAGE}"')
            if new != text:
                write(path, new)
                changed[relative] = {'before': sha(text.encode()), 'after': sha(new.encode())}

    helper = project / 'smali_classes4/ir/resaneh1/iptv/activity/StandaloneShortcuts.smali'
    require(not helper.exists(), 'helper already exists in decode')
    helper.write_text(snippet('StandaloneShortcuts.smali'), encoding='utf-8')
    changed[str(helper.relative_to(project))] = {'before': None, 'after': sha(helper.read_bytes())}
    return changed


def replace_on_next(text: str) -> str:
    start = text.index('.method public onNext(Lir/resaneh1/iptv/model/MessangerOutput;)V')
    end = text.index('.end method', start) + len('.end method')
    return text[:start] + snippet('onNext.smali').strip() + text[end:]


def utf16(value: str) -> bytes:
    data = value.encode('utf-16le')
    length = len(data) // 2
    def size(n: int) -> bytes:
        if n < 0x8000:
            return struct.pack('<H', n)
        return struct.pack('<HH', 0x8000 | (n >> 16), n & 0xFFFF)
    return size(length) + data + b'\0\0'


def manifest(data: bytes) -> tuple[bytes, dict]:
    kind, header, size = graphics.chunk(data, 0, len(data))
    require(kind == 3 and header == 8 and size == len(data), 'invalid manifest root')
    pool = graphics.StringPool(data, 8, len(data))
    require(pool.flags == 0 and graphics.u32(data, pool.offset + 12) == 0 and graphics.u32(data, pool.offset + 24) == 0, 'unexpected manifest pool flags/styles')
    values = [pool.get(i) for i in range(pool.count)]
    replacements = {}
    for i, value in enumerate(values):
        if value == OLD_PACKAGE or value.startswith(OLD_PACKAGE + '.'):
            replacements[i] = PACKAGE + value[len(OLD_PACKAGE):]
            values[i] = replacements[i]
    require(len(replacements) == 8 and PACKAGE in replacements.values(), f'unexpected manifest package references: {replacements}')
    label_index = len(values)
    values.append(LABEL)
    encoded = bytearray()
    offsets = []
    for value in values:
        offsets.append(len(encoded))
        encoded.extend(utf16(value))
    encoded.extend(b'\0' * ((-len(encoded)) % 4))
    strings_start = 28 + len(values) * 4
    pool_size = strings_start + len(encoded)
    new_pool = bytearray(28)
    struct.pack_into('<HHI', new_pool, 0, 1, 28, pool_size)
    struct.pack_into('<I', new_pool, 8, len(values))
    struct.pack_into('<I', new_pool, 12, 0)
    struct.pack_into('<I', new_pool, 16, 0)
    struct.pack_into('<I', new_pool, 20, strings_start)
    struct.pack_into('<I', new_pool, 24, 0)
    new_pool.extend(b''.join(struct.pack('<I', i) for i in offsets))
    new_pool.extend(encoded)
    rest = bytearray(data[pool.end:])
    for attr in graphics.xml_attributes(data):
        if attr.tag == 'application' and attr.name == 'label' and attr.namespace == graphics.ANDROID_NS:
            require(attr.data_type == 1 and attr.data == 0x7F12022D, 'unexpected application label')
            attr_start = attr.offset - 16 - pool.end
            require(attr_start >= 0, 'label in pool')
            struct.pack_into('<I', rest, attr_start + 8, label_index)
            rest[attr_start + 15] = 3
            struct.pack_into('<I', rest, attr_start + 16, label_index)
            break
    else:
        raise ValueError('application label not found')
    output = bytearray(data[:8]) + new_pool + rest
    struct.pack_into('<I', output, 4, len(output))
    check = graphics.StringPool(output, 8, len(output))
    require(check.count == len(values) and check.get(label_index) == LABEL, 'label pool mismatch')
    require(all(check.get(i) == v for i, v in replacements.items()), 'package pool mismatch')
    return bytes(output), {'package': PACKAGE, 'label': LABEL, 'label_index': label_index, 'pool_replacements': replacements}


def drawable_entries(data: bytes) -> dict[int, list[dict]]:
    kind, header, size = graphics.chunk(data, 0, len(data))
    require(kind == 2 and header == 12 and size == len(data), 'invalid resource root')
    pool = None
    packages = []
    position = header
    while position < len(data):
        kind, _, size = graphics.chunk(data, position, len(data))
        if kind == 1:
            require(pool is None, 'multiple global resource pools')
            pool = graphics.StringPool(data, position, len(data))
        elif kind == 0x200:
            packages.append((position, size))
        position += size
    require(pool is not None, 'global resource pool missing')
    entries = {}
    for start, package_size in packages:
        _, inner_header, _ = graphics.chunk(data, start, start + package_size)
        package_id = graphics.u32(data, start + 8)
        name = data[start + 12:start + 268].decode('utf-16le').split('\0', 1)[0]
        if name != OLD_PACKAGE:
            continue
        type_pool = graphics.StringPool(data, start + graphics.u32(data, start + 268), start + package_size)
        key_pool = graphics.StringPool(data, start + graphics.u32(data, start + 276), start + package_size)
        position = start + inner_header
        while position < start + package_size:
            kind, type_header, size = graphics.chunk(data, position, start + package_size)
            if kind == 0x201:
                type_id = data[position + 8]
                flags = data[position + 9]
                if type_pool.get(type_id - 1) == 'drawable':
                    count = graphics.u32(data, position + 12)
                    base = position + graphics.u32(data, position + 16)
                    index_start = position + type_header
                    if flags & 1:
                        sparse_count = graphics.u32(data, index_start)
                        indexes = ((graphics.u32(data, index_start + 4 + i * 8), graphics.u32(data, index_start + 8 + i * 8)) for i in range(sparse_count))
                    elif flags & 2:
                        indexes = ((i, graphics.u16(data, index_start + i * 2) * 4) for i in range(count) if graphics.u16(data, index_start + i * 2) != 0xFFFF)
                    else:
                        indexes = ((i, graphics.u32(data, index_start + i * 4)) for i in range(count) if graphics.u32(data, index_start + i * 4) != graphics.NO_INDEX)
                    for index, relative in indexes:
                        entry = base + relative
                        entry_size = graphics.u16(data, entry)
                        entry_flags = graphics.u16(data, entry + 2)
                        if entry_flags & 1 or entry_size != 8:
                            continue
                        key = key_pool.get(graphics.u32(data, entry + 4))
                        value_type = data[entry + entry_size + 3]
                        if value_type != graphics.TYPE_STRING:
                            continue
                        offset = entry + entry_size + 4
                        string_index = graphics.u32(data, offset)
                        path = pool.get(string_index)
                        res_id = (package_id << 24) | (type_id << 16) | index
                        entries.setdefault(res_id, []).append({'key': key, 'path': path, 'index': string_index, 'offset': offset})
            position += size
    require(entries, 'drawable resource entries missing')
    return entries


def png_size(data: bytes) -> tuple[int, int]:
    if len(data) < 24 or data[:8] != b'\x89PNG\r\n\x1a\n' or data[12:16] != b'IHDR':
        return (0, 0)
    return struct.unpack_from('>II', data, 16)


def repair_drawable_placeholders(data: bytes, archive: zipfile.ZipFile) -> tuple[bytes, list[dict]]:
    """Use real PNGs when Android 24+ selects a baseline <x /> drawable stub."""
    result = bytearray(data)
    edits = []
    names = set(archive.namelist())
    all_entries = drawable_entries(data)
    path_indexes = {entry['path']: entry['index'] for entries in all_entries.values() for entry in entries}
    overrides = {'ic_home': 'res/ccp.png', 'ic_chat_outline': 'res/Qez.png', 'ic_login_logo': 'res/Vpp.png'}
    png_cache = {}
    placeholder_cache = {}
    def dimensions(path):
        if path not in png_cache:
            png_cache[path] = png_size(archive.read(path))
        return png_cache[path]
    for res_id, entries in all_entries.items():
        pngs = [entry for entry in entries if entry['path'].endswith('.png') and entry['path'] in names]
        if not pngs:
            continue
        def rank(entry):
            width, height = dimensions(entry['path'])
            return (width * height, width, height, entry['path'])
        chosen = max(pngs, key=rank)
        require(dimensions(chosen['path']) != (0, 0), f'invalid PNG alternative for {res_id:#x}')
        for entry in entries:
            path = entry['path']
            if not path.endswith('.xml') or path not in names:
                continue
            if path not in placeholder_cache:
                placeholder_cache[path] = sha(archive.read(path)) == PLACEHOLDER_XML_SHA
            if not placeholder_cache[path]:
                continue
            replacement = overrides.get(entry['key'], chosen['path'])
            require(replacement in names and replacement in path_indexes, f'missing drawable replacement: {replacement}')
            if entry['key'] in overrides:
                require(dimensions(replacement)[0] > 1, f'empty drawable replacement: {replacement}')
            index = path_indexes[replacement]
            struct.pack_into('<I', result, entry['offset'], index)
            edits.append({'resource': entry['key'], 'id': hex(res_id), 'offset': entry['offset'], 'old': path, 'new': replacement, 'old_index': entry['index'], 'new_index': index})
    return bytes(result), edits


def resource_package(data: bytes) -> bytes:
    result = bytearray(data)
    position = 12
    found = 0
    while position < len(data):
        kind, _, size = graphics.chunk(data, position, len(data))
        if kind == 0x200:
            name = data[position + 12:position + 268].decode('utf-16le').split('\0', 1)[0]
            if name == OLD_PACKAGE:
                encoded = PACKAGE.encode('utf-16le')
                require(len(encoded) < 256, 'package name too long')
                result[position + 12:position + 268] = encoded + bytes(256 - len(encoded))
                found += 1
        position += size
    require(found == 1, f'expected one resource package, got {found}')
    return bytes(result)


def run(args: list[str]) -> None:
    print('+ ' + ' '.join(args), flush=True)
    subprocess.run(args, check=True)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--input', type=Path, default=BASELINE)
    parser.add_argument('--project', type=Path, required=True)
    parser.add_argument('--apktool', type=Path, required=True)
    parser.add_argument('--java', default=os.environ.get('JAVA_HOME', '') + '/bin/java' if os.environ.get('JAVA_HOME') else 'java')
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--report', type=Path, required=True)
    args = parser.parse_args()
    require(graphics.file_sha256(args.input) == graphics.BASELINE_SHA256, 'baseline SHA mismatch')
    if not args.project.exists():
        args.project.parent.mkdir(parents=True, exist_ok=True)
        run([args.java, '-Xmx3072m', '-jar', str(args.apktool), 'd', '-f', '-r', '-o', str(args.project), str(args.input)])
    else:
        require((args.project / 'apktool.yml').exists(), 'existing project is not an Apktool decode')
    require(not (args.project / 'smali_classes4/ir/resaneh1/iptv/activity/StandaloneShortcuts.smali').exists(), 'project already patched; use a fresh decode')
    changes = patch_smali(args.project)
    assembled = args.output.with_name(args.output.stem + '-apktool.apk')
    run([args.java, '-Xmx3072m', '-jar', str(args.apktool), 'b', '-f', '-o', str(assembled), str(args.project)])
    with zipfile.ZipFile(args.input) as original, zipfile.ZipFile(assembled) as rebuilt:
        require(original.read('AndroidManifest.xml') == rebuilt.read('AndroidManifest.xml'), 'raw manifest changed in Apktool rebuild')
        require(original.read('resources.arsc') == rebuilt.read('resources.arsc'), 'raw resources changed in Apktool rebuild')
        replacements, graphics_edits = graphics.graphics_changes(original)
        replacements['AndroidManifest.xml'], manifest_info = manifest(original.read('AndroidManifest.xml'))
        repaired_resources, drawable_repairs = repair_drawable_placeholders(replacements.get('resources.arsc', original.read('resources.arsc')), original)
        replacements['resources.arsc'] = resource_package(repaired_resources)
        for name in DEX:
            replacements[name] = rebuilt.read(name)
        graphics.write_unsigned(args.input, args.output, replacements)
        with zipfile.ZipFile(args.output) as output:
            require(not output.testzip(), 'output ZIP CRC failed')
            require(set(output.namelist()) == {i.filename for i in original.infolist() if not graphics.is_signature(i.filename)}, 'output ZIP entry names changed')
            for name in UNCHANGED_DEX:
                require(output.read(name) == original.read(name), f'{name} unexpectedly changed')
            for name in DEX:
                require(output.read(name) == rebuilt.read(name), f'{name} mismatch')
            for name in original.namelist():
                if graphics.is_signature(name) or name in replacements:
                    continue
                require(output.read(name) == original.read(name), f'unapproved change: {name}')
            require(output.read('AndroidManifest.xml') == replacements['AndroidManifest.xml'], 'manifest mismatch')
            require(output.read('resources.arsc') == replacements['resources.arsc'], 'resource mismatch')
    args.report.parent.mkdir(parents=True, exist_ok=True)
    report = {'package': PACKAGE, 'label': LABEL, 'baseline_sha256': graphics.BASELINE_SHA256, 'output_sha256': graphics.file_sha256(args.output), 'output_size': args.output.stat().st_size, 'manifest': manifest_info, 'changed_smali': changes, 'changed_dex': sorted(DEX), 'unchanged_dex': sorted(UNCHANGED_DEX), 'graphics_edits': graphics_edits, 'drawable_repairs': drawable_repairs, 'apktool': str(args.apktool), 'project': str(args.project)}
    args.report.write_text(json.dumps(report, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')
    print(json.dumps({'package': PACKAGE, 'sha256': report['output_sha256'], 'size': report['output_size'], 'smali_files': len(changes)}, ensure_ascii=False))
    return 0


if __name__ == '__main__':
    try:
        raise SystemExit(main())
    except (ValueError, RuntimeError, subprocess.CalledProcessError) as exc:
        print(f'ERROR: {exc}', file=sys.stderr)
        raise SystemExit(1)
