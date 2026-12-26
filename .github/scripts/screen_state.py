#!/usr/bin/env python3
import os
import subprocess
import sys
import xml.etree.ElementTree as ET

ADB = os.environ.get("ADB", "adb")
MAIN = ("text prediction", "voice input", "keyboard & typing")
SETUP = ("setup - step",)


def adb(*args):
    try:
        return subprocess.run([ADB, "shell", *args], capture_output=True, text=True, timeout=30).stdout
    except subprocess.TimeoutExpired:
        return ""


def state(package):
    adb("rm", "-f", "/sdcard/window.xml")
    adb("uiautomator", "dump", "/sdcard/window.xml")
    try:
        root = ET.fromstring(adb("cat", "/sdcard/window.xml"))
    except ET.ParseError:
        return "nodump"
    texts = [
        value.lower()
        for node in root.iter("node")
        if node.get("package") == package
        for value in (node.get("text"), node.get("content-desc"))
        if value
    ]
    if any(marker in text for marker in MAIN for text in texts):
        return "main"
    if any(marker in text for marker in SETUP for text in texts):
        return "setup"
    if not texts:
        return "blank"
    print(f"unexpected texts: {texts[:8]}", file=sys.stderr)
    return "other"


print(state(sys.argv[1]))
