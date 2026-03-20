# Orchestration Guide v0

## Goal

Demonstrate how external tooling orchestrates executor runs without putting Git/Build into Refactor Plan DSL.

---

## Wrapper Script

Use `tools/run_pipeline.py` as a reference wrapper:

```bash
python3 tools/run_pipeline.py docs/examples/plan-success-home-feed.json \
  --output-dir out \
  --psi-adapter mock \
  --resource-adapter mock
```

Behavior:

1. Run `preview`.
2. Stop if preview status is not `succeeded`.
3. Run `apply`.
4. Optionally run build command via `--build-cmd`.

---

## JetBrains Bridge Mode

```bash
python3 tools/run_pipeline.py docs/examples/plan-success-home-feed.json \
  --output-dir out \
  --psi-adapter jetbrains \
  --resource-adapter jetbrains \
  --jetbrains-bridge-cmd "python3 tests/mocks/mock_jetbrains_bridge.py"
```

### IDE Daemon Endpoint Mode

```bash
python3 tools/run_pipeline.py path/to/plan.json \
  --output-dir out \
  --psi-adapter jetbrains \
  --resource-adapter jetbrains \
  --jetbrains-endpoint-host 127.0.0.1 \
  --jetbrains-endpoint-port 17321
```

---

## CI Example (conceptual)

```bash
python3 tests/checks/validate_examples.py
python3 tests/checks/run_regression.py
python3 tools/run_pipeline.py path/to/plan.json --output-dir out
```

Git commit/rollback and Gradle build/test remain external steps owned by CI or release scripts.
