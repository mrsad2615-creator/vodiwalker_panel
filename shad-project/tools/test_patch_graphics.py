#!/usr/bin/env python3
"""Unit tests for the surgical SHAD graphics patcher."""
import io
from pathlib import Path
import struct
import tempfile
import unittest
import zipfile

import patch_graphics as patch


class PatchGraphicsTests(unittest.TestCase):
    def test_dp_encoding(self):
        self.assertEqual(patch.dp(0), 1)
        self.assertEqual(patch.dp(8), 0x801)
        self.assertEqual(patch.dp(68), 0x4401)

    def test_signature_filter_is_top_level_only(self):
        for name in ["META-INF/MANIFEST.MF", "META-INF/CERT.SF", "META-INF/CERT.RSA", "META-INF/SHADGFX.DSA", "META-INF/SHADGFX.EC"]:
            self.assertTrue(patch.is_signature(name), name)
        for name in ["META-INF/services/test", "META-INF/com/android/build/gradle/app-metadata.properties", "META-INF/androidx.core.version", "res/test.SF", "META-INF/nested/CERT.RSA"]:
            self.assertFalse(patch.is_signature(name), name)

    def test_padding_aligns_stored_payload(self):
        for position in range(0, 20):
            for name_size in range(1, 14):
                extra = patch.padding(b"", position, name_size)
                self.assertEqual((position + 30 + name_size + len(extra)) % 4, 0)
                if extra:
                    self.assertEqual(struct.unpack_from("<HH", extra), (0xD935, len(extra) - 4))

    def test_deflate_is_raw_and_roundtrips(self):
        data = b"graphical-only" * 100
        encoded = patch.deflate(data)
        self.assertEqual(patch.zlib.decompress(encoded, -15), data)

    def test_rejects_wrong_resource_table_hash(self):
        buffer = io.BytesIO()
        with zipfile.ZipFile(buffer, "w") as archive:
            archive.writestr("resources.arsc", b"not the pinned resource table")
        buffer.seek(0)
        with zipfile.ZipFile(buffer) as archive:
            with self.assertRaisesRegex(ValueError, "pinned baseline"):
                patch.graphics_changes(archive)

    def test_synthetic_raw_copy_keeps_unmodified_payload_and_strips_signatures(self):
        with tempfile.TemporaryDirectory() as directory:
            source = Path(directory) / "source.apk"
            target = Path(directory) / "target.apk"
            entries = {
                "META-INF/CERT.SF": b"old signing data",
                "META-INF/MANIFEST.MF": b"old manifest",
                "META-INF/services/test": b"keep metadata",
                "classes.dex": b"identical executable data" * 100,
                "res/a.xml": b"old graphical XML",
                "res/stored.png": b"stored and aligned" * 10,
            }
            with zipfile.ZipFile(source, "w") as archive:
                for name, data in entries.items():
                    archive.writestr(name, data, compress_type=zipfile.ZIP_STORED if name.endswith("png") else zipfile.ZIP_DEFLATED)
            patch.write_unsigned(source, target, {"res/a.xml": b"new graphical XML"})
            with zipfile.ZipFile(source) as original, zipfile.ZipFile(target) as result, source.open("rb") as raw1, target.open("rb") as raw2:
                self.assertIsNone(result.testzip())
                self.assertNotIn("META-INF/CERT.SF", result.namelist())
                self.assertNotIn("META-INF/MANIFEST.MF", result.namelist())
                self.assertEqual(result.read("META-INF/services/test"), entries["META-INF/services/test"])
                self.assertEqual(result.read("classes.dex"), entries["classes.dex"])
                self.assertEqual(result.read("res/a.xml"), b"new graphical XML")
                for name in ["META-INF/services/test", "classes.dex", "res/stored.png"]:
                    self.assertEqual(patch.raw_payload(raw1, original.getinfo(name))[2], patch.raw_payload(raw2, result.getinfo(name))[2])
                info = result.getinfo("res/stored.png")
                _, extra, _ = patch.raw_payload(raw2, info)
                self.assertEqual((info.header_offset + 30 + len(info.filename) + len(extra)) % 4, 0)


@unittest.skipUnless(patch.DEFAULT_INPUT.exists(), "pinned public candidate not present")
class PinnedGraphicsTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.archive = zipfile.ZipFile(patch.DEFAULT_INPUT)
        cls.changes, cls.edits = patch.graphics_changes(cls.archive)

    @classmethod
    def tearDownClass(cls):
        cls.archive.close()

    def test_only_nine_graphical_entries(self):
        self.assertEqual(len(self.changes), 9)
        self.assertEqual(set(self.changes), {"resources.arsc"} | set().union(*patch.EXPECTED_PATHS.values()))
        self.assertNotIn("AndroidManifest.xml", self.changes)
        self.assertFalse(any(name.endswith(".dex") or name.startswith(("lib/", "assets/")) for name in self.changes))

    def test_color_and_all_layout_variants(self):
        table = patch.ResourceTable(self.changes["resources.arsc"])
        color = table.get(0x7F06001F, "backgroundColorGrey")
        self.assertEqual(color[0].data, 0xFFF5F8F6)
        for name, paths in patch.EXPECTED_PATHS.items():
            self.assertEqual({entry.path for entry in table.get(patch.RESOURCE_IDS[name], name)}, paths)
        self.assertEqual(len(self.edits["res/YjR.xml"]), 6)
        self.assertEqual(len(self.edits["res/1SR.xml"]), 6)
        self.assertEqual(len(self.edits["res/WFd.xml"]), 7)
        self.assertEqual(len(self.edits["res/2y2.xml"]), 6)
        self.assertEqual(len(self.edits["res/INR.xml"]), 7)

    def test_typed_values_and_sizes(self):
        for name, data in self.changes.items():
            self.assertEqual(len(data), len(self.archive.read(name)))
        attrs = patch.xml_attributes(self.changes["res/WFd.xml"])
        self.assertEqual(next(a.data for a in attrs if a.tag.endswith("TabLayoutWrapper") and a.name == "layout_height"), patch.dp(68))
        self.assertEqual(next(a.data for a in attrs if a.tag.endswith("TabLayoutWrapper") and a.name == "paddingHorizontal"), patch.dp(10))
        attrs = patch.xml_attributes(self.changes["res/INR.xml"])
        self.assertEqual(next(a.data for a in attrs if a.name == "cardCornerRadius"), patch.dp(16))
        self.assertEqual(next(a.data for a in attrs if a.name == "cardElevation"), patch.dp(3))
        attrs = patch.xml_attributes(self.changes["res/lPI.xml"])
        self.assertEqual(next(a.data for a in attrs if a.name == "color"), 0xFFEAF4EE)

    def test_tampered_xml_is_rejected(self):
        data = bytearray(self.archive.read("res/BcW.xml"))
        attr = next(a for a in patch.xml_attributes(data) if a.name == "radius")
        struct.pack_into("<I", data, attr.offset, patch.dp(9))
        with self.assertRaisesRegex(ValueError, "expected type"):
            patch.patch_xml(bytes(data), "home_bg_rectangle_white_rounded")


if __name__ == "__main__":
    unittest.main()
