package com.prism.githubclient.api

import com.prism.githubclient.core.GraphQL
import com.prism.githubclient.core.Json

/**
 * GraphQL 面（公开 schema）：贡献日历 / 置顶 / Discussions / ProjectsV2 / Blame 等
 * REST 没有的功能。查询走 GithubApi.graphql 的缓存与点数纪律。
 */

// ---- 贡献日历 ----

data class ContributionDay(val date: String, val count: Long)
data class ContributionCalendar(val total: Long, val weeks: List<List<ContributionDay>>)

object ContributionParse {
    /** 贡献强度分级 0..4（热力图配色档位）。 */
    fun level(count: Long): Int = when {
        count <= 0 -> 0
        count <= 3 -> 1
        count <= 6 -> 2
        count <= 9 -> 3
        else -> 4
    }

    fun calendar(data: Json.Obj): ContributionCalendar? {
        val cal = data.obj("user")?.obj("contributionsCollection")
            ?.obj("contributionCalendar") ?: return null
        val weeks = cal.arr("weeks").mapNotNull { w ->
            (w as? Json.Obj)?.arr("contributionDays")?.mapNotNull { d ->
                (d as? Json.Obj)?.let {
                    ContributionDay(it.str("date") ?: "", it.long("contributionCount") ?: 0)
                }
            }
        }
        return ContributionCalendar(cal.long("totalContributions") ?: 0, weeks)
    }
}

fun GithubApi.contributionCalendar(login: String): ContributionCalendar? {
    val data = graphql(
        """
        query(${'$'}login: String!) {
          user(login: ${'$'}login) {
            contributionsCollection {
              contributionCalendar {
                totalContributions
                weeks { contributionDays { date contributionCount } }
              }
            }
          }
          ${GraphQL.RATE_LIMIT_FRAGMENT}
        }
        """.trimIndent(),
        Json.objOf("login" to login),
    )
    return ContributionParse.calendar(data)
}

// ---- 置顶仓库（只读；写入无公开接口）----

object PinnedParse {
    fun repos(data: Json.Obj): List<Repo> =
        data.obj("user")?.obj("pinnedItems")?.arr("nodes")
            ?.mapNotNull { n ->
                val o = n as? Json.Obj ?: return@mapNotNull null
                val full = o.str("nameWithOwner") ?: return@mapNotNull null
                Repo(
                    id = 0,
                    fullName = full,
                    owner = full.substringBefore('/'),
                    name = o.str("name") ?: full.substringAfter('/'),
                    description = o.str("description"),
                    private = o.bool("isPrivate") ?: false,
                    fork = o.bool("isFork") ?: false,
                    language = o.obj("primaryLanguage")?.str("name"),
                    stars = o.long("stargazerCount") ?: 0,
                    forks = o.long("forkCount") ?: 0,
                    defaultBranch = o.obj("defaultBranchRef")?.str("name") ?: "main",
                    updatedAt = o.str("updatedAt"),
                    htmlUrl = o.str("url"),
                    topics = emptyList(),
                )
            } ?: emptyList()
}

fun GithubApi.pinnedRepos(login: String): List<Repo> {
    val data = graphql(
        """
        query(${'$'}login: String!) {
          user(login: ${'$'}login) {
            pinnedItems(first: 6, types: REPOSITORY) {
              nodes {
                ... on Repository {
                  name nameWithOwner description url isPrivate isFork
                  stargazerCount forkCount updatedAt
                  primaryLanguage { name }
                  defaultBranchRef { name }
                }
              }
            }
          }
          ${GraphQL.RATE_LIMIT_FRAGMENT}
        }
        """.trimIndent(),
        Json.objOf("login" to login),
    )
    return PinnedParse.repos(data)
}

// ---- Discussions ----

data class DiscussionCategory(val id: String, val name: String, val isAnswerable: Boolean)
data class Discussion(
    val id: String, val number: Long, val title: String, val body: String?,
    val author: String, val category: String, val createdAt: String?,
    val comments: Long, val upvotes: Long, val closed: Boolean,
    val answerChosen: Boolean, val viewerHasUpvoted: Boolean,
)
data class DiscussionComment(
    val id: String, val author: String, val body: String?,
    val createdAt: String?, val upvotes: Long, val isAnswer: Boolean,
)

object DiscussionParse {
    fun discussion(o: Json.Obj): Discussion = Discussion(
        id = o.str("id") ?: "",
        number = o.long("number") ?: 0,
        title = o.str("title") ?: "",
        body = o.str("body"),
        author = o.obj("author")?.str("login") ?: "",
        category = o.obj("category")?.str("name") ?: "",
        createdAt = o.str("createdAt"),
        comments = o.obj("comments")?.long("totalCount") ?: 0,
        upvotes = o.long("upvoteCount") ?: 0,
        closed = o.bool("closed") ?: false,
        answerChosen = o.obj("answer") != null,
        viewerHasUpvoted = o.bool("viewerHasUpvoted") ?: false,
    )

    fun comment(o: Json.Obj): DiscussionComment = DiscussionComment(
        id = o.str("id") ?: "",
        author = o.obj("author")?.str("login") ?: "",
        body = o.str("body"),
        createdAt = o.str("createdAt"),
        upvotes = o.long("upvoteCount") ?: 0,
        isAnswer = o.bool("isAnswer") ?: false,
    )

    fun categories(data: Json.Obj): List<DiscussionCategory> =
        data.obj("repository")?.obj("discussionCategories")?.arr("nodes")
            ?.mapNotNull { n ->
                (n as? Json.Obj)?.let {
                    DiscussionCategory(
                        it.str("id") ?: "", it.str("name") ?: "",
                        it.bool("isAnswerable") ?: false,
                    )
                }
            } ?: emptyList()
}

private const val DISCUSSION_FIELDS =
    "id number title body createdAt closed upvoteCount viewerHasUpvoted " +
        "author { login } category { name } comments { totalCount } answer { id }"

fun GithubApi.discussions(owner: String, name: String): List<Discussion> {
    val data = graphql(
        """
        query(${'$'}owner: String!, ${'$'}name: String!) {
          repository(owner: ${'$'}owner, name: ${'$'}name) {
            discussions(first: 30, orderBy: {field: CREATED_AT, direction: DESC}) {
              nodes { $DISCUSSION_FIELDS }
            }
          }
          ${GraphQL.RATE_LIMIT_FRAGMENT}
        }
        """.trimIndent(),
        Json.objOf("owner" to owner, "name" to name),
    )
    return data.obj("repository")?.obj("discussions")?.arr("nodes")
        ?.mapNotNull { (it as? Json.Obj)?.let(DiscussionParse::discussion) } ?: emptyList()
}

fun GithubApi.discussionDetail(
    owner: String, name: String, number: Long,
): Pair<Discussion, List<DiscussionComment>> {
    val data = graphql(
        """
        query(${'$'}owner: String!, ${'$'}name: String!, ${'$'}number: Int!) {
          repository(owner: ${'$'}owner, name: ${'$'}name) {
            discussion(number: ${'$'}number) {
              $DISCUSSION_FIELDS
              comments(first: 50) {
                nodes { id body createdAt upvoteCount isAnswer author { login } }
              }
            }
          }
          ${GraphQL.RATE_LIMIT_FRAGMENT}
        }
        """.trimIndent(),
        Json.objOf("owner" to owner, "name" to name, "number" to number),
    )
    val d = data.obj("repository")?.obj("discussion")
        ?: throw com.prism.githubclient.core.GraphQLException("Discussion 不存在")
    val comments = d.obj("comments")?.arr("nodes")
        ?.mapNotNull { (it as? Json.Obj)?.let(DiscussionParse::comment) } ?: emptyList()
    return DiscussionParse.discussion(d) to comments
}

/** 新建 Discussion 需要仓库 ID 与分类 ID，一并取回。 */
fun GithubApi.discussionCategories(owner: String, name: String): Pair<String, List<DiscussionCategory>> {
    val data = graphql(
        """
        query(${'$'}owner: String!, ${'$'}name: String!) {
          repository(owner: ${'$'}owner, name: ${'$'}name) {
            id
            discussionCategories(first: 20) { nodes { id name isAnswerable } }
          }
          ${GraphQL.RATE_LIMIT_FRAGMENT}
        }
        """.trimIndent(),
        Json.objOf("owner" to owner, "name" to name),
    )
    val repoId = data.obj("repository")?.str("id") ?: ""
    return repoId to DiscussionParse.categories(data)
}

fun GithubApi.createDiscussion(repoId: String, categoryId: String, title: String, body: String): Long {
    val data = graphql(
        """
        mutation(${'$'}input: CreateDiscussionInput!) {
          createDiscussion(input: ${'$'}input) { discussion { number } }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf(
            "repositoryId" to repoId, "categoryId" to categoryId,
            "title" to title, "body" to body,
        )),
    )
    return data.obj("createDiscussion")?.obj("discussion")?.long("number") ?: 0
}

fun GithubApi.addDiscussionComment(discussionId: String, body: String) {
    graphql(
        """
        mutation(${'$'}input: AddDiscussionCommentInput!) {
          addDiscussionComment(input: ${'$'}input) { comment { id } }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf("discussionId" to discussionId, "body" to body)),
    )
}

fun GithubApi.setDiscussionClosed(discussionId: String, closed: Boolean) {
    val op = if (closed) "closeDiscussion" else "reopenDiscussion"
    val inputType = if (closed) "CloseDiscussionInput" else "ReopenDiscussionInput"
    graphql(
        """
        mutation(${'$'}input: $inputType!) {
          $op(input: ${'$'}input) { discussion { id } }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf("discussionId" to discussionId)),
    )
}

fun GithubApi.setUpvote(subjectId: String, upvote: Boolean) {
    val op = if (upvote) "addUpvote" else "removeUpvote"
    val inputType = if (upvote) "AddUpvoteInput" else "RemoveUpvoteInput"
    graphql(
        """
        mutation(${'$'}input: $inputType!) {
          $op(input: ${'$'}input) { subject { id } }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf("subjectId" to subjectId)),
    )
}

fun GithubApi.setDiscussionAnswer(commentId: String, mark: Boolean) {
    val op = if (mark) "markDiscussionCommentAsAnswer" else "unmarkDiscussionCommentAsAnswer"
    val inputType = if (mark) "MarkDiscussionCommentAsAnswerInput"
        else "UnmarkDiscussionCommentAsAnswerInput"
    graphql(
        """
        mutation(${'$'}input: $inputType!) {
          $op(input: ${'$'}input) { discussion { id } }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf("id" to commentId)),
    )
}

// ---- ProjectsV2 ----

data class ProjectInfo(
    val id: String, val number: Long, val title: String,
    val description: String?, val closed: Boolean,
    val updatedAt: String?, val itemCount: Long,
)
data class ProjectStatusOption(val id: String, val name: String)
data class ProjectItem(val id: String, val title: String, val status: String?)
data class ProjectBoard(
    val title: String,
    val statusFieldId: String?,
    val statusOptions: List<ProjectStatusOption>,
    val items: List<ProjectItem>,
)

object ProjectParse {
    fun projects(nodes: List<Json>): List<ProjectInfo> = nodes.mapNotNull { n ->
        (n as? Json.Obj)?.let { o ->
            ProjectInfo(
                id = o.str("id") ?: "",
                number = o.long("number") ?: 0,
                title = o.str("title") ?: "",
                description = o.str("shortDescription"),
                closed = o.bool("closed") ?: false,
                updatedAt = o.str("updatedAt"),
                itemCount = o.obj("items")?.long("totalCount") ?: 0,
            )
        }
    }

    fun board(data: Json.Obj): ProjectBoard? {
        val proj = data.obj("node") ?: return null
        val fields = proj.obj("fields")?.arr("nodes")
            ?.mapNotNull { it as? Json.Obj } ?: emptyList()
        val statusField = fields.firstOrNull {
            it.str("name")?.equals("Status", true) == true && it["options"] != null
        } ?: fields.firstOrNull { it["options"] != null }
        val options = statusField?.arr("options")?.mapNotNull { o ->
            (o as? Json.Obj)?.let {
                ProjectStatusOption(it.str("id") ?: "", it.str("name") ?: "")
            }
        } ?: emptyList()
        val statusFieldName = statusField?.str("name")
        val items = proj.obj("items")?.arr("nodes")?.mapNotNull { n ->
            val o = n as? Json.Obj ?: return@mapNotNull null
            val content = o.obj("content")
            val title = content?.str("title") ?: "(无标题)"
            val number = content?.long("number")
            val status = o.obj("fieldValues")?.arr("nodes")
                ?.mapNotNull { it as? Json.Obj }
                ?.firstOrNull {
                    it.obj("field")?.str("name") == statusFieldName && it.str("name") != null
                }?.str("name")
            ProjectItem(
                id = o.str("id") ?: "",
                title = if (number != null) "#$number $title" else title,
                status = status,
            )
        } ?: emptyList()
        return ProjectBoard(
            title = proj.str("title") ?: "",
            statusFieldId = statusField?.str("id"),
            statusOptions = options,
            items = items,
        )
    }

    /** 看板分组：按状态选项顺序分组，无状态归「未分类」，空组保留。 */
    fun groupByStatus(board: ProjectBoard): List<Pair<String, List<ProjectItem>>> {
        val groups = board.statusOptions.map { opt ->
            opt.name to board.items.filter { it.status == opt.name }
        }
        val uncategorized = board.items.filter { item ->
            board.statusOptions.none { it.name == item.status }
        }
        return if (uncategorized.isEmpty()) groups
            else groups + ("未分类" to uncategorized)
    }
}

private const val PROJECT_FIELDS =
    "id number title shortDescription closed updatedAt items { totalCount }"

fun GithubApi.myProjects(): List<ProjectInfo> {
    val data = graphql(
        """
        query {
          viewer { projectsV2(first: 20) { nodes { $PROJECT_FIELDS } } }
          ${GraphQL.RATE_LIMIT_FRAGMENT}
        }
        """.trimIndent(),
    )
    return ProjectParse.projects(
        data.obj("viewer")?.obj("projectsV2")?.arr("nodes") ?: emptyList())
}

fun GithubApi.repoProjects(owner: String, name: String): List<ProjectInfo> {
    val data = graphql(
        """
        query(${'$'}owner: String!, ${'$'}name: String!) {
          repository(owner: ${'$'}owner, name: ${'$'}name) {
            projectsV2(first: 20) { nodes { $PROJECT_FIELDS } }
          }
          ${GraphQL.RATE_LIMIT_FRAGMENT}
        }
        """.trimIndent(),
        Json.objOf("owner" to owner, "name" to name),
    )
    return ProjectParse.projects(
        data.obj("repository")?.obj("projectsV2")?.arr("nodes") ?: emptyList())
}

fun GithubApi.projectBoard(projectId: String): ProjectBoard? {
    val data = graphql(
        """
        query(${'$'}id: ID!) {
          node(id: ${'$'}id) {
            ... on ProjectV2 {
              title
              fields(first: 20) {
                nodes {
                  ... on ProjectV2SingleSelectField {
                    id name options { id name }
                  }
                }
              }
              items(first: 50) {
                nodes {
                  id
                  content {
                    ... on Issue { title number }
                    ... on PullRequest { title number }
                    ... on DraftIssue { title }
                  }
                  fieldValues(first: 10) {
                    nodes {
                      ... on ProjectV2ItemFieldSingleSelectValue {
                        name
                        field { ... on ProjectV2SingleSelectField { name } }
                      }
                    }
                  }
                }
              }
            }
          }
          ${GraphQL.RATE_LIMIT_FRAGMENT}
        }
        """.trimIndent(),
        Json.objOf("id" to projectId),
    )
    return ProjectParse.board(data)
}

fun GithubApi.updateProjectItemStatus(
    projectId: String, itemId: String, fieldId: String, optionId: String,
) {
    graphql(
        """
        mutation(${'$'}input: UpdateProjectV2ItemFieldValueInput!) {
          updateProjectV2ItemFieldValue(input: ${'$'}input) {
            projectV2Item { id }
          }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf(
            "projectId" to projectId, "itemId" to itemId, "fieldId" to fieldId,
            "value" to Json.objOf("singleSelectOptionId" to optionId),
        )),
    )
}

fun GithubApi.addProjectDraft(projectId: String, title: String, body: String) {
    graphql(
        """
        mutation(${'$'}input: AddProjectV2DraftIssueInput!) {
          addProjectV2DraftIssue(input: ${'$'}input) {
            projectItem { id }
          }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf(
            "projectId" to projectId, "title" to title, "body" to body,
        )),
    )
}

// ---- Blame 逐行归属 ----

data class BlameRange(
    val startLine: Long, val endLine: Long, val oid: String,
    val headline: String, val author: String, val committedAt: String?,
)

object BlameParse {
    fun ranges(data: Json.Obj): List<BlameRange> =
        data.obj("repository")?.obj("object")?.obj("blame")?.arr("ranges")
            ?.mapNotNull { n ->
                val o = n as? Json.Obj ?: return@mapNotNull null
                val commit = o.obj("commit")
                BlameRange(
                    startLine = o.long("startingLine") ?: 0,
                    endLine = o.long("endingLine") ?: 0,
                    oid = commit?.str("oid") ?: "",
                    headline = commit?.str("messageHeadline") ?: "",
                    author = commit?.obj("author")?.obj("user")?.str("login")
                        ?: commit?.obj("author")?.str("name") ?: "",
                    committedAt = commit?.str("committedDate"),
                )
            } ?: emptyList()

    /** 行号区间文案：单行只显一行。 */
    fun lineLabel(r: BlameRange): String =
        if (r.startLine == r.endLine) "L${r.startLine}"
        else "L${r.startLine}–L${r.endLine}"
}

fun GithubApi.blame(owner: String, name: String, ref: String, path: String): List<BlameRange> {
    val data = graphql(
        """
        query(${'$'}owner: String!, ${'$'}name: String!, ${'$'}expr: String!) {
          repository(owner: ${'$'}owner, name: ${'$'}name) {
            object(expression: ${'$'}expr) {
              ... on Blob {
                blame {
                  ranges {
                    startingLine endingLine
                    commit {
                      oid messageHeadline committedDate
                      author { name user { login } }
                    }
                  }
                }
              }
            }
          }
          ${GraphQL.RATE_LIMIT_FRAGMENT}
        }
        """.trimIndent(),
        Json.objOf("owner" to owner, "name" to name, "expr" to "$ref:$path"),
    )
    return BlameParse.ranges(data)
}

// ---- Issue 层级（父 / 子 Issue）----

data class IssueRef(val id: String, val number: Long, val title: String, val state: String)
data class IssueHierarchy(
    val issueId: String,
    val parent: IssueRef?,
    val subIssues: List<IssueRef>,
)

object IssueHierarchyParse {
    fun ref(o: Json.Obj): IssueRef = IssueRef(
        id = o.str("id") ?: "",
        number = o.long("number") ?: 0,
        title = o.str("title") ?: "",
        state = o.str("state") ?: "",
    )

    fun hierarchy(data: Json.Obj): IssueHierarchy? {
        val issue = data.obj("repository")?.obj("issue") ?: return null
        return IssueHierarchy(
            issueId = issue.str("id") ?: "",
            parent = issue.obj("parent")?.let(::ref),
            subIssues = issue.obj("subIssues")?.arr("nodes")
                ?.mapNotNull { (it as? Json.Obj)?.let(::ref) } ?: emptyList(),
        )
    }
}

fun GithubApi.issueHierarchy(owner: String, name: String, number: Long): IssueHierarchy? {
    val data = graphql(
        """
        query(${'$'}owner: String!, ${'$'}name: String!, ${'$'}number: Int!) {
          repository(owner: ${'$'}owner, name: ${'$'}name) {
            issue(number: ${'$'}number) {
              id
              parent { id number title state }
              subIssues(first: 30) {
                totalCount
                nodes { id number title state }
              }
            }
          }
          ${GraphQL.RATE_LIMIT_FRAGMENT}
        }
        """.trimIndent(),
        Json.objOf("owner" to owner, "name" to name, "number" to number),
    )
    return IssueHierarchyParse.hierarchy(data)
}

/** 按编号解析 Issue 节点 ID（addSubIssue 需要 ID 而非编号）。 */
fun GithubApi.issueNodeId(owner: String, name: String, number: Long): String {
    val data = graphql(
        """
        query(${'$'}owner: String!, ${'$'}name: String!, ${'$'}number: Int!) {
          repository(owner: ${'$'}owner, name: ${'$'}name) {
            issue(number: ${'$'}number) { id }
          }
        }
        """.trimIndent(),
        Json.objOf("owner" to owner, "name" to name, "number" to number),
    )
    return data.obj("repository")?.obj("issue")?.str("id")
        ?: throw com.prism.githubclient.core.GraphQLException("Issue #$number 不存在")
}

fun GithubApi.setSubIssue(issueId: String, subIssueId: String, add: Boolean) {
    val op = if (add) "addSubIssue" else "removeSubIssue"
    val inputType = if (add) "AddSubIssueInput" else "RemoveSubIssueInput"
    graphql(
        """
        mutation(${'$'}input: $inputType!) {
          $op(input: ${'$'}input) { issue { id } }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf(
            "issueId" to issueId, "subIssueId" to subIssueId,
        )),
    )
}

// ---- 用户状态 ----

data class UserStatus(val emoji: String?, val message: String?, val busy: Boolean)

object UserStatusParse {
    fun status(data: Json.Obj): UserStatus? {
        val s = data.obj("viewer")?.obj("status") ?: return null
        return UserStatus(
            emoji = s.str("emoji"),
            message = s.str("message"),
            busy = s.bool("indicatesLimitedAvailability") ?: false,
        )
    }

    /** 状态文案：无状态时提示未设置。 */
    fun label(s: UserStatus?): String {
        if (s == null || (s.emoji.isNullOrBlank() && s.message.isNullOrBlank())) {
            return "未设置状态"
        }
        return listOfNotNull(
            s.emoji?.takeIf { it.isNotBlank() },
            s.message?.takeIf { it.isNotBlank() },
            if (s.busy) "忙碌中" else null,
        ).joinToString(" ")
    }
}

fun GithubApi.myStatus(): UserStatus? {
    val data = graphql(
        """
        query {
          viewer { status { emoji message indicatesLimitedAvailability } }
          ${GraphQL.RATE_LIMIT_FRAGMENT}
        }
        """.trimIndent(),
    )
    return UserStatusParse.status(data)
}

fun GithubApi.changeMyStatus(emoji: String?, message: String?, busy: Boolean) {
    graphql(
        """
        mutation(${'$'}input: ChangeUserStatusInput!) {
          changeUserStatus(input: ${'$'}input) {
            status { emoji message indicatesLimitedAvailability }
          }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf(
            "emoji" to emoji?.takeIf { it.isNotBlank() },
            "message" to message?.takeIf { it.isNotBlank() },
            "limitedAvailability" to busy,
        )),
    )
}

fun GithubApi.clearMyStatus() {
    graphql(
        """
        mutation {
          changeUserStatus(input: {}) { status { message } }
        }
        """.trimIndent(),
    )
}
