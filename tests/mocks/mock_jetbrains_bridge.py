#!/usr/bin/env python3
"""Mock bridge that simulates JetBrains PSI operation execution."""

from __future__ import annotations

import json
import sys
from typing import Any


def _success(changed_files: int) -> dict[str, Any]:
    return {
        "status": "succeeded",
        "changed_files": changed_files,
        "diff_summary": [],
        "warnings": [],
    }


def _failed(code: str, message: str, details: dict[str, Any] | None = None) -> dict[str, Any]:
    return {
        "status": "failed",
        "error": {
            "code": code,
            "message": message,
            "details": details or {},
        },
    }


def execute(operation: dict[str, Any]) -> dict[str, Any]:
    op_type = operation.get("type")
    params = operation.get("params", {})
    if op_type == "move_class":
        return _success(3)
    if op_type == "rename_class":
        if params.get("new_name") == "FeedRepository":
            return _failed(
                "TARGET_ALREADY_EXISTS",
                "Target class name already exists in package.",
                {"new_name": params.get("new_name"), "class_fqn": params.get("class_fqn")},
            )
        return _success(4)
    if op_type == "rename_method":
        if "signature" not in params:
            return _failed(
                "SYMBOL_AMBIGUOUS",
                "Method overload is ambiguous; signature is required.",
                {
                    "owner_class_fqn": params.get("owner_class_fqn"),
                    "method_name": params.get("method_name"),
                },
            )
        return _success(3)
    if op_type == "rename_field":
        return _success(2)
    if op_type == "rename_resource":
        return _success(2)
    if op_type == "rename_id":
        return {
            "status": "succeeded",
            "changed_files": 2,
            "diff_summary": [],
            "warnings": ["Potential reflection usage detected for view id lookup; manual verification recommended."],
        }
    return _failed("UNSUPPORTED_OPERATION", "Bridge does not support this operation type.", {"type": op_type})


def main() -> int:
    raw = sys.stdin.read().strip()
    if not raw:
        print(json.dumps(_failed("INVALID_PARAMETERS", "Empty bridge request."), ensure_ascii=True))
        return 1
    try:
        payload = json.loads(raw)
    except json.JSONDecodeError as exc:
        print(
            json.dumps(
                _failed("INVALID_PARAMETERS", "Bridge request is not valid JSON.", {"error": str(exc)}),
                ensure_ascii=True,
            )
        )
        return 1

    operation = payload.get("operation")
    if not isinstance(operation, dict):
        print(json.dumps(_failed("INVALID_PARAMETERS", "Bridge request missing operation object."), ensure_ascii=True))
        return 1

    result = execute(operation)
    print(json.dumps(result, ensure_ascii=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
