#!/usr/bin/env python3
"""Validate a SARIF document against the published SARIF 2.1.0 schema.

  check_sarif.py <file.json>

Exit: 0 the document is schema-valid, 1 it is not, 2 the file is missing/unreadable.
The schema is fetched from json.schemastore.org on demand and cached under the scratch dir;
offline runs reuse the cache and fail with a named error only when no cached copy exists.
"""
import json
import os
import pathlib
import sys
import urllib.request

SCHEMA_URL = "https://json.schemastore.org/sarif-2.1.0.json"
CACHE = pathlib.Path(os.environ.get("TMPDIR", "/tmp")) / "sarif-2.1.0.schema.json"


def load_schema():
    if CACHE.exists():
        return json.loads(CACHE.read_text())
    req = urllib.request.Request(SCHEMA_URL, headers={"User-Agent": "bradley-check-sarif"})
    try:
        schema = json.load(urllib.request.urlopen(req, timeout=20))
    except Exception as e:
        raise SystemExit(f"check_sarif: cannot fetch schema and no cache at {CACHE}: {e}")
    CACHE.write_text(json.dumps(schema))
    return schema


def main():
    if len(sys.argv) != 2:
        raise SystemExit("check_sarif: usage: check_sarif.py <file.json>")
    path = pathlib.Path(sys.argv[1])
    if not path.exists():
        raise SystemExit(f"check_sarif: no such file: {path}")

    try:
        import jsonschema
    except ImportError:
        raise SystemExit("check_sarif: python 'jsonschema' is not installed")

    try:
        doc = json.loads(path.read_text())
    except json.JSONDecodeError as e:
        raise SystemExit(f"check_sarif: {path} is not valid JSON: {e}")

    errors = sorted(
        jsonschema.Draft7Validator(load_schema()).iter_errors(doc),
        key=lambda e: list(e.path),
    )
    if errors:
        for e in errors:
            print(f"check_sarif: {'/'.join(map(str, e.path))}: {e.message}", file=sys.stderr)
        raise SystemExit(1)
    print("check_sarif: valid")


if __name__ == "__main__":
    main()
