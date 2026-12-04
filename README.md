# WB Bridge

把 WorkBuddy（国内版 / 国际版）账号接到任意 OpenAI 兼容客户端的 Android 应用：
在手机本地起一个转发端点，客户端把 `baseUrl` 指过来即可。

> **状态：0.1.0 开发中。** 当前可用：账号 JSON 导入 / 多账号管理 / 端点与密钥。
> 桥接服务、OAuth 登录、调用记录在接下来的里程碑里接入。

## 为什么再写一个

现存的实现要么把账号绑死在单个 App 里，要么只能逐个走 OAuth 登录。本项目从第一天
就把「账号是一份可导入、可导出、可迁移的 JSON」当作数据模型的第一性设计：

- 批量准备演示环境，不用在镜头前一个个扫码登录
- 换机、备份、迁移只涉及一个文件
- 国内版与国际版是两套账号体系，但共用同一个数据模型

## 当前进度

- [x] 账号数据模型 + 本地存储（国内 / 国际分区）
- [x] JSON 账号文件导入（支持三种形态，见下）
- [x] 账号导出 / 切换 / 删除
- [x] 端点与密钥展示（一键复制）
- [ ] 本地 OpenAI 兼容端点（`/v1/models`、`/v1/chat/completions`，SSE 透传）
- [ ] OAuth 登录（国内 / 国际）
- [ ] Token 自动刷新
- [ ] 调用记录 / 积分统计
- [ ] 前台服务与悬浮窗保活
- [ ] 局域网访问（默认关闭）

## 账号 JSON 格式

导入支持三种形态，选文件即可，不需要改扩展名：

**1. 本项目导出的完整包**

```json
{
  "version": 1,
  "exportedAt": "2026-12-04T08:00:00Z",
  "accounts": [
    {
      "region": "cn",
      "nickname": "演示号",
      "accessToken": "eyJhbGciOi...",
      "refreshToken": "...",
      "expiresAt": 1760000000
    },
    {
      "region": "global",
      "nickname": "demo",
      "accessToken": "eyJhbGciOi..."
    }
  ]
}
```

**2. 裸数组**（与原版 App 的 `wb-auth-cn.json` / `wb-auth-global.json` 同构）

```json
[{ "accessToken": "...", "refreshToken": "...", "expiresAt": 1760000000 }]
```

也接受纯 token 数组：`["eyJ...", "eyJ..."]`。

**3. 单个账号对象**

```json
{ "accessToken": "...", "nickname": "演示号" }
```

字段别名：`accessToken` / `access_token` / `token`，`refreshToken` / `refresh_token`，
`expiresAt` / `expires_at` / `expiry`，`uid` / `userId` / `sub`。

缺 `uid` 和 `expiresAt` 时从 JWT 里读；缺 `region` 时按 `domain` 判断（`*.workbuddy.ai`
为国际版，其余为国内版），再退化到导入时的分区。同一 `region + uid` 的账号会**更新**
而不是新增；同一个文件里重复的条目会被标成跳过。

> 导入文件里是明文 token。不要把它提交到仓库、不要贴到聊天里。

## 构建

仓库不带 Gradle wrapper 二进制，CI 用固定版本 Gradle 构建：

- push 到 `main` 后，在 Actions 的 `build` run 里下载 `wb-bridge-debug` artifact
- 本地构建需要 JDK 21 + Android SDK 35 + Gradle 8.9：`gradle :app:assembleDebug`

## 合规与风险

- 只驱动使用者自己的账号；依赖 WorkBuddy 客户端的私有接口，不是官方 API
- 上游改动随时可能让功能失效；使用可能违反服务条款，后果自负
- 与腾讯 / WorkBuddy 无任何关联

## 许可

MIT。协议层参考并部分移植自 [xc3qaq/WorkBuddy-Hub-Android](https://github.com/xc3qaq/WorkBuddy-Hub-Android)（MIT），
详见 [NOTICE](./NOTICE)。
