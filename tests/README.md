# tests

测试与验证脚本统一放在 `tests/`，按职责分层：

- `tests/checks/`：可直接执行的校验/回归脚本（例如示例校验、协议校验、endpoint 验证、sandbox composite 闭环）。
- `tests/mocks/`：测试替身与 mock 服务（例如 mock JetBrains bridge）。

常用命令：

```bash
python3 tests/checks/validate_examples.py
python3 tests/checks/validate_bridge_protocol.py
python3 tests/checks/run_regression.py
tests/checks/verify_executor_endpoint.sh
tests/checks/verify_sandbox_composite.sh
```
