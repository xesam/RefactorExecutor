# Repository Guidelines

## Project Structure & Module Organization

`executor/` contains the Python executor runtime, CLI, validation, bridge clients, and engine adapters. `refactor-bridge-plugin/` contains the IntelliJ/Android Studio bridge plugin written in Kotlin. `android-refactor-sandbox/` is the sample Android app used for end-to-end refactor verification. `docs/` holds the DSL, schemas, and example plans/results. `tests/checks/` contains executable validation and regression scripts, while `tests/mocks/` provides mock bridge implementations. Use `tools/` for plugin install, verification, and pipeline helpers.

## Build, Test, and Development Commands

Use the unified CLI for most local checks:

```bash
bin/refactor-executor doctor
bin/refactor-executor validate docs/examples/plan-sandbox-phase1.json
bin/refactor-executor preview docs/examples/plan-success-home-feed.json --engine mock
```

Run schema and regression checks with:

```bash
python3 tests/checks/validate_examples.py
python3 tests/checks/validate_bridge_protocol.py
python3 tests/checks/run_regression.py
tests/checks/verify_executor_endpoint.sh
```

For plugin work, prefer the project wrapper and repo scripts:

```bash
./gradlew -p refactor-bridge-plugin runBridgeCli
tools/build_and_install_plugin.sh
tools/update_plugin_and_verify.sh --skip-build-install --with-sandbox-composite
```

## Coding Style & Naming Conventions

Follow existing style: 4-space indentation in Python and Kotlin, type hints in Python where already used, and concise module docstrings for entry points. Use `snake_case` for Python files/functions, `PascalCase` for Kotlin classes, and keep plan/result examples named `plan-*.json` and `result-*.json`. Prefer small focused adapters and gateways over large mixed-responsibility files.

## Testing Guidelines

Every change that affects plan parsing, schema validity, or execution flow should add or update an example under `docs/examples/` and pass `validate_examples.py`. Bridge-related changes should also run protocol or endpoint verification. Keep new test helpers under `tests/mocks/` and new executable checks under `tests/checks/`.

## Commit & Pull Request Guidelines

Git history is minimal (`/init`), so use short imperative commit subjects and keep them specific, for example `Add endpoint retry handling`. In pull requests, describe the affected flow (`doctor`, `validate`, `preview`, or `apply`), list the commands you ran, and attach logs or screenshots when changing plugin behavior or IDE actions. Link the relevant issue or plan doc when available.

## Security & Configuration Tips

Do not hardcode local IDE paths or machine-specific ports outside the documented defaults. Keep the bridge endpoint on `127.0.0.1` unless a task explicitly requires otherwise, and validate all plan JSON through the schema before testing against a real IDE.
