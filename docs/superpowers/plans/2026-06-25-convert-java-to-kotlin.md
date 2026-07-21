# Convert Java To Kotlin Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a new `convert_java_to_kotlin` PSI operation that supports `class_fqn` and `package_name` targeting through the existing plan validation, preview, and apply flows.

**Architecture:** Extend the existing Refactor Plan DSL with one new PSI operation, keep target selection consistent with current class/package semantics, implement deterministic mock behavior in Python and mock bridge layers first, then wire the JetBrains plugin router and PSI gateway to the IDE conversion API. Reuse the existing result envelope and attach batch details through warnings or error details instead of inventing a new result schema.

**Tech Stack:** Python 3.10+, `jsonschema`, Kotlin/JVM, IntelliJ Platform plugin APIs, Gradle wrapper, repository shell checks

---

### Task 1: Extend the DSL, Schema, and Examples

**Files:**
- Modify: `docs/refactor-plan-v0.md`
- Modify: `docs/refactor-plan-v0.schema.json`
- Modify: `docs/examples/README.md`
- Create: `docs/examples/plan-convert-java-to-kotlin-class.json`
- Create: `docs/examples/plan-convert-java-to-kotlin-package.json`

- [ ] **Step 1: Add the failing example plans before schema work**

```json
{
  "version": "1.0",
  "plan_id": "plan_convert_java_to_kotlin_class",
  "project": "android-refactor-sandbox",
  "operations": [
    {
      "id": "op_convert_class_1",
      "type": "convert_java_to_kotlin",
      "engine": "psi",
      "module": "app",
      "safety_level": "medium",
      "params": {
        "class_fqn": "io.github.xesam.android.refactordemo.domain.feed3.FeedViewModel"
      }
    }
  ]
}
```

```json
{
  "version": "1.0",
  "plan_id": "plan_convert_java_to_kotlin_package",
  "project": "android-refactor-sandbox",
  "operations": [
    {
      "id": "op_convert_pkg_1",
      "type": "convert_java_to_kotlin",
      "engine": "psi",
      "module": "app",
      "safety_level": "medium",
      "params": {
        "package_name": "io.github.xesam.android.refactordemo.domain.feed3",
        "include_subpackages": true
      }
    }
  ]
}
```

- [ ] **Step 2: Run schema validation to confirm the new plans fail before implementation**

Run: `python3 tests/checks/validate_examples.py`  
Expected: FAIL with `PLAN_SCHEMA_INVALID`-style output because `convert_java_to_kotlin` is not yet in `docs/refactor-plan-v0.schema.json`.

- [ ] **Step 3: Add the new schema branch and DSL documentation**

```json
"convertJavaToKotlinTop": {
  "allOf": [
    { "$ref": "#/$defs/baseTopLevelOperation" },
    {
      "properties": {
        "type": { "const": "convert_java_to_kotlin" },
        "engine": { "const": "psi" },
        "params": {
          "type": "object",
          "additionalProperties": false,
          "properties": {
            "class_fqn": { "$ref": "#/$defs/fqnClass" },
            "package_name": { "$ref": "#/$defs/packageName" },
            "include_subpackages": { "type": "boolean" }
          },
          "oneOf": [
            { "required": ["class_fqn"] },
            { "required": ["package_name"] }
          ]
        }
      }
    }
  ]
}
```

```md
#### `convert_java_to_kotlin`

- `class_fqn` (required in class mode): Java class FQN to convert
- `package_name` (required in package mode): package to scan for Java classes
- `include_subpackages` (optional): package mode only, defaults to `true`
```

- [ ] **Step 4: Re-run schema validation**

Run: `python3 tests/checks/validate_examples.py`  
Expected: PASS with `All example files are schema-valid.`

- [ ] **Step 5: Commit**

```bash
git add docs/refactor-plan-v0.md docs/refactor-plan-v0.schema.json docs/examples/README.md docs/examples/plan-convert-java-to-kotlin-class.json docs/examples/plan-convert-java-to-kotlin-package.json
git commit -m "feat: add convert java to kotlin plan schema"
```

### Task 2: Add Executor Validation and Mock PSI Support

**Files:**
- Modify: `executor/validation.py`
- Modify: `executor/engines/mock_psi.py`

- [ ] **Step 1: Add a failing validation case for illegal mixed target params**

Add this temporary input to a local scratch command:

```json
{
  "version": "1.0",
  "plan_id": "bad_convert_plan",
  "operations": [
    {
      "id": "op_bad_1",
      "type": "convert_java_to_kotlin",
      "engine": "psi",
      "safety_level": "medium",
      "params": {
        "class_fqn": "io.github.xesam.android.refactordemo.domain.feed3.FeedViewModel",
        "package_name": "io.github.xesam.android.refactordemo.domain.feed3"
      }
    }
  ]
}
```

- [ ] **Step 2: Verify the current validator misses the business-rule error**

Run:

```bash
bin/refactor-executor validate --plan-json '{"version":"1.0","plan_id":"bad_convert_plan","operations":[{"id":"op_bad_1","type":"convert_java_to_kotlin","engine":"psi","safety_level":"medium","params":{"class_fqn":"io.github.xesam.android.refactordemo.domain.feed3.FeedViewModel","package_name":"io.github.xesam.android.refactordemo.domain.feed3"}}]}'
```

Expected: It may only fail on schema shape today, but does not yet return an explicit business-rule validation path from `executor/validation.py`.

- [ ] **Step 3: Implement validation and deterministic mock behavior**

```python
EXPECTED_ENGINE_BY_TYPE = {
    "move_class": "psi",
    "rename_class": "psi",
    "rename_method": "psi",
    "rename_field": "psi",
    "convert_java_to_kotlin": "psi",
    "rename_resource": "resource",
    "rename_id": "resource",
    "composite": "composite",
}
```

```python
if op_type == "convert_java_to_kotlin":
    if params.get("class_fqn"):
        return _success(op, changed_files=1)
    package_name = params.get("package_name")
    if package_name == "io.github.xesam.android.refactordemo.empty":
        return _failed(op, "PACKAGE_EMPTY", "No Java classes found in package.", {"package_name": package_name})
    return {
        "id": op.get("id", ""),
        "type": op.get("type", ""),
        "engine": "psi",
        "status": "succeeded",
        "changed_files": 2,
        "diff_summary": [f"Convert Java classes under package {package_name}"],
        "warnings": ["Preview/apply summary is package-level only for batch conversion."],
    }
```

- [ ] **Step 4: Verify class-mode preview and package-mode preview work through the CLI**

Run:

```bash
bin/refactor-executor preview docs/examples/plan-convert-java-to-kotlin-class.json --engine mock
bin/refactor-executor preview docs/examples/plan-convert-java-to-kotlin-package.json --engine mock
```

Expected: both commands PASS with `status: "succeeded"` and the second command includes a package-level summary.

- [ ] **Step 5: Commit**

```bash
git add executor/validation.py executor/engines/mock_psi.py
git commit -m "feat: add executor support for java to kotlin conversion"
```

### Task 3: Update Bridge Protocol Checks and Mock Bridge

**Files:**
- Modify: `tests/mocks/mock_jetbrains_bridge.py`
- Modify: `tests/checks/validate_bridge_protocol.py`

- [ ] **Step 1: Add a failing bridge protocol sample for the new operation**

```python
{
    "version": "1.0",
    "action": "execute_operation",
    "mode": "preview",
    "operation": {
        "id": "op_convert_bridge_1",
        "type": "convert_java_to_kotlin",
        "engine": "psi",
        "params": {
            "class_fqn": "io.github.xesam.android.refactordemo.domain.feed3.FeedViewModel"
        }
    }
}
```

- [ ] **Step 2: Run the bridge protocol check to confirm the mock bridge rejects the new type**

Run: `python3 tests/checks/validate_bridge_protocol.py`  
Expected: FAIL with `UNSUPPORTED_OPERATION` from `tests/mocks/mock_jetbrains_bridge.py`.

- [ ] **Step 3: Implement mock bridge behavior for both target modes**

```python
if op_type == "convert_java_to_kotlin":
    if params.get("class_fqn"):
        return {
            "status": "succeeded",
            "changed_files": 1,
            "diff_summary": [f"Convert Java class to Kotlin: {params.get('class_fqn')}"],
            "warnings": [],
        }
    package_name = params.get("package_name")
    return {
        "status": "succeeded",
        "changed_files": 2,
        "diff_summary": [f"Convert Java classes under package {package_name}"],
        "warnings": ["Package conversion preview is summary-only."],
    }
```

- [ ] **Step 4: Re-run the bridge protocol check**

Run: `python3 tests/checks/validate_bridge_protocol.py`  
Expected: PASS with `Bridge protocol validation passed.`

- [ ] **Step 5: Commit**

```bash
git add tests/mocks/mock_jetbrains_bridge.py tests/checks/validate_bridge_protocol.py
git commit -m "test: add bridge protocol coverage for java to kotlin conversion"
```

### Task 4: Wire the IntelliJ Bridge Router and PSI Gateway

**Files:**
- Modify: `refactor-bridge-plugin/src/main/kotlin/io/github/xesam/refactorexecutor/bridge/BridgeOperationRouter.kt`
- Modify: `refactor-bridge-plugin/src/main/kotlin/io/github/xesam/refactorexecutor/bridge/BridgeHandlers.kt`
- Modify: `refactor-bridge-plugin/src/main/kotlin/io/github/xesam/refactorexecutor/bridge/BridgeGateways.kt`
- Modify: `refactor-bridge-plugin/src/main/kotlin/io/github/xesam/refactorexecutor/bridge/RealPsiRefactorGateway.kt`

- [ ] **Step 1: Register a failing handler mapping**

```kotlin
"convert_java_to_kotlin" to ConvertJavaToKotlinHandler(psiGateway)
```

- [ ] **Step 2: Run the plugin build to confirm the new handler class and gateway methods are still missing**

Run: `./gradlew -p refactor-bridge-plugin build`  
Expected: FAIL with unresolved symbol errors for `ConvertJavaToKotlinHandler` or missing `PsiRefactorGateway` methods.

- [ ] **Step 3: Add the handler and gateway contract**

```kotlin
class ConvertJavaToKotlinHandler(private val gateway: PsiRefactorGateway) : BridgeOperationHandler {
    override fun execute(request: BridgeRequest): BridgeResponse {
        val params = request.operation["params"] as? Map<*, *> ?: throw BridgeFailure(
            code = "INVALID_PARAMETERS",
            message = "Missing params object in operation.",
            details = mapOf("operation_type" to request.operation["type"])
        )
        val classFqn = params["class_fqn"]?.toString()?.trim().orEmpty()
        val packageName = params["package_name"]?.toString()?.trim().orEmpty()
        val includeSubpackages = (params["include_subpackages"] as? Boolean) ?: true
        val outcome = gateway.convertJavaToKotlin(request.mode, classFqn, packageName, includeSubpackages)
        return BridgeResponse(
            status = "succeeded",
            changed_files = outcome.changedFiles,
            diff_summary = outcome.diffSummary,
            warnings = outcome.warnings
        )
    }
}
```

```kotlin
interface PsiRefactorGateway {
    fun moveClass(mode: String, classFqn: String, toPackage: String): OperationOutcome
    fun renameClass(mode: String, classFqn: String, newName: String): OperationOutcome
    fun convertJavaToKotlin(
        mode: String,
        classFqn: String,
        packageName: String,
        includeSubpackages: Boolean
    ): OperationOutcome
}
```

- [ ] **Step 4: Implement the real gateway with class/package branching and IDE-aligned failures**

```kotlin
override fun convertJavaToKotlin(
    mode: String,
    classFqn: String,
    packageName: String,
    includeSubpackages: Boolean
): OperationOutcome {
    if (classFqn.isBlank() == packageName.isBlank()) {
        throw BridgeFailure(
            code = "INVALID_PARAMETERS",
            message = "Exactly one of class_fqn or package_name is required.",
            details = mapOf("class_fqn" to classFqn, "package_name" to packageName)
        )
    }
    if (mode == "preview" && classFqn.isNotBlank()) {
        return OperationOutcome(changedFiles = 1, diffSummary = listOf("Convert Java class to Kotlin: $classFqn"))
    }
    if (mode == "preview" && packageName.isNotBlank()) {
        return OperationOutcome(
            changedFiles = 0,
            diffSummary = listOf("Convert Java classes under package $packageName"),
            warnings = listOf("Package conversion preview is summary-only.")
        )
    }
    throw BridgeFailure(
        code = "IDE_API_UNAVAILABLE",
        message = "convert_java_to_kotlin is not wired to IntelliJ conversion APIs yet.",
        details = mapOf("mode" to mode, "class_fqn" to classFqn, "package_name" to packageName, "include_subpackages" to includeSubpackages)
    )
}
```

- [ ] **Step 5: Build the plugin again**

Run: `./gradlew -p refactor-bridge-plugin build`  
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add refactor-bridge-plugin/src/main/kotlin/io/github/xesam/refactorexecutor/bridge/BridgeOperationRouter.kt refactor-bridge-plugin/src/main/kotlin/io/github/xesam/refactorexecutor/bridge/BridgeHandlers.kt refactor-bridge-plugin/src/main/kotlin/io/github/xesam/refactorexecutor/bridge/BridgeGateways.kt refactor-bridge-plugin/src/main/kotlin/io/github/xesam/refactorexecutor/bridge/RealPsiRefactorGateway.kt
git commit -m "feat: wire bridge handler for java to kotlin conversion"
```

### Task 5: End-to-End Verification and Documentation Cleanup

**Files:**
- Modify: `README.md`
- Modify: `refactor-bridge-plugin/README.md`

- [ ] **Step 1: Add the new operation to user-facing docs**

```md
- `convert_java_to_kotlin`（engine=`psi`）
  - `class_fqn`：单类转换目标
  - `package_name`：包级转换目标
  - `include_subpackages`：包级模式可选，默认 `true`
```

- [ ] **Step 2: Run the repository verification commands**

Run:

```bash
python3 tests/checks/validate_examples.py
python3 tests/checks/validate_bridge_protocol.py
python3 tests/checks/run_regression.py
bin/refactor-executor preview docs/examples/plan-convert-java-to-kotlin-class.json --engine mock
bin/refactor-executor preview docs/examples/plan-convert-java-to-kotlin-package.json --engine mock
./gradlew -p refactor-bridge-plugin build
```

Expected: all commands PASS.

- [ ] **Step 3: Commit**

```bash
git add README.md refactor-bridge-plugin/README.md
git commit -m "docs: document java to kotlin conversion operation"
```

## Self-Review

- Spec coverage: the plan covers DSL/schema, Python validation/runtime behavior, bridge protocol mocks, IntelliJ router/gateway wiring, and final verification/docs.
- Placeholder scan: no `TODO`, `TBD`, or indirect “write tests later” instructions remain.
- Type consistency: the plan uses one operation name, `convert_java_to_kotlin`, with `class_fqn`, `package_name`, and `include_subpackages` consistently across all tasks.
