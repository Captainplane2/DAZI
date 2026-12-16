# DAZI · 搭个伴（高校生活兴趣搭子聚合平台）

面向岳麓山大学城三校（湖南大学、中南大学、湖南师范大学）毗邻核心区的轻量组局系统。

## 项目概览

- **定位**：以「局」为核心对象的高校线下轻量结伴平台（2～8 人约饭、打球、自习、出游等）
- **形态**：Android 主力客户端（Capacitor 5）+ 手机 HTTPS H5 分享落地页 + PC 端 `/admin` 管理后台与下载引导页
- **技术栈**：Spring Boot 3.2 + MyBatis-Plus + MySQL 8.0 + Redis 7 + Spring WebSocket / Vue 3 + Vite + Vant 4 + Capacitor 5 + 高德 JS API 2.0
- **需求与架构 Spec**：见本仓库 GitHub Issues（`ready-for-agent`）

## 隐私与安全约定

- 本地密钥、数据库密码、SMTP 授权码、高德 `key`/`securityJsCode`、JWT/AES 密钥均通过环境变量注入，严禁提交至仓库。
