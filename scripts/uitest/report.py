#!/usr/bin/env python3
"""Summarise a device UI test result bundle.

    report.py <result.xcresult> <out_dir>

Writes <out_dir>/summary.txt (also printed) and <out_dir>/results.json, and
exports the attachments of failed tests (screenshot + accessibility tree) to
<out_dir>/failures/. Exit code: 0 all passed, 1 something failed, 3 the bundle
could not be read (the run itself broke: build, device, signing).

Reads Xcode's own `xcresulttool get test-results` JSON (Xcode 16+), so it does
not depend on parsing xcodebuild's console output. Standard library only.
"""
import json
import subprocess
import sys
from pathlib import Path


def xcresult(*args):
    out = subprocess.run(["xcrun", "xcresulttool", *args], capture_output=True, text=True)
    if out.returncode != 0:
        raise RuntimeError(out.stderr.strip() or "xcresulttool failed")
    return json.loads(out.stdout)


def walk(nodes, suite=None):
    for n in nodes:
        kind = n.get("nodeType")
        if kind == "Test Suite":
            yield from walk(n.get("children", []), n.get("name"))
        elif kind == "Test Case":
            yield suite, n
        else:
            yield from walk(n.get("children", []), suite)


def messages(node):
    """Failure and skip messages hang under a test case as child nodes."""
    out = []
    for c in node.get("children", []):
        if c.get("nodeType") in ("Failure Message", "Skip Message"):
            out.append(c.get("name", "").strip())
        out.extend(messages(c))
    return out


def name_files(dest: Path):
    """Rename exported attachments from UUIDs to their human names."""
    manifest = dest / "manifest.json"
    if not manifest.exists():
        return
    for test in json.loads(manifest.read_text()):
        for a in test.get("attachments", []):
            src = dest / a.get("exportedFileName", "")
            human = a.get("suggestedHumanReadableName", "")
            if not src.exists() or not human:
                continue
            safe = "".join(c if c.isalnum() or c in " ._-" else "_" for c in human)[:120]
            if "." not in safe[-6:] and src.suffix:
                safe += src.suffix
            target = dest / safe
            if not target.exists():
                src.rename(target)


def main(bundle, out_dir):
    out_dir = Path(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    try:
        summary = xcresult("get", "test-results", "summary", "--path", bundle)
        tests = xcresult("get", "test-results", "tests", "--path", bundle)
    except Exception as e:  # noqa: BLE001
        print(f"Could not read results ({e}). The run broke before tests finished: see run.log.")
        return 3

    rows = []
    for suite, case in walk(tests.get("testNodes", [])):
        rows.append({
            "suite": suite,
            "test": case.get("name", "").replace("()", ""),
            "result": case.get("result"),
            "seconds": round(case.get("durationInSeconds") or 0, 1),
            "messages": messages(case),
        })

    if not rows:
        # A bundle with no tests in it is a broken run (usually the build
        # failed), never a pass: a green "0 failed" here would hide it.
        print("No tests ran. The build or the launch failed before any test: see run.log.")
        return 3

    device = (summary.get("devicesAndConfigurations") or [{}])[0].get("device", {})
    icon = {"Passed": "PASS", "Failed": "FAIL", "Skipped": "SKIP", "Expected Failure": "XFAIL"}
    lines = [
        f"Stationly device UI tests: {summary.get('result', '?').upper()}",
        f"Device: {device.get('modelName', '?')} · iOS {device.get('osVersion', '?')}",
        f"Passed {summary.get('passedTests', 0)} · Failed {summary.get('failedTests', 0)} · "
        f"Skipped {summary.get('skippedTests', 0)}",
        "",
    ]
    for r in rows:
        lines.append(f"  {icon.get(r['result'], r['result']):<5} {r['suite']}.{r['test']}  ({r['seconds']}s)")
        if r["result"] != "Passed":
            for m in r["messages"]:
                lines.append(f"          {m}")
    failed = [r for r in rows if r["result"] == "Failed"]
    if failed:
        # Everything each failed test recorded, not only what Xcode marks as
        # "associated with the failure" (often nothing). That includes Xcode's
        # screen recording of the test, which is usually the fastest answer:
        # it is how a phone call landing mid-test was told apart from an app
        # bug on 2026-11-30.
        fail_dir = out_dir / "failures"
        for r in failed:
            dest = fail_dir / f"{r['suite']}.{r['test']}"
            subprocess.run(["xcrun", "xcresulttool", "export", "attachments", "--path", bundle,
                            "--output-path", str(dest), "--test-id", f"{r['suite']}/{r['test']}()"],
                           capture_output=True, text=True)
            name_files(dest)
        lines += ["", f"Failure evidence (screen recording, screenshots, UI tree) per test: {fail_dir}",
                  "It shows the phone's screen: do not share it outside the team."]
    lines += ["", f"Full report (Xcode): open {bundle}"]

    text = "\n".join(lines)
    (out_dir / "summary.txt").write_text(text + "\n")
    (out_dir / "results.json").write_text(json.dumps({"summary": {
        k: summary.get(k) for k in ("result", "passedTests", "failedTests", "skippedTests")
    }, "device": device, "tests": rows}, indent=2))
    print(text)
    return 1 if failed or summary.get("result") == "Failed" else 0


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    sys.exit(main(sys.argv[1], sys.argv[2]))
