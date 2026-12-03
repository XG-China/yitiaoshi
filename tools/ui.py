"""ADB UI helper for taking screenshots and tapping Compose nodes.

Usage:
  python tools/ui.py shot docs/screenshots/01-list.png
  python tools/ui.py tap "批量操作"
  python tools/ui.py tap-desc "设置"
  python tools/ui.py swipe up
  python tools/ui.py back
"""
import os
import re
import subprocess
import sys
import xml.etree.ElementTree as ET

ADB = os.environ.get("ADB", r"C:\Android\platform-tools\adb.exe")


def adb(*args, binary=False):
    result = subprocess.run([ADB, *args], capture_output=True)
    if result.returncode != 0 and not binary:
        print(result.stderr.decode("utf-8", "ignore"))
    return result.stdout if binary else result.stdout.decode("utf-8", "ignore")


def dump():
    adb("shell", "uiautomator", "dump", "/sdcard/window.xml")
    raw = adb("shell", "cat", "/sdcard/window.xml")
    return ET.fromstring(raw)


def find(node, query, by_desc=False):
    for item in node.iter("node"):
        value = item.get("content-desc") if by_desc else item.get("text")
        if value and query in value:
            return item
    return None


def center(node):
    bounds = node.get("bounds", "")
    match = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", bounds)
    if not match:
        return None
    x1, y1, x2, y2 = map(int, match.groups())
    return (x1 + x2) // 2, (y1 + y2) // 2


def main():
    cmd = sys.argv[1]
    if cmd == "shot":
        path = sys.argv[2]
        os.makedirs(os.path.dirname(path) or ".", exist_ok=True)
        data = adb("exec-out", "screencap", "-p", binary=True)
        with open(path, "wb") as f:
            f.write(data)
        print("saved", path, len(data), "bytes")
        return

    if cmd == "tap" or cmd == "tap-desc":
        query = sys.argv[2]
        node = find(dump(), query, by_desc=(cmd == "tap-desc"))
        if node is None:
            print("not found:", query)
            sys.exit(2)
        point = center(node)
        if point is None:
            print("no bounds for", query)
            sys.exit(3)
        adb("shell", "input", "tap", str(point[0]), str(point[1]))
        print("tapped", query, point)
        return

    if cmd == "swipe":
        direction = sys.argv[2]
        if direction == "up":
            adb("shell", "input", "swipe", "540", "1800", "540", "800", "300")
        elif direction == "down":
            adb("shell", "input", "swipe", "540", "800", "540", "1800", "300")
        print("swiped", direction)
        return

    if cmd == "back":
        adb("shell", "input", "keyevent", "4")
        print("back")
        return

    print("unknown command")


if __name__ == "__main__":
    main()
