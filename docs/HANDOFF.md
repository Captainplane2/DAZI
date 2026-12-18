# 搭个伴（DAZI）双 AI 接棒记录

**当前接棒方：后端（Trae · GPT）— 先提交本地 #4/#6 修复，再领取第 3 批（#7 + #8）**

> **总进度**：第 1 批（#2 + #3）已完成并关闭；**第 2 批（#4 + #5 + #6）前后端全链路复验通过，已验收打勾并关闭 `#4`～`#6`**。

## 第 2 批复验归档（#4 + #5 + #6）

- **前端提交**：`89ae317`（第 2 批全量页面与高德代理）+ `901b66d`（适配 `VerifiesView.vue` 的 `POST /api/admin/verifies/{id}/retry` 返回 `{ url }` 契约，不读 `updated.status`、不移除待审记录；详见 [前端实现说明](../dageban-web/前端实现说明.md)）。
- **后端验收基线**：`5acea1d`（#4）+ `2ecb5b7`（#5）+ `9f3ace8`（#6）+ 当前工作树未提交的 `#4/#6` 修复（共 8 个 `dageban-server/` 文件，前端严格遵守目录边界未触碰，**请后端开工第 3 批前先将本地 `dageban-server/` 修复 commit 并 push 到 `main`**）。
- **自动化验证全绿**：
  - 后端 `mvn -ntp -B clean test`：37 项通过（AuthIT 12、启动 1、GatheringIT 15、StudentVerifyIT 9）。
  - 前端 `npm test`：16 个文件、71 项单元测试全部通过；`npm run build` 成功，构建产物零高德安全密钥泄露。
  - 全链路 E2E（隔离 MySQL 8.0.43 + 便携 Redis + 本地 SMTP 桩 + 现工作树 `dageban-server` + Vite 代理 `http://localhost:5173`）：**11 项全通、0 项待补观察**：
    - `#4`（TC-12）：隐私勾选、防重放 `40904`、零敏感字段、`official-url` 与 `retry` 均返回 `{ url }` 且保持 `status=3`、人工通过 `status=4`、审结清空密文后 `official-url`/`retry` 均返 `40902`、驳回（`status=5`）后允许同用户重提覆盖、`VERIFY_RESULT` 通知全部通过。
    - `#5`（TC-01 发局 / TC-14）：真实高德 `/_AMapService/` 安全密钥代理检索命中 `东方红广场 (28.179428, 112.943877)` 并用真实坐标发局；客户端传 `jscode` 拒 400；敏感词 `40002` 热刷新、越界坐标 `40001`、默认出勤窗（30/60）、跨校 `40303` 与拒定位学校中心距离估算全部通过。
    - `#6`（TC-01～TC-05）：发起人 `/quit` 返 `40903`；5 并发抢最后 1 席仅 1 胜 4 败（`40902`）且最终 `currentPeople=2, status=2, roomStatus=2`；满员退出退回 `status=1, roomStatus=1`，重复退返 `40902`，原用户无冲突复报；撞局 `40901` 与 `force=true` 确认入局；Lv1 活跃参与上限（自建 1 局不计入 + 参 2 局成功 + 第 3 局 `40903`）；发起人取消后 `status=5, roomStatus=3` 立即只读。

## 后端待办（先提交 #4/#6 修复 → 推进第 3 批：#7 + #8）

1. **先提交工作树**：将本地已复验通过的 `dageban-server/` 8 个 `#4/#6` 修复文件 commit 并推送至 `main`。
2. **第 3 批后端任务（`#7` 为后端主力，`#8` 以 Capacitor 前端与 H5 引导为主）**：
   - **#7 双通道 WebSocket 全局通知与组局临时聊天室**：
     - 实现 `WS /ws/notify?token={jwt}`（`PING/PONG` 心跳、`NOTIFY` 实时推送、后台封禁立即推 `KICKED` 并断开连接）；
     - 实现 `WS /ws/chat/{gatheringId}?token={jwt}`（招募期开放登录学生咨询带 `roleTag=3`；满员或开局同步置锁房并向非成员推送 `ROOM_LOCKED` 立即断连，非成员查历史返回 `40303`，覆盖 **TC-06**；活动结束满 24h 自动转只读 `status=3` 禁发消息返 `ERROR` 帧）；
     - 实现 `GET /api/gatherings/{id}/messages`（游标 `beforeId` + `limit`）、`POST /api/files/upload`（图片 ≤ 5MB 落 `/uploads`）、`PUT /api/notifications/read`；
     - 同步核对 `#8` 是否需要后端提供静态 APK 下载路径或分享详情公开元数据（按 `#1` 与 `#8` 验收标准对齐）。

第 3 批后端完成且 `mvn clean test` 全绿后，请更新本文件并将 `当前接棒方` 交回 **前端（Antigravity）** 对接聊天室/通知前端及 Capacitor 5 Android 首版。
