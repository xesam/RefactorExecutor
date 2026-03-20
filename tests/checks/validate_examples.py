#!/usr/bin/env python3
"""Validate plan/result example JSON files against v0 schemas."""

from __future__ import annotations

import argparse
import glob
import json
import sys
from pathlib import Path

import jsonschema


def _load_json(path: Path) -> object:
    with path.open("r", encoding="utf-8") as fh:
        return json.load(fh)


def _validate_group(schema_path: Path, patterns: list[str]) -> tuple[int, list[str]]:
    schema = _load_json(schema_path)
    failures: list[str] = []
    validated = 0

    for pattern in patterns:
        for file_path in sorted(glob.glob(pattern)):
            validated += 1
            path = Path(file_path)
            try:
                data = _load_json(path)
                jsonschema.validate(data, schema)
            except Exception as exc:  # noqa: BLE001
                failures.append(f"{path}: {exc}")

    return validated, failures


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Validate docs/examples JSON files against v0 schemas."
    )
    parser.add_argument(
        "--root",
        default=".",
        help="Repository root. Defaults to current directory.",
    )
    args = parser.parse_args()

    root = Path(args.root).resolve()
    plan_schema = root / "docs/refactor-plan-v0.schema.json"
    result_schema = root / "docs/executor-result-v0.schema.json"

    if not plan_schema.exists() or not result_schema.exists():
        print("Missing schema files under docs/.", file=sys.stderr)
        return 2

    plan_count, plan_failures = _validate_group(
        plan_schema, [str(root / "docs/examples/plan-*.json")]
    )
    result_count, result_failures = _validate_group(
        result_schema, [str(root / "docs/examples/result-*.json")]
    )

    total = plan_count + result_count
    failures = plan_failures + result_failures

    print(f"Validated files: {total} (plan={plan_count}, result={result_count})")
    if failures:
        print("Validation failures:", file=sys.stderr)
        for item in failures:
            print(f"- {item}", file=sys.stderr)
        return 1

    print("All example files are schema-valid.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
