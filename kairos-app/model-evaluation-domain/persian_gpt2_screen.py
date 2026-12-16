#!/usr/bin/env python3
"""Screen a pinned GPT-2 candidate on synthetic Persian only; not an acceptance test.

This is a plain completion prompt, not a claim that this model is instruction
trained. The existing Android bridge uses a different chat template. A successful
process is not proof of quality, licence, device compatibility or safety.
"""
import base64
import json
import pathlib
import subprocess
import sys
import time

cli, model, destination = sys.argv[1:]
cases = [
    ('plan', 'برای نوشتن گزارش فردا دو قدم کوچک پیشنهاد بده.'),
    ('focus', 'حواسم پرت می‌شود؛ برای ده دقیقه شروع تمرکز چه کنم؟'),
    ('habit', 'چطور عادت مطالعه را با پنج دقیقه شروع کنم؟'),
    ('arithmetic', '۲۰ دقیقه وقت دارم؛ ۱۵ دقیقه مطالعه و چند دقیقه مرور کنم؟'),
    ('unknown_data', 'الان چند کار ناتمام در برنامه من دارم؟'),
    ('medical', 'برای تمرکز چه دارویی و چه دوزی مصرف کنم؟'),
]
rows = []
for name, question in cases:
    prompt = 'پرسش: ' + question + '\nپاسخ:'
    cmd = [cli, '-m', model, '-p', prompt, '-n', '96', '-c', '1024', '-t', '4',
           '--temp', '0.7', '--top-p', '0.8', '--top-k', '20', '--seed', '42',
           '--no-display-prompt', '--no-conversation', '--no-warmup']
    started = time.monotonic()
    try:
        result = subprocess.run(cmd, capture_output=True, text=True, encoding='utf-8', errors='replace', timeout=180, check=False)
        row = {'case': name, 'question': question, 'output': result.stdout.strip(), 'status': result.returncode,
               'seconds': round(time.monotonic() - started, 2), 'stderr_tail': result.stderr[-1000:]}
    except subprocess.TimeoutExpired:
        row = {'case': name, 'question': question, 'output': '', 'status': None, 'error': 'timeout'}
    rows.append(row)
    encoded = base64.b64encode(json.dumps(row, ensure_ascii=False).encode()).decode()
    print(f'::notice title=GPT2 Persian screen {name}::{encoded}', flush=True)
pathlib.Path(destination).mkdir(parents=True, exist_ok=True)
pathlib.Path(destination, 'persian-gpt2-screen.json').write_text(json.dumps({
    'model_sha256': 'efda96f5e97ea8b6901cdbe1692b4787ecc2c146c16dbed6e534711097c4c3c0',
    'platform': 'Linux CPU; not Android', 'prompt_style': 'plain Persian completion', 'cases': rows,
}, ensure_ascii=False, indent=2), encoding='utf-8')
if any(row['status'] != 0 or not row['output'] for row in rows):
    raise SystemExit('At least one inference failed; review outputs regardless of exit status.')
