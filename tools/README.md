# tools

`tools/` 放置工程化工具脚本（非测试本体），用于统一插件交付与流水线执行：

- `build_and_install_plugin.sh`：构建并安装插件到 Android Studio 插件目录。
- `update_plugin_and_verify.sh`：一键完成构建安装、重启 IDE、bridge/endpoint 验证（可选 composite）。
- `run_pipeline.py`：preview/apply/build 的示例编排入口。
- `bump_plugin_version.py`：插件版本号管理。
- `install_plugin_to_as.sh`、`restart_and_verify_bridge.sh`：插件安装与 daemon smoke 辅助脚本。

示例：

```bash
tools/build_and_install_plugin.sh
tools/update_plugin_and_verify.sh --skip-build-install --with-sandbox-composite
python3 tools/run_pipeline.py docs/examples/plan-success-home-feed.json --output-dir out
```
