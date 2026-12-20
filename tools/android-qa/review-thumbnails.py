"""Expose small synthetic QA contact sheets through GitHub check annotations."""
import base64
import io
import sys
from pathlib import Path
from PIL import Image, ImageDraw

root = Path('qa-output/parity-review')
for group in (sys.argv[1],):
    names = sorted(p.name for p in (root / 'native' / group).glob('*.png'))
    if not names:
        raise SystemExit(f'Missing review group: {group}')
    for offset in (int(sys.argv[2]),):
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
        quality = 44
        while True:
            data = io.BytesIO()
            sheet.save(data, format='JPEG', quality=quality, optimize=True)
            if data.tell() <= 22_500:
                break
            if quality > 24:
                quality -= 5
            else:
                sheet.thumbnail((int(sheet.width * .85), int(sheet.height * .85)), Image.Resampling.LANCZOS)
        encoded = base64.b64encode(data.getvalue()).decode('ascii')
        chunks = [encoded[i:i + 3000] for i in range(0, len(encoded), 3000)]
        if len(chunks) > 10:
            raise SystemExit(f"Too many annotation chunks: {len(chunks)}")
        for index, chunk in enumerate(chunks):
            print(f'::notice::REVIEW_{group}_{offset:02d}_{index:02d}={chunk}')
