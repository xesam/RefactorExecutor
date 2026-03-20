#!/usr/bin/env python3
"""Validate JetBrains bridge request/response protocol with mock bridge."""

from __future__ import annotations

import json
import subprocess
import sys
from pathlib import Path

import jsonschema


ROOT = Path(__file__).resolve().parents[2]
REQ_SCHEMA_PATH = ROOT / "docs/jetbrains-bridge-request-v0.schema.json"
RESP_SCHEMA_PATH = ROOT / "docs/jetbrains-bridge-response-v0.schema.json"


def _load_json(path: Path) -> dict:
    with path.open("r", encoding="utf-8") as fh:
        return json.load(fh)


def _run_bridge(payload: dict) -> dict:
    cmd = ["python3", "tests/mocks/mock_jetbrains_bridge.py"]
    proc = subprocess.run(
        cmd,
        input=json.dumps(payload, ensure_ascii=True),
        capture_output=True,
        text=True,
        check=False,
    )
    if proc.returncode != 0:
        raise RuntimeError(f"Bridge command failed: {proc.stderr.strip()}")
    return json.loads(proc.stdout)


def main() -> int:
    req_schema = _load_json(REQ_SCHEMA_PATH)
    resp_schema = _load_json(RESP_SCHEMA_PATH)

    samples = [
        {
            "version": "1.0",
            "action": "execute_operation",
            "mode": "preview",
            "operation": {
                "id": "op1",
                "type": "move_class",
                "engine": "psi",
                "params": {
                    "class_fqn": "com.example.home.feed.FeedViewModel",
                    "to_package": "com.example.home.domain.feed"
                }
            }
        },
        {
            "version": "1.0",
            "action": "execute_operation",
            "mode": "preview",
            "operation": {
                "id": "op2",
                "type": "rename_class",
                "engine": "psi",
                "params": {
                    "class_fqn": "com.example.home.feed.FeedRepositoryImpl",
                    "new_name": "FeedRepository"
                }
            }
        },
        {
            "version": "1.0",
            "action": "execute_operation",
            "mode": "apply",
            "operation": {
                "id": "op3",
                "type": "rename_id",
                "engine": "resource",
                "params": {
                    "old_name": "tv_title",
                    "new_name": "tv_feed_title"
                }
            }
        }
    ]

    for idx, payload in enumerate(samples):
        jsonschema.validate(payload, req_schema)
        response = _run_bridge(payload)
        jsonschema.validate(response, resp_schema)
        print(f"sample[{idx}] request/response valid: status={response.get('status')}")

    print("Bridge protocol validation passed.")
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except Exception as exc:  # noqa: BLE001
        print(f"Bridge protocol validation failed: {exc}", file=sys.stderr)
        raise
