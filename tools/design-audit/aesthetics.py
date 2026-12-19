"""Score only synthetic DYNOVA captures, locally in CI; never send images to a model API."""
import json
import math
import os
from pathlib import Path
from urllib.request import urlretrieve

from PIL import Image, ImageOps
import torch
from transformers import CLIPModel, CLIPProcessor

root = Path(os.environ.get("DYNOVA_AUDIT_OUT", "qa-output/design"))
files = sorted((root / "aesthetic-input").glob("*.png"))
if len(files) != 33:
    raise SystemExit(f"Expected 33 page and panel captures; found {len(files)}. No score issued.")

model_id = "openai/clip-vit-base-patch32"
revision = "3d74acf9a28c67741b2f4f2ea7635f0aaf6f0268"
head_revision = "6d122adad522ab246644d9dc1c6d7a3810ee255f"
weights = root / "laion-b32.pth"
urlretrieve(f"https://github.com/LAION-AI/aesthetic-predictor/raw/{head_revision}/sa_0_4_vit_b_32_linear.pth", weights)
processor = CLIPProcessor.from_pretrained(model_id, revision=revision)
encoder = CLIPModel.from_pretrained(model_id, revision=revision).eval()
head = torch.nn.Linear(512, 1).eval()
head.load_state_dict(torch.load(weights, map_location="cpu", weights_only=True))

def prepare(file):
    with Image.open(file) as img:
        return ImageOps.pad(img.convert("RGB"), (224, 224), color=(16, 16, 16))

rows = []
with torch.inference_mode():
    for start in range(0, len(files), 4):
        batch = files[start:start + 4]
        inputs = processor(images=[prepare(file) for file in batch], return_tensors="pt")
        features = encoder.get_image_features(pixel_values=inputs.pixel_values)
        scores = head(torch.nn.functional.normalize(features, dim=-1)).flatten().tolist()
        for file, score in zip(batch, scores, strict=True):
            if not math.isfinite(score):
                raise ValueError(f"Invalid aesthetic estimate for {file.name}")
            rows.append({"scene": file.stem, "raw_score": round(score, 3)})

mean = sum(row["raw_score"] for row in rows) / len(rows)
report = {"model": "LAION aesthetic-predictor V1 / CLIP ViT-B/32", "mean_raw": round(mean, 3), "scenes": rows,
          "limitations": "Still-image estimate from a general photography model; not validated for this UI, not a motion or accessibility score. No pass threshold."}
report["review_order"] = sorted(rows, key=lambda row: row["raw_score"])
(root / "aesthetic-score.json").write_text(json.dumps(report, indent=2) + "\n")
summary = "## Automatic aesthetic estimate\n\n" + f"Mean raw model score: **{mean:.2f}** across {len(rows)} captures.\n\n" + report["limitations"] + "\n\n| Scene | Raw estimate |\n|---|---:|\n" + "".join(f"| {row['scene']} | {row['raw_score']:.2f} |\n" for row in rows)
(root / "aesthetic-summary.md").write_text(summary)
if os.environ.get("GITHUB_STEP_SUMMARY"):
    with Path(os.environ["GITHUB_STEP_SUMMARY"]).open("a") as file:
        file.write(summary)
