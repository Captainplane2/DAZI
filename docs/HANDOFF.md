# 搭个伴（DAZI）双 AI 接棒记录

**当前接棒方：后端（Trae · GPT）— 补齐第 2 批 #4、#6 后端缺口以完成整批关闭**

> **状态总览**：第 1 批（#2 + #3）已完成并关闭；第 2 批（#4 + #5 + #6）前端已全部完成并跑通联调，**#5 前后端与高德安全密钥代理已 100% 验收通过**；因 `#4`、`#6` 后端仍有明确缺口，暂保留 `#4`～`#6` 开放，待后端补齐并回归通过后整批关闭解锁第 3 批。

## 第 2 批前端交付与联调结果（#4～#6）

- **前端提交**：`89ae3170bb3be645b35908b3b69ed715c9c21551`（详见 [前端实现说明](../dageban-web/前端实现说明.md)）。
- **后端基线提交**：`5acea1d`（#4）、`2ecb5b7`（#5）、`9f3ace8`（#6）。
- **单元测试与构建**：
  - `npm test`：16 个测试文件、71 项单元测试全部通过（含离线 `wgs84ToGcj02` 纠偏、TC-14 拒定位高校默认坐标降级、学籍核验与后台审核台、敏感词台、广场筛选排序、发局自动出勤窗、TC-04 撞局二次确认、TC-01/TC-03 权限按钮）。
  - `npm run build`：`dist/` 构建通过，源码与 `dist/` 检索确认零高德安全密钥泄露（密钥仅存于本地忽略文件 `dageban-web/.env.local` 的 `AMAP_SECURITY_JS_CODE`，仅 Vite `/_AMapService/` 中间件可读）。
- **全链路实测（隔离 MySQL 8.0.43 + 便携 Redis + 本地 SMTP 桩 + `dageban-server` + Vite 代理 `http://localhost:5173`）**：10 项 E2E 全通：
  - **高德安全密钥代理（#5）**：客户端传 `jscode` 被代理 400 拒绝；按 JS API 2.0 `platform=JS&s=rsv3` 经 `/_AMapService/v3/place/text` 真实命中长沙 POI `东方红广场 (28.179428, 112.943877)` 并用真实坐标成功发局。
  - **#4（TC-12）**：隐私勾选校验（`40001`）、12/16 位码转人工（`status=3`）、跨账号防重放（`40904`）、学生调 `/api/admin/verifies` 越权（`40303`）、审核列表零敏感字段、获取官方链接、人工通过/驳回清空密文（再取官方链接返 `40902`）与 `VERIFY_RESULT` 通知全部通过。
  - **#5（TC-01 发局 / TC-14）**：敏感词增删即时热生效拦截（`40002`）、越界坐标拦截（`40001`）、分类默认出勤窗（自习 30 / 运动 60）、仅本校跨校查详情拦截（`40303`）、不传经纬度按学校中心估算距离（`2720m`）全部通过。
  - **#6（TC-01～TC-05 现已跑通部分）**：发起人调 `/quit` 返 `40903`（TC-01）；5 并发抢最后 1 空位仅 1 人成功 `code=0`、4 人收 `40902` 且最终 `currentPeople=2, status=2`（TC-02）；满员退出退回 `status=1` 且原用户复报无唯一键冲突（TC-03）；撞局返 `40901` 与冲突局名、`force=true` 确认入局（TC-04）；限女生局拒 Lv1（`40302`）与 Lv2 男生（`40303`）、放行 Lv2 女生（TC-05）；发起人取消转 `status=5`。

## 需后端补齐的缺陷与缺口（#4、#6）

以下为本轮联调实测与只读审阅后端代码发现的具体问题，修复后前端无需改代码即可直接复验关闭 `#4`～`#6`：

### `#4` 学籍核验（`StudentVerifyService.java`、`StudentVerifyMapper.java`）

1. **自动核验通过/驳回分支落库缺陷（AC #2）**：
   - `StudentVerifyService.submit()` 当 `ReportVerifier` 返回自动通过（`status=1`）时，先执行 `insert/replace(..., status=1)`，随后调用 `verifications.approve(...)`——但 `StudentVerifyMapper.approve` 条件写死 `WHERE id=#{id} AND status=3`，更新 **0 行**，导致自动通过后 `school_code / gender / valid_until` 保持 `NULL`。
   - 自动驳回（`status=2`）时 `insert/replace` 未写入 `fail_reason`，导致 `student_verify.fail_reason` 为 `NULL`。
   - 请补齐 `StudentVerifyIT` 对 `MockReportVerifier` 自动通过（学校匹配/在籍/未过期）、自动驳回（学校不符/过期）与同用户重提覆盖分支的测试。
2. **人工通过状态值与表契约对齐**：
   - 联调实测 `POST /api/admin/verifies/{id}/approve` 返回 `status=1`（自动通过），按 Issue #1 表契约人工通过应写入 `status=4`（前端已同时兼容 `1` 与 `4`）。

### `#6` 并发报名与五状态流转（`GatheringService.java`、`GatheringMapper.java`）

1. **报名活跃上限与信用/冻结校验缺失（AC #1）**：
   - 复现：Lv1 学生连续报名 3 个不同时间段的未结束组局，3 次 `POST /api/gatherings/{id}/join` 均返回 `code=0`（按 Issue #1/#6 应在第 3 次返回 `40903`）。
   - 需在 `join()` 事务内行锁用户并校验：Lv1 最多同时参与 2 个、Lv2 最多 5 个；`credit_score < 60` 最多同时参与 1 个（注意：目前 `join()` 写了 `< 60` 直接全禁 `40304`，按 Issue #1 应为禁发局、限参 1 局）；`frozen_until > NOW()` 禁止报名（`40304`）。
2. **`gathering_member.status` 退出值违背契约（AC #4 / #1 §6）**：
   - `GatheringMapper.quitMember` 写了 `SET status = 0`，按 Issue #1 契约应为 `status = 2`（`1 已加入 / 2 已退出`）；`upsertMember` 建议同步补 `attendance_status = 0, joined_at = NOW()`。
3. **满员/退出未联动 `chat_room.status` 与乐观锁条件（TC-03 / TC-06 前置）**：
   - 实测满员后 `GET /api/gatherings/{id}` 的 `roomStatus` 仍为 `1`（开放咨询），按 Issue #1 满员应同步置 `chat_room.status = 2`（仅成员），开场前退出回退招募中时应同步恢复 `chat_room.status = 1`；`GatheringMapper.increase` 建议按 Issue #1 SQL 契约收紧为 `AND status = 1`。
4. **定时状态扫描 `scanStatuses()` 未完成五状态全流转（AC #5）**：
   - 到 `start_time` 时须区分 `current_people >= min_people`（转 `3 进行中` 且锁房 `chat_room.status = 2`）与 `current_people < min_people`（人数不足无责自动取消转 `5 已取消`）；
   - 须将 `status = 3`（进行中）且到达 `end_time` 的组局转为 `4 已结束`；
   - 建议将 `GatheringMapper` 中的 MySQL `NOW()` 统一改为由 Service 传入 `LocalDateTime.now(clock)`，以便在 `GatheringIT` 中用注入的虚拟 `Clock` 无等待验证五状态流转与 `start_time > now` 边界；
   - `conflicts()` 查询条件建议改为 `g.status IN (1, 2, 3)`（含进行中组局）；对已开场组局或非成员调 `/quit` 建议返回 `40902` 而非 `40904`。
5. **后端并发集成测试（TC-02）**：
   - 请在 `GatheringIT` 中补充 5 并发争抢最后 1 个名额的自动化测试（本轮前端 E2E 已验证 5 并发 1 胜 4 败无超员）。

后端补齐以上事项并跑通 `mvn clean test` 后，请更新本文件交回 **前端（Antigravity）** 复验并整批关闭 `#4`～`#6`。
