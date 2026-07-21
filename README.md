# RefactorExecutor

RefactorExecutor 是一套把 **LLM 的重构决策能力** 与 **Android Studio/IntelliJ 的语义重构能力**连接起来的执行系统。

它的核心目标很明确：  
让大模型“决定改什么”，让 IDE “安全执行怎么改”。

---

## 为什么做这个项目

在大型 Android 项目（Java/Kotlin/XML 混编）里，以下操作非常高频且高风险：

- `move_class`
- `rename_class`
- `rename_resource`（layout/drawable/string）
- `rename_id`

如果只做文本替换，极容易漏改引用、破坏编译。  
RefactorExecutor 通过 Refactor Plan DSL + IDE Bridge，把这些操作落到 IDE 语义层执行，显著降低改坏概率。

---

## 作用边界（非常重要）

本项目只做 **语义重构执行**，不做工程编排。

### 本项目负责

- 解析 Refactor Plan
- 按顺序执行语义重构（preview/apply）
- 返回结构化结果（每个 operation 的状态、错误、变更概览）

### 外部流程负责

- Git commit / rollback
- Gradle build / test 触发
- 批次编排、审批、重试策略

---

## 仓库结构

- `executor/`：Refactor Plan 执行器 CLI 与运行时
- `refactor-bridge-plugin/`：Android Studio / IntelliJ 插件（Bridge Daemon）
- `docs/refactor-plan-v0.md`：DSL 规范
- `docs/refactor-plan-v0.schema.json`：Plan Schema
- `docs/executor-contract-v0.md`：执行接口约定
- `docs/executor-result-v0.schema.json`：结果 Schema
- `docs/examples/`：示例计划与示例结果
- `tools/`：工程化工具脚本（插件构建/安装、pipeline 入口、版本 bump）
- `tests/checks/`：验证与回归脚本（schema、协议、endpoint、sandbox composite）
- `tests/mocks/`：mock bridge / 测试替身
- `android-refactor-sandbox/`：本地验证工程

---

## 运行依赖

最小依赖（执行 `validate/preview/apply`）：

- Python `3.10+`（建议 `3.11+`）
- Python 包：`jsonschema`

插件构建/安装依赖（执行 `tools/build_and_install_plugin.sh`）：

- JDK `17+`
- Gradle（优先使用项目自带 wrapper：`refactor-bridge-plugin/gradlew`）
- Android Studio / IntelliJ（用于加载 `refactor-bridge-plugin`）

IDE 自动重启与一键验证依赖（执行 `tools/update_plugin_and_verify.sh`）：

- macOS（脚本使用 `osascript` + `open -a`）
- `nc`（netcat，用于本地端口 smoke check）

推荐一次性安装：

```bash
python3 -m pip install --upgrade jsonschema
```

环境自检：

```bash
bin/refactor-executor doctor
```

---

## 当前支持的操作（v0）

- PSI：
  - `move_class`
  - `rename_class`
  - `convert_java_to_kotlin`
- Resource：
  - `rename_resource`（layout / drawable / string）
  - `rename_id`
- Composite：
  - `composite`（顺序执行与失败传播）

## 已支持的 Refactor Plan（v0）

Refactor Plan 使用 JSON，基础结构如下：

```json
{
  "version": "1.0",
  "plan_id": "plan_demo",
  "project": "android-refactor-sandbox",
  "operations": []
}
```

`operations` 内已支持的类型与关键参数：

- `move_class`（engine=`psi`）
  - `class_fqn`：源类全限定名
  - `to_package`：目标包名
- `rename_class`（engine=`psi`）
  - `class_fqn`：目标类全限定名
  - `new_name`：新类名
- `convert_java_to_kotlin`（engine=`psi`）
  - `class_fqn`：单类转换目标
  - `package_name`：包级转换目标
  - `include_subpackages`：仅包级模式可用；控制是否包含子包，默认 `true`
  - 当前状态：Plan DSL、校验、mock executor、bridge 路由、preview 与真实 IntelliJ bridge 的 apply 均已支持。apply 通过 Kotlin 插件的 "Convert Java to Kotlin" action（action id `Kotlin.JavaToKotlin`）驱动，需 IDE 已安装/启用 Kotlin 插件（已在 `plugin.xml` 声明为可选依赖 `org.jetbrains.kotlin`）；未安装时 apply 返回 `IDE_API_UNAVAILABLE`。注意：该 action 可能在 IDE 内弹交互确认框，更适合交互式 IDE（而非完全 headless）下经 daemon 触发。
- `rename_resource`（engine=`resource`）
  - `resource_type`：`layout` / `drawable` / `string`
  - `old_name`：旧资源名
  - `new_name`：新资源名
- `rename_id`（engine=`resource`）
  - `old_name`：旧 id 名
  - `new_name`：新 id 名
- `composite`（engine=`composite`）
  - `children`：子操作列表（顺序执行）

完整字段约束与 schema 请看：`docs/refactor-plan-v0.md`、`docs/refactor-plan-v0.schema.json`。

---

## 快速开始

### 0) 统一 CLI 入口（推荐 AI 调用）

```bash
bin/refactor-executor doctor
bin/refactor-executor validate docs/examples/plan-sandbox-phase1.json
bin/refactor-executor preview docs/examples/plan-sandbox-phase1.json --engine jetbrains --endpoint 127.0.0.1:17321
```

支持 3 种 Plan 输入方式（AI 友好）：

- 文件路径：`<plan.json>`
- 内联 JSON：`--plan-json '<json>'`
- 标准输入：`--stdin`

#### A. 文件路径输入（推荐）

```bash
bin/refactor-executor validate docs/examples/plan-success-home-feed.json
bin/refactor-executor preview docs/examples/plan-success-home-feed.json --engine mock
bin/refactor-executor apply docs/examples/plan-success-home-feed.json --engine mock

bin/refactor-executor preview docs/examples/plan-convert-java-to-kotlin-class.json --engine mock
bin/refactor-executor preview docs/examples/plan-convert-java-to-kotlin-package.json --engine mock
```

`convert_java_to_kotlin` 当前有两种目标模式：

- `class_fqn`：转换单个 Java 类
- `package_name`：转换一个包下的 Java 类
- `include_subpackages`：仅 `package_name` 模式有效，用于控制是否包含子包，默认 `true`

当前实现状态与命令行为保持一致：

- `validate`：支持
- `preview --engine mock`：支持 class/package 两种模式
- JetBrains bridge `preview`：支持路由与预览摘要
- JetBrains bridge `apply`：通过 Kotlin 插件 `Kotlin.JavaToKotlin` action 驱动，需 IDE 已启用 Kotlin 插件（可选依赖）；未启用或转换未生成 `.kt` 文件时返回 `IDE_API_UNAVAILABLE`

#### B. 内联 JSON 输入（`--plan-json`）

```bash
bin/refactor-executor validate --plan-json '{"version":"1.0","plan_id":"demo_inline","project":"demo","operations":[{"id":"op1","type":"rename_class","engine":"psi","module":"app","safety_level":"safe","params":{"class_fqn":"com.example.Foo","new_name":"Bar"}}]}'

bin/refactor-executor preview --plan-json '{"version":"1.0","plan_id":"demo_inline","project":"demo","operations":[{"id":"op1","type":"rename_class","engine":"psi","module":"app","safety_level":"safe","params":{"class_fqn":"com.example.Foo","new_name":"Bar"}}]}' --engine mock
```

#### C. 标准输入（`--stdin`）

```bash
cat docs/examples/plan-success-home-feed.json | bin/refactor-executor validate --stdin
cat docs/examples/plan-success-home-feed.json | bin/refactor-executor preview --stdin --engine mock
cat docs/examples/plan-success-home-feed.json | bin/refactor-executor apply --stdin --engine mock
```

### 1) 校验示例计划

```bash
python3 tests/checks/validate_examples.py
```

### 2) 本地预览执行（mock）

```bash
python3 executor/cli.py docs/examples/plan-success-home-feed.json --mode preview
```

### 3) IDE Daemon 模式（真实语义重构）

先在 Android Studio 安装并启动插件，然后执行：

```bash
python3 executor/cli.py docs/examples/plan-sandbox-phase1.json \
  --mode preview \
  --psi-adapter jetbrains \
  --resource-adapter jetbrains \
  --jetbrains-endpoint-host 127.0.0.1 \
  --jetbrains-endpoint-port 17321
```

---

## 插件更新与验证（推荐）

避免手动反复 “Install from Disk”，直接用：

```bash
tools/update_plugin_and_verify.sh
```

这个脚本会自动：

1. bump 插件版本并构建
2. 安装到 Android Studio 插件目录
3. 重启 IDE
4. 做 daemon smoke 校验
5. 做 executor endpoint E2E 校验

如需额外执行 sandbox composite 闭环验证（preview/apply/build/recover/build）：

```bash
tools/update_plugin_and_verify.sh --skip-build-install --with-sandbox-composite
```

统一 CLI 等价命令：

```bash
bin/refactor-executor plugin verify --skip-build-install --with-sandbox-composite
```

---

## 典型执行流程（生产实践）

1. LLM 生成 Refactor Plan（JSON）
2. 人工 review plan
3. `preview` 执行确认风险
4. `apply` 执行语义重构
5. 外部流程执行 build/test
6. 外部流程执行 Git 提交或回滚

---

## Skill 介绍与使用

项目内置标准 Skill：`skills/refactor-executor-skill/SKILL.md`。  
它面向 AI Agent，目标是把 RefactorExecutor 的执行流程固化为可重复、可审计的操作规范。

### Skill 能做什么

- 固定执行顺序：`doctor -> validate -> preview -> apply`
- 强制计划输入规则：`<plan>` / `--plan-json` / `--stdin` 三选一
- 统一错误处理建议（如 `PLAN_INVALID`、`IDE_API_UNAVAILABLE`、`EXECUTION_FAILED`）
- 约束高风险动作：`apply` 需要明确确认后再执行

### Skill 推荐调用命令

```bash
bin/refactor-executor doctor
bin/refactor-executor validate docs/examples/plan-sandbox-phase1.json
bin/refactor-executor preview docs/examples/plan-sandbox-phase1.json --engine jetbrains --endpoint 127.0.0.1:17321
bin/refactor-executor apply docs/examples/plan-sandbox-phase1.json --engine jetbrains --endpoint 127.0.0.1:17321
```

### Skill 输入示例（AI 友好）

文件输入：

```bash
bin/refactor-executor validate docs/examples/plan-success-home-feed.json
```

内联 JSON：

```bash
bin/refactor-executor validate --plan-json '{"version":"1.0","plan_id":"demo_inline","project":"demo","operations":[]}'
```

stdin：

```bash
cat docs/examples/plan-success-home-feed.json | bin/refactor-executor preview --stdin --engine mock
```

### Skill 文件位置

- `skills/refactor-executor-skill/SKILL.md`

---

## 相关文档

- DSL：`docs/refactor-plan-v0.md`
- Executor Contract：`docs/executor-contract-v0.md`
- Bridge Protocol：`docs/jetbrains-bridge-protocol-v0.md`
- Orchestration 指南：`docs/orchestration-guide-v0.md`
- Integration Runbook：`docs/integration-runbook-v0.md`
- 标准 Skill：`skills/refactor-executor-skill/SKILL.md`
