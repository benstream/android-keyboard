#!/usr/bin/env python3
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

ADB = os.environ.get("ADB", "adb")


def dump():
    subprocess.run(
        [ADB, "shell", "uiautomator", "dump", "/sdcard/window.xml"],
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
    )
    res = subprocess.run(
        [ADB, "shell", "cat", "/sdcard/window.xml"],
        capture_output=True,
        text=True,
    )
    return res.stdout


def parse(xml):
    try:
        root = ET.fromstring(xml)
    except ET.ParseError:
        return []
    return list(root.iter("node"))


def node_matches(node, text, exact):
    needle = text.lower()
    for attr in ("text", "content-desc"):
        value = (node.get(attr) or "").lower()
        if (value == needle) if exact else (needle in value):
            return True
    return False


def find(xml, text, exact=False):
    for node in parse(xml):
        if node_matches(node, text, exact):
            return node
    return None


def find_text(xml, text, exact=False):
    needle = text.lower()
    for node in parse(xml):
        value = (node.get("text") or "").lower()
        if (value == needle) if exact else (needle in value):
            return node
    return None


def find_class(xml, class_name):
    for node in parse(xml):
        if class_name in (node.get("class") or ""):
            return node
    return None


def bounds(node):
    match = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds", ""))
    if not match:
        return None
    return tuple(map(int, match.groups()))


def center(node):
    b = bounds(node)
    if b is None:
        return None
    x1, y1, x2, y2 = b
    return ((x1 + x2) // 2, (y1 + y2) // 2)


def wait_for(text, timeout, exact=False):
    deadline = time.time() + timeout
    while True:
        xml = dump()
        node = find(xml, text, exact)
        if node is not None:
            return node, xml
        if time.time() >= deadline:
            return None, xml
        time.sleep(1)


def wait_for_text(text, timeout, exact=False):
    deadline = time.time() + timeout
    while True:
        xml = dump()
        node = find_text(xml, text, exact)
        if node is not None:
            return node, xml
        if time.time() >= deadline:
            return None, xml
        time.sleep(1)


def wait_for_class(class_name, timeout):
    deadline = time.time() + timeout
    while True:
        xml = dump()
        node = find_class(xml, class_name)
        if node is not None:
            return node, xml
        if time.time() >= deadline:
            return None, xml
        time.sleep(1)


def checked_state(node, xml):
    if node is None:
        return None
    if node.get("checked") in ("true", "false"):
        return node.get("checked")
    b = bounds(node)
    if b is None:
        return None
    cx, cy = (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
    for other in parse(xml):
        if other.get("checkable") != "true":
            continue
        ob = bounds(other)
        if ob is None:
            continue
        if ob[0] <= cx <= ob[2] and ob[1] <= cy <= ob[3]:
            if other.get("checked") in ("true", "false"):
                return other.get("checked")
    return None


def main():
    if len(sys.argv) < 3:
        print("usage: ui_helper.py <wait|wait_text|wait_exact|has|has_text|has_exact|checked|class|class_left> <text> [timeout]", file=sys.stderr)
        return 2
    cmd = sys.argv[1]
    text = sys.argv[2]
    timeout = int(sys.argv[3]) if len(sys.argv) > 3 else 20

    if cmd == "wait":
        node, xml = wait_for(text, timeout)
    elif cmd == "wait_text":
        node, xml = wait_for_text(text, timeout)
    elif cmd == "wait_exact":
        node, xml = wait_for(text, timeout, exact=True)
    elif cmd == "class":
        node, xml = wait_for_class(text, timeout)
    elif cmd == "class_left":
        node, xml = wait_for_class(text, timeout)
    elif cmd == "has":
        node, xml = wait_for(text, timeout)
        return 0 if node is not None else 1
    elif cmd == "has_text":
        node, xml = wait_for_text(text, timeout)
        return 0 if node is not None else 1
    elif cmd == "has_exact":
        node, xml = wait_for(text, timeout, exact=True)
        return 0 if node is not None else 1
    elif cmd == "checked":
        node, xml = wait_for(text, timeout)
        if node is None:
            print("not found", file=sys.stderr)
            return 1
        state = checked_state(node, xml)
        if state is None:
            print("no checked state", file=sys.stderr)
            return 1
        print(state)
        return 0
    else:
        print(f"unknown command: {cmd}", file=sys.stderr)
        return 2

    if node is None:
        print(f"not found: {text}", file=sys.stderr)
        return 1
    if cmd == "class_left":
        b = bounds(node)
        if b is None:
            print(f"no bounds: {text}", file=sys.stderr)
            return 1
        print(f"{b[0] + 100} {(b[1] + b[3]) // 2}")
        return 0
    pos = center(node)
    if pos is None:
        print(f"no bounds: {text}", file=sys.stderr)
        return 1
    print(f"{pos[0]} {pos[1]}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
