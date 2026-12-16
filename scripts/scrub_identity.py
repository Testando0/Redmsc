#!/usr/bin/env python3
"""Remove user-visible ArchiveTune/YouTube/rukamori mentions from string resources.

RedMusic must look like its own app: every visible string says RedMusic or a
generic term. Only resource XML text is touched; placeholders are preserved
because replacements never contain % signs.
"""
import glob
import re
import sys

REPLACEMENTS = [
    ("https://github.com/rukamori/ArchiveTune", "https://github.com/Testando0/Redmsc"),
    ("github.com/rukamori/ArchiveTune", "github.com/Testando0/Redmsc"),
    ("https://t.me/ArchiveTuneGC", "https://github.com/Testando0/Redmsc"),
    ("ArchiveTune Music Together", "RedMusic Ouvir juntos"),
    ("YouTube Music", "RedMusic"),
    ("Youtube Music", "RedMusic"),
    ("ArchiveTune", "RedMusic"),
    ("archivetune", "RedMusic"),
    ("YouTube", "RedMusic"),
    ("Youtube", "RedMusic"),
    ("rukamori", "Redzin"),
    ("Rukamori", "Redzin"),
]

changed_files = 0
changed_strings = 0
for path in sorted(glob.glob("app/src/main/res/values*/**/*.xml", recursive=True)):
    with open(path, encoding="utf-8") as fh:
        original = fh.read()
    text = original
    for old, new in REPLACEMENTS:
        text = text.replace(old, new)
    if text != original:
        changed_files += 1
        changed_strings += sum(original.count(old) for old, _ in REPLACEMENTS)
        with open(path, "w", encoding="utf-8") as fh:
            fh.write(text)

print(f"scrubbed {changed_strings} mentions in {changed_files} files")

# Fail loudly if anything visible survived in resource values.
leftovers = []
for path in sorted(glob.glob("app/src/main/res/values*/**/*.xml", recursive=True)):
    with open(path, encoding="utf-8") as fh:
        for i, line in enumerate(fh, 1):
            if re.search(r"ArchiveTune|YouTube|rukamori", line):
                # String keys (name="...") are internal identifiers, not visible.
                visible = re.sub(r'name="[^"]*"', "", line)
                if re.search(r"ArchiveTune|YouTube|rukamori", visible):
                    leftovers.append(f"{path}:{i}: {line.strip()[:160]}")
if leftovers:
    print("LEFTOVER visible mentions:")
    print("\n".join(leftovers[:40]))
    sys.exit(1)
print("no visible ArchiveTune/YouTube/rukamori mentions in resources")
