"""Mock resource engine used for local pipeline verification."""

from __future__ import annotations

from typing import Any

try:
    from executor.engines.base import ExecuteContext
except ModuleNotFoundError:  # pragma: no cover
    from engines.base import ExecuteContext


def _success(op: dict[str, Any], changed_files: int, warnings: list[str] | None = None) -> dict[str, Any]:
    return {
        "id": op.get("id", ""),
        "type": op.get("type", ""),
        "engine": "resource",
        "status": "succeeded",
        "changed_files": changed_files,
        "diff_summary": [],
        "warnings": warnings or [],
    }


def _failed(op: dict[str, Any], code: str, message: str, details: dict[str, Any] | None = None) -> dict[str, Any]:
    return {
        "id": op.get("id", ""),
        "type": op.get("type", ""),
        "engine": "resource",
        "status": "failed",
        "error": {
            "code": code,
            "message": message,
            "details": details or {},
        },
    }


class MockResourceEngine:
    def execute(self, op: dict[str, Any], context: ExecuteContext) -> dict[str, Any]:
        _ = context
        op_type = op.get("type")
        if op_type == "rename_resource":
            return _success(op, changed_files=2)
        if op_type == "rename_id":
            return _success(
                op,
                changed_files=2,
                warnings=["Potential reflection usage detected for view id lookup; manual verification recommended."],
            )
        return _failed(
            op,
            code="UNSUPPORTED_OPERATION",
            message="Resource engine does not support this operation type.",
            details={"type": op_type},
        )
