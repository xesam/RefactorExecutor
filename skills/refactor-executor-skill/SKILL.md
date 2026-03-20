# refactor-executor-skill

## Purpose

Use this skill when you need to execute Android semantic refactors through RefactorExecutor instead of direct text edits.

This skill provides a safe, repeatable flow around one unified CLI:

- `bin/refactor-executor doctor`
- `bin/refactor-executor validate <plan>`
- `bin/refactor-executor preview <plan>`
- `bin/refactor-executor apply <plan>`
- `bin/refactor-executor plugin verify`

## Boundaries

- This skill **does**: validate and execute Refactor Plan, report structured results.
- This skill **does not**: commit/push/rollback/build orchestration policy decisions.
- Git/build/test remain external workflow steps unless user explicitly asks to run them.

## Required Flow

1. **Doctor first**
   - Run:
     - `bin/refactor-executor doctor`
   - If doctor fails, stop and report actionable fix.

2. **Validate plan**
   - Run:
     - `bin/refactor-executor validate <plan.json>`
   - If validation fails, return errors and do not continue.

3. **Preview**
   - Run:
     - `bin/refactor-executor preview <plan.json> --engine jetbrains --endpoint 127.0.0.1:17321`
   - Summarize:
     - overall status
     - failed operation ids/codes
     - likely fix suggestions

4. **Apply (requires confirmation)**
   - Only after user explicitly confirms.
   - Run:
     - `bin/refactor-executor apply <plan.json> --engine jetbrains --endpoint 127.0.0.1:17321`

5. **Post-check suggestion**
   - Recommend external verification:
     - Gradle build/test
     - Git commit/rollback

## Error Handling Guide

- `PLAN_INVALID` / `PLAN_SCHEMA_INVALID`
  - Suggest fixing required params / engine/type mismatch.
- `SYMBOL_NOT_FOUND`
  - Suggest checking `class_fqn`, resource name, module context.
- `TARGET_ALREADY_EXISTS`
  - Suggest rename target adjustment or staged plan split.
- `IDE_API_UNAVAILABLE`
  - Suggest `bin/refactor-executor plugin verify --skip-build-install`.
- `EXECUTION_FAILED`
  - Report failed operation and return full `data.operations` details.

## Output Format Contract

Prefer JSON mode for machine-readability:

- default output from `bin/refactor-executor` is JSON envelope:
  - `ok`
  - `command`
  - `code`
  - `message`
  - `data` / `details`

When responding to user:

- first line: concise status
- then: failed ops (if any)
- then: exact next command to run

## Quick Commands

```bash
bin/refactor-executor doctor
bin/refactor-executor validate docs/examples/plan-sandbox-phase1.json
bin/refactor-executor preview docs/examples/plan-sandbox-phase1.json --engine jetbrains --endpoint 127.0.0.1:17321
bin/refactor-executor apply docs/examples/plan-sandbox-phase1.json --engine jetbrains --endpoint 127.0.0.1:17321
```

Plan input modes (choose one only):

```bash
# 1) File path
bin/refactor-executor validate docs/examples/plan-success-home-feed.json

# 2) Inline JSON
bin/refactor-executor validate --plan-json '<plan-json>'

# 3) stdin
cat /tmp/plan.json | bin/refactor-executor preview --stdin --engine jetbrains --endpoint 127.0.0.1:17321
```

Input rule:

- Never combine multiple plan sources in one command.
- Use exactly one of: `<plan>` or `--plan-json` or `--stdin`.

Composite sandbox regression (optional but recommended before release):

```bash
tests/checks/verify_sandbox_composite.sh
bin/refactor-executor plugin verify --skip-build-install --with-sandbox-composite
```
