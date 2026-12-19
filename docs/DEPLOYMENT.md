# Back2You 生产部署

## 前置条件

- 一台可运行 Docker Engine 与 Docker Compose v2 的 Linux 主机。
- 一个已解析到该主机公网 IP 的域名，DNS A/AAAA 记录生效。
- 防火墙允许公网访问 80、443/TCP 和 443/UDP；SSH 仅对管理员开放。
- 一个可用的外部 SMTP 账号、密码和已验证的发件地址。
- 如需图片识别，一个阿里云百炼/DashScope API Key；不配置时图片识别自动停用。
- 建议至少 4 GB 内存；神经语义模型在 CPU 上加载，首次启动会比纯规则服务略慢。

数据库、Java 和 Python 端口在生产 Compose 中不映射到主机，只通过内部网络访问。

## 配置

复制示例文件并替换全部占位值：

```bash
cp .env.production.example .env.production
chmod 600 .env.production
```

至少需要设置：

- `DOMAIN`：指向本机的真实域名。
- `MYSQL_PASSWORD`、`MYSQL_ROOT_PASSWORD`：两个不同的强密码。
- `ADMIN_USERNAME`、`ADMIN_PASSWORD`：首次创建的管理员，密码至少 10 个字符。
- `SMTP_HOST`、`SMTP_PORT`、`SMTP_USERNAME`、`SMTP_PASSWORD`、`SMTP_AUTH`、`SMTP_TLS`、`MAIL_FROM`。
- 图片识别：`VISION_ENABLED`、`DASHSCOPE_API_KEY`、`QWEN_BASE_URL`、`QWEN_MODEL`。
- `PUBLIC_URL` 由 Compose 根据 `https://${DOMAIN}` 生成，不需要单独填写。

可使用 `openssl rand -base64 36` 生成数据库和管理员密码。`.env.production` 已被 `.gitignore` 忽略，不应提交。

如果服务器无法访问 Docker Hub，可在 `.env.production` 设置可用镜像源，例如 `IMAGE_REGISTRY=docker.m.daocloud.io`，并为 `CADDY_IMAGE`、`MYSQL_IMAGE` 设置可访问的镜像地址。

中国内地服务器构建 Python 算法镜像时建议同时配置下载镜像：

```dotenv
PIP_INDEX_URL=https://mirrors.aliyun.com/pypi/simple/
HF_ENDPOINT=https://hf-mirror.com
```

它们只影响镜像构建阶段的 pip 依赖和 Hugging Face 模型下载。使用海外服务器时可删除这两项，恢复官方源。

## 构建与启动

```bash
docker compose --env-file .env.production -f docker-compose.prod.yml up -d --build
docker compose --env-file .env.production -f docker-compose.prod.yml ps
```

Caddy 会自动申请并续期 HTTPS 证书。Flyway 会自动执行 V1–V4 数据库迁移；算法镜像构建时会下载并固化 `BAAI/bge-small-zh-v1.5`，运行时不会临时下载模型。

验证：

```bash
curl -fsS https://YOUR_DOMAIN/api/v1/health
docker compose --env-file .env.production -f docker-compose.prod.yml exec algorithm \
  python -c "import urllib.request; print(urllib.request.urlopen('http://127.0.0.1:8001/internal/v1/health').read().decode())"
```

第二个请求应返回 `semanticModelAvailable: true` 和 `hybrid-semantic-v3`。

## 使用服务器已有 Nginx

如果服务器已经用宿主机 Nginx 或其他面板托管了网站，`80/443` 会被占用，Compose 内置的 Caddy 不应启动。改用仓库提供的主机 Nginx 覆盖配置：

```bash
docker compose \
  --env-file .env.production \
  -f docker-compose.prod.yml \
  -f docker-compose.host-nginx.yml \
  up -d --build --remove-orphans
```

该配置会停用 Caddy 服务，并把前端仅发布到 `127.0.0.1:18080`。公网请求由宿主机 Nginx 终止 TLS 后转发到该端口。若 `18080` 已被占用，可在 `.env.production` 设置 `FRONTEND_HTTP_PORT`。

可按 [deploy/nginx/back2you.conf.example](../deploy/nginx/back2you.conf.example) 新建站点配置，替换域名和证书路径。启用配置前执行：

```bash
nginx -t
```

检查通过后再重载现有 Nginx：

```bash
nginx -s reload
```

不要覆盖或删除宿主机 Nginx 中其他网站的配置。使用主机 Nginx 后，更新或重启 Back2You 时也要继续带上同一个 `-f docker-compose.host-nginx.yml`。

### 暂时没有域名

可以直接使用服务器公网 IP 的 HTTP 地址，例如 `http://47.99.150.93`。在 `.env.production` 设置：

```dotenv
PUBLIC_URL=http://47.99.150.93
```

按 [deploy/nginx/back2you-ip.conf.example](../deploy/nginx/back2you-ip.conf.example) 新建宿主机 Nginx 站点，并把 `__SERVER_IP__` 替换为公网 IP。检查并重载：

```bash
nginx -t
nginx -s reload
```

然后重新创建后端，使通知和邮件中的链接使用新地址：

```bash
docker compose \
  --env-file .env.production \
  -f docker-compose.prod.yml \
  -f docker-compose.host-nginx.yml \
  up -d --no-build backend frontend
```

纯 IP 的 HTTP 访问不会加密登录密码和 Session。它适合临时联调，不宜作为公开上线的长期方案。浏览器受信任的 HTTPS 仍需要一个域名，或使用支持公网 IP 标识符的 ACME 客户端申请证书。没有域名时，`sslip.io` 也可作为临时 HTTPS 域名。

## 千问图片识别

默认使用 DashScope 兼容接口和 `qwen-vl-plus`：

```dotenv
VISION_ENABLED=true
DASHSCOPE_API_KEY=在服务器上填真实密钥
QWEN_BASE_URL=https://dashscope.aliyuncs.com/compatible-mode/v1
QWEN_MODEL=qwen-vl-plus
```

上传图片后，V5 数据库任务表记录 PENDING，后台每次处理少量请求并把公开物品类型、颜色、材质、形状、特征和图片描述写入缓存。管理后台“任务状态”可查看 PENDING/PROCESSING/DONE/FAILED 并通过现有重试操作重新入队失败项。只发送公开标题、公开描述和公开图片，不发送联系方式、密码或认领核验内容。算法服务自身的文本语义模型仍是本地 ONNX 模型，不需要密钥。

## 真实邮件

生产 Compose 直接连接配置的 SMTP 服务，不包含 Mailpit。`MAIL_ENABLED=true` 时，匹配通知会进入邮件队列，失败任务最多重试 5 次，可在管理员后台“任务状态”查看并重试。

SMTP 密码只存在于服务器 `.env.production` 和容器环境中，不写入镜像、日志或数据库。应用通知正文不会包含认领核验说明或联系方式。

## 备份

`scripts/backup.sh` 使用 `mysqldump --single-transaction` 备份数据库，并打包 `/app/uploads` 图片。默认保留 14 天，输出目录为 `backups/`：

```bash
./scripts/backup.sh
```

建议每天至少执行一次，并将 `backups/` 同步到另一台机器或加密对象存储。备份包含私人联系方式和数据库账号，必须限制读取权限。

定时任务示例：

```cron
17 3 * * * cd /opt/back2you && ./scripts/backup.sh >> /var/log/back2you-backup.log 2>&1
```

## 恢复

恢复会改动现有数据库和图片，执行前先停止写入并再次备份当前环境：

```bash
cd /opt/back2you
./scripts/backup.sh
RESTORE_CONFIRM=YES ./scripts/restore.sh backups/mysql-YYYY...sql.gz backups/uploads-YYYY...tar.gz
```

恢复脚本不会删除图片目录中已有但备份中不存在的文件。需要完全一致恢复时，应在新数据卷中恢复并核对后再切换。

## 更新与回滚

更新前先备份，然后执行：

```bash
git pull
docker compose --env-file .env.production -f docker-compose.prod.yml up -d --build
```

Flyway 迁移只向前执行，回滚应用镜像不会自动降级数据库结构。涉及新迁移的更新应保留升级前备份。

## 当前外部依赖

仓库已提供自动 HTTPS、真实 SMTP 配置、生产镜像、备份和恢复脚本。最终上线仍需要管理员提供实际服务器、已生效域名和 SMTP 凭据，这些敏感资源不能由代码仓库自动生成。
