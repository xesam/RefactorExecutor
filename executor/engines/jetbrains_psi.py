"""JetBrains PSI adapter placeholder.

This adapter defines the integration seam for real IDE semantic refactor APIs.
In this repository we keep it non-invasive and return a clear unavailable error
until a transport layer (plugin/headless bridge) is wired.
"""

from __future__ import annotations

import json
import subprocess
from typing import Any

try:
    from executor.engines.base import ExecuteContext
    from executor.bridges.socket_client import call_bridge_socket
except ModuleNotFoundError:  # pragma: no cover
    from engines.base import ExecuteContext
    from bridges.socket_client import call_bridge_socket


class JetBrainsPsiEngine:
    """Placeholder for real IntelliJ/Android Studio PSI-backed operations."""

    def __init__(
        self,
        bridge_cmd: list[str] | None,
        timeout_ms: int = 5000,
        endpoint_host: str | None = None,
        endpoint_port: int | None = None,
    ):
        self.bridge_cmd = bridge_cmd
        self.timeout_ms = timeout_ms
        self.endpoint_host = endpoint_host
        self.endpoint_port = endpoint_port

    def execute(self, op: dict[str, Any], context: ExecuteContext) -> dict[str, Any]:
        payload = {
            "version": "1.0",
            "action": "execute_operation",
            "mode": context.mode,
            "operation": op,
        }
        if self.endpoint_host and self.endpoint_port:
            return self._execute_via_endpoint(op, payload)

        if not self.bridge_cmd:
            return _failed(
                op,
                code="IDE_API_UNAVAILABLE",
                message="JetBrains PSI adapter is not configured.",
                details={
                    "adapter": "jetbrains",
                    "hint": "Provide --jetbrains-bridge-cmd to enable PSI bridge calls.",
                },
            )

        try:
            proc = subprocess.run(
                self.bridge_cmd,
                input=json.dumps(payload, ensure_ascii=True),
                capture_output=True,
                text=True,
                timeout=max(self.timeout_ms, 1) / 1000.0,
                check=False,
            )
        except subprocess.TimeoutExpired:
            return _failed(
                op,
                code="TIMEOUT",
                message="JetBrains PSI bridge timed out.",
                details={"timeout_ms": self.timeout_ms},
            )
        except Exception as exc:  # noqa: BLE001
            return _failed(
                op,
                code="IDE_API_UNAVAILABLE",
                message="Failed to invoke JetBrains PSI bridge command.",
                details={"exception": str(exc)},
            )

        if proc.returncode != 0:
            return _failed(
                op,
                code="IDE_API_UNAVAILABLE",
                message="JetBrains PSI bridge command failed.",
                details={"returncode": proc.returncode, "stderr": proc.stderr.strip()},
            )

        try:
            bridge_result = json.loads(proc.stdout.strip() or "{}")
        except json.JSONDecodeError:
            return _failed(
                op,
                code="EXECUTOR_INTERNAL_ERROR",
                message="JetBrains PSI bridge returned invalid JSON.",
                details={"stdout": proc.stdout.strip()},
            )

        return _normalize_bridge_result(op, bridge_result)

    def _execute_via_endpoint(self, op: dict[str, Any], payload: dict[str, Any]) -> dict[str, Any]:
        try:
            bridge_result = call_bridge_socket(
                host=self.endpoint_host or "127.0.0.1",
                port=self.endpoint_port or 0,
                payload=payload,
                timeout_ms=self.timeout_ms,
            )
        except TimeoutError:
            return _failed(
                op,
                code="TIMEOUT",
                message="JetBrains PSI endpoint timed out.",
                details={"timeout_ms": self.timeout_ms},
            )
        except Exception as exc:  # noqa: BLE001
            return _failed(
                op,
                code="IDE_API_UNAVAILABLE",
                message="Failed to invoke JetBrains PSI endpoint.",
                details={
                    "host": self.endpoint_host,
                    "port": self.endpoint_port,
                    "exception": str(exc),
                },
            )
        return _normalize_bridge_result(op, bridge_result)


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


def _normalize_bridge_result(op: dict[str, Any], bridge_result: dict[str, Any]) -> dict[str, Any]:
    status = bridge_result.get("status")
    if status not in {"succeeded", "failed"}:
        return _failed(
            op,
            code="EXECUTOR_INTERNAL_ERROR",
            message="Bridge result missing valid status.",
            details={"status": status},
        )

    if status == "failed":
        error = bridge_result.get("error")
        if not isinstance(error, dict):
            error = {"code": "REFACTOR_CONFLICT", "message": "Unknown PSI bridge error."}
        return {
            "id": op.get("id", ""),
            "type": op.get("type", ""),
            "engine": "psi",
            "status": "failed",
            "error": {
                "code": str(error.get("code", "REFACTOR_CONFLICT")),
                "message": str(error.get("message", "Unknown PSI bridge error.")),
                "details": error.get("details", {}) if isinstance(error.get("details", {}), dict) else {},
            },
        }

    changed_files = bridge_result.get("changed_files", 0)
    diff_summary = bridge_result.get("diff_summary", [])
    warnings = bridge_result.get("warnings", [])
    if not isinstance(changed_files, int) or changed_files < 0:
        changed_files = 0
    if not isinstance(diff_summary, list):
        diff_summary = []
    if not isinstance(warnings, list):
        warnings = []
    return {
        "id": op.get("id", ""),
        "type": op.get("type", ""),
        "engine": "psi",
        "status": "succeeded",
        "changed_files": changed_files,
        "diff_summary": [str(item) for item in diff_summary],
        "warnings": [str(item) for item in warnings],
    }
