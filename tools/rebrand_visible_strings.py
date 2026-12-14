#!/usr/bin/env python3
"""Replace visible Morphe branding in Android value resources without renaming IDs or license text."""
from pathlib import Path
import re

root = Path("patches/src/main/resources/addresources")
pattern = re.compile(r"<(string|item)(\\s[^>]*)?>(.*?)</\\1>", re.DOTALL)
brand = re.compile(r"(?i)\\bMorphe\\b")

changed_files = 0
changed_values = 0
for path in root.glob("values*/**/*.xml"):
    original = path.read_text(encoding="utf-8")
    def replace_value(match):
        global changed_values
        value = match.group(3)
        replaced, count = brand.subn("Ibrahim", value)
        if count:
            changed_values += count
            return f"<{match.group(1)}{match.group(2) or ''}>{replaced}</{match.group(1)}>"
        return match.group(0)
    updated = pattern.sub(replace_value, original)
    if updated != original:
        path.write_text(updated, encoding="utf-8")
        changed_files += 1

print(f"Ibrahim visible-brand pass: {changed_values} values updated across {changed_files} XML files")
if changed_files == 0:
    raise SystemExit("No resource files were updated; refusing to continue")
