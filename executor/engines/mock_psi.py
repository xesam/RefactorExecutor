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
            if not isinstance(params, dict):
                return _failed(
                    op,
                    code="INVALID_PARAMETERS",
                    message="convert_java_to_kotlin params must be an object.",
                    details={"params_type": type(params).__name__},
                )
            selector_error = _convert_java_to_kotlin_error(params)
            if selector_error is not None:
                message, details = selector_error
                return _failed(
                    op,
                    code="INVALID_PARAMETERS",
                    message=message,
                    details=details,
                )

            class_fqn = params.get("class_fqn")
            if isinstance(class_fqn, str) and class_fqn:
                return _success(
                    op,
                    changed_files=2,
                    diff_summary=[f"Convert Java class to Kotlin: {class_fqn}"],
                )

            package_name = params.get("package_name")
            include_subpackages = params.get("include_subpackages")
            include_subpackages = True if include_subpackages is None else bool(include_subpackages)
            if isinstance(package_name, str) and package_name:
                if package_name == "io.github.xesam.android.refactordemo.empty":
                    return _failed(
                        op,
                        code="PACKAGE_EMPTY",
                        message="Package does not contain convertible Java classes.",
                        details={"package_name": package_name},
                    )
                targets = _package_preview_targets(package_name, include_subpackages)
                scope_suffix = " (including subpackages)" if include_subpackages else ""
                return _success(
                    op,
                    changed_files=len(targets),
                    diff_summary=[
                        f"Convert Java classes under package {package_name}{scope_suffix}",
                        f"Target count: {len(targets)}",
                        f"Targets: {', '.join(targets)}",
                    ],
                    warnings=[
                        "Batch conversion preview is summary-only; mock preview does not provide per-file diffs.",
                        "Package-level conversion targets are deterministic mock data for preview flows.",
                    ],
                )

        return _failed(
            op,
            code="UNSUPPORTED_OPERATION",
            message="PSI engine does not support this operation type.",
            details={"type": op_type},
        )
