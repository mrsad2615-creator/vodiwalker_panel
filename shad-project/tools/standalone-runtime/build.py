#!/usr/bin/env python3
"""Build the same-signature Android instrumentation probe (no target sources needed)."""
import argparse
from pathlib import Path
import shutil
import subprocess
import tempfile
import zipfile

HERE = Path(__file__).resolve().parent


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--sdk', type=Path, required=True)
    p.add_argument('--build-tools', default='35.0.0')
    p.add_argument('--platform', default='30')
    p.add_argument('--output', type=Path, required=True)
    a = p.parse_args()
    tools = a.sdk / 'build-tools' / a.build_tools
    android = a.sdk / 'platforms' / ('android-' + a.platform) / 'android.jar'
    if not android.exists(): raise SystemExit(f'missing {android}')
    with tempfile.TemporaryDirectory() as tmp:
        work = Path(tmp)
        classes = work / 'classes'
        classes.mkdir()
        subprocess.run(['javac', '-source', '8', '-target', '8', '-classpath', str(android), '-d', str(classes), str(HERE / 'RuntimeProbe.java')], check=True)
        jar = work / 'classes.jar'
        with zipfile.ZipFile(jar, 'w', zipfile.ZIP_DEFLATED) as archive:
            for path in classes.rglob('*.class'):
                archive.write(path, path.relative_to(classes))
        subprocess.run([str(tools / 'd8'), '--output', str(work), str(jar)], check=True)
        manifest_apk = work / 'manifest.apk'
        subprocess.run([str(tools / 'aapt2'), 'link', '--manifest', str(HERE / 'AndroidManifest.xml'), '-I', str(android), '-o', str(manifest_apk)], check=True)
        a.output.parent.mkdir(parents=True, exist_ok=True)
        with zipfile.ZipFile(manifest_apk) as source, zipfile.ZipFile(a.output, 'w', zipfile.ZIP_DEFLATED) as output:
            for entry in source.infolist(): output.writestr(entry, source.read(entry.filename))
            output.write(work / 'classes.dex', 'classes.dex')
    print(a.output)

if __name__ == '__main__': main()
