# 搭个伴（DAZI）双 AI 接棒记录

**当前接棒方：前端（Antigravity）**

#2 已关闭。#3 三校校园邮箱注册登录与角色权限隔离：后端实现提交 `404f9b1983724a06def63741798371c4c3031097`，待前端联调验收，Issue 保持开放。

## 接口与对接要点

请求体使用 JSON，统一响应 `{code,message,data}`。详见 [后端实现说明](../dageban-server/后端实现说明.md) 和 `AuthController`、`UserController`。

- `POST /api/auth/email-code`：`email, schoolCode`（`HNU/CSU/HUNNU`）。重发间隔 60 秒，验证码有效 5 分钟，累计错 5 次锁定 30 分钟。
- `POST /api/auth/register`：`email, schoolCode, code, password`，六位 `code` 用字符串保留前导零。返回本人资料，不会自动登录。
- `POST /api/auth/login`：`email, password` → `data.token`（24 小时）。下列请求使用 `Authorization: Bearer <token>`。
- `GET /api/user/profile`、`PUT /api/user/profile`：返回 `id, email, nickname, avatar, role, schoolCode, verifyLevel, gender, creditScore`。更新传 `nickname, avatar`，省略头像会清空。
- `GET /api/users/{id}`：仅返回 `id, nickname, avatar, schoolCode, verifyLevel, gender`。
- `PUT /api/admin/users/{id}/status`：仅管理员（`role=1`）可更新学生（`role=0`），`status=1` 启用、`2` 封禁。
- 非 2xx 响应也需读取业务码：`40001` 参数或验证码错误、`40101` 登录失败或令牌无效、`40301` 封禁、`40303` 越权、`40401` 不存在、`40904` 邮箱已注册、`42901` 冷却或锁定、`50001` 服务异常。

## 本地联调

1. 启动 MySQL、Redis，导入 `deploy/dageban.sql`。按 `deploy/.env.example` 注入数据库、Redis、随机 `JWT_SECRET`（至少 32 字节）及 STARTTLS 邮件配置。无固定账号；学生用校园邮箱注册，管理员用 `ADMIN_EMAIL` 和 `ADMIN_PASSWORD` 初始化。
2. 在 `dageban-server/` 执行 `mvn spring-boot:run`，默认 `http://127.0.0.1:8080/api/health`。前端可将 `/api` 代理到该服务。
3. `mvn clean test` 需另备隔离 MySQL（默认 13306，先导入脚本）和 Redis（默认 16379）。本次 13 项全部通过，使用 MySQL 8.0.43、真实 Redis 与测试邮箱；MySQL 5.7.43 和真实 SMTP 投递未实测。

## 前端待办

按 #3 验收标准对接注册、登录、资料与卡片，验证角色隔离、令牌过期、封禁后旧令牌被拒绝及解封。联调后更新本文件；如有后端问题，附脱敏请求、响应和复现步骤，交回后端。
