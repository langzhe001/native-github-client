# API backlog（652 条清单中一期未实现部分）

一期已实现子集见 api/GithubApi.kt（用户/仓库/搜索/内容/README/Issue·PR 列表详情评论关闭/Actions 运行/Releases 列表）。

未实现（按定稿分期）：
- 1b：单文件新建/编辑/删除、多文件原子提交（Git Data）、仓库设置 L7、Secrets/Variables 单仓（sealed box 已就绪）
- 1c：Actions 触发/日志/产物下载、Releases 发布与附件上传、批量多仓 Secrets、分支保护/规则集/Webhook/Pages/环境
- 2 期：Issue/PR 合并评审、通知轮询、Discussions/Gist/组织只读、多账号
- 3 期：652 长尾、GraphQL 补位、LFS
- 死条目排除：经典 Projects、POST /authorizations
- 不做：账号安全/账单/PAT 与 OAuth App 管理/GitHub App 安装/建组织/移动审批（跳网页）
