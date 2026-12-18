# 原生 GitHub 安卓客户端

包名 `com.prism.githubclient`。原生 Kotlin、零第三方运行时框架，minSdk 31 / target 36。
补官方 App 缺的本地添加文件、仓库设置、Secrets/Variables 管理；外连只许 GitHub 官方域名
+ 下载窄例外（Actions 产物/日志、LFS），无私人域名、无第三方服务、无遥测、无自填代理。

规格与审查文档在 goals 目录：重写方案（定稿）、API清单（652 条）、外连域名白名单、方案审查与优化。

## 当前进度（1a 地基 + 只读）
- 白名单网络层、Token Keystore 加密存储、sealed box 纯 Kotlin（向量+交叉验证单测）
- 设备码登录（client_id 待填）+ PAT 登录
- 仓库列表/搜索、仓库详情+README、文件树/文件查看、Issue/PR 列表详情评论关闭、Actions 运行、Releases 列表

## 大王亲手事项
1. GitHub 建仓库，把助手 GitHub App 授权范围包含该仓
2. 建 OAuth App 开设备流，client_id 填入 gradle.properties 的 oauthClientId
3. 把 .github/workflows/build.yml 整份粘贴到仓库（助手无 workflow 权限）
4. 生成本应用独立签名钥匙，四件套填入 Environment(release-signing) Secrets：
   KEYSTORE_BASE64 / KEYSTORE_PASSWORD / KEY_ALIAS / KEY_PASSWORD
5. 真机验收

## 本地测试
JVM 单测（纯逻辑层）见 app/src/test/.../TestMain.kt，CI 同款命令在 workflow test job。
