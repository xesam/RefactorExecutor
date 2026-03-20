# JetBrains Bridge Protocol v0

## 1. Purpose

Define the minimal process bridge contract between Executor and a JetBrains-side adapter
(IDE plugin or headless runner) for PSI operations.

Schema references:

- request: `docs/jetbrains-bridge-request-v0.schema.json`
- response: `docs/jetbrains-bridge-response-v0.schema.json`

---

## 2. Transport

- Process-based request/response.
- Executor starts bridge command (`jetbrains_bridge_cmd`) per operation.
- Request: UTF-8 JSON via stdin.
- Response: UTF-8 JSON via stdout.
- Non-zero exit code is treated as bridge failure.

---

## 3. Request Shape

```json
{
  "version": "1.0",
  "action": "execute_operation",
  "mode": "preview",
  "operation": {
    "id": "op1",
    "type": "move_class",
    "engine": "psi",
    "safety_level": "safe",
    "params": {
      "class_fqn": "com.example.home.feed.FeedViewModel",
      "to_package": "com.example.home.domain.feed"
    }
  }
}
```

Fields:

- `version`: protocol version, v0 uses `1.0`
- `action`: currently fixed to `execute_operation`
- `mode`: `preview | apply`
- `operation`: one PSI operation from Refactor Plan

---

## 4. Response Shape

### Success

```json
{
  "status": "succeeded",
  "changed_files": 3,
  "diff_summary": [],
  "warnings": []
}
```

### Failure

```json
{
  "status": "failed",
  "error": {
    "code": "SYMBOL_NOT_FOUND",
    "message": "Class not found.",
    "details": {
      "class_fqn": "com.example.Foo"
    }
  }
}
```

---

## 5. Error Handling Rules

- Missing/invalid JSON response => `EXECUTOR_INTERNAL_ERROR`
- Timeout => `TIMEOUT`
- Process invocation failure or non-zero exit => `IDE_API_UNAVAILABLE`
- Failure response without `error` object => fallback `REFACTOR_CONFLICT`

---

## 6. Local Mock Bridge

For local integration tests, use:

- `tests/mocks/mock_jetbrains_bridge.py`

Example:

```bash
python3 executor/cli.py docs/examples/plan-success-home-feed.json \
  --mode preview \
  --psi-adapter jetbrains \
  --jetbrains-bridge-cmd "python3 tests/mocks/mock_jetbrains_bridge.py"
```

Protocol validator:

```bash
python3 tests/checks/validate_bridge_protocol.py
```
