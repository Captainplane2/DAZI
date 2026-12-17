# 搭个伴（DAZI）双 AI 协作与开发规约

> **语言约定**：本仓库所有规约、文档、注释、提交说明与 GitHub Issue 均使用**中文**撰写（代码标识符、表字段、接口路径与协议事件名保留英文）。

---

## 1. 唯一事实源（Single Source of Truth）

- **总规格说明（父 Spec）**：GitHub Issue `#1`（含完整 13 张表结构契约、43 个 REST 接口、16 个全局错误码、双通道 WebSocket JSON 帧协议与 TC-01～TC-14 验收标准）。
- **纵向切片任务清单**：GitHub Issues `#2` ～ `#14`（共 13 个原生子任务，带 `ready-for-agent` 标签与原生 `Blocked by` 依赖）。
- 任何一方均不得私自修改 Issue `#1` 中已锁定的字段名、错误码或协议结构；确需变更时须先征得项目负责人同意并同步更新 `#1`。

---

## 2. 双 AI 目录分工与边界

本项目由两个 AI 协作完成，严格按目录隔离，避免互相覆盖代码：

| 角色 | 负责目录（可写） | 权限说明 |
| --- | --- | --- |
| **后端 AI（Trae · GPT）** | `dageban-server/`、`deploy/`、`docs/openapi.json` | 负责 Spring Boot 3.2 后端、数据库脚本、集成测试与部署配置；**不得修改 `dageban-web/`** |
| **前端 AI（Antigravity）** | `dageban-web/` | 负责 Vue 3 + Vant 4、PC `/admin` 界面、Capacitor Android 封装与联调验收；**只读** `dageban-server/` 与 `docs/openapi.json`，**不得擅自修改后端 Java 代码** |

---

## 3. 核心契约红线（双方必须遵守）

1. **统一响应与命名**：所有 REST 接口返回 `{ "code": 0, "message": "ok", "data": ... }`，JSON 字段统一小驼峰（camelCase）；分页统一 `?page=1&size=20` 并返回 `{ records, total, page, size }`。
2. **统一错误码**：严格按 Issue `#1` 的 16 个错误码返回（重点：`40002` 敏感词、`40101` 未登录、`40301` 封禁、`40302` 需 Lv2、`40303` 越权、`40304` 信用受限/冻结、`40901` 撞局需二次确认、`40902` 满员/状态不符、`40903` 局主禁退/超上限、`40904` 重复绑定、`42201` 超出时间窗、`42901` 频控）。
3. **最小隐私红线**：学信网核验**仅允许读取并校验学校、在籍状态、有效期、性别四项**，严禁存储姓名、身份证号、照片、学号、专业、培养层次；人工待审 `code_cipher` 审完必须在同一事务内置为 `NULL`，禁止后端二次爬虫。
4. **并发与防死锁红线**：
   - 报名乐观锁 SQL 必须将满员状态判断写在人数自增之前，并附加 `start_time > NOW()`；
   - 信用分冻结仅在 `change_val < 0 && new_score < 40` 时触发 7 天冻结，正向加分绝不触发重冻。
5. **数据库与部署红线（宿主机/宝塔直连，不用 Docker）**：
   - 生产服务器已运行 Ubuntu 22 + 宝塔面板 + OpenJDK 17.0.21 + Nginx 1.28.0 + **MySQL 5.7.43**，仅需补装轻量 Redis（限 `maxmemory 64mb`）并开启 2GB Swap，**不引入 Docker**；
   - `deploy/dageban.sql` 头部必须写幂等建库语句 `CREATE DATABASE IF NOT EXISTS dageban DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci; USE dageban;`，全库排序规则统一使用 **`utf8mb4_unicode_ci`**，严禁使用 MySQL 8.0 独有的 `utf8mb4_0900_ai_ci`、`WITH` CTE 或窗口函数；
   - **本地构建铁律**：严禁在 2 核 2G 服务器上执行 `mvn package` 或 `npm run build`，统一在本地构建生成 `dageban.jar` 与 `dist/` 上传部署；Java 启动参数限定 `-Xms128m -Xmx256m -XX:MaxMetaspaceSize=128m -Xss256k`。
6. **测试接缝纪律**：后端统一从 HTTP/WS 高层入口直连测试 MySQL（5.7+ 兼容）与 Redis 验证外部行为，仅保留 `ReportVerifier`、`EmailSender`、`Clock` 三个外缘测试接缝，禁止测试中使用 `Thread.sleep`。
7. **密钥与隐私安全**：严禁提交真实服务器 IP、个人域名、高德 `key`/`securityJsCode`、SMTP 授权码、JWT/AES 密钥与数据库密码，统一通过 `.env.example` 占位。

---

## 4. 切片开发接力流程（单切片 5 步走）

1. **选票**：在 GitHub Issues 中挑选一个 `Open` 且右侧 `Blocked by` 均已关闭的切片（首张可开工切片为 `#2`）。
2. **后端先落**：由后端 AI 按该 Issue 与 `#1` 契约实现 `dageban-server/` 代码并跑通集成测试（如适用，同步导出/更新 `docs/openapi.json`），提交 commit。
3. **前端接棒**：由前端 AI 直接读取后端最新 Controller/DTO，完成 `dageban-web/` 页面与接口对接，启动前后端完成该切片的联调。
4. **逐条验收**：对照该 Issue 下的 `Acceptance criteria` 逐项验证并打勾（`- [x]`）。
5. **关闭解锁**：推送代码至 `main` 并关闭该 Issue（可在 commit 中写 `Closes #<编号>` 自动关闭），GitHub 将自动解除后续依赖切片的阻塞状态。**父 Issue `#1` 在 13 个子切片全部完成前保持 `Open`。**

---

## 5. 双 AI 文件接棒协议（`docs/HANDOFF.md`）

为减少人工传话，前后端两个 AI 通过仓库固定文件 **`docs/HANDOFF.md`** 自动交接（所有内容用中文书写）：

1. **交棒规则（每次完工自动写，无需用户提醒）**：
   - 后端 AI（Trae · GPT）每完成一个切片或一个批次并跑通 `mvn test` 后，**必须同步覆写更新 `docs/HANDOFF.md`**，写明：
     - 本次完成的 GitHub Issue 编号与最新 commit SHA；
     - 新增/变更的 REST 接口路径、核心请求/响应 DTO 字段与错误码说明（或指向已导出的 `docs/openapi.json`）；
     - 本地启动命令与测试账号/环境提示；
     - 明确注明 `当前接棒方：前端（Antigravity）` 及待前端对接的事项。
   - 前端 AI（Antigravity）每完成对应前端联调验收后，同样更新 `docs/HANDOFF.md`：若发现后端缺陷，写明复现步骤、接口入参与报错日志，并将 `当前接棒方` 设为 `后端（Trae · GPT）`；若全部验收通过，则勾选并关闭对应 GitHub Issue，将 `当前接棒方` 设为 `后端（Trae · GPT）— 领取下一批 Issue`。
2. **极简口令触发**：
   - 当用户仅输入 **「接棒」**（或「读 HANDOFF」）时，当前 AI 必须自动执行：
     1. 读取 `docs/HANDOFF.md` 与 `git log -n 5 --stat`；
     2. 读取对方刚提交的关键代码变更（前端只读 `dageban-server/` Controller/DTO，后端读前端反馈的复现信息）；
     3. 直接按对应 GitHub Issue 的验收标准开工，无需用户复述上下文。
3. **不重复大段粘贴**：已在 Issue `#1`、具体切片 Issue 或代码/commit 中记录的内容只写引用（如 `#2`、类名/接口路径），`docs/HANDOFF.md` 始终保持精炼可读。

