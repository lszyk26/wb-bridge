# WB Bridge

把 WorkBuddy（国内版 / 国际版）账号接到任意 OpenAI 兼容客户端的 Android 应用：
在手机本地起一个转发端点，客户端把 `baseUrl` 指过来即可。

> **状态：0.9.0 开发中。** 当前可用：账号导入（任意 JSON）/ 多账号管理 / 浏览器授权登录 /
> 本地端点（`/v1/models`、`/v1/chat/completions`）/ 调用记录 / 账号状态与老号新号。

## 下载

每次推送 `main` 自动构建、自动覆盖，链接固定：

- 自建下载站：<https://dl.0lt.top/wb-bridge.apk>（国内相对稳定，推荐）
- GitHub 备用：<https://github.com/lszyk26/wb-bridge/releases/download/dev/wb-bridge-debug.apk>

签名固定，已装旧版可以直接覆盖安装。

## 为什么再写一个

现存的实现要么把账号绑死在单个 App 里，要么只能逐个走 OAuth 登录。本项目从第一天
就把「账号是一份可导入、可导出、可迁移的 JSON」当作数据模型的第一性设计：

- 批量准备演示环境，不用在镜头前一个个扫码登录
- 换机、备份、迁移只涉及一个文件
- 国内版与国际版是两套账号体系，但共用同一个数据模型

## 当前进度

- [x] 账号数据模型 + 本地存储（国内 / 国际分区）
- [x] 账号 JSON 导入（格式不限，见下）
- [x] 账号导出 / 切换 / 删除
- [x] 浏览器授权登录（国内 / 国际，已真机验证）
- [x] 本地端点：前台服务 + `/v1/models`（上游真实目录）
- [x] `/v1/chat/completions`：身份头、请求整形、SSE 透传、非流式聚合
- [x] 调用记录：模型、输入/输出 tokens、耗时、上游返回的积分、成功/失败，保留最近 500 条
- [x] 账号状态（可用 / 受限 / 登录失效 / 积分不足 / 未验证）与老号/新号：靠真打一次对话验证，不只看账单
- [x] 导入后自动测试账号可用性，当前账号不可用时自动切换
- [x] 账号保活：每 30 分钟探一次，掉线及早发现
- [x] 模型列表按套餐过滤（免费号不列 Pro 专属模型）
- [x] 设置：启动时自动开启端点、六套强调色
- [x] 调用记录点开看详情（完整时间 / tokens / 积分 / 失败原因）
- [ ] Token 自动刷新
- [ ] 悬浮窗保活 / 局域网访问

## 使用

1. 导入或登录账号，选中一个
2. 进「接口」页，打开开关
3. 客户端填 `baseUrl = http://127.0.0.1:8765/v1`，`apiKey` 用页面上那串 `wb-...`
4. 点「测试连接」，应该能拉到模型列表；直接对话即可

流式客户端会收到原样的 SSE；客户端要求 `stream:false` 时，本地端点会把上游的
SSE 聚合成一条完整回复再返回。每次对话结束，「记录」页会出现一条记录。

记录里的积分就是上游 `usage.credit` 返回的数字：上游没返回就显示「积分 —」，不按 0 算，
也不推测「免费」。

账号卡片会显示状态和「老号 / 新号」：老号按账号首个套餐的 `CreateTime` 算（导入包里
带 `credits.packages[].create_time` 或 `addedAt` 的直接读；App 里登录的账号会拉一次账单补上），
超过 30 天算老号。

服务是前台进程，通知栏会常驻一条；如果系统仍然把它清掉，到电池设置里允许后台运行。

设置里可以打开「启动时自动开启」，以后打开 App 端点就直接起来了。

导入账号后会立刻逐个测试：能连上、登录没失效、套餐是什么，都在这时候记下来。
当前账号如果明确不能用（登录失效 / 被限制 / 过期），会自动切到一个能用的账号。
之后每 30 分钟还会再探一遍（账号保活），掉线不用等到下次对话才发现。

## 账号 JSON 格式

导入**不要求固定格式**：整份文档会被递归扫一遍，任何层级出现 token 就收一个账号，
字段名和嵌套方式都不需要适配。下面这些都能直接读：

**本项目导出的完整包**

```json
{
  "version": 1,
  "exportedAt": "2026-12-04T08:00:00Z",
  "accounts": [
    { "region": "cn", "nickname": "演示号", "accessToken": "eyJhbGciOi..." }
  ]
}
```

**原版 App 的裸数组 / 单个对象**

```json
[{ "accessToken": "...", "refreshToken": "...", "expiresAt": 1760000000 }]
{ "accessToken": "...", "nickname": "演示号" }
```

**其它常见形状**

```json
{ "data": { "list": [ { "token": "eyJ...", "domain": "www.workbuddy.ai" } ] } }
{ "cn": ["eyJ..."], "global": ["eyJ..."] }
{ "headers": { "Authorization": "Bearer eyJ..." } }
{ "10086": { "token": "eyJ..." } }
["eyJ...", "eyJ..."]
```

识别规则：

- token 字段：`accessToken` / `access_token` / `token` / `authorization` / `auth` / `credential`，
  大小写不敏感，`Bearer ` 前缀自动去掉
- 纯 JWT 字符串、被转义过一层的 JSON 字符串、一份文件里拼接的多个 JSON（NDJSON）都能读；
  连 JSON 都不是（比如直接贴了一行 `Authorization` 头）时会在原文里找 JWT
- 分区：`region` 字段 > `domain` / `baseUrl`（`*.workbuddy.ai` 为国际版）> `cn` / `global` 这类键
  > 导入时选的分区
- `uid` / 过期时间缺了就从 JWT payload 里读；`{"10086": {...}}` 这种 map 会把 key 当 uid
- 同一 `region + uid` 的账号会**更新**而不是新增；同一文件里重复的条目计入「跳过」
- 账号对象里出现 `addedAt` / `create_time` / `CreateTime` 时，取最早的一个当账号起点

> 导入文件里是明文 token。不要把它提交到仓库、不要贴到聊天里。

## 构建

仓库不带 Gradle wrapper 二进制，CI 用固定版本 Gradle 构建：

- push 到 `main` 后，在 Actions 的 `build` run 里下载 `wb-bridge-debug` artifact
- 构建成功后自动同步到 `dl.0lt.top`，见上面的下载地址
- 本地构建需要 JDK 21 + Android SDK 35 + Gradle 8.9：`gradle :app:assembleDebug`

## 合规与风险

- 只驱动使用者自己的账号；依赖 WorkBuddy 客户端的私有接口，不是官方 API
- 上游改动随时可能让功能失效；使用可能违反服务条款，后果自负
- 与腾讯 / WorkBuddy 无任何关联

## 许可

MIT。协议层参考并部分移植自 [xc3qaq/WorkBuddy-Hub-Android](https://github.com/xc3qaq/WorkBuddy-Hub-Android)（MIT），
详见 [NOTICE](./NOTICE)。
