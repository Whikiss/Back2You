# Back2You 后端 API

基础路径为 `/api/v1`。字段使用 camelCase，日期为 ISO 字符串。身份认证采用 Session Cookie。先访问 `GET /auth/csrf`，保留 Cookie，再把返回的 token 放入指定 header。POST、PUT 和 DELETE 都需要 CSRF token，登录后重新获取。

## 账号

| 方法 | 路径 | 权限及说明 |
|---|---|---|
| GET | /auth/csrf | 公开，返回 headerName 与 token |
| POST | /auth/register | 公开，JSON 注册 USER |
| POST | /auth/login | 表单编码 username、password |
| POST | /auth/logout | 注销 Session |
| GET | /auth/me | 当前用户 id、username、role |
| GET | /profile | 当前用户 displayName、email、contactText |
| PUT | /profile | 修改 displayName、email、contactText |

注册字段为 username、password、displayName、email。用户名为 3–50 位字母数字或下划线，密码 10–72 个字符且 UTF-8 不超过 72 字节。email 可为空，暂不验证邮箱所有权。联系方式仅在自己的资料及审核后的认领双方接口返回。

## 物品与图片

| 方法 | 路径 | 权限及说明 |
|---|---|---|
| GET | /items | 公开，兼容旧前端的开放记录数组 |
| GET | /items/search | 公开，服务器分页搜索 |
| GET | /items/{id} | 公开详情，隐藏信息返回 404 |
| GET | /items/mine | 本人所有发布记录 |
| POST | /items | 登录用户发布，返回 201 与 Location |
| PUT | /items/{id} | 发布者编辑开放信息，类型不可改变 |
| POST | /items/{id}/close | 发布者关闭开放信息，返回 204 |
| GET | /items/{id}/images | 公开图片列表，返回 id、url |
| POST | /items/{id}/images | 发布者上传 multipart 字段 file |
| GET | /items/{id}/images/{imageId} | 公开图片内容，隐藏物品返回 404 |
| DELETE | /items/{id}/images/{imageId} | 发布者删除开放物品图片 |

搜索参数为 q、type、category、page、size。q 最多 120 字符，type 为 LOST 或 FOUND，category 为精确类别。page 从 0 开始，size 默认为 20、最多 100。返回 content、page、size、totalElements、totalPages，按创建时间与 ID 倒序。现有 `/items` 数组接口暂保留无分页以兼容旧前端。

发布与编辑 JSON 示例

```json
{
  "type": "LOST",
  "title": "白色保温杯",
  "description": "浅蓝色提环，杯底星形贴纸",
  "category": "日常用品",
  "location": "图书馆附近",
  "occurredAt": "2026-12-18T12:30:00"
}
```

title 最多 120 字符，description 最多 5000，category 最多 80，location 最多 255。前四项文本均不能为空。存在待处理认领申请时不能编辑，关闭物品会取消待处理申请。有进行中的交接时不能关闭或编辑。

每个物品最多 5 张图片，每张最多 5 MB，最多 1600 万像素。仅接受能实际解码的 PNG/JPEG，重新编码为 PNG 以移除元数据和非图像载荷。存储键由服务端生成。原始文件名不用于存储路径。

## 匹配与通知

| 方法 | 路径 | 权限及说明 |
|---|---|---|
| GET | /items/{id}/matches | 公开匹配排序 |
| GET | /notifications | 本人消息，游标 before，size 最多 100 |
| POST | /notifications/{id}/read | 标记自己的消息已读 |

匹配结果包含 referenceId、available、algorithmVersion、matches。每个候选包含完整公开 item、score、reasons 和 signals。当前算法版本为 `hybrid-semantic-v3`，模型不可用时返回 `hybrid-semantic-v2-fallback`。v3 在结构化规则上以 78%/22% 融合规则分数和本地中文神经语义向量信号；signals 新增 semantic 与 semanticCosine，原因可能包含“语义向量相近”。

双方都有千问图片特征时，signals 还会包含 vision，并以 18% 权重融合图片外观信号；原因可能包含“图片外观相似”。图片特征由 V5 的 `item_vision_features` 缓存，每张图片同一模型只识别一次；没有图片特征时不影响其他匹配能力。

匹配先执行硬约束：只比较类型相反、公开中的记录；双方识别出不同物品类型时排除；双方都有颜色且没有交集时排除。其余候选根据以下信号加权：类别 4%、物品类型 16%、名称语义 20%、描述语义 16%、颜色 10%、外观属性 10%、地点层级 16%、时间距离 8%。最低返回分数为 0.42，最多返回 20 条。score 为 0–1 排序分数，不表示概率。

signals 当前包含 category、kind、title、description、color、attributes、location、time。reasons 可能包含“类别相同”“物品类型一致”“颜色一致”“外观特征相似”“名称相似”“描述特征相似”“地点相近”“时间接近”。前端直接展示后端判定结果，不再使用演示词表二次过滤。

Java 最多查询 200 条相反类型的近期开放信息，返回最多 20 个结果。内部 HTTP 连接超时 2 秒，读取超时 4 秒。Python 故障时仍返回 200，available 为 false，matches 为空。没有候选时返回 available 为 true 与空数组。

发布和编辑通过数据库任务队列触发异步匹配。当总分至少 0.75、类别一致且名称相似度至少 0.45 时，为失主创建提醒。该阈值是当前人工规则选择，尚无真实样本校准。相同失物和招领组合对同一用户只提醒一次。任务失败最多重试 5 次，可由管理员重新入队。

邮件正文使用公开信息。若招领附有图片，首图作为内嵌图片发送。联系方式和 proofText 不进入匹配邮件。邮件投递为至少一次语义，SMTP 成功后进程崩溃可能导致少量重复邮件。

消息包含 id、title、body、itemId、isRead、mailStatus、createdAt。mailStatus 可为 PENDING、SENDING、SENT、FAILED、SKIPPED。本地 Mailpit 验证不等同于真实邮箱送达验证。

## 用户行为与推荐

| 方法 | 路径 | 权限及说明 |
|---|---|---|
| POST | /events | 登录用户记录行为。type 为 VIEW、SEARCH、CLAIM、PUBLISH；物品事件提交 itemId，搜索事件提交 query |
| GET | /recommendations?limit=6 | 登录用户获取个性化推荐，limit 范围 1–20 |

行为事件只保存事件类型、公开物品编号、搜索词和时间，不保存密码、联系方式或认领核验说明。推荐服务读取当前用户最近 100 条事件构造标题、描述和搜索词画像，并结合地点偏好和兴趣相似用户关注过的公开物品形成协同信号；推荐会排除自己的发布和已经浏览过的物品。无行为数据时返回 COLD_START 与最新发布；画像无有效结果时返回 LATEST_FALLBACK。结果包含 strategy、basedOnEvents、items，每项包含公开 item、score 和 reasons。推荐只用于展示，不改变匹配分数或物品归属。

## 认领与交接

| 方法 | 路径 | 权限及说明 |
|---|---|---|
| POST | /items/{id}/claims | 登录用户申请，JSON proofText |
| GET | /items/{id}/claims | 仅发布者查看申请及证明 |
| GET | /claims/mine | 本人的认领申请 |
| POST | /claims/{id}/proof | 申请人在 PENDING 时补充 proofText |
| POST | /claims/{id}/decision | 发布者审核，JSON approve |
| POST | /claims/{id}/cancel | 取消待审核或尚未确认交接的申请 |
| GET | /claims/{id}/contacts | APPROVED/COMPLETED 时仅认领双方可见 |
| POST | /claims/{id}/confirm | 认领任意一方确认交接 |

只能认领他人开放的 FOUND 信息。每人对同一物品只保留一条申请，取消后不会新增同一组合的第二条记录。proofText 必填且不超过 2000 字符。审核通过会将物品改为 IN_PROGRESS，并拒绝其他待处理申请。

PENDING 申请只能由申请人取消，发布者可拒绝。APPROVED 申请在双方都未确认前可由任何一方取消，取消后物品重新 OPEN，联系方式不再显示。任何一方已确认后不能取消。双方确认完成后，申请变为 COMPLETED，招领信息为 RETURNED。重复完成确认成功返回当前结果。

数据库事务及物品行锁约束同时审核和交接。寻物信息与招领信息目前是独立记录，未自动推断并关闭寻物记录，失主可主动关闭自己的寻物信息。

## 举报与管理

| 方法 | 路径 | 权限及说明 |
|---|---|---|
| POST | /items/{id}/reports | 登录用户举报，JSON reason |
| GET | /admin/items | ADMIN，包含隐藏状态 |
| POST | /admin/items/{id}/visibility | ADMIN，JSON hidden、reason |
| GET | /admin/reports | ADMIN，举报列表 |
| POST | /admin/reports/{id}/resolve | ADMIN，JSON resolution |
| GET | /admin/users | ADMIN，账号摘要，不返回密码 |
| POST | /admin/users/{id}/status | ADMIN，JSON disabled、reason |
| GET | /admin/audit | ADMIN，操作审计 |
| GET | /admin/jobs | ADMIN，匹配与邮件任务状态计数 |
| POST | /admin/jobs/retry | ADMIN，重新入队失败任务，JSON resolution |

管理列表每次最多 50 条，可用 before ID 向前翻页。禁用账号后，其现有会话在下次请求失效。禁止禁用管理员及管理员自身。隐藏信息不再公开或参与匹配，已有合法交接记录保留。管理操作会记录操作者、目标、原因和时间。

## 错误

未登录受保护接口返回 401，越权返回 403，资源不存在或已隐藏返回 404，状态冲突返回 409，参数校验失败返回 400，上传超限返回 413。业务错误使用 error 和 status。认证与 CSRF 错误沿用 Spring Security 的响应，不包含堆栈或内部密码信息。

