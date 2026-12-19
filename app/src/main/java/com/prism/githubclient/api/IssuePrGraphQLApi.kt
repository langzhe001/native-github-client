package com.prism.githubclient.api

import com.prism.githubclient.core.FinalTailLogic
import com.prism.githubclient.core.GraphQL
import com.prism.githubclient.core.Json

/**
 * Issue/PR 高级操作 GraphQL 面（v0.20.0，公开 schema）：
 * Issue 转移/置顶/类型/关联分支/删除；PR 评审线程解决/转草稿/就绪/
 * 自动合并开关/文件已看/合并队列入队出队。
 * 全部走 GithubApi.graphql 的缓存与点数纪律；mutation 缓存遍禁止执行。
 * 无权限时 GraphQL 回 errors，原样上抛，UI 如实标注。
 */

// ---------------------------------------------------------------- 节点 ID 解析

/** 按编号解析 PR 节点 ID。 */
fun GithubApi.pullNodeId(owner: String, name: String, number: Long): String {
    val data = graphql(
        """
        query(${'$'}owner: String!, ${'$'}name: String!, ${'$'}number: Int!) {
          repository(owner: ${'$'}owner, name: ${'$'}name) {
            pullRequest(number: ${'$'}number) { id }
          }
        }
        """.trimIndent(),
        Json.objOf("owner" to owner, "name" to name, "number" to number),
    )
    return data.obj("repository")?.obj("pullRequest")?.str("id")
        ?: throw com.prism.githubclient.core.GraphQLException("PR #$number 不存在")
}

/** 解析仓库节点 ID（转移 Issue / 关联分支需要）。 */
fun GithubApi.repositoryNodeId(owner: String, name: String): String {
    val data = graphql(
        """
        query(${'$'}owner: String!, ${'$'}name: String!) {
          repository(owner: ${'$'}owner, name: ${'$'}name) { id }
        }
        """.trimIndent(),
        Json.objOf("owner" to owner, "name" to name),
    )
    return data.obj("repository")?.str("id")
        ?: throw com.prism.githubclient.core.GraphQLException("仓库 $owner/$name 不存在")
}

// ---------------------------------------------------------------- Issue 转移 / 置顶 / 删除

/** transferIssue：把 Issue 转移到目标仓库，返回新编号。 */
fun GithubApi.transferIssue(issueId: String, targetRepositoryId: String): Long {
    val data = graphql(
        """
        mutation(${'$'}input: TransferIssueInput!) {
          transferIssue(input: ${'$'}input) { issue { id number } }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf(
            "issueId" to issueId, "repositoryId" to targetRepositoryId,
        )),
    )
    return data.obj("transferIssue")?.obj("issue")?.long("number") ?: 0
}

data class PinnedIssue(val issueId: String, val number: Long, val title: String, val state: String)

/** 仓库置顶 Issue 列表（repository.pinnedIssues）。 */
fun GithubApi.pinnedIssues(owner: String, name: String): List<PinnedIssue> {
    val data = graphql(
        """
        query(${'$'}owner: String!, ${'$'}name: String!) {
          repository(owner: ${'$'}owner, name: ${'$'}name) {
            pinnedIssues(first: 3) {
              nodes { issue { id number title state } }
            }
          }
          ${GraphQL.RATE_LIMIT_FRAGMENT}
        }
        """.trimIndent(),
        Json.objOf("owner" to owner, "name" to name),
    )
    return data.obj("repository")?.obj("pinnedIssues")?.arr("nodes")
        ?.mapNotNull { node ->
            val issue = (node as? Json.Obj)?.obj("issue") ?: return@mapNotNull null
            PinnedIssue(
                issueId = issue.str("id") ?: "",
                number = issue.long("number") ?: 0,
                title = issue.str("title") ?: "",
                state = issue.str("state") ?: "",
            )
        } ?: emptyList()
}

/** pinIssue / unpinIssue：置顶或取消置顶（每仓最多 3 个，需写权限）。 */
fun GithubApi.setIssuePinned(issueId: String, pinned: Boolean) {
    val op = if (pinned) "pinIssue" else "unpinIssue"
    val inputType = if (pinned) "PinIssueInput" else "UnpinIssueInput"
    graphql(
        """
        mutation(${'$'}input: $inputType!) {
          $op(input: ${'$'}input) { issue { id } }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf("issueId" to issueId)),
    )
}

/** deleteIssue：永久删除 Issue（需仓库管理员，UI 须红色二次确认）。 */
fun GithubApi.deleteIssueGraphQL(issueId: String) {
    graphql(
        """
        mutation(${'$'}input: DeleteIssueInput!) {
          deleteIssue(input: ${'$'}input) { clientMutationId }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf("issueId" to issueId)),
    )
}

// ---------------------------------------------------------------- Issue 类型

data class IssueTypeInfo(val id: String, val name: String, val description: String?)

/** 仓库/组织可用 Issue 类型（repository.issueTypes；未开启时为空）。 */
fun GithubApi.issueTypes(owner: String, name: String): List<IssueTypeInfo> {
    val data = graphql(
        """
        query(${'$'}owner: String!, ${'$'}name: String!) {
          repository(owner: ${'$'}owner, name: ${'$'}name) {
            issueTypes(first: 50) { nodes { id name description } }
          }
          ${GraphQL.RATE_LIMIT_FRAGMENT}
        }
        """.trimIndent(),
        Json.objOf("owner" to owner, "name" to name),
    )
    return data.obj("repository")?.obj("issueTypes")?.arr("nodes")
        ?.mapNotNull { node ->
            val o = node as? Json.Obj ?: return@mapNotNull null
            IssueTypeInfo(
                id = o.str("id") ?: return@mapNotNull null,
                name = o.str("name") ?: "",
                description = o.str("description"),
            )
        } ?: emptyList()
}

/** Issue 当前类型名；未设置返回 null。 */
fun GithubApi.issueTypeName(owner: String, name: String, number: Long): String? {
    val data = graphql(
        """
        query(${'$'}owner: String!, ${'$'}name: String!, ${'$'}number: Int!) {
          repository(owner: ${'$'}owner, name: ${'$'}name) {
            issue(number: ${'$'}number) { issueType { id name } }
          }
        }
        """.trimIndent(),
        Json.objOf("owner" to owner, "name" to name, "number" to number),
    )
    return data.obj("repository")?.obj("issue")?.obj("issueType")?.str("name")
}

/**
 * updateIssueIssueType：设置 Issue 类型；[issueTypeId] 为 null 时清除类型
 * （显式传 null，Json.objOf 会丢 null，故手动构造）。
 */
fun GithubApi.updateIssueType(issueId: String, issueTypeId: String?) {
    val input = LinkedHashMap<String, Json>()
    input["issueId"] = Json.Str(issueId)
    input["issueTypeId"] = issueTypeId?.let { Json.Str(it) } ?: Json.Null
    graphql(
        """
        mutation(${'$'}input: UpdateIssueIssueTypeInput!) {
          updateIssueIssueType(input: ${'$'}input) { issue { id } }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.Obj(input)),
    )
}

// ---------------------------------------------------------------- Issue 关联分支

data class LinkedBranch(val id: String, val refName: String?)

/** Issue 关联分支列表（issue.linkedBranches）。 */
fun GithubApi.issueLinkedBranches(owner: String, name: String, number: Long): List<LinkedBranch> {
    val data = graphql(
        """
        query(${'$'}owner: String!, ${'$'}name: String!, ${'$'}number: Int!) {
          repository(owner: ${'$'}owner, name: ${'$'}name) {
            issue(number: ${'$'}number) {
              linkedBranches(first: 20) {
                nodes { id ref { name } }
              }
            }
          }
          ${GraphQL.RATE_LIMIT_FRAGMENT}
        }
        """.trimIndent(),
        Json.objOf("owner" to owner, "name" to name, "number" to number),
    )
    return data.obj("repository")?.obj("issue")?.obj("linkedBranches")?.arr("nodes")
        ?.mapNotNull { node ->
            val o = node as? Json.Obj ?: return@mapNotNull null
            LinkedBranch(
                id = o.str("id") ?: return@mapNotNull null,
                refName = o.obj("ref")?.str("name"),
            )
        } ?: emptyList()
}

/**
 * createLinkedBranch：为 Issue 创建关联分支。
 * [oid] 起点提交 sha，[branchName] 可空（服务端按 Issue 编号生成）。
 */
fun GithubApi.createLinkedBranch(
    issueId: String, oid: String, branchName: String? = null,
    repositoryId: String? = null,
): String? {
    FinalTailLogic.validateSha(oid)?.let { throw IllegalArgumentException(it) }
    val data = graphql(
        """
        mutation(${'$'}input: CreateLinkedBranchInput!) {
          createLinkedBranch(input: ${'$'}input) {
            linkedBranch { id ref { name } }
          }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf(
            "issueId" to issueId,
            "oid" to oid.trim(),
            "name" to branchName?.takeIf { it.isNotBlank() },
            "repositoryId" to repositoryId,
        )),
    )
    return data.obj("createLinkedBranch")?.obj("linkedBranch")?.obj("ref")?.str("name")
}

/** deleteLinkedBranch：删除关联分支（分支本身一并删除，UI 须确认）。 */
fun GithubApi.deleteLinkedBranch(linkedBranchId: String) {
    graphql(
        """
        mutation(${'$'}input: DeleteLinkedBranchInput!) {
          deleteLinkedBranch(input: ${'$'}input) { clientMutationId }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf("linkedBranchId" to linkedBranchId)),
    )
}

// ---------------------------------------------------------------- PR 评审线程

data class ReviewThread(
    val id: String,
    val isResolved: Boolean,
    val isOutdated: Boolean,
    val path: String?,
    val firstCommentAuthor: String?,
    val firstCommentBody: String?,
    val commentCount: Long,
)

/** PR 评审线程列表（pullRequest.reviewThreads）。 */
fun GithubApi.pullReviewThreads(owner: String, name: String, number: Long): List<ReviewThread> {
    val data = graphql(
        """
        query(${'$'}owner: String!, ${'$'}name: String!, ${'$'}number: Int!) {
          repository(owner: ${'$'}owner, name: ${'$'}name) {
            pullRequest(number: ${'$'}number) {
              reviewThreads(first: 50) {
                nodes {
                  id isResolved isOutdated path
                  comments(first: 1) {
                    totalCount
                    nodes { author { login } body }
                  }
                }
              }
            }
          }
          ${GraphQL.RATE_LIMIT_FRAGMENT}
        }
        """.trimIndent(),
        Json.objOf("owner" to owner, "name" to name, "number" to number),
    )
    return data.obj("repository")?.obj("pullRequest")?.obj("reviewThreads")?.arr("nodes")
        ?.mapNotNull { node ->
            val o = node as? Json.Obj ?: return@mapNotNull null
            val comments = o.obj("comments")
            val first = comments?.arr("nodes")?.firstOrNull() as? Json.Obj
            ReviewThread(
                id = o.str("id") ?: return@mapNotNull null,
                isResolved = o.bool("isResolved") ?: false,
                isOutdated = o.bool("isOutdated") ?: false,
                path = o.str("path"),
                firstCommentAuthor = first?.obj("author")?.str("login"),
                firstCommentBody = first?.str("body"),
                commentCount = comments?.long("totalCount") ?: 0,
            )
        } ?: emptyList()
}

/** resolveReviewThread / unresolveReviewThread：解决或重开评审线程。 */
fun GithubApi.setReviewThreadResolved(threadId: String, resolved: Boolean) {
    val op = if (resolved) "resolveReviewThread" else "unresolveReviewThread"
    val inputType = if (resolved) "ResolveReviewThreadInput" else "UnresolveReviewThreadInput"
    graphql(
        """
        mutation(${'$'}input: $inputType!) {
          $op(input: ${'$'}input) { thread { id isResolved } }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf("threadId" to threadId)),
    )
}

// ---------------------------------------------------------------- PR 草稿 / 自动合并 / 文件已看

/** convertPullRequestToDraft：转为草稿。 */
fun GithubApi.convertPullToDraft(pullRequestId: String) {
    graphql(
        """
        mutation(${'$'}input: ConvertPullRequestToDraftInput!) {
          convertPullRequestToDraft(input: ${'$'}input) {
            pullRequest { id isDraft }
          }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf("pullRequestId" to pullRequestId)),
    )
}

/** markPullRequestReadyForReview：草稿转就绪。 */
fun GithubApi.markPullReadyForReview(pullRequestId: String) {
    graphql(
        """
        mutation(${'$'}input: MarkPullRequestReadyForReviewInput!) {
          markPullRequestReadyForReview(input: ${'$'}input) {
            pullRequest { id isDraft }
          }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf("pullRequestId" to pullRequestId)),
    )
}

data class AutoMergeState(val enabled: Boolean, val method: String?, val enabledBy: String?)

/** PR 自动合并状态（pullRequest.autoMergeRequest）。 */
fun GithubApi.pullAutoMergeState(owner: String, name: String, number: Long): AutoMergeState {
    val data = graphql(
        """
        query(${'$'}owner: String!, ${'$'}name: String!, ${'$'}number: Int!) {
          repository(owner: ${'$'}owner, name: ${'$'}name) {
            pullRequest(number: ${'$'}number) {
              autoMergeRequest {
                mergeMethod
                enabledBy { login }
              }
            }
          }
        }
        """.trimIndent(),
        Json.objOf("owner" to owner, "name" to name, "number" to number),
    )
    val req = data.obj("repository")?.obj("pullRequest")?.obj("autoMergeRequest")
    return AutoMergeState(
        enabled = req != null,
        method = req?.str("mergeMethod"),
        enabledBy = req?.obj("enabledBy")?.str("login"),
    )
}

/**
 * enablePullRequestAutoMerge：开启自动合并（检查通过后自动合并）。
 * [method] MERGE/SQUASH/REBASE；仓库未开启自动合并时服务端报错原样抛。
 */
fun GithubApi.enablePullAutoMerge(
    pullRequestId: String, method: String,
    commitHeadline: String? = null, commitBody: String? = null,
) {
    FinalTailLogic.validateAutoMergeMethod(method)
        ?.let { throw IllegalArgumentException(it) }
    graphql(
        """
        mutation(${'$'}input: EnablePullRequestAutoMergeInput!) {
          enablePullRequestAutoMerge(input: ${'$'}input) {
            pullRequest { id }
          }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf(
            "pullRequestId" to pullRequestId,
            "mergeMethod" to method,
            "commitHeadline" to commitHeadline?.takeIf { it.isNotBlank() },
            "commitBody" to commitBody?.takeIf { it.isNotBlank() },
        )),
    )
}

/** disablePullRequestAutoMerge：关闭自动合并。 */
fun GithubApi.disablePullAutoMerge(pullRequestId: String) {
    graphql(
        """
        mutation(${'$'}input: DisablePullRequestAutoMergeInput!) {
          disablePullRequestAutoMerge(input: ${'$'}input) {
            pullRequest { id }
          }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf("pullRequestId" to pullRequestId)),
    )
}

data class PullFileViewed(val path: String, val viewedState: String?)

/** PR 文件已看状态（pullRequest.files.viewerViewedState）。 */
fun GithubApi.pullFilesViewed(owner: String, name: String, number: Long): List<PullFileViewed> {
    val data = graphql(
        """
        query(${'$'}owner: String!, ${'$'}name: String!, ${'$'}number: Int!) {
          repository(owner: ${'$'}owner, name: ${'$'}name) {
            pullRequest(number: ${'$'}number) {
              files(first: 100) {
                nodes { path viewerViewedState }
              }
            }
          }
          ${GraphQL.RATE_LIMIT_FRAGMENT}
        }
        """.trimIndent(),
        Json.objOf("owner" to owner, "name" to name, "number" to number),
    )
    return data.obj("repository")?.obj("pullRequest")?.obj("files")?.arr("nodes")
        ?.mapNotNull { node ->
            val o = node as? Json.Obj ?: return@mapNotNull null
            PullFileViewed(
                path = o.str("path") ?: return@mapNotNull null,
                viewedState = o.str("viewerViewedState"),
            )
        } ?: emptyList()
}

/** markFileAsViewed / unmarkFileAsViewed：标记 PR 文件已看/未看。 */
fun GithubApi.setPullFileViewed(pullRequestId: String, path: String, viewed: Boolean) {
    val op = if (viewed) "markFileAsViewed" else "unmarkFileAsViewed"
    val inputType = if (viewed) "MarkFileAsViewedInput" else "UnmarkFileAsViewedInput"
    graphql(
        """
        mutation(${'$'}input: $inputType!) {
          $op(input: ${'$'}input) { pullRequest { id } }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf(
            "pullRequestId" to pullRequestId, "path" to path,
        )),
    )
}

// ---------------------------------------------------------------- 合并队列

data class MergeQueueEntry(
    val position: Long?,
    val state: String?,
    val pullRequestNumber: Long?,
    val pullRequestTitle: String?,
)

/**
 * 仓库合并队列条目（repository.mergeQueue(branch)）。
 * 仓库未开启合并队列时返回空列表（mergeQueue 为 null）。
 */
fun GithubApi.mergeQueueEntries(
    owner: String, name: String, branch: String,
): List<MergeQueueEntry> {
    val data = graphql(
        """
        query(${'$'}owner: String!, ${'$'}name: String!, ${'$'}branch: String!) {
          repository(owner: ${'$'}owner, name: ${'$'}name) {
            mergeQueue(branch: ${'$'}branch) {
              entries(first: 50) {
                nodes {
                  position state
                  pullRequest { number title }
                }
              }
            }
          }
          ${GraphQL.RATE_LIMIT_FRAGMENT}
        }
        """.trimIndent(),
        Json.objOf("owner" to owner, "name" to name, "branch" to branch),
    )
    return data.obj("repository")?.obj("mergeQueue")?.obj("entries")?.arr("nodes")
        ?.mapNotNull { node ->
            val o = node as? Json.Obj ?: return@mapNotNull null
            MergeQueueEntry(
                position = o.long("position"),
                state = o.str("state"),
                pullRequestNumber = o.obj("pullRequest")?.long("number"),
                pullRequestTitle = o.obj("pullRequest")?.str("title"),
            )
        } ?: emptyList()
}

/** enqueuePullRequest：把 PR 加入合并队列（需仓库开启合并队列）。 */
fun GithubApi.enqueuePull(pullRequestId: String) {
    graphql(
        """
        mutation(${'$'}input: EnqueuePullRequestInput!) {
          enqueuePullRequest(input: ${'$'}input) {
            mergeQueueEntry { position state }
          }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf("pullRequestId" to pullRequestId)),
    )
}

/** dequeuePullRequest：把 PR 移出合并队列。 */
fun GithubApi.dequeuePull(pullRequestId: String) {
    graphql(
        """
        mutation(${'$'}input: DequeuePullRequestInput!) {
          dequeuePullRequest(input: ${'$'}input) { clientMutationId }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf("pullRequestId" to pullRequestId)),
    )
}
