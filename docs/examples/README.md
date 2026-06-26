# Refactor Plan Examples

These plans are schema-valid examples for v0 first, and they are also used as inputs for manual testing and integration for the referenced operation types that are currently implemented.

## Files

- `plan-success-home-feed.json`
  - Expected executor outcome: `status=succeeded`
- `plan-conflict-target-exists.json`
  - Expected executor outcome: `status=failed`
  - Typical error code: `TARGET_ALREADY_EXISTS`
- `plan-composite-failure-ambiguous-method.json`
  - Expected executor outcome: `status=failed`
  - Typical error code: `SYMBOL_AMBIGUOUS`
  - Notes: the `rename_method` operation intentionally omits `signature` to simulate overloaded method ambiguity.
- `plan-convert-java-to-kotlin-class.json`
  - Target project: `android-refactor-sandbox`
  - Schema-valid PSI class conversion example using `class_fqn`
  - Executor validation, mock preview, and bridge preview support are implemented for `convert_java_to_kotlin`
- `plan-convert-java-to-kotlin-package.json`
  - Target project: `android-refactor-sandbox`
  - Schema-valid PSI package conversion example using `package_name` + `include_subpackages`
  - `include_subpackages` defaults to `true`
  - Executor validation, mock preview, and bridge preview support are implemented for `convert_java_to_kotlin`
- `plan-sandbox-phase1.json`
  - Target project: `android-refactor-sandbox`
  - Contains the 4 core operations (`move_class`, `rename_class`, `rename_resource`, `rename_id`)
- `plan-sandbox-composite-phase.json`
  - Target project: `android-refactor-sandbox`
  - Composite operation containing `rename_resource` + `rename_id`
- `plan-sandbox-composite-recover.json`
  - Recover plan for composite sandbox phase

## Result samples

- `result-success-home-feed.preview.json`
  - Sample output for success in `mode=preview`
- `result-conflict-target-exists.apply.json`
  - Sample output for fail-fast conflict in `mode=apply`
- `result-composite-failure-ambiguous-method.preview.json`
  - Sample output for composite child failure in `mode=preview`

## Suggested validation steps

1. Run one-shot validation script:
   - `python3 tests/checks/validate_examples.py`
2. Execute with `mode=preview`:
   - `python3 executor/cli.py docs/examples/plan-success-home-feed.json --mode preview`
3. Validate executor output against `docs/executor-result-v0.schema.json`.
4. Execute with `mode=apply` on a safe branch/sandbox project:
   - `python3 executor/cli.py docs/examples/plan-success-home-feed.json --mode apply --output /tmp/result-apply.json`
5. Optional: run via JetBrains bridge adapter (mocked locally):
   - `python3 executor/cli.py docs/examples/plan-success-home-feed.json --mode preview --psi-adapter jetbrains --resource-adapter jetbrains --jetbrains-bridge-cmd "python3 tests/mocks/mock_jetbrains_bridge.py"`

## Notes

- Conflict/failure scenarios are business-level expectations. Schema validation still passes.
- Build/Git steps are intentionally excluded and should be handled by external orchestrator.
