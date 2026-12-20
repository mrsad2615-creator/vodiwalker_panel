"""Expose small synthetic QA contact sheets through GitHub check annotations."""
import base64
import io
from pathlib import Path
from PIL import Image, ImageDraw

root = Path('qa-output/parity-review')
for group in ('routes-fa', 'routes-en', 'panels-standard', 'panels-titanium'):
    names = sorted(p.name for p in (root / 'native' / group).glob('*.png'))
    if not names:
        raise SystemExit(f'Missing review group: {group}')
    for offset in range(0, len(names), 5):
        selected = names[offset:offset + 5]
        sheet = Image.new('RGB', (260 * len(selected), 260), '#161616')
        draw = ImageDraw.Draw(sheet)
        for index, name in enumerate(selected):
            x = 260 * index
            draw.text((x + 4, 4), name.removesuffix('.png'), fill='white')
            for side, label in enumerate(('web', 'native')):
                draw.text((x + 4 + 130 * side, 19), label, fill='#ddd')
                with Image.open(root / label / group / name) as source:
                    thumb = source.convert('RGB')
                    thumb.thumbnail((126, 220), Image.Resampling.LANCZOS)
                    sheet.paste(thumb, (x + 2 + 130 * side, 36))
        data = io.BytesIO()
        sheet.save(data, format='JPEG', quality=45, optimize=True)
        encoded = base64.b64encode(data.getvalue()).decode('ascii')
        chunks = [encoded[i:i + 16000] for i in range(0, len(encoded), 16000)]
        for index, chunk in enumerate(chunks):
            print(f'::notice::REVIEW_{group}_{offset:02d}_{index:02d}={chunk}')
