# Refactor Plan v0（语义重构 DSL）

## 1. 目标与边界

Refactor Plan v0 只描述 **IDE 可执行的语义重构操作**，不描述工程流程编排。

不属于本 DSL 的内容：

* Git commit / rollback
* Gradle build / test 触发
* 批次调度、审批、重试策略

这些能力由外部 Orchestrator（脚本、CI、人工流程）负责。

配套文档：

* JSON Schema：`docs/refactor-plan-v0.schema.json`
* 执行接口约定：`docs/executor-contract-v0.md`
* 执行结果 Schema：`docs/executor-result-v0.schema.json`
* 示例计划：`docs/examples/README.md`
* 集成回归手册：`docs/integration-runbook-v0.md`
* 编排接入指南：`docs/orchestration-guide-v0.md`
* 项目总览与使用：`README.md`

---

## 2. 文档结构

Refactor Plan 使用 JSON 表达，顶层结构如下：

```json
{
  "version": "1.0",
  "plan_id": "plan_home_feed_phase1",
  "project": "app",
  "operations": []
}
```

字段说明：

* `version`: DSL 版本，v0 固定为 `1.0`
* `plan_id`: 计划唯一标识
* `project`: 可读的项目标识（可选）
* `operations`: 语义重构操作列表，按顺序执行

---

## 3. 通用操作模型

每个 `operation` 共享以下字段：

```json
{
  "id": "op_001",
  "type": "move_class",
  "engine": "psi",
  "module": "feature_home",
  "safety_level": "safe",
  "params": {}
}
```

字段说明：

* `id`: 操作唯一标识（在同一 plan 内唯一）
* `type`: 操作类型
* `engine`: `psi | resource | composite`
* `module`: 目标模块（可选，跨模块时建议必填）
* `safety_level`: `safe | medium | high`
* `params`: 各操作的参数体

执行器约束：

* 按 `operations` 顺序执行
* 任一操作失败时，终止后续操作并返回失败详情
* 输出每个操作的 `status` 与 `diff_summary`

---

## 4. 支持的操作类型（v0）

### 4.1 PSI（代码语义重构）

#### `move_class`

```json
{
  "id": "op_move_1",
  "type": "move_class",
  "engine": "psi",
  "module": "feature_home",
  "safety_level": "safe",
  "params": {
    "class_fqn": "com.example.home.feed.FeedViewModel",
    "to_package": "com.example.home.domain.feed"
  }
}
```

参数：

* `class_fqn` (required): 源类全限定名
* `to_package` (required): 目标包名

---

#### `rename_class`

```json
{
  "id": "op_rename_class_1",
  "type": "rename_class",
  "engine": "psi",
  "safety_level": "safe",
  "params": {
    "class_fqn": "com.example.home.feed.FeedRepositoryImpl",
    "new_name": "HomeFeedRepository"
  }
}
```

参数：

* `class_fqn` (required): 源类全限定名
* `new_name` (required): 新类名（不含包名）

---

#### `rename_method`

```json
{
  "id": "op_rename_method_1",
  "type": "rename_method",
  "engine": "psi",
  "safety_level": "medium",
  "params": {
    "owner_class_fqn": "com.example.home.feed.HomeFeedRepository",
    "method_name": "loadData",
    "new_name": "loadFeed",
    "signature": "(int,java.lang.String)"
  }
}
```

参数：

* `owner_class_fqn` (required): 所属类全限定名
* `method_name` (required): 旧方法名
* `new_name` (required): 新方法名
* `signature` (optional): 方法签名，用于重载消歧

实现状态：Plan DSL、校验与 mock executor 已支持（用于演示重载消歧失败等流程，见 `docs/examples/plan-composite-failure-ambiguous-method.json`）；真实 IntelliJ bridge 尚未接入处理器，经 bridge 执行时返回 `UNSUPPORTED_OPERATION`。

---

#### `rename_field`

```json
{
  "id": "op_rename_field_1",
  "type": "rename_field",
  "engine": "psi",
  "safety_level": "medium",
  "params": {
    "owner_class_fqn": "com.example.home.feed.HomeFeedRepository",
    "field_name": "mApi",
    "new_name": "api"
  }
}
```

参数：

* `owner_class_fqn` (required): 所属类全限定名
* `field_name` (required): 旧字段名
* `new_name` (required): 新字段名

实现状态：与 `rename_method` 相同——Plan DSL、校验与 mock executor 已支持；真实 IntelliJ bridge 尚未接入处理器，经 bridge 执行时返回 `UNSUPPORTED_OPERATION`。

---

#### `convert_java_to_kotlin`

```json
{
  "id": "op_convert_class_1",
  "type": "convert_java_to_kotlin",
  "engine": "psi",
  "module": "app",
  "safety_level": "medium",
  "params": {
    "class_fqn": "com.example.home.feed.FeedViewModel"
  }
}
```

参数：

* `class_fqn` (required in class mode): Java class FQN to convert
* `package_name` (required in package mode): package to scan for Java classes
* `include_subpackages` (optional): package mode only; controls whether subpackages are included, defaults to `true`

实现状态：Plan DSL、校验、mock executor、bridge 路由、preview 与真实 IntelliJ bridge 的 apply 均已支持。apply 通过 Kotlin 插件的 `Kotlin.JavaToKotlin` action 驱动（`plugin.xml` 已将 `org.jetbrains.kotlin` 声明为可选依赖）；Kotlin 插件未安装/禁用时 apply 返回 `IDE_API_UNAVAILABLE`，转换未生成 `.kt` 文件时亦同。该 action 可能在 IDE 内弹交互确认框，适合交互式 IDE 下经 daemon 触发。

---

### 4.2 Resource（资源语义重构）

#### `rename_resource`

```json
{
  "id": "op_rename_res_1",
  "type": "rename_resource",
  "engine": "resource",
  "module": "feature_home",
  "safety_level": "safe",
  "params": {
    "resource_type": "layout",
    "old_name": "fragment_feed",
    "new_name": "fragment_home_feed"
  }
}
```

参数：

* `resource_type` (required): `layout | drawable | string`
* `old_name` (required): 旧资源名（不含前缀）
* `new_name` (required): 新资源名（不含前缀）

---

#### `rename_id`

```json
{
  "id": "op_rename_id_1",
  "type": "rename_id",
  "engine": "resource",
  "module": "feature_home",
  "safety_level": "medium",
  "params": {
    "old_name": "tv_title",
    "new_name": "tv_feed_title"
  }
}
```

参数：

* `old_name` (required): 旧 id 名（不含 `@id/`）
* `new_name` (required): 新 id 名（不含 `@id/`）

---

### 4.3 Composite（复合语义重构）

#### `composite`

用于把多个语义重构组织为一个逻辑步骤，执行器仍按内部顺序执行。

```json
{
  "id": "op_group_1",
  "type": "composite",
  "engine": "composite",
  "safety_level": "medium",
  "params": {
    "name": "feed_domain_cleanup",
    "operations": [
      {
        "type": "move_class",
        "engine": "psi",
        "params": {
          "class_fqn": "com.example.home.feed.FeedViewModel",
          "to_package": "com.example.home.domain.feed"
        }
      },
      {
        "type": "rename_class",
        "engine": "psi",
        "params": {
          "class_fqn": "com.example.home.feed.FeedRepositoryImpl",
          "new_name": "HomeFeedRepository"
        }
      }
    ]
  }
}
```

参数：

* `name` (required): 复合操作名
* `operations` (required): 子操作列表（不允许再嵌套 `composite`）

---

## 5. 校验规则（v0）

Plan 级：

* `version` 必须为 `1.0`
* `operations` 非空
* `operation.id` 在 plan 内唯一

操作级：

* `type` 与 `engine` 必须匹配
* 重命名目标名必须符合 Java/Kotlin/Android 标识符规范
* 对于重载方法，`rename_method` 建议提供 `signature`

执行级：

* 失败即停止（fail-fast）
* 返回结构化错误：`operation_id`、`error_code`、`message`
* 输出每步变更摘要，便于外部流程做审计与展示

---

## 6. v0 非目标

以下操作不进入 v0：

* `move_resource_directory`
* `rename_theme` / `rename_style`（可在后续版本加入）
* 任何 Git / CI / Build 相关原子操作

---

## 7. 最小可用示例（MVP）

```json
{
  "version": "1.0",
  "plan_id": "plan_home_refactor_mvp",
  "project": "app",
  "operations": [
    {
      "id": "op1",
      "type": "move_class",
      "engine": "psi",
      "module": "feature_home",
      "safety_level": "safe",
      "params": {
        "class_fqn": "com.example.home.feed.FeedViewModel",
        "to_package": "com.example.home.domain.feed"
      }
    },
    {
      "id": "op2",
      "type": "rename_class",
      "engine": "psi",
      "module": "feature_home",
      "safety_level": "safe",
      "params": {
        "class_fqn": "com.example.home.feed.FeedRepositoryImpl",
        "new_name": "HomeFeedRepository"
      }
    },
    {
      "id": "op3",
      "type": "rename_resource",
      "engine": "resource",
      "module": "feature_home",
      "safety_level": "safe",
      "params": {
        "resource_type": "layout",
        "old_name": "fragment_feed",
        "new_name": "fragment_home_feed"
      }
    },
    {
      "id": "op4",
      "type": "rename_id",
      "engine": "resource",
      "module": "feature_home",
      "safety_level": "medium",
      "params": {
        "old_name": "tv_title",
        "new_name": "tv_feed_title"
      }
    }
  ]
}
```
