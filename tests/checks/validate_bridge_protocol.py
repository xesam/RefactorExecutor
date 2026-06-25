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
            "expected_status": "succeeded",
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
            "expected_status": "failed",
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
            "expected_status": "succeeded",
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
        },
        {
            "expected_status": "succeeded",
            "version": "1.0",
            "action": "execute_operation",
            "mode": "preview",
            "operation": {
                "id": "op4",
                "type": "convert_java_to_kotlin",
                "engine": "psi",
                "params": {
                    "class_fqn": "io.github.xesam.android.refactordemo.domain.feed3.FeedViewModel"
                }
            }
        },
        {
            "expected_status": "succeeded",
            "version": "1.0",
            "action": "execute_operation",
            "mode": "preview",
            "operation": {
                "id": "op5",
                "type": "convert_java_to_kotlin",
                "engine": "psi",
                "params": {
                    "package_name": "io.github.xesam.android.refactordemo.domain.feed3",
                    "include_subpackages": True
                }
            }
        },
        {
            "expected_status": "failed",
            "expected_error_code": "INVALID_PARAMETERS",
            "version": "1.0",
            "action": "execute_operation",
            "mode": "preview",
            "operation": {
                "id": "op6",
                "type": "convert_java_to_kotlin",
                "engine": "psi",
                "params": {
                    "class_fqn": "io.github.xesam.android.refactordemo.domain.feed3.FeedViewModel",
                    "include_subpackages": True
                }
            }
        }
    ]

    for idx, sample in enumerate(samples):
        expected_status = sample["expected_status"]
        expected_error_code = sample.get("expected_error_code")
        payload = {
            key: value
            for key, value in sample.items()
            if key not in {"expected_status", "expected_error_code"}
        }
        jsonschema.validate(payload, req_schema)
        response = _run_bridge(payload)
        jsonschema.validate(response, resp_schema)
        actual_status = response.get("status")
        if actual_status != expected_status:
            raise AssertionError(
                f"sample[{idx}] expected status {expected_status!r}, got {actual_status!r}: {response}"
            )
        if expected_error_code is not None:
            actual_error_code = response.get("error", {}).get("code")
            if actual_error_code != expected_error_code:
                raise AssertionError(
                    f"sample[{idx}] expected error code {expected_error_code!r}, "
                    f"got {actual_error_code!r}: {response}"
                )
        print(f"sample[{idx}] request/response valid: status={actual_status}")

    print("Bridge protocol validation passed.")
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except Exception as exc:  # noqa: BLE001
        print(f"Bridge protocol validation failed: {exc}", file=sys.stderr)
        raise
