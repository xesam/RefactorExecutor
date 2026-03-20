# Integration Runbook v0

## Scope

This runbook covers local regression checks and adapter matrix execution for Refactor Executor.

---

## 1) Validate examples and schemas

```bash
python3 tests/checks/validate_examples.py
```

Expected:

- all `docs/examples/plan-*.json` pass `docs/refactor-plan-v0.schema.json`
- all `docs/examples/result-*.json` pass `docs/executor-result-v0.schema.json`

---

## 2) Run regression matrix

```bash
python3 tests/checks/run_regression.py
```

Current matrix:

1. `psi=mock`, `resource=mock`
2. `psi=jetbrains`, `resource=mock` (with `tests/mocks/mock_jetbrains_bridge.py`)
3. `psi=jetbrains`, `resource=jetbrains` (with `tests/mocks/mock_jetbrains_bridge.py`)

Expected:

- Each example plan produces valid result JSON.
- Statuses align with business scenarios (success/conflict/composite failure).

---

## 3) Single-plan manual checks

Mock adapters:

```bash
python3 executor/cli.py docs/examples/plan-success-home-feed.json --mode preview
```

JetBrains bridge adapters (local mock bridge):

```bash
python3 executor/cli.py docs/examples/plan-success-home-feed.json \
  --mode preview \
  --psi-adapter jetbrains \
  --resource-adapter jetbrains \
  --jetbrains-bridge-cmd "python3 tests/mocks/mock_jetbrains_bridge.py"
```

JetBrains bridge adapters (IDE daemon endpoint):

```bash
python3 executor/cli.py path/to/plan.json \
  --mode preview \
  --psi-adapter jetbrains \
  --resource-adapter jetbrains \
  --jetbrains-endpoint-host 127.0.0.1 \
  --jetbrains-endpoint-port 17321
```

---

## Notes

- Mock bridge checks validate contracts; endpoint mode checks validate real IDE-side execution.
