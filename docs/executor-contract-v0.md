# Executor Contract v0

## 1. 目的

定义 Refactor Executor 的输入/输出契约，保证：

* 上游（AI/人工）可以稳定提交 Refactor Plan
* 下游（脚本/CI/人工流程）可以稳定消费执行结果
* 语义重构与工程编排（Git/Build）边界清晰

配套 schema：

* `docs/executor-result-v0.schema.json`
* JetBrains PSI bridge protocol: `docs/jetbrains-bridge-protocol-v0.md`

---

## 2. 范围与非范围

本契约只覆盖：

* Plan 校验
* Preview（预览）执行
* Apply（落地）执行
* 结构化结果与错误输出

不覆盖：

* Git commit / rollback
* `./gradlew build` / test 调用
* 批次策略、审批策略、重试策略

---

## 3. 执行入口

推荐统一入口（可由 CLI、IDE 插件或服务实现）：

```text
execute(plan, options) -> result
```

### 3.1 输入模型

`plan`:

* 符合 `docs/refactor-plan-v0.schema.json`

`options`:

```json
{
  "mode": "preview",
  "stop_on_error": true,
  "max_operations": 100,
  "psi_adapter": "mock"
}
```

字段说明：

* `mode` (required): `preview | apply`
* `stop_on_error` (optional, default `true`): 是否失败即停
* `max_operations` (optional): 安全保护阈值，超过则拒绝执行
* `psi_adapter` (optional, default `mock`): `mock | jetbrains`
* `resource_adapter` (optional, default `mock`): `mock | jetbrains`
* `jetbrains_bridge_cmd` (optional): 当 `psi_adapter=jetbrains` 时，子进程 bridge 命令
* `jetbrains_timeout_ms` (optional, default `5000`): 单次 bridge 调用超时
* `jetbrains_endpoint_host` (optional): IDE daemon host；设置后优先走 socket endpoint
* `jetbrains_endpoint_port` (optional): IDE daemon port；设置后优先走 socket endpoint

---

## 4. 返回模型

顶层返回：

```json
{
  "plan_id": "plan_home_refactor_mvp",
  "mode": "preview",
  "status": "failed",
  "started_at": "2026-03-18T10:00:00Z",
  "finished_at": "2026-03-18T10:00:02Z",
  "summary": {
    "total": 4,
    "succeeded": 2,
    "failed": 1,
    "skipped": 1
  },
  "operations": [],
  "errors": []
}
```

字段说明：

* `status`: `succeeded | partial_failed | failed | rejected`
  * `rejected`: 入参校验失败，未进入执行
  * `failed`: 执行中失败且停止（典型 fail-fast）
  * `partial_failed`: 允许继续时出现部分失败
* `summary`: 聚合统计
* `operations`: 每步结果（见下）
* `errors`: 顶层错误（校验错误、系统级错误）

---

## 5. 单操作结果模型

`operations[]` 每个元素：

```json
{
  "id": "op2",
  "type": "rename_class",
  "engine": "psi",
  "status": "succeeded",
  "changed_files": 5,
  "diff_summary": [
    "src/main/java/com/example/home/feed/HomeFeedRepository.kt",
    "src/main/java/com/example/home/ui/HomeFragment.kt"
  ],
  "warnings": []
}
```

字段说明：

* `status`: `succeeded | failed | skipped`
* `changed_files`: 变更文件数量（preview 为预计值，apply 为实际值）
* `diff_summary`: 变更文件路径列表（可截断）
* `warnings`: 非阻塞提示（例如“存在反射调用，可能未覆盖”）
* `children` (optional): 仅 `composite` 使用，记录子操作结果

失败示例：

```json
{
  "id": "op3",
  "type": "rename_method",
  "engine": "psi",
  "status": "failed",
  "error": {
    "code": "SYMBOL_AMBIGUOUS",
    "message": "Method overload is ambiguous; signature is required.",
    "details": {
      "owner_class_fqn": "com.example.home.feed.HomeFeedRepository",
      "method_name": "loadData"
    }
  }
}
```

---

## 6. 错误码约定（v0）

### 6.1 校验类

* `PLAN_SCHEMA_INVALID`：Plan 不符合 JSON Schema
* `PLAN_TOO_LARGE`：超过 `max_operations` 阈值
* `PLAN_DUPLICATE_OPERATION_ID`：同一 plan 内 `id` 冲突

### 6.2 解析类

* `UNSUPPORTED_OPERATION`：当前执行器不支持该操作
* `ENGINE_MISMATCH`：`type` 与 `engine` 不匹配
* `INVALID_PARAMETERS`：参数缺失或格式非法

### 6.3 语义执行类

* `SYMBOL_NOT_FOUND`：类/方法/字段不存在
* `SYMBOL_AMBIGUOUS`：重载或解析冲突
* `TARGET_ALREADY_EXISTS`：目标名称已存在
* `RESOURCE_NOT_FOUND`：资源不存在
* `REFACTOR_CONFLICT`：IDE 返回重构冲突

### 6.4 系统类

* `EXECUTOR_INTERNAL_ERROR`：执行器内部异常
* `IDE_API_UNAVAILABLE`：IDE API 不可用
* `TIMEOUT`：执行超时

---

## 7. 行为约束

* 默认 `stop_on_error=true`，采用 fail-fast
* `preview` 不落盘，只返回预计变更
* `apply` 必须返回实际变更摘要
* `composite` 子操作按顺序执行；任一子操作失败时该 `composite` 记为失败
* `composite` 内部不允许嵌套 `composite`（由 schema 保证）

---

## 8. 外部协作建议（非契约）

外部 Orchestrator 推荐流程：

1. 校验 plan（schema）
2. `mode=preview` 执行并人工确认
3. `mode=apply` 执行
4. 外部触发 `./gradlew build`
5. 外部执行 Git commit / rollback

该流程仅为建议，不属于 Executor 契约本身。

---

## 9. 联调样例

可直接使用以下计划进行联调：

* `docs/examples/plan-success-home-feed.json`
* `docs/examples/plan-conflict-target-exists.json`
* `docs/examples/plan-composite-failure-ambiguous-method.json`

对应结果样例：

* `docs/examples/result-success-home-feed.preview.json`
* `docs/examples/result-conflict-target-exists.apply.json`
* `docs/examples/result-composite-failure-ambiguous-method.preview.json`
