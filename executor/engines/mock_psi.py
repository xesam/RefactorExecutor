"""Mock PSI engine used for local pipeline verification."""

from __future__ import annotations

from typing import Any

try:
    from executor.engines.base import ExecuteContext
except ModuleNotFoundError:  # pragma: no cover
    from engines.base import ExecuteContext


def _success(
    op: dict[str, Any],
    changed_files: int,
    diff_summary: list[str] | None = None,
    warnings: list[str] | None = None,
) -> dict[str, Any]:
    return {
        "id": op.get("id", ""),
        "type": op.get("type", ""),
        "engine": "psi",
        "status": "succeeded",
        "changed_files": changed_files,
        "diff_summary": diff_summary or [],
        "warnings": warnings or [],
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
        if op_type == "convert_java_to_kotlin":
            class_fqn = params.get("class_fqn")
            if isinstance(class_fqn, str) and class_fqn:
                return _success(
                    op,
                    changed_files=2,
                    diff_summary=[f"Convert Java class to Kotlin: {class_fqn}"],
                )

            package_name = params.get("package_name")
            include_subpackages = bool(params.get("include_subpackages"))
            if isinstance(package_name, str) and package_name:
                if package_name == "io.github.xesam.android.refactordemo.empty":
                    return _failed(
                        op,
                        code="PACKAGE_EMPTY",
                        message="Package does not contain convertible Java classes.",
                        details={"package_name": package_name},
                    )
                scope_suffix = " (including subpackages)" if include_subpackages else ""
                return _success(
                    op,
                    changed_files=5,
                    diff_summary=[f"Convert Java classes under package {package_name}{scope_suffix}"],
                    warnings=["Batch conversion preview is summary-only; inspect apply output for per-file changes."],
                )

        return _failed(
            op,
            code="UNSUPPORTED_OPERATION",
            message="PSI engine does not support this operation type.",
            details={"type": op_type},
        )
