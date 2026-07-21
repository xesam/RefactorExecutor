# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

RefactorExecutor executes "Refactor Plans" (a small JSON DSL) against an Android Studio / IntelliJ project. A Python **executor** validates, previews, and applies plans; a Kotlin **IDE bridge plugin** performs the actual PSI-level refactors inside a running IDE over a TCP daemon. A sample Android app (`android-refactor-sandbox/`) is the end-to-end fixture.

## Commands

Unified CLI (the primary entry point, also used by AI callers):

```bash
bin/refactor-executor doctor
bin/refactor-executor validate docs/examples/plan-sandbox-phase1.json
bin/refactor-executor preview  <plan> --engine mock          # or --engine jetbrains --endpoint 127.0.0.1:17321
bin/refactor-executor apply    <plan> --engine mock
bin/refactor-executor validate --plan-json '<json>'          # or --stdin
```

Checks (run these after touching plans, schemas, or execution flow):

```bash
python3 tests/checks/validate_examples.py        # all docs/examples/*.json against schema
python3 tests/checks/validate_bridge_protocol.py  # request/response protocol samples
python3 tests/checks/run_regression.py            # full plan execution across adapter combos
tests/checks/verify_executor_endpoint.sh          # live daemon endpoint
tests/checks/verify_sandbox_composite.sh
```

Plugin (Kotlin) — **requires JDK 17** (IntelliJ 2024.1 target; JDK 21 will fail with a JVM-target mismatch). Microsoft JDK 17 breaks `instrumentCode` on its `Packages` path — prefer Oracle/Temurin 17:

```bash
JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-17.jdk/Contents/Home \
  ./gradlew -p refactor-bridge-plugin compileKotlin            # fast type-check gate
JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-17.jdk/Contents/Home \
  ./gradlew -p refactor-bridge-plugin buildPlugin              # full package + instrumentCode
./gradlew -p refactor-bridge-plugin runBridgeCli              # stdin/stdout bridge without IDE
tools/build_and_install_plugin.sh                              # build + install into Android Studio
tools/update_plugin_and_verify.sh --skip-build-install --with-sandbox-composite
```

## Architecture

**Two-process split.** The Python executor is engine-agnostic; it never touches PSI directly. `executor/engines/base.py` defines the engine adapter contract; concrete adapters live in `executor/engines/`:
- `mock_psi.py` / `mock_resource.py` — in-process stubs for tests/preview without an IDE.
- `jetbrains_psi.py` / `jetbrains_resource.py` — send bridge requests to the IDE plugin over `executor/bridges/socket_client.py` (TCP to the daemon, default `127.0.0.1:17321`).
- `jetbrains_base.py` — shared request/response shaping for the jetbrains adapters.

`executor/runtime.py` is the plan orchestrator: `execute_plan` dispatches each operation. There are two operation shapes — **atomic** (`_execute_atomic`, single refactor) and **composite** (`_execute_composite`, ordered `children`, supports per-child recovery and partial success). `ExecuteOptions` carries engine selection + endpoint; `_engine_registry` maps it to the right adapter pair (psi/resource). `executor/validation.py` enforces the plan schema before execution.

**The IDE bridge plugin** (`refactor-bridge-plugin/`, Kotlin) is the other half. Entry points: `BridgeCliMain` (stdin/stdout) and `BridgeDaemonService` (TCP endpoint). `BridgeOperationRouter` maps a plan operation to a PSI refactor handler:
- `move_class`, `rename_class` → `MoveClassesOrPackagesProcessor` / `RenameProcessor`; apply reports real `changed_files` via a `BulkFileListener` (VFS change count), not a hardcoded constant.
- `convert_java_to_kotlin` apply drives the Kotlin plugin's `Kotlin.JavaToKotlin` action by id. The Kotlin plugin (`org.jetbrains.kotlin`) is declared as an **optional dependency** (`plugin.xml` + `META-INF/kotlin-support.xml`); when absent/disabled, or when conversion produces no `.kt` file, apply returns `IDE_API_UNAVAILABLE`. Because it drives an IDE action, it can prompt interactively — best suited to an interactive IDE via the daemon, not a fully headless run.
- `rename_resource`, `rename_id` → resource refactors (`RealResourceRefactorGateway`).
- `rename_method` / `rename_field` are accepted by the plan schema and mock executor (used for failure-flow demos) but are **not wired** to the real bridge — they return `UNSUPPORTED_OPERATION` over the bridge.

**Plan/result protocol** is JSON over the bridge. See `docs/refactor-plan-v0.md` (DSL + per-operation status), `docs/refactor-plan-v0.schema.json` (schema), `docs/executor-contract-v0.md` (error codes: `IDE_API_UNAVAILABLE`, `TARGET_ALREADY_EXISTS`, `PACKAGE_EMPTY`, `UNSUPPORTED_OPERATION`, …). Examples live in `docs/examples/` named `plan-*.json` / `result-*.json`.

## Conventions

- 4-space indent in Python and Kotlin; `snake_case` for Python files/functions, `PascalCase` for Kotlin classes.
- Any change to plan parsing, schema, or execution flow should add/update an example under `docs/examples/` and pass `validate_examples.py`. Bridge changes should also pass `validate_bridge_protocol.py`.
- Keep the bridge endpoint on `127.0.0.1` unless a task explicitly requires otherwise; always validate plan JSON through the schema before testing against a real IDE.
- Prefer small focused adapters/gateways over large mixed-responsibility files (mirrors the existing engine + router split).
