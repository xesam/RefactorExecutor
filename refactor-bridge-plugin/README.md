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
  - `convert_java_to_kotlin`
- Resource 重构：
  - `rename_resource`
  - `rename_id`

`convert_java_to_kotlin` 当前支持两种目标模式：

- `class_fqn`：单个 Java 类
- `package_name`：包级转换
- `include_subpackages`：仅 `package_name` 模式有效，默认 `true`

当前实现状态：

- bridge 请求校验与路由：已支持
- IntelliJ bridge `preview`：已支持
- IntelliJ bridge `apply`：通过 Kotlin 插件 `Kotlin.JavaToKotlin` action 驱动（`plugin.xml` 已将 `org.jetbrains.kotlin` 声明为可选依赖）。需 IDE 已启用 Kotlin 插件；未安装/禁用或转换未生成 `.kt` 文件时返回 `IDE_API_UNAVAILABLE`。`move_class`/`rename_class` 的 apply 通过 `BulkFileListener` 采集真实变更文件数（`changed_files`），而非固定常量。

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

Java-to-Kotlin 转换可使用以下示例计划做 daemon bridge 预览：

```bash
bin/refactor-executor preview docs/examples/plan-convert-java-to-kotlin-class.json --engine jetbrains --endpoint 127.0.0.1:17321
bin/refactor-executor preview docs/examples/plan-convert-java-to-kotlin-package.json --engine jetbrains --endpoint 127.0.0.1:17321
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
