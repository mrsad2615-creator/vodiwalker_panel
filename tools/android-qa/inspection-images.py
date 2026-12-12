"""Publish small, synthetic CI emulator captures for non-interactive inspection.

The screenshots are generated on a clean CI device, not from any user's device.
They are supplementary to the full-size, downloadable test artifacts.
"""
import base64
import io
import sys
from pathlib import Path
from PIL import Image

images = [
    ("NATIVE", Path("qa-output/android/home.png")),
    ("PREVIEW", Path("qa-output/preview/home.png")),
    ("NATIVE_SETTINGS", Path("qa-output/android/settings.png")),
    ("PREVIEW_SETTINGS", Path("qa-output/preview/settings.png")),
    ("NATIVE_ACTIVITIES", Path("qa-output/android/activities.png")),
    ("PREVIEW_ACTIVITIES", Path("qa-output/preview/activities.png")),
]
for route in ("titanium", "legacy", "profiles", "appearance", "music", "notifications", "customization", "permissions", "diagnostics"):
    preview_route = "legacy_additions" if route == "legacy" else route
    images.append(("NATIVE_" + route.upper(), Path(f"qa-output/android/routes/{route}.png")))
    images.append(("PREVIEW_" + route.upper(), Path(f"qa-output/preview/{preview_route}.png")))

for label, path in images:
    if len(sys.argv) > 1 and label not in sys.argv[1:]:
        continue
    image = Image.open(path).convert("RGB")
    image.thumbnail((200, 450), Image.Resampling.LANCZOS)
    buffer = io.BytesIO()
    image.save(buffer, "JPEG", quality=35, optimize=True)
    encoded = base64.b64encode(buffer.getvalue()).decode("ascii")
    chunks = [encoded[i:i + 3000] for i in range(0, len(encoded), 3000)]
    for index, chunk in enumerate(chunks):
        print(f"::notice::{label}_CAPTURE_{index:02d}_OF_{len(chunks):02d}={chunk}")
