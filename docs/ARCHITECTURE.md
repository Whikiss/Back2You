# 架构决策记录

## 当前结构

- 前端与后端分离。
- Java 业务后端以模块化单体运行，是业务数据和权限的唯一所有者。
- Python 算法服务独立运行，初期不直接连接 MySQL。
- 前端仅访问 Java API。Java 通过内部 HTTP/JSON 调用算法服务。
- PSO 实验在线下运行，线上使用人工规则基线参数，实验结果不会自动覆盖线上规则。

## 服务职责

### Java 业务后端

用户与认证、物品发布与检索、匹配编排、认领与交接、通知、举报与管理、审计。

### Python 算法服务

候选排序、相似度计算、匹配依据生成，以及后续选定的文本或图像算法。请求仅携带必要的候选特征，不传联系方式或私密认领信息。

## 数据所有权

MySQL 由 Java 服务读写。Python 返回算法结果，不修改用户、物品、申请或交接状态。图片文件由后端校验访问权限，数据库保存文件标识及元数据。

## 初始匹配时序

1. 前端向 Java 提交物品信息。
2. Java 校验并保存到 MySQL。
3. 前端请求该物品的匹配列表。
4. Java 查询有效候选并向 Python 请求排序。
5. Python 返回候选 ID、分数和解释因素。
6. Java 校验候选归属和当前状态，再向前端返回结果。

若算法服务超时或不可用，发布和认领仍可继续，匹配接口返回 available=false。即时查询使用有超时限制的同步 HTTP。发布和编辑在数据库事务中写入 match_jobs，后台任务处理自动匹配与提醒。notifications 保存站内消息及邮件投递状态，失败时重试。当前没有外部消息中间件。

## 骨架技术基线

- Java 21 编译目标、Spring Boot 3.5.14、Maven。
- Vue 3、Vite 6、JavaScript，依赖解析版本保存在 `frontend/package-lock.json`。
- Python 3.11、FastAPI、Uvicorn，当前环境版本保存在 `algorithm-python/requirements-lock.txt`。
- MySQL 8.4，本地使用 Docker Compose。
- Flyway 管理数据库结构变更，迁移脚本放在 `backend-java/src/main/resources/db/migration/`。

开发 Compose 使用 Session、CSRF、本地图片存储和 Mailpit，并将端口绑定到本机回环地址。生产 Compose 增加 Nginx 前端容器与 Caddy 自动 HTTPS，只公开 80/443，数据库和内部服务不映射主机端口；真实 SMTP 由生产环境变量提供，备份脚本覆盖 MySQL 与上传图片。

## 当前实现边界

当前实现已覆盖注册登录、公开物品搜索分页与图片、千问图片外观特征、认领审核取消、审核后联系方式、交接、混合语义匹配、通知邮件、行为推荐和管理审计。Java 到 Python 的业务调用及真实 MySQL 流程已验证。新主站、失物招领大厅、发布、匹配结果、个人中心、消息通知、管理员后台、认领审核和交接已经接入真实接口。Python 匹配服务只依赖 Java 传入的公开字段和已缓存图片特征，不连接业务数据库；`hybrid-semantic-v3` 在结构化规则上融合本机 ONNX 中文语义向量，并在双方有图片特征时融合千问视觉信号，结果包含结构化信号、语义信号、图片信号、中文原因和最低相关分数过滤，模型不可用时回退 v2，前端不再重复执行演示规则。V5 的 `item_vision_features` 只保存公开图片识别结果；Java 后台调用 DashScope，只发送公开标题、公开描述与公开图片。V4 的 `user_events` 由 Java 维护，个人推荐读取公开内容和搜索词，并将兴趣相似用户关注过的公开物品作为协同信号，不向 Python 匹配服务写入行为画像，也不影响正式匹配分数。管理员页面继续只调用 `/api/v1/admin/**`，权限由 Java 强制校验。`/api/v1/health` 和 `/internal/v1/health` 表示进程可响应，数据库可用性通过实际接口与迁移日志验证。详情见 `docs/API.md`、`docs/DEPLOYMENT.md` 和 `docs/BACKEND_COMPLETION.md`。
