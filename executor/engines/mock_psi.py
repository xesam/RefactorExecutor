"""Mock PSI engine used for local pipeline verification."""

from __future__ import annotations

from typing import Any

try:
    from executor.engines.base import ExecuteContext
except ModuleNotFoundError:  # pragma: no cover
    from engines.base import ExecuteContext


def _success(op: dict[str, Any], changed_files: int) -> dict[str, Any]:
    return {
        "id": op.get("id", ""),
        "type": op.get("type", ""),
        "engine": "psi",
        "status": "succeeded",
        "changed_files": changed_files,
        "diff_summary": [],
        "warnings": [],
    }


def _failed(op: dict[str, Any], code: str, message: str, details: dict[str, Any] | None = None) -> dict[str, Any]:
    return {
        "id": op.get("id", ""),
        "type": op.get("type", ""),
        "engine": "psi",
        "status": "failed",
        "error": {
            "code": code,
            "message": message,
            "details": details or {},
        },
    }


class MockPsiEngine:
    """Deterministic behavior for example plans."""

    def execute(self, op: dict[str, Any], context: ExecuteContext) -> dict[str, Any]:
        _ = context
        op_type = op.get("type")
        params = op.get("params", {})

        if op_type == "move_class":
            return _success(op, changed_files=3)
        if op_type == "rename_class":
            if params.get("new_name") == "FeedRepository":
                return _failed(
                    op,
                    code="TARGET_ALREADY_EXISTS",
                    message="Target class name already exists in package.",
                    details={
                        "class_fqn": params.get("class_fqn"),
                        "new_name": params.get("new_name"),
                    },
                )
            return _success(op, changed_files=4)
        if op_type == "rename_method":
            if "signature" not in params:
                return _failed(
                    op,
                    code="SYMBOL_AMBIGUOUS",
                    message="Method overload is ambiguous; signature is required.",
                    details={
                        "owner_class_fqn": params.get("owner_class_fqn"),
                        "method_name": params.get("method_name"),
                    },
                )
            return _success(op, changed_files=3)
        if op_type == "rename_field":
            return _success(op, changed_files=2)

        return _failed(
            op,
            code="UNSUPPORTED_OPERATION",
            message="PSI engine does not support this operation type.",
            details={"type": op_type},
        )
