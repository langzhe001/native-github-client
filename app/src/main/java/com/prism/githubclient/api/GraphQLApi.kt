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
