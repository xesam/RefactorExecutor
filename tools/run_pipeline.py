#!/usr/bin/env python3
"""External orchestration wrapper for executor (Git/Build remain external)."""

from __future__ import annotations

import argparse
import json
import subprocess
import sys
from pathlib import Path


def run_cmd(cmd: list[str]) -> subprocess.CompletedProcess[str]:
    return subprocess.run(cmd, capture_output=True, text=True, check=False)


def main() -> int:
    parser = argparse.ArgumentParser(description="Run preview/apply pipeline around executor CLI.")
    parser.add_argument("plan", help="Path to plan JSON.")
    parser.add_argument("--output-dir", default="out", help="Directory to write execution results.")
    parser.add_argument("--psi-adapter", choices=["mock", "jetbrains"], default="mock")
    parser.add_argument("--resource-adapter", choices=["mock", "jetbrains"], default="mock")
    parser.add_argument("--jetbrains-bridge-cmd", default="", help="Bridge command for jetbrains adapters.")
    parser.add_argument("--jetbrains-endpoint-host", default="", help="JetBrains daemon endpoint host.")
    parser.add_argument("--jetbrains-endpoint-port", type=int, default=0, help="JetBrains daemon endpoint port.")
    parser.add_argument("--build-cmd", default="", help="Optional build command after apply.")
    args = parser.parse_args()

    plan_path = Path(args.plan)
    if not plan_path.exists():
        print(f"Plan not found: {plan_path}", file=sys.stderr)
        return 2

    out_dir = Path(args.output_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    preview_out = out_dir / f"{plan_path.stem}.preview.result.json"
    apply_out = out_dir / f"{plan_path.stem}.apply.result.json"

    common = [
        "python3",
        "executor/cli.py",
        str(plan_path),
        "--psi-adapter",
        args.psi_adapter,
        "--resource-adapter",
        args.resource_adapter,
    ]
    if args.jetbrains_bridge_cmd:
        common.extend(["--jetbrains-bridge-cmd", args.jetbrains_bridge_cmd])
    if args.jetbrains_endpoint_host and args.jetbrains_endpoint_port > 0:
        common.extend(
            [
                "--jetbrains-endpoint-host",
                args.jetbrains_endpoint_host,
                "--jetbrains-endpoint-port",
                str(args.jetbrains_endpoint_port),
            ]
        )

    preview_cmd = [*common, "--mode", "preview", "--output", str(preview_out)]
    print("[pipeline] preview:", " ".join(preview_cmd))
    preview = run_cmd(preview_cmd)
    if preview.returncode != 0:
        print(preview.stderr.strip(), file=sys.stderr)
        return preview.returncode

    preview_data = json.loads(preview_out.read_text(encoding="utf-8"))
    print(f"[pipeline] preview status={preview_data.get('status')}")
    if preview_data.get("status") not in {"succeeded"}:
        print("[pipeline] stop: preview is not succeeded")
        return 3

    apply_cmd = [*common, "--mode", "apply", "--output", str(apply_out)]
    print("[pipeline] apply:", " ".join(apply_cmd))
    apply = run_cmd(apply_cmd)
    if apply.returncode != 0:
        print(apply.stderr.strip(), file=sys.stderr)
        return apply.returncode

    apply_data = json.loads(apply_out.read_text(encoding="utf-8"))
    print(f"[pipeline] apply status={apply_data.get('status')}")
    if apply_data.get("status") not in {"succeeded"}:
        print("[pipeline] stop: apply is not succeeded")
        return 4

    if args.build_cmd:
        print("[pipeline] build:", args.build_cmd)
        build = run_cmd(["/bin/zsh", "-lc", args.build_cmd])
        if build.returncode != 0:
            print(build.stdout)
            print(build.stderr, file=sys.stderr)
            return build.returncode
        print(build.stdout, end="")

    print("[pipeline] done")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
