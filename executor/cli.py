#!/usr/bin/env python3
"""Minimal executor CLI skeleton for Refactor Plan v0."""

from __future__ import annotations

import argparse
import json
import shlex
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

try:
    from executor.validation import validate_plan
    from executor.runtime import ExecuteOptions, execute_plan
except ModuleNotFoundError:  # pragma: no cover
    from validation import validate_plan
    from runtime import ExecuteOptions, execute_plan


@dataclass
class RunOptions:
    plan_path: Path
    mode: str
    output: Path | None
    stop_on_error: bool
    max_operations: int
    psi_adapter: str
    resource_adapter: str
    jetbrains_bridge_cmd: list[str] | None
    jetbrains_timeout_ms: int
    jetbrains_endpoint_host: str | None
    jetbrains_endpoint_port: int | None


def _utc_now() -> str:
    return datetime.now(timezone.utc).replace(microsecond=0).isoformat().replace("+00:00", "Z")


def _parse_args() -> RunOptions:
    parser = argparse.ArgumentParser(description="Run Refactor Plan (skeleton).")
    parser.add_argument("plan", help="Path to plan JSON file.")
    parser.add_argument(
        "--mode",
        choices=["preview", "apply"],
        default="preview",
        help="Execution mode.",
    )
    parser.add_argument(
        "--output",
        help="Write result JSON to file. Defaults to stdout only.",
    )
    parser.add_argument(
        "--continue-on-error",
        action="store_true",
        help="Continue executing operations after a failure.",
    )
    parser.add_argument(
        "--max-operations",
        type=int,
        default=100,
        help="Reject plan when operation count exceeds this number.",
    )
    parser.add_argument(
        "--psi-adapter",
        choices=["mock", "jetbrains"],
        default="mock",
        help="PSI engine backend.",
    )
    parser.add_argument(
        "--resource-adapter",
        choices=["mock", "jetbrains"],
        default="mock",
        help="Resource engine backend.",
    )
    parser.add_argument(
        "--jetbrains-bridge-cmd",
        default="",
        help="Command for JetBrains PSI bridge (used when --psi-adapter jetbrains).",
    )
    parser.add_argument(
        "--jetbrains-timeout-ms",
        type=int,
        default=5000,
        help="Timeout for one bridge operation call in milliseconds.",
    )
    parser.add_argument(
        "--jetbrains-endpoint-host",
        default="",
        help="IDE bridge daemon host (takes precedence over bridge command when set).",
    )
    parser.add_argument(
        "--jetbrains-endpoint-port",
        type=int,
        default=0,
        help="IDE bridge daemon port (takes precedence over bridge command when > 0).",
    )
    args = parser.parse_args()
    bridge_cmd = shlex.split(args.jetbrains_bridge_cmd) if args.jetbrains_bridge_cmd else None
    return RunOptions(
        plan_path=Path(args.plan),
        mode=args.mode,
        output=Path(args.output) if args.output else None,
        stop_on_error=not args.continue_on_error,
        max_operations=args.max_operations,
        psi_adapter=args.psi_adapter,
        resource_adapter=args.resource_adapter,
        jetbrains_bridge_cmd=bridge_cmd,
        jetbrains_timeout_ms=max(args.jetbrains_timeout_ms, 1),
        jetbrains_endpoint_host=args.jetbrains_endpoint_host.strip() or None,
        jetbrains_endpoint_port=args.jetbrains_endpoint_port if args.jetbrains_endpoint_port > 0 else None,
    )


def _load_plan(path: Path) -> dict[str, Any]:
    with path.open("r", encoding="utf-8") as fh:
        data = json.load(fh)
    if not isinstance(data, dict):
        raise ValueError("Plan root must be a JSON object.")
    return data


def _build_rejected_result(mode: str, message: str) -> dict[str, Any]:
    started = _utc_now()
    finished = _utc_now()
    return {
        "plan_id": "unknown_plan",
        "mode": mode,
        "status": "rejected",
        "started_at": started,
        "finished_at": finished,
        "summary": {
            "total": 0,
            "succeeded": 0,
            "failed": 0,
            "skipped": 0,
        },
        "operations": [],
        "errors": [
            {
                "code": "PLAN_LOAD_FAILED",
                "message": message,
            }
        ],
    }


def _build_validation_rejected_result(
    mode: str, plan: dict[str, Any], errors: list[dict[str, Any]]
) -> dict[str, Any]:
    started = _utc_now()
    finished = _utc_now()
    operations = plan.get("operations", [])
    total = len(operations) if isinstance(operations, list) else 0
    return {
        "plan_id": str(plan.get("plan_id", "unknown_plan")),
        "mode": mode,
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
        "errors": errors,
    }


def main() -> int:
    options = _parse_args()
    try:
        plan = _load_plan(options.plan_path)
        validation_errors = validate_plan(plan)
        if validation_errors:
            result = _build_validation_rejected_result(
                mode=options.mode,
                plan=plan,
                errors=[e.as_dict() for e in validation_errors],
            )
        else:
            result = execute_plan(
                plan=plan,
                options=ExecuteOptions(
                    mode=options.mode,
                    stop_on_error=options.stop_on_error,
                    max_operations=options.max_operations,
                    psi_adapter=options.psi_adapter,
                    resource_adapter=options.resource_adapter,
                    jetbrains_bridge_cmd=options.jetbrains_bridge_cmd,
                    jetbrains_timeout_ms=options.jetbrains_timeout_ms,
                    jetbrains_endpoint_host=options.jetbrains_endpoint_host,
                    jetbrains_endpoint_port=options.jetbrains_endpoint_port,
                ),
            )
    except Exception as exc:  # noqa: BLE001
        result = _build_rejected_result(mode=options.mode, message=str(exc))

    output_text = json.dumps(result, ensure_ascii=True, indent=2) + "\n"
    if options.output:
        options.output.parent.mkdir(parents=True, exist_ok=True)
        options.output.write_text(output_text, encoding="utf-8")
    print(output_text, end="")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
