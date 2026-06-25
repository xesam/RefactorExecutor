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


def _convert_java_to_kotlin_error(params: dict[str, Any]) -> tuple[str, dict[str, Any]] | None:
    has_class_fqn = "class_fqn" in params
    has_package_name = "package_name" in params

    if has_class_fqn and has_package_name:
        return (
            "convert_java_to_kotlin params cannot include both class_fqn and package_name.",
            {},
        )
    if not has_class_fqn and not has_package_name:
        return (
            "convert_java_to_kotlin params must include either class_fqn or package_name.",
            {},
        )
    if has_class_fqn and "include_subpackages" in params:
        return (
            "convert_java_to_kotlin params cannot include include_subpackages with class_fqn.",
            {},
        )
    return None


def _package_preview_targets(package_name: str, include_subpackages: bool) -> list[str]:
    targets = [
        f"{package_name}.FeedViewModel",
        f"{package_name}.FeedRepository",
        f"{package_name}.FeedStore",
    ]
    if include_subpackages:
        targets.extend(
            [
                f"{package_name}.detail.FeedDetailViewModel",
                f"{package_name}.detail.FeedDetailRepository",
            ]
        )
    return targets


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
    if op_type == "convert_java_to_kotlin":
        if not isinstance(params, dict):
            return _failed(
                "INVALID_PARAMETERS",
                "convert_java_to_kotlin params must be an object.",
                {"params_type": type(params).__name__},
            )
        selector_error = _convert_java_to_kotlin_error(params)
        if selector_error is not None:
            message, details = selector_error
            return _failed("INVALID_PARAMETERS", message, details)

        class_fqn = params.get("class_fqn")
        if isinstance(class_fqn, str) and class_fqn:
            return {
                "status": "succeeded",
                "changed_files": 2,
                "diff_summary": [f"Convert Java class to Kotlin: {class_fqn}"],
                "warnings": [],
            }

        package_name = params.get("package_name")
        include_subpackages = params.get("include_subpackages")
        include_subpackages = True if include_subpackages is None else bool(include_subpackages)
        if isinstance(package_name, str) and package_name:
            targets = _package_preview_targets(package_name, include_subpackages)
            scope_suffix = " (including subpackages)" if include_subpackages else ""
            return {
                "status": "succeeded",
                "changed_files": len(targets),
                "diff_summary": [
                    f"Convert Java classes under package {package_name}{scope_suffix}",
                    f"Target count: {len(targets)}",
                ],
                "warnings": [
                    "Batch conversion preview is summary-only; mock preview does not provide per-file diffs.",
                    "Package-level conversion targets are deterministic mock data for preview flows.",
                ],
            }
        return _failed(
            "INVALID_PARAMETERS",
            "convert_java_to_kotlin selector must be a non-empty class_fqn or package_name.",
            {},
        )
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
