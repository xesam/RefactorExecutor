#!/usr/bin/env python3
"""Run regression checks for example plans across adapter combinations."""

from __future__ import annotations

import json
import subprocess
import sys
from pathlib import Path

import jsonschema


ROOT = Path(__file__).resolve().parents[2]
PLAN_GLOB = sorted((ROOT / "docs/examples").glob("plan-*.json"))
RESULT_SCHEMA = ROOT / "docs/executor-result-v0.schema.json"


def run_cmd(cmd: list[str]) -> str:
    proc = subprocess.run(cmd, capture_output=True, text=True, check=False)
    if proc.returncode != 0:
        raise RuntimeError(f"Command failed ({proc.returncode}): {' '.join(cmd)}\n{proc.stderr.strip()}")
    return proc.stdout


def validate_output(data: dict, schema: dict) -> None:
    jsonschema.validate(data, schema)
    if data.get("status") not in {"succeeded", "failed", "partial_failed", "rejected"}:
        raise RuntimeError(f"Unexpected status: {data.get('status')}")


def main() -> int:
    with RESULT_SCHEMA.open("r", encoding="utf-8") as fh:
        result_schema = json.load(fh)

    combos = [
        ("mock", "mock", None),
        ("jetbrains", "mock", "python3 tests/mocks/mock_jetbrains_bridge.py"),
        ("jetbrains", "jetbrains", "python3 tests/mocks/mock_jetbrains_bridge.py"),
    ]

    for psi_adapter, resource_adapter, bridge_cmd in combos:
        print(f"[combo] psi={psi_adapter} resource={resource_adapter}")
        for plan_path in PLAN_GLOB:
            cmd = [
                "python3",
                "executor/cli.py",
                str(plan_path),
                "--mode",
                "preview",
                "--psi-adapter",
                psi_adapter,
                "--resource-adapter",
                resource_adapter,
            ]
            if bridge_cmd:
                cmd.extend(["--jetbrains-bridge-cmd", bridge_cmd])
            out = run_cmd(cmd)
            data = json.loads(out)
            validate_output(data, result_schema)
            print(f"  - {plan_path.name}: {data['status']}")
    print("Regression checks passed.")
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except Exception as exc:  # noqa: BLE001
        print(f"Regression failed: {exc}", file=sys.stderr)
        raise
