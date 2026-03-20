"""Execution runtime for preview/apply pipeline."""

from __future__ import annotations

from dataclasses import dataclass
from datetime import datetime, timezone
from typing import Any

try:
    from executor.engines.base import ExecuteContext
    from executor.engines.jetbrains_psi import JetBrainsPsiEngine
    from executor.engines.jetbrains_resource import JetBrainsResourceEngine
    from executor.engines.mock_psi import MockPsiEngine
    from executor.engines.mock_resource import MockResourceEngine
except ModuleNotFoundError:  # pragma: no cover
    from engines.base import ExecuteContext
    from engines.jetbrains_psi import JetBrainsPsiEngine
    from engines.jetbrains_resource import JetBrainsResourceEngine
    from engines.mock_psi import MockPsiEngine
    from engines.mock_resource import MockResourceEngine


def _utc_now() -> str:
    return datetime.now(timezone.utc).replace(microsecond=0).isoformat().replace("+00:00", "Z")


@dataclass
class ExecuteOptions:
    mode: str
    stop_on_error: bool
    max_operations: int
    psi_adapter: str = "mock"
    resource_adapter: str = "mock"
    jetbrains_bridge_cmd: list[str] | None = None
    jetbrains_timeout_ms: int = 5000
    jetbrains_endpoint_host: str | None = None
    jetbrains_endpoint_port: int | None = None


def _engine_registry(options: ExecuteOptions) -> dict[str, Any]:
    if options.psi_adapter == "mock":
        psi_engine = MockPsiEngine()
    else:
        psi_engine = JetBrainsPsiEngine(
            bridge_cmd=options.jetbrains_bridge_cmd,
            timeout_ms=options.jetbrains_timeout_ms,
            endpoint_host=options.jetbrains_endpoint_host,
            endpoint_port=options.jetbrains_endpoint_port,
        )
    if options.resource_adapter == "mock":
        resource_engine = MockResourceEngine()
    else:
        resource_engine = JetBrainsResourceEngine(
            bridge_cmd=options.jetbrains_bridge_cmd,
            timeout_ms=options.jetbrains_timeout_ms,
            endpoint_host=options.jetbrains_endpoint_host,
            endpoint_port=options.jetbrains_endpoint_port,
        )
    return {
        "psi": psi_engine,
        "resource": resource_engine,
    }


def _failed_result(op: dict[str, Any], code: str, message: str, details: dict[str, Any] | None = None) -> dict[str, Any]:
    return {
        "id": op.get("id", ""),
        "type": op.get("type", ""),
        "engine": op.get("engine", ""),
        "status": "failed",
        "error": {
            "code": code,
            "message": message,
            "details": details or {},
        },
    }


def _skipped_result(op: dict[str, Any], reason: str) -> dict[str, Any]:
    return {
        "id": op.get("id", ""),
        "type": op.get("type", ""),
        "engine": op.get("engine", ""),
        "status": "skipped",
        "changed_files": 0,
        "diff_summary": [],
        "warnings": [reason],
    }


def _execute_atomic(op: dict[str, Any], options: ExecuteOptions) -> dict[str, Any]:
    engine_name = op.get("engine")
    engine = _engine_registry(options).get(engine_name)
    if engine is None:
        return _failed_result(
            op,
            code="UNSUPPORTED_OPERATION",
            message="Engine is not supported by runtime.",
            details={"engine": engine_name},
        )
    return engine.execute(op, ExecuteContext(mode=options.mode))


def _execute_composite(op: dict[str, Any], options: ExecuteOptions) -> dict[str, Any]:
    children = op.get("params", {}).get("operations", [])
    child_results: list[dict[str, Any]] = []
    failed_child_index: int | None = None
    failed_child_error: dict[str, Any] | None = None

    for index, child in enumerate(children):
        if failed_child_index is not None and options.stop_on_error:
            child_results.append(
                {
                    "index": index,
                    "type": child.get("type", ""),
                    "engine": child.get("engine", ""),
                    "status": "skipped",
                    "changed_files": 0,
                    "diff_summary": [],
                    "warnings": ["Skipped due to previous child failure with stop_on_error=true."],
                }
            )
            continue

        child_result = _execute_atomic({"id": "", **child}, options=options)
        shaped = {
            "index": index,
            "type": child.get("type", ""),
            "engine": child.get("engine", ""),
            "status": child_result["status"],
        }
        if "changed_files" in child_result:
            shaped["changed_files"] = child_result["changed_files"]
        if "diff_summary" in child_result:
            shaped["diff_summary"] = child_result["diff_summary"]
        if "warnings" in child_result:
            shaped["warnings"] = child_result["warnings"]
        if "error" in child_result:
            shaped["error"] = child_result["error"]
        child_results.append(shaped)

        if child_result["status"] == "failed":
            failed_child_index = index
            failed_child_error = child_result["error"]
            if options.stop_on_error:
                break

    if failed_child_index is None:
        changed_files = sum(item.get("changed_files", 0) for item in child_results)
        return {
            "id": op.get("id", ""),
            "type": "composite",
            "engine": "composite",
            "status": "succeeded",
            "changed_files": changed_files,
            "diff_summary": [],
            "warnings": [],
            "children": child_results,
        }

    return {
        "id": op.get("id", ""),
        "type": "composite",
        "engine": "composite",
        "status": "failed",
        "changed_files": 0,
        "diff_summary": [],
        "warnings": [],
        "children": child_results,
        "error": {
            "code": failed_child_error.get("code", "REFACTOR_CONFLICT") if failed_child_error else "REFACTOR_CONFLICT",
            "message": f"Composite failed because child operation index={failed_child_index} failed.",
            "details": {
                "child_index": failed_child_index,
                "child_type": children[failed_child_index].get("type", ""),
            },
        },
    }


def execute_plan(plan: dict[str, Any], options: ExecuteOptions) -> dict[str, Any]:
    started = _utc_now()
    operations = plan.get("operations", [])
    total = len(operations) if isinstance(operations, list) else 0
    if total > options.max_operations:
        finished = _utc_now()
        return {
            "plan_id": str(plan.get("plan_id", "unknown_plan")),
            "mode": options.mode,
            "status": "rejected",
            "started_at": started,
            "finished_at": finished,
            "summary": {
                "total": total,
                "succeeded": 0,
                "failed": 0,
                "skipped": 0,
            },
            "operations": [],
            "errors": [
                {
                    "code": "PLAN_TOO_LARGE",
                    "message": "Plan exceeds max_operations limit.",
                    "details": {"total": total, "max_operations": options.max_operations},
                }
            ],
        }

    op_results: list[dict[str, Any]] = []
    failed_seen = False

    for op in operations:
        if failed_seen and options.stop_on_error:
            op_results.append(_skipped_result(op, "Skipped due to previous failure with stop_on_error=true."))
            continue

        if op.get("type") == "composite":
            op_result = _execute_composite(op, options=options)
        else:
            op_result = _execute_atomic(op, options=options)
        op_results.append(op_result)
        if op_result["status"] == "failed":
            failed_seen = True

    succeeded = sum(1 for item in op_results if item["status"] == "succeeded")
    failed = sum(1 for item in op_results if item["status"] == "failed")
    skipped = sum(1 for item in op_results if item["status"] == "skipped")

    status = "succeeded"
    if failed > 0:
        status = "failed" if options.stop_on_error else "partial_failed"

    finished = _utc_now()
    return {
        "plan_id": str(plan.get("plan_id", "unknown_plan")),
        "mode": options.mode,
        "status": status,
        "started_at": started,
        "finished_at": finished,
        "summary": {
            "total": total,
            "succeeded": succeeded,
            "failed": failed,
            "skipped": skipped,
        },
        "operations": op_results,
        "errors": [],
    }
