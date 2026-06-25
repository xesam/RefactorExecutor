# Convert Java To Kotlin Design

## Summary

Add a new PSI operation, `convert_java_to_kotlin`, to Refactor Plan v0. The operation exposes the IDE's native Java-to-Kotlin conversion through the existing `validate -> preview -> apply` flow.

V1 supports two target forms only:

- single class via `params.class_fqn`
- whole package via `params.package_name`

The operation must align with current DSL style: flattened `params`, semantic identifiers, and no file-path-first targeting.

## Goals

- Keep behavior aligned with JetBrains IDE conversion capability
- Reuse current executor, bridge, result, and composite flow
- Support both precise and batch conversion without introducing a parallel CLI-only path

## Non-Goals

- No post-conversion cleanup, formatting, or warning fixing
- No module-wide or file-path-based targeting in V1
- No promise of exact text diff output in preview mode

## DSL Shape

```json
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
```

```json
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
```

Rules:

- `engine` must be `psi`
- exactly one of `class_fqn` or `package_name` must be present
- `include_subpackages` is valid only with `package_name` and defaults to `true`

## Execution Semantics

### Preview

For `class_fqn`:

- verify the target exists
- verify the target is Java and convertible
- return high-level summary only, such as `Convert Java class to Kotlin: <class>`

For `package_name`:

- enumerate convertible Java classes under the package
- return target count, target list, and warnings when relevant
- return summary only, such as `Convert 12 Java classes under package <package>`

Preview does not require exact diff summaries for generated Kotlin text.

### Apply

For `class_fqn`:

- call the IDE native conversion
- return normal succeeded or failed operation result

For `package_name`:

- enumerate Java classes in stable order
- convert sequentially
- stop at first failure
- if any previous class succeeded before a failure, return `PARTIAL_CONVERSION_FAILED`

Batch-specific details should be attached through existing warning or error detail fields rather than a brand-new result shape.

## Error Model

Primary errors:

- `TARGET_NOT_FOUND`
- `TARGET_NOT_JAVA`
- `TARGET_ALREADY_KOTLIN`
- `PACKAGE_EMPTY`
- `CONVERSION_FAILED`
- `PARTIAL_CONVERSION_FAILED`
- `IDE_API_UNAVAILABLE`

## Required Changes

### Documentation and Schema

- update `docs/refactor-plan-v0.md`
- update `docs/refactor-plan-v0.schema.json`
- add example plans and results under `docs/examples/`

### Python Executor

- add `convert_java_to_kotlin: psi` in `executor/validation.py`
- add validation for:
  - mutually exclusive `class_fqn` and `package_name`
  - required presence of one target selector
  - `include_subpackages` allowed only for package mode
- add mock PSI behavior for the new operation
- pass the operation through the JetBrains PSI engine unchanged

### IDE Bridge Plugin

- register a new handler in `BridgeOperationRouter`
- add gateway support for native Java-to-Kotlin conversion
- implement package enumeration, stable ordering, and stop-on-first-error behavior
- map IDE failures to the new operation error codes

## Testing

Add coverage for:

- schema-valid single-class plan
- schema-valid package plan
- invalid plan with both `class_fqn` and `package_name`
- invalid plan with neither target selector
- mock preview success for class mode
- mock preview success for package mode
- apply failure for `TARGET_ALREADY_KOTLIN`
- package apply partial failure producing `PARTIAL_CONVERSION_FAILED`

## Rollout Notes

This operation should be documented as IDE-behavior-dependent. Results may vary slightly by supported Android Studio or IntelliJ platform version, but the executor contract and error surface should remain stable.
