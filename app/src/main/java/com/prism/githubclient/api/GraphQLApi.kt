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
