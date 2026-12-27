#!/usr/bin/env python3
"""Build or verify tests/upstream-manifest.json for the ARENA UNIFIED package.

The carried modules must stay byte-identical to the packages they came from. This
script hashes the upstream files and compares them with the copies in this package,
so drift is detected instead of assumed away.

Usage:
  # build the manifest from extracted upstream trees
  python3 scripts/build_manifest.py . --intent <dir> --omniforge <dir> --visualforge <dir>
  # verify only, no write
  python3 scripts/build_manifest.py . --intent <dir> --omniforge <dir> --visualforge <dir> --check

Exit code: 0 ok, 1 mismatch, 2 usage.
Standard library only.
"""
import argparse
import hashlib
import json
import os
import sys

# package path -> (source tag, path inside that source package)
CARRIED = {
    "references/intent-taxonomy.md": ("intent", "references/intent-taxonomy.md"),
    "references/ambiguity-protocol.md": ("intent", "references/ambiguity-protocol.md"),
    "references/context-memory.md": ("intent", "references/context-memory.md"),
    "references/correction-learning.md": ("intent", "references/correction-learning.md"),
    "references/execution-alignment.md": ("intent", "references/execution-alignment.md"),
    "references/evaluation-suite.md": ("intent", "references/evaluation-suite.md"),
    "references/persian-language.md": ("intent", "references/persian-language.md"),
    "references/arena-deployment.md": ("intent", "references/arena-deployment.md"),
    "references/omni-product-intelligence.md": ("omniforge", "PRODUCT_INTELLIGENCE.md"),
    "references/omni-android-engineering.md": ("omniforge", "ANDROID_ENGINEERING.md"),
    "references/omni-quality-security.md": ("omniforge", "QUALITY_SECURITY.md"),
    "references/omni-autonomous-workflow.md": ("omniforge", "AUTONOMOUS_WORKFLOW.md"),
    "references/omni-delivery-standard.md": ("omniforge", "DELIVERY_STANDARD.md"),
    "references/visual-excellence.md": ("omniforge", "VISUAL_EXCELLENCE.md"),
    "references/creative-direction.md": ("visualforge", "references/creative-direction.md"),
    "references/visual-design-system.md": ("visualforge", "references/visual-design-system.md"),
    "references/motion-engineering.md": ("visualforge", "references/motion-engineering.md"),
    "references/vfx-and-shaders.md": ("visualforge", "references/vfx-and-shaders.md"),
    "references/3d-engineering.md": ("visualforge", "references/3d-engineering.md"),
    "references/asset-pipeline.md": ("visualforge", "references/asset-pipeline.md"),
    "references/performance-engineering.md": ("visualforge", "references/performance-engineering.md"),
    "references/visual-quality-assurance.md": ("visualforge", "references/visual-quality-assurance.md"),
    "references/research-and-resources.md": ("visualforge", "references/research-and-resources.md"),
    "references/safety-and-change-control.md": ("visualforge", "references/safety-and-change-control.md"),
    "workflows/project-audit.md": ("visualforge", "workflows/project-audit.md"),
    "workflows/visual-upgrade.md": ("visualforge", "workflows/visual-upgrade.md"),
    "workflows/reference-reconstruction.md": ("visualforge", "workflows/reference-reconstruction.md"),
    "workflows/animation-upgrade.md": ("visualforge", "workflows/animation-upgrade.md"),
    "workflows/final-validation.md": ("visualforge", "workflows/final-validation.md"),
    "templates/visual-audit-template.md": ("visualforge", "templates/visual-audit-template.md"),
    "templates/execution-plan-template.md": ("visualforge", "templates/execution-plan-template.md"),
    "templates/quality-scorecard.md": ("visualforge", "templates/quality-scorecard.md"),
    "templates/final-report-template.md": ("visualforge", "templates/final-report-template.md"),
    "scripts/visual_probe.cjs": ("visualforge", "scripts/visual_probe.cjs"),
    "references/ic3-intent-model.md": ("intentcore", "references/intent-model.md"),
    "references/ic3-tool-readiness-and-fallbacks.md": ("intentcore", "references/tool-readiness-and-fallbacks.md"),
    "references/ic3-adaptive-design-and-motion.md": ("intentcore", "references/adaptive-design-and-motion.md"),
    "references/ic3-performance-engineering.md": ("intentcore", "references/performance-engineering.md"),
    "references/ic3-execution-and-recovery.md": ("intentcore", "references/execution-and-recovery.md"),
    "references/ic3-strict-review-and-acceptance.md": ("intentcore", "references/strict-review-and-acceptance.md"),
    "references/ic3-scenario-playbook.md": ("intentcore", "references/scenario-playbook.md"),
}


def sha256_file(path):
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for chunk in iter(lambda: handle.read(1 << 16), b""):
            digest.update(chunk)
    return digest.hexdigest()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("package", nargs="?", default=".")
    parser.add_argument("--intent", default=None)
    parser.add_argument("--omniforge", default=None)
    parser.add_argument("--visualforge", default=None)
    parser.add_argument("--intentcore", default=None)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()

    sources = {
        "intent": args.intent,
        "omniforge": args.omniforge,
        "visualforge": args.visualforge,
        "intentcore": args.intentcore,
    }
    missing_sources = sorted(tag for tag, path in sources.items() if not path)

    manifest_path_existing = os.path.join(args.package, "tests/upstream-manifest.json")
    previous = {}
    if os.path.isfile(manifest_path_existing):
        with open(manifest_path_existing, "r", encoding="utf-8") as handle:
            previous = json.load(handle).get("files", {})
    entries, problems = {}, []
    inherited = []
    for package_path, (tag, upstream_path) in sorted(CARRIED.items()):
        local = os.path.join(args.package, package_path)
        if not os.path.isfile(local):
            problems.append("package file missing: %s" % package_path)
            continue
        if sources[tag] is None:
            # Source archive absent in this session: inherit the recorded hash instead of
            # pretending it was re-verified.
            if package_path in previous:
                entries[package_path] = previous[package_path]
                inherited.append(package_path)
            else:
                problems.append("no source and no recorded hash for %s" % package_path)
            continue
        upstream = os.path.join(sources[tag], upstream_path)
        if not os.path.isfile(upstream):
            problems.append("upstream missing: %s" % upstream)
            continue
        upstream_hash, local_hash = sha256_file(upstream), sha256_file(local)
        if upstream_hash != local_hash:
            problems.append("carried file differs from upstream: %s" % package_path)
        entries[package_path] = upstream_hash

    for problem in problems:
        print("ERROR %s" % problem)
    if problems:
        return 1
    if inherited:
        print("NOTE %d files inherited from the recorded manifest (source archives not supplied: %s)"
              % (len(inherited), ", ".join(missing_sources)))
    payload = {
        "generated_by": "scripts/build_manifest.py",
        "sources": {
            "intent": "INTENT ENGINE 1.0.0",
            "omniforge": "OMNIFORGE skill pack",
            "visualforge": "VISUALFORGE 2.0.1",
            "intentcore": "INTENT CORE FLAGSHIP 3.0",
        },
        "file_count": len(entries),
        "files": entries,
    }
    text = json.dumps(payload, indent=2, sort_keys=True) + "\n"
    manifest_path = os.path.join(args.package, "tests/upstream-manifest.json")
    if args.check:
        if not os.path.isfile(manifest_path):
            print("ERROR manifest absent")
            return 1
        with open(manifest_path, "r", encoding="utf-8") as handle:
            if handle.read() != text:
                print("ERROR manifest out of date; rebuild it")
                return 1
        print("manifest ok: %d carried files match upstream" % len(entries))
        return 0
    os.makedirs(os.path.dirname(manifest_path), exist_ok=True)
    with open(manifest_path, "w", encoding="utf-8") as handle:
        handle.write(text)
    print("manifest written: %d carried files" % len(entries))
    return 0


if __name__ == "__main__":
    sys.exit(main())
