#!/usr/bin/env python3
"""Check Draft Inbox accessibility labels with a disposable, synthetic Android ledger."""

import argparse
import re
import subprocess
import time
import uuid
import xml.etree.ElementTree as ET


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--label", action="append", required=True, help="Synthetic text visible when unmasked")
    args = parser.parse_args()
    adb = ["adb", "-s", args.serial]
    dump_path = f"/data/local/tmp/budgetbuddy-draft-{uuid.uuid4().hex}.xml"

    def view():
        subprocess.run(adb + ["shell", "uiautomator", "dump", dump_path], check=True, capture_output=True)
        tree = ET.fromstring(subprocess.check_output(adb + ["exec-out", "cat", dump_path], timeout=10))
        nodes = [node for node in tree.iter("node") if node.get("package") == "app.financialgps"]
        return {
            label: node
            for node in nodes
            for label in (node.get("text"), node.get("content-desc"))
            if label
        }

    def wait_for(label):
        deadline = time.monotonic() + 15
        while time.monotonic() < deadline:
            nodes = view()
            if label in nodes:
                return nodes
            time.sleep(0.2)
        raise RuntimeError(f"Missing expected accessibility control: {label}")

    def tap(node):
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.attrib["bounds"]))
        subprocess.run(adb + ["shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2)], check=True)

    try:
        nodes = wait_for("Draft Inbox")
        if "Show amounts" in nodes:
            tap(nodes["Show amounts"])
        revealed = wait_for("Hide amounts")
        for label in args.label:
            if not any(label in visible for visible in revealed):
                raise RuntimeError("The unmasked synthetic draft did not expose every expected label")

        tap(revealed["Hide amounts"])
        masked = wait_for("Amount hidden")
        if "Confirm" not in masked or "Show amounts" not in masked:
            raise RuntimeError("The masked draft lost its confirmation or reveal control")
        if any(label in visible for label in args.label for visible in masked):
            raise RuntimeError("The masked accessibility tree exposed a synthetic draft detail")
        print("Draft amount and labels are hidden. Confirmation and reveal remain accessible.")
    finally:
        subprocess.run(adb + ["shell", "rm", "-f", dump_path], check=False, capture_output=True)


if __name__ == "__main__":
    main()
