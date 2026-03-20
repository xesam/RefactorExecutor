# Refactor Executor IDE Bridge Plugin

IDE 侧插件，负责把 Refactor Plan 的单个操作映射到 Android Studio / IntelliJ 的语义重构能力。

## 能力概览

- Bridge 入口
  - `BridgeCliMain`（stdin/stdout）
  - `BridgeDaemonService`（TCP endpoint，默认 `17321`）
- 操作路由：`BridgeOperationRouter`
- PSI 重构：
  - `move_class`
  - `rename_class`
- Resource 重构：
  - `rename_resource`
  - `rename_id`

## IDE 动作

- `Refactor Executor: Start Bridge Daemon`
- `Refactor Executor: Bridge Daemon Status`
- `Refactor Executor: Stop Bridge Daemon`
- `Refactor Executor: Bridge Ping`
- `Refactor Executor: Run Bridge Request`

## 本地执行

### Bridge CLI

```bash
./gradlew -p refactor-bridge-plugin runBridgeCli
```

### Daemon endpoint（推荐）

```bash
python3 executor/cli.py docs/examples/plan-sandbox-phase1.json \
  --mode preview \
  --psi-adapter jetbrains \
  --resource-adapter jetbrains \
  --jetbrains-endpoint-host 127.0.0.1 \
  --jetbrains-endpoint-port 17321
```

## 插件更新与验证

### 构建并安装

```bash
tools/build_and_install_plugin.sh
```

### 一键闭环（构建/安装 + 重启 + 验证）

```bash
tools/update_plugin_and_verify.sh
```

- 默认包含 executor endpoint E2E 校验
- 如只需要 daemon smoke，可加：`--without-executor`

