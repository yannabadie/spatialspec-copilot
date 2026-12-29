#!/usr/bin/env python3
"""Independent validator for a sanitized SpatialSpec journal."""
import re
import socket
import sys

def fail(msg):
    print("journal sanitization failed: " + msg, file=sys.stderr)
    raise SystemExit(1)

def main():
    if len(sys.argv) < 2:
        fail("usage: validate-journal.py JOURNAL [HOME] [ROOT]")
    path = sys.argv[1]
    home = sys.argv[2] if len(sys.argv) > 2 else ""
    root = sys.argv[3] if len(sys.argv) > 3 else ""
    text = open(path, encoding="utf-8").read()
    if not text.strip():
        fail("journal is empty")
    patterns = [
        (r"/(?:Users|Volumes|home|private|tmp|var/folders)/", "absolute personal/temporary path"),
        (r"\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b", "email address"),
        (r"\b(?:[A-Za-z0-9-]+\.)+(?:example\.org|org|com|net|io|dev|local)\b", "hostname/domain"),
        (r"\b(?:\d{1,3}\.){3}\d{1,3}(?::\d+)?\b", "IPv4 endpoint"),
        (r"\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\b", "raw UUID anchor identifier"),
        (r"\bPICO-(?:MESH|PLANE)-[A-Za-z0-9-]+\b", "raw simulated surface identifier"),
        (r"\b(?:ctx|task|msg|run)_[0-9a-fA-F]{6,}\b", "orchestration identifier"),
        (r"(?<![\w:/.-])(?:[A-Za-z0-9_.-]+/)+[A-Za-z0-9_.-]+\.(?:apk|json|log|jpg|jpeg|png|txt|kt|sh)\b", "relative path leak"),
    ]
    for pattern, label in patterns:
        if re.search(pattern, text):
            fail(label)
    if home and home in text:
        fail("home path")
    if root and root in text:
        fail("repository absolute path")
    for host in {socket.gethostname(), socket.gethostname().split(".")[0]}:
        if len(host) >= 3 and re.search(r"(?<![A-Za-z0-9])" + re.escape(host) + r"(?![A-Za-z0-9])", text, re.I):
            fail("hostname")
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
