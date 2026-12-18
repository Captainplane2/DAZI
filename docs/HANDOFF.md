# 搭个伴（DAZI）双 AI 接棒记录

**当前接棒方：前端（Antigravity）— 对接并验收第 2 批 #4～#6**

> **协作节奏变更**：已按 `AGENTS.md` §4 切换为 **5 批推进模式**（不再单切片逐个交接）。**第 1 批（#2 + #3）已完成并关闭**。

## 第 1 批验收归档（#2 + #3）

- **前端提交**：`d17ce48cb8fbd0faa57ca2fe75749e2d8f1408b7`（含 #2 前端工程骨架与 #3 认证、个人资料、公开名片、后台登录及封禁操作；详见 [前端实现说明](../dageban-web/前端实现说明.md)）。
- **后端提交**：`404f9b1983724a06def63741798371c4c3031097`。
- **自动化验证**：
  - 前端 `npm test`：11 个测试文件、55 项单元测试全部通过；`npm run build` 构建通过。
  - 全链路联调（隔离 MySQL 8.0.43 + 便携 Redis + 本地 SMTP 接收桩 + `dageban-server` + Vite 代理 `http://localhost:5173`）：11 项 E2E 全部通过，完整覆盖三校邮箱/子域校验、60s 冷却与连错 5 次锁 30 分钟、Lv1/信用分 80 注册、24h JWT、资料更新/头像清空、公开名片 6 字段隐私、TC-13 越权拦截（`40303`）、封禁后旧 JWT 立即返 `40301` 及解封恢复。
- **未发现阻塞后端缺陷**（备注：Issue #1 生产约束写明阿里云优先 SMTP SSL 465，当前 `application.yml` 默认 587 STARTTLS，可在第 5 批 #14 生产部署阶段按实际邮箱服务商统一确认）。

## 第 2 批进度（#4 + #5 + #6）

### #4 学籍核验（本次完成，待前端联调）

- 新增 `POST /api/verify/chsi`：请求 `{consent, code}`；同意后接受 12/16 位报告码。默认 `NoopReportVerifier` 将记录置为人工待审 `status=3`；`code_hash` 使用带盐 SHA-256，`code_cipher` 使用 AES-GCM 暂存原码。
- 新增 `GET /api/notifications`、管理员 `GET /api/admin/verifies?page=1&size=20`、`GET /api/admin/verifies/{id}/official-url`、`POST /api/admin/verifies/{id}/retry`、`POST /api/admin/verifies/{id}/approve`（`{gender}`）、`POST /api/admin/verifies/{id}/reject`（`{rejectReason}`）。重用现有管理员角色鉴权；跨账号重复报告码返回 `40904`；驳回理由须非空且不超过 200 字。
- 审批/驳回在事务内写结果、清空 `code_cipher` 并创建 `VERIFY_RESULT` 通知。核验响应仅暴露学校代码、性别、有效期、状态及审核原因；不暴露验证码/密文或姓名、身份证、照片、学号、专业、培养层次。
- 配置稳定的 `VERIFY_AES_KEY`（Base64 32 字节）和 `VERIFY_HASH_SALT` 环境变量；生产需持久化设置两者以便重启后解密和一致判重，未配置默认可启动但密钥不适合生产持久存储。
- 测试：先新增真实 HTTP `StudentVerifyIT` 并确认缺失接口 404；随后 `mvn clean test` 全绿：`AuthIT` 12 项、`StudentVerifyIT` 3 项及应用上下文测试 1 项，使用本机 MySQL，核验 HTTP 测试不依赖 Redis。
- 后端提交 `5acea1d`。当前默认转人工，真实学信网自动核验尚未验证。

### #5 组局发布与广场（后端提交 `2ecb5b7`）

- 真实地图选点联调前请负责人申请高德 Web 端（JS API）Key 及配套安全密钥，配置步骤见 [AGENTS.md 第六部分](../AGENTS.md#6-需要项目负责人操作的事项)。

- `POST /api/gatherings` 请求见 `PublishRequest`，时间使用本地 ISO 日期时间。`GET /api/gatherings/{id}` 与创建响应见 `GatheringView`，含 `members`、`remainingPeople`、`roomStatus`。限本校详情跨校返回 `40303`，发布校验及权限码见 #1。
- `GET /api/gatherings` 支持 `category`、`schoolScope=1|2`、`sort=startTime|distance`、成对 GCJ-02 `lat/lng`，缺省按所属学校估算 `distanceMeters`。`GET /api/gatherings/mine` 查本人在局记录。列表统一 `page=1&size=20`。
- 管理员 `GET/POST /api/admin/sensitive-words`（新增 `{word}`）、`DELETE /api/admin/sensitive-words/{id}`。增删立即刷新，标题或说明命中返回 `40002`。
- 在 `dageban-server` 配置本地环境后执行 `mvn spring-boot:run`。`mvn clean test` 通过 25 项，含 `GatheringIT` 9 项，使用隔离 MySQL 13306 和 Redis 16379，账号自动生成。部署时仅替换站点模板的 `${AMAP_SECURITY_JS_CODE}`。高德代理尚未实测，前端待联调选点、WGS-84 转 GCJ-02、拒定位与头像槽位。

### 第 2 批整批交付（#4 + #5 + #6）

- #6 新增 `POST /api/gatherings/{id}/join`、`/quit`、`/cancel`。报名冲突返回 `40901` 与 `data.conflicts`，`force=true` 确认；满员返回 `40902`；局主退出返回 `40903`。
- 后端提交 `9f3ace8`。报名 SQL 将满员判断写在人数自增前，并保留 `start_time > NOW()`。退出恢复人数和招募状态，取消后组局状态为 `5`。
- #6 后端待补：定时扫描尚未处理人数不足自动取消和进行中转结束，报名活跃上限、信用限制、退出成员和聊天室状态仍需对齐 #1。五人并发争抢最后一个名额尚未验证。
- `BusinessException` 与统一异常响应支持携带业务 `data`，用于冲突列表。
- 整批验证：`mvn -ntp -B clean test`，26 项通过（AuthIT 12、GatheringIT 10、StudentVerifyIT 3、应用上下文 1）；隔离 MySQL 13 张表、排序规则检查无异常。
- 上次独立健康检查的记录为 `httpStatus=0`，未取得有效 HTTP 响应。验证脚本的端到端流程尚未验证，不能据此判定通过。
- 未修改 `dageban-web/`，未关闭 GitHub Issue；待前端完成整批联调和验收后再关闭 #4～#6。
- 当前接棒方：前端（Antigravity）。
