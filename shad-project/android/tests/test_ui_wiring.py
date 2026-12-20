import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
APP_MAIN = ROOT / "app/src/main/kotlin/dev/arena/shadprototype/MainActivity.kt"
HOME_MAIN = ROOT / "feature/home/src/main/kotlin/dev/arena/shadprototype/feature/home/HomeScreen.kt"
MANIFEST = ROOT / "app/src/main/AndroidManifest.xml"


class NativeUiWiringTests(unittest.TestCase):
    def test_bottom_destinations_and_home_default_are_present(self):
        source = APP_MAIN.read_text(encoding="utf-8")
        for label in ("تنظیمات", "شادینو", "پیام‌رسان", "سرویس‌ها"):
            with self.subTest(label=label):
                self.assertIn(f'"{label}"', source)
        self.assertIn('mutableStateOf("home")', source)
        for destination in ('"settings"', '"home"', '"messages"', '"services"'):
            self.assertIn(destination, source)

    def test_service_destinations_match_the_four_item_header(self):
        source = APP_MAIN.read_text(encoding="utf-8")
        for service_id in ('"home"', '"messages"', '"watch"', '"films"'):
            with self.subTest(service_id=service_id):
                self.assertIn(f'ServiceItem({service_id}', source)
        self.assertIn("R.drawable.shad_logo_current_apk", source)

    def test_android_resource_references_resolve_in_their_own_modules(self):
        for source_path, module in ((APP_MAIN, "app"), (HOME_MAIN, "feature/home")):
            source = source_path.read_text(encoding="utf-8")
            resource_names = set(re.findall(r"R\.drawable\.([a-zA-Z0-9_]+)", source))
            drawable_dir = ROOT / module / "src/main/res/drawable-nodpi"
            available = {path.stem for path in drawable_dir.glob("*") if path.is_file()}
            self.assertTrue(resource_names, f"No drawable resources referenced in {source_path}")
            self.assertEqual(resource_names - available, set(), f"Missing {module} resources")

    def test_copied_image_assets_have_valid_file_signatures(self):
        image_roots = (
            ROOT / "app/src/main/res/drawable-nodpi",
            ROOT / "feature/home/src/main/res/drawable-nodpi",
        )
        paths = [path for folder in image_roots for path in folder.iterdir() if path.is_file()]
        self.assertGreaterEqual(len(paths), 10)
        for path in paths:
            data = path.read_bytes()
            with self.subTest(asset=path.name):
                if path.suffix.lower() == ".png":
                    self.assertEqual(data[:8], b"\x89PNG\r\n\x1a\n")
                elif path.suffix.lower() in (".jpg", ".jpeg"):
                    self.assertEqual(data[:2], b"\xff\xd8")
                    self.assertEqual(data[-2:], b"\xff\xd9")
                else:
                    self.fail(f"Unexpected image type: {path.name}")

    def test_preview_does_not_embed_full_market_screenshots_or_network_permission(self):
        copied_resources = list((ROOT / "app/src/main/res").rglob("*")) + list((ROOT / "feature/home/src/main/res").rglob("*"))
        copied_names = {path.name for path in copied_resources if path.is_file()}
        self.assertNotIn("home.jpg", copied_names)
        self.assertNotIn("messages.jpg", copied_names)
        self.assertNotIn('android.permission.INTERNET', MANIFEST.read_text(encoding="utf-8"))


if __name__ == "__main__":
    unittest.main()
