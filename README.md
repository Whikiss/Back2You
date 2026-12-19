# Back2You

校园失物招领项目，采用 Spring Boot、FastAPI、MySQL 和 Vue 前端。当前课程 MVP 已完成本机端到端集成：新主站、失物招领大厅、发布、图片、匹配、认领、交接与个人中心均已接入真实后端和数据库。

## 后端已实现

- 注册、Session 登录退出、CSRF、资料与联系方式维护、封禁后撤销会话。
- 寻物与招领发布、编辑、关闭、公开搜索、类型和类别筛选、分页。
- PNG/JPEG 图片上传、内容解码重编码、大小和尺寸限制、所有权校验。
- 千问 VL 图片识别（可选）：上传图片后后台调用 DashScope，提取公开物品类型、颜色、材质、形状和外观特征，V5 持久化缓存；无密钥或调用失败时自动回退。
- 认领申请、补充私密证明、审核、取消、双方交接、幂等完成。
- 审核通过后仅向认领双方提供联系方式。
- Java 调用 Python 的混合语义匹配、解释信息、超时降级。当前算法版本为 `hybrid-semantic-v3`，在结构化规则上融合本地中文神经语义向量模型 `BAAI/bge-small-zh-v1.5`；模型不可用时自动回退 `hybrid-semantic-v2-fallback`。
- 发布触发持久化匹配任务，相似招领通知、站内消息、邮件队列与重试。
- 登录用户行为事件与个性化推荐：记录浏览、搜索、认领、发布，融合个人内容画像和相似用户协同信号生成推荐，冷启动时回退最新发布；主站消息中心可查看并处理匹配通知。
- 举报、管理员隐藏恢复、账号禁用、审计、失败任务查询与重试。
- 新主站管理后台：管理员可查看物品、处理举报、隐藏恢复信息、禁用恢复普通账号、查看匹配与邮件任务并重试失败任务。
- 独立的 PSO 离线演示和可重复评估脚本。

匹配得分是排序分数，不是归属概率。当前由物品类型、名称、描述、颜色、外观属性、地点层级和时间距离计算，并先排除类型冲突、颜色冲突和配件误配。PSO 使用 48 组人工编写的合成查询对照人工权重与离线优化权重，不能证明真实场景的匹配准确率。

行为推荐使用最近 100 条用户事件构造轻量文本与地点兴趣画像，并计算兴趣相似用户关注过的公开物品作为协同信号，不保存认领核验内容或联系方式，不参与物品归属判断。个人中心展示最多 3 条推荐及原因。

图片识别使用服务端 `DASHSCOPE_API_KEY`，密钥不会进入前端、算法镜像或日志。只发送公开物品标题、公开描述和公开图片；认领核验说明与联系方式不会发送给外部模型。未配置密钥时不执行外部调用。

## 一条命令启动后端

先运行 Docker Desktop，在项目根目录执行

```powershell
docker compose up -d --build
docker compose ps
```

Compose 包含 Java、Python、MySQL 和 Mailpit。数据与图片使用独立 Docker volume。不要使用 `docker compose down -v`，除非确实要删除数据库和图片。

| 服务 | 本机地址 |
|---|---|
| Java API | http://localhost:8081/api/v1 |
| Java 健康检查 | http://localhost:8081/api/v1/health |
| Python 健康检查 | http://localhost:8002/internal/v1/health |
| MySQL | localhost:3307 |
| 本地邮件收件箱 | http://localhost:8025 |

服务端口只绑定本机回环地址。现有 Windows MySQL 使用的 3306 保持不变。Java 容器内通过 `mysql:3306` 连接数据库。

Docker Hub 不通时可在本地 `.env` 设置以下镜像源。这是本轮实际验证使用的网络替代方案，默认配置仍使用官方源。

```dotenv
IMAGE_REGISTRY=docker.m.daocloud.io
MAILPIT_IMAGE=docker.m.daocloud.io/axllent/mailpit:v1.27
```

默认开发数据库名为 `lost_found`，账号为 `lostfound`。示例密码只用于本地演示，部署前必须更换。已创建的数据卷继续使用初始化时的账号密码，修改环境变量不会自动重置旧库密码。

### 管理员

普通注册接口只能创建 USER。首次创建管理员需在本地 `.env` 设置 `ADMIN_USERNAME` 和 `ADMIN_PASSWORD`，然后重新创建 backend 容器。密码至少 10 个字符，UTF-8 不超过 72 字节。没有默认管理员密码，不会自动把普通账号提升为管理员。本轮本地已创建 back2you_admin，随机密码保存在根目录未提交的 .env 中。

### 带照片的演示数据

本地数据库可以载入 19 条带实物照片的校园失物招领示例记录：

```powershell
python scripts/seed_demo.py --base-url http://127.0.0.1:8081/api/v1 --hide-legacy
```

脚本通过真实的注册、发布和图片上传接口写入数据，可以重复执行。`--hide-legacy` 只隐藏由 `campus_demo_*`、`lost_*`、`found_*` 等联调测试账号创建的旧记录，不会处理普通用户发布的内容。示例照片来自 Wikimedia Commons，具体作者、许可证和原始页面见 `scripts/demo-assets/SOURCES.md`。这些记录用于界面演示，不代表真实发生的失物事件。

### 邮件

Compose 默认将邮件发送给本地 Mailpit。所有邮件都留在本机测试收件箱，不会送达真实邮箱。

本机运行 Java 时邮件默认关闭。真实发送需设置 `MAIL_ENABLED`、`SMTP_HOST`、`SMTP_PORT`、`SMTP_USERNAME`、`SMTP_PASSWORD`、`SMTP_AUTH`、`SMTP_TLS` 和 `MAIL_FROM`。Compose 的 backend 当前明确连接 Mailpit，部署时需覆盖这些环境变量。

匹配提醒邮件包含公开名称、描述、地点、详情链接，以及存在时的首张物品图片。认领证明和双方联系方式不会进入匹配邮件。邮箱验证、密码找回与生产级反滥用策略尚未实现，当前适合课程演示和受控测试。

## 本机开发

Java 需要 JDK 21+、Maven 3.9+，Python 需要 3.11+。先用 Compose 启动数据库，然后分别运行

```powershell
docker compose up -d mysql
mvn -f backend-java/pom.xml spring-boot:run
```

Java 默认端口为 8080，数据库主机端口为 3307。

```powershell
Set-Location algorithm-python
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements-lock.txt
.\.venv\Scripts\python.exe -m uvicorn app.main:app --host 127.0.0.1 --port 8001
```

前端通过 Vite 的 `/api` 代理访问本机 Java 容器 8081，可用 `VITE_API_TARGET` 覆盖。新主站和共享状态已接入真实发布、详情、图片、匹配、认领与交接接口。

## 验证

在项目根目录执行

```powershell
mvn -f backend-java/pom.xml test
python scripts/backend_smoke.py
```

Python 单元测试应在 `algorithm-python` 目录执行，或先设置 `PYTHONPATH=algorithm-python`。完整命令如下

```powershell
Set-Location algorithm-python
.\.venv\Scripts\python.exe -m unittest discover -s tests -v
.\.venv\Scripts\python.exe experiments/pso.py --seed 42
```

端到端脚本会在项目数据库中创建带随机后缀的演示账号、物品与认领记录，并向本地 Mailpit 发送测试邮件。它只访问本机 API，不使用浏览器，不删除已有数据。

## 文档

- [生产部署、HTTPS、SMTP 与备份恢复](docs/DEPLOYMENT.md)
- [后端 API](docs/API.md)
- [后端开发与验收记录](docs/BACKEND_COMPLETION.md)
- [开发计划](docs/DEVELOPMENT_PLAN.md)
- [架构说明](docs/ARCHITECTURE.md)

