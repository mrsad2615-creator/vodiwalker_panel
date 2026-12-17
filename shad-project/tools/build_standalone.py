#!/usr/bin/env python3
"""Build a separately installable SHAD 4.0.1 graphical APK from the pinned baseline.

This script preserves the original ZIP entries except the graphics, manifest/resource
package and three DEX files. It intentionally keeps the original API package value
and store-rating links; Android installation identity and provider authorities use
ir.medu.shad.graphics. The separate package is allowed through the client signature
gate and does not open the official app's forced updater. Sign separately with the
existing key; this script is unsigned.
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
        replacements['resources.arsc'] = resource_package(replacements.get('resources.arsc', original.read('resources.arsc')))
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
    report = {'package': PACKAGE, 'label': LABEL, 'baseline_sha256': graphics.BASELINE_SHA256, 'output_sha256': graphics.file_sha256(args.output), 'output_size': args.output.stat().st_size, 'manifest': manifest_info, 'changed_smali': changes, 'changed_dex': sorted(DEX), 'unchanged_dex': sorted(UNCHANGED_DEX), 'graphics_edits': graphics_edits, 'apktool': str(args.apktool), 'project': str(args.project)}
    args.report.write_text(json.dumps(report, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')
    print(json.dumps({'package': PACKAGE, 'sha256': report['output_sha256'], 'size': report['output_size'], 'smali_files': len(changes)}, ensure_ascii=False))
    return 0


if __name__ == '__main__':
    try:
        raise SystemExit(main())
    except (ValueError, RuntimeError, subprocess.CalledProcessError) as exc:
        print(f'ERROR: {exc}', file=sys.stderr)
        raise SystemExit(1)
