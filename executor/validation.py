"""Plan validation for Refactor Plan v0."""

from __future__ import annotations

import json
from dataclasses import dataclass
from pathlib import Path
from typing import Any

import jsonschema


EXPECTED_ENGINE_BY_TYPE = {
    "convert_java_to_kotlin": "psi",
    "move_class": "psi",
    "rename_class": "psi",
    "rename_method": "psi",
    "rename_field": "psi",
    "rename_resource": "resource",
    "rename_id": "resource",
    "composite": "composite",
}


@dataclass
class PlanError:
    code: str
    message: str
    details: dict[str, Any] | None = None

    def as_dict(self) -> dict[str, Any]:
        data = {"code": self.code, "message": self.message}
        if self.details:
            data["details"] = self.details
        return data


def _schema_path() -> Path:
    return Path(__file__).resolve().parent.parent / "docs/refactor-plan-v0.schema.json"


def _load_schema() -> dict[str, Any]:
    path = _schema_path()
    with path.open("r", encoding="utf-8") as fh:
        return json.load(fh)


def _validate_schema(plan: dict[str, Any]) -> list[PlanError]:
    schema = _load_schema()
    validator = jsonschema.Draft202012Validator(schema)
    errors = sorted(validator.iter_errors(plan), key=lambda e: list(e.path))
    out: list[PlanError] = []
    for err in errors:
        out.append(
            PlanError(
                code="PLAN_SCHEMA_INVALID",
                message=err.message,
                details={"path": list(err.path)},
            )
        )
    return out


def _validate_duplicate_ids(plan: dict[str, Any]) -> list[PlanError]:
    operations = plan.get("operations", [])
    if not isinstance(operations, list):
        return []
    seen: set[str] = set()
    dup: set[str] = set()
    for item in operations:
        if not isinstance(item, dict):
            continue
        op_id = item.get("id")
        if not isinstance(op_id, str):
            continue
        if op_id in seen:
            dup.add(op_id)
        seen.add(op_id)
    if not dup:
        return []
    return [
        PlanError(
            code="PLAN_DUPLICATE_OPERATION_ID",
            message="Duplicate operation id found.",
            details={"duplicate_ids": sorted(dup)},
        )
    ]


def _validate_engine_match(plan: dict[str, Any]) -> list[PlanError]:
    operations = plan.get("operations", [])
    if not isinstance(operations, list):
        return []
    issues: list[PlanError] = []

    def check_item(item: dict[str, Any], index: int, parent: str | None = None) -> None:
        op_type = item.get("type")
        engine = item.get("engine")
        expected = EXPECTED_ENGINE_BY_TYPE.get(op_type)
        if expected and engine != expected:
            details: dict[str, Any] = {
                "index": index,
                "type": op_type,
                "engine": engine,
                "expected_engine": expected,
            }
            if parent:
                details["parent"] = parent
            issues.append(
                PlanError(
                    code="ENGINE_MISMATCH",
                    message="Operation type does not match engine.",
                    details=details,
                )
            )

    for i, op in enumerate(operations):
        if not isinstance(op, dict):
            continue
        check_item(op, i)
        if op.get("type") == "composite":
            children = op.get("params", {}).get("operations", [])
            if isinstance(children, list):
                parent = str(op.get("id", f"index:{i}"))
                for ci, child in enumerate(children):
                    if isinstance(child, dict):
                        check_item(child, ci, parent=parent)
    return issues


def _validate_convert_java_to_kotlin(plan: dict[str, Any]) -> list[PlanError]:
    operations = plan.get("operations", [])
    if not isinstance(operations, list):
        return []
    issues: list[PlanError] = []

    def check_item(item: dict[str, Any], index: int, parent: str | None = None) -> None:
        if item.get("type") != "convert_java_to_kotlin":
            return
        params = item.get("params")
        if not isinstance(params, dict):
            return

        has_class_fqn = "class_fqn" in params
        has_package_name = "package_name" in params
        details: dict[str, Any] = {"index": index}
        if parent:
            details["parent"] = parent

        if has_class_fqn and has_package_name:
            issues.append(
                PlanError(
                    code="INVALID_OPERATION_PARAMS",
                    message="convert_java_to_kotlin params cannot include both class_fqn and package_name.",
                    details=details,
                )
            )
        elif not has_class_fqn and not has_package_name:
            issues.append(
                PlanError(
                    code="INVALID_OPERATION_PARAMS",
                    message="convert_java_to_kotlin params must include either class_fqn or package_name.",
                    details=details,
                )
            )

        if has_class_fqn and "include_subpackages" in params:
            issues.append(
                PlanError(
                    code="INVALID_OPERATION_PARAMS",
                    message="convert_java_to_kotlin params cannot include include_subpackages with class_fqn.",
                    details=details,
                )
            )

    for i, op in enumerate(operations):
        if not isinstance(op, dict):
            continue
        check_item(op, i)
        if op.get("type") == "composite":
            children = op.get("params", {}).get("operations", [])
            if isinstance(children, list):
                parent = str(op.get("id", f"index:{i}"))
                for ci, child in enumerate(children):
                    if isinstance(child, dict):
                        check_item(child, ci, parent=parent)
    return issues


def validate_plan(plan: dict[str, Any]) -> list[PlanError]:
    """Return validation issues. Empty list means valid."""
    errors = []
    errors.extend(_validate_schema(plan))
    errors.extend(_validate_duplicate_ids(plan))
    errors.extend(_validate_engine_match(plan))
    errors.extend(_validate_convert_java_to_kotlin(plan))
    return errors
