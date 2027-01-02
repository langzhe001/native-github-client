package com.prism.githubclient

import com.prism.githubclient.core.HttpPolicy
import com.prism.githubclient.core.Markdown
import com.prism.githubclient.core.MarkdownLinks
import com.prism.githubclient.core.Json
import com.prism.githubclient.core.Paths
import com.prism.githubclient.core.Redact
import com.prism.githubclient.core.SigningSecrets
import com.prism.githubclient.core.Whitelist
import com.prism.githubclient.core.WorkflowForm
import com.prism.githubclient.core.WorkflowGen
import com.prism.githubclient.core.DownloadKind
import com.prism.githubclient.core.DownloadMethod
import com.prism.githubclient.core.DownloadMethodLogic
import com.prism.githubclient.core.DownloadLogic
import com.prism.githubclient.core.DownloadRecord
import com.prism.githubclient.core.DownloadStatus
import com.prism.githubclient.core.TimeFmt
import com.prism.githubclient.core.DeployKind
import com.prism.githubclient.core.DeployPlanner
import com.prism.githubclient.core.OpsTemplate
import com.prism.githubclient.core.OpsTemplates
import com.prism.githubclient.core.RepoSettingsTemplate
import com.prism.githubclient.core.TemplateSecret
import com.prism.githubclient.core.TemplateVariable
import com.prism.githubclient.core.ActionsHealth
import com.prism.githubclient.core.AlertHealth
import com.prism.githubclient.core.HealthJudge
import com.prism.githubclient.core.HealthLevel
import com.prism.githubclient.core.RepoHealth
import com.prism.githubclient.api.downloadSource
import com.prism.githubclient.api.updateDependabotAlert
import com.prism.githubclient.api.updateSecretScanningAlert
import com.prism.githubclient.api.securityAdvisories
import com.prism.githubclient.api.createRuleset
import com.prism.githubclient.api.updateRuleset
import com.prism.githubclient.api.branchRules
import com.prism.githubclient.api.trafficViews
import com.prism.githubclient.api.trafficClones
import com.prism.githubclient.api.trafficPopularPaths
import com.prism.githubclient.api.trafficPopularReferrers
import com.prism.githubclient.api.statsCommitActivity
import com.prism.githubclient.api.statsPunchCard
import com.prism.githubclient.api.commitCheckRuns
import com.prism.githubclient.api.checkSuiteRuns
import com.prism.githubclient.api.checkRunAnnotations
import com.prism.githubclient.api.commitCombinedStatus
import com.prism.githubclient.api.deployments
import com.prism.githubclient.api.deploymentStatuses
import com.prism.githubclient.api.mergeUpstream
import com.prism.githubclient.api.mergeBranches
import com.prism.githubclient.api.requestPagesBuild
import com.prism.githubclient.api.latestPagesBuild
import com.prism.githubclient.api.webhookDeliveries
import com.prism.githubclient.api.redeliverWebhook
import com.prism.githubclient.api.createAutolink
import com.prism.githubclient.api.deleteAutolink
import com.prism.githubclient.api.privateVulnerabilityReporting
import com.prism.githubclient.api.setPrivateVulnerabilityReporting
import com.prism.githubclient.api.environmentDetail
import com.prism.githubclient.api.updateEnvironmentProtection
import com.prism.githubclient.api.updateCommitComment
import com.prism.githubclient.api.deleteCommitComment
import com.prism.githubclient.api.repoTeams
import com.prism.githubclient.api.gitBlob
import com.prism.githubclient.api.matchingRefs
import com.prism.githubclient.api.releaseById
import com.prism.githubclient.api.renameReleaseAsset
import com.prism.githubclient.api.dependabotConfig
import com.prism.githubclient.api.saveDependabotConfig
import com.prism.githubclient.core.ActionsTailLogic
import com.prism.githubclient.api.workflowById
import com.prism.githubclient.api.setWorkflowEnabled
import com.prism.githubclient.api.workflowRunsOf
import com.prism.githubclient.api.workflowTiming
import com.prism.githubclient.api.runDetail
import com.prism.githubclient.api.runAttemptDetail
import com.prism.githubclient.api.runAttemptJobs
import com.prism.githubclient.api.runTiming
import com.prism.githubclient.api.jobDetail
import com.prism.githubclient.api.rerunJob
import com.prism.githubclient.api.approveRun
import com.prism.githubclient.api.forceCancelRun
import com.prism.githubclient.api.deleteRunLogs
import com.prism.githubclient.api.pendingDeployments
import com.prism.githubclient.api.reviewPendingDeployments
import com.prism.githubclient.api.repositoryDispatch
import com.prism.githubclient.api.setRepoActionsPermissions
import com.prism.githubclient.api.repoActionsAccess
import com.prism.githubclient.api.setRepoActionsAccess
import com.prism.githubclient.api.repoSelectedActions
import com.prism.githubclient.api.setRepoSelectedActions
import com.prism.githubclient.api.repoArtifactRetention
import com.prism.githubclient.api.setRepoArtifactRetention
import com.prism.githubclient.api.repoForkApproval
import com.prism.githubclient.api.setRepoForkApproval
import com.prism.githubclient.api.repoForkPrivate
import com.prism.githubclient.api.setRepoForkPrivate
import com.prism.githubclient.api.orgActionsPermissions
import com.prism.githubclient.api.setOrgActionsPermissions
import com.prism.githubclient.api.orgActionsSelectedRepos
import com.prism.githubclient.api.setOrgActionsSelectedRepos
import com.prism.githubclient.api.addOrgActionsSelectedRepo
import com.prism.githubclient.api.removeOrgActionsSelectedRepo
import com.prism.githubclient.api.orgSelectedActions
import com.prism.githubclient.api.setOrgSelectedActions
import com.prism.githubclient.api.orgWorkflowPermissions
import com.prism.githubclient.api.setOrgWorkflowPermissions
import com.prism.githubclient.api.orgArtifactRetention
import com.prism.githubclient.api.setOrgArtifactRetention
import com.prism.githubclient.api.orgForkApproval
import com.prism.githubclient.api.setOrgForkApproval
import com.prism.githubclient.api.orgForkPrivate
import com.prism.githubclient.api.setOrgForkPrivate
import com.prism.githubclient.api.repoCacheUsage
import com.prism.githubclient.api.orgCacheUsage
import com.prism.githubclient.api.orgCacheUsageByRepo
import com.prism.githubclient.api.repoCaches
import com.prism.githubclient.api.deleteRepoCache
import com.prism.githubclient.api.deleteRepoCachesByKey
import com.prism.githubclient.api.repoCacheStorageLimit
import com.prism.githubclient.api.setRepoCacheStorageLimit
import com.prism.githubclient.api.repoCacheRetentionLimit
import com.prism.githubclient.api.setRepoCacheRetentionLimit
import com.prism.githubclient.api.orgCacheStorageLimit
import com.prism.githubclient.api.setOrgCacheStorageLimit
import com.prism.githubclient.api.orgCacheRetentionLimit
import com.prism.githubclient.api.setOrgCacheRetentionLimit
import com.prism.githubclient.api.repoRunners
import com.prism.githubclient.api.repoRunner
import com.prism.githubclient.api.deleteRepoRunner
import com.prism.githubclient.api.repoRunnerRegistrationToken
import com.prism.githubclient.api.repoRunnerRemoveToken
import com.prism.githubclient.api.repoRunnerDownloads
import com.prism.githubclient.api.orgRunners
import com.prism.githubclient.api.orgRunner
import com.prism.githubclient.api.deleteOrgRunner
import com.prism.githubclient.api.orgRunnerRegistrationToken
import com.prism.githubclient.api.orgRunnerRemoveToken
import com.prism.githubclient.api.orgRunnerDownloads
import com.prism.githubclient.api.orgRunnerGroups
import com.prism.githubclient.api.orgRunnerGroup
import com.prism.githubclient.api.createOrgRunnerGroup
import com.prism.githubclient.api.updateOrgRunnerGroup
import com.prism.githubclient.api.deleteOrgRunnerGroup
import com.prism.githubclient.api.orgRunnerGroupRunners
import com.prism.githubclient.api.setOrgRunnerGroupRunners
import com.prism.githubclient.api.addRunnerToGroup
import com.prism.githubclient.api.removeRunnerFromGroup
import com.prism.githubclient.api.orgRunnerGroupRepos
import com.prism.githubclient.api.setOrgRunnerGroupRepos
import com.prism.githubclient.api.addRepoToRunnerGroup
import com.prism.githubclient.api.removeRepoFromRunnerGroup
import com.prism.githubclient.api.orgBillingActions
import com.prism.githubclient.api.orgBillingSharedStorage
import com.prism.githubclient.crypto.Blake2b
import com.prism.githubclient.crypto.SealedBox
import com.prism.githubclient.api.SecretNames
import com.prism.githubclient.api.ZipExtract
import com.prism.githubclient.crypto.Pkcs12Keystore
import com.prism.githubclient.crypto.SigningForm
import com.prism.githubclient.crypto.SigningValidation
import com.prism.githubclient.core.CacheBackend
import com.prism.githubclient.core.CacheEntry
import com.prism.githubclient.core.PageCache
import com.prism.githubclient.api.CacheMissException
import com.prism.githubclient.api.GithubApi
import com.prism.githubclient.net.GithubHttp
import com.prism.githubclient.core.AccountLogic
import com.prism.githubclient.core.AccountVault
import com.prism.githubclient.core.RefreshGate
import com.prism.githubclient.core.RefreshLogic
import com.prism.githubclient.core.TokenGrant
import com.prism.githubclient.net.HttpResponse
import com.prism.githubclient.core.UserSocialLogic
import com.prism.githubclient.api.SponsorParse
import com.prism.githubclient.api.UserListParse
import com.prism.githubclient.api.acceptRepoInvitation
import com.prism.githubclient.api.addEmails
import com.prism.githubclient.api.addGpgKey
import com.prism.githubclient.api.addIssueCommentReaction
import com.prism.githubclient.api.addPullCommentReaction
import com.prism.githubclient.api.addSocialAccounts
import com.prism.githubclient.api.addSshKey
import com.prism.githubclient.api.addSshSigningKey
import com.prism.githubclient.api.blockUser
import com.prism.githubclient.api.blockedUsers
import com.prism.githubclient.api.createPullReviewComment
import com.prism.githubclient.api.createUserList
import com.prism.githubclient.api.declineRepoInvitation
import com.prism.githubclient.api.deleteEmails
import com.prism.githubclient.api.deleteGistComment
import com.prism.githubclient.api.deleteGpgKey
import com.prism.githubclient.api.deleteIssueComment
import com.prism.githubclient.api.deleteIssueCommentReaction
import com.prism.githubclient.api.deleteIssueReaction
import com.prism.githubclient.api.deleteMySubscription
import com.prism.githubclient.api.deletePullComment
import com.prism.githubclient.api.deletePullCommentReaction
import com.prism.githubclient.api.deleteSocialAccounts
import com.prism.githubclient.api.deleteSshKey
import com.prism.githubclient.api.deleteSshSigningKey
import com.prism.githubclient.api.deleteThreadSubscription
import com.prism.githubclient.api.deleteUserList
import com.prism.githubclient.api.dismissReview
import com.prism.githubclient.api.feedKinds
import com.prism.githubclient.api.gistCommits
import com.prism.githubclient.api.isBlocked
import com.prism.githubclient.api.issueCommentReactions
import com.prism.githubclient.api.issueEvents
import com.prism.githubclient.api.issueReactionDetails
import com.prism.githubclient.api.issueTimeline
import com.prism.githubclient.api.markNotificationDone
import com.prism.githubclient.api.myEmails
import com.prism.githubclient.api.myGpgKey
import com.prism.githubclient.api.myGpgKeys
import com.prism.githubclient.api.myIssues
import com.prism.githubclient.api.myPackages
import com.prism.githubclient.api.myRepoInvitations
import com.prism.githubclient.api.mySocialAccounts
import com.prism.githubclient.api.mySshKey
import com.prism.githubclient.api.mySshKeys
import com.prism.githubclient.api.mySshSigningKey
import com.prism.githubclient.api.mySshSigningKeys
import com.prism.githubclient.api.mySubscriptionOf
import com.prism.githubclient.api.mySubscriptions
import com.prism.githubclient.api.myUserLists
import com.prism.githubclient.api.publicEvents
import com.prism.githubclient.api.pullCommentReactions
import com.prism.githubclient.api.removeRequestedReviewers
import com.prism.githubclient.api.replyPullReviewComment
import com.prism.githubclient.api.repoNodeId
import com.prism.githubclient.api.revokeAppAuthorization
import com.prism.githubclient.api.searchDiscussions
import com.prism.githubclient.api.searchLabels
import com.prism.githubclient.api.setEmailVisibility
import com.prism.githubclient.api.setListsForItem
import com.prism.githubclient.api.setMySubscription
import com.prism.githubclient.api.setThreadSubscription
import com.prism.githubclient.api.socialAccountsOf
import com.prism.githubclient.api.sponsorInfo
import com.prism.githubclient.api.threadSubscription
import com.prism.githubclient.api.trendingRepos
import com.prism.githubclient.api.unblockUser
import com.prism.githubclient.api.updateGistComment
import com.prism.githubclient.api.updateIssueComment
import com.prism.githubclient.api.updatePullComment
import com.prism.githubclient.api.updateUserList
import com.prism.githubclient.api.userBilling
import com.prism.githubclient.api.myCodespaces
import com.prism.githubclient.api.codespace
import com.prism.githubclient.api.startCodespace
import com.prism.githubclient.api.stopCodespace
import com.prism.githubclient.api.deleteCodespace
import com.prism.githubclient.api.exportCodespace
import com.prism.githubclient.api.repoCodespaces
import com.prism.githubclient.api.repoCodespaceMachines
import com.prism.githubclient.api.createRepoCodespace
import com.prism.githubclient.api.orgCodespaces
import com.prism.githubclient.api.putUserCodespaceSecret
import com.prism.githubclient.api.putOrgCodespaceSecret
import com.prism.githubclient.api.putRepoDependabotSecret
import com.prism.githubclient.api.putOrgDependabotSecret
import com.prism.githubclient.api.orgCodespaceSecrets
import com.prism.githubclient.api.deleteUserCodespaceSecret
import com.prism.githubclient.api.deleteOrgDependabotSecret
import com.prism.githubclient.api.addOrgCodespaceSecretRepo
import com.prism.githubclient.api.removeOrgDependabotSecretRepo
import com.prism.githubclient.api.repoOrganizationSecrets
import com.prism.githubclient.api.repoOrganizationVariables
import com.prism.githubclient.api.envVariableDetail
import com.prism.githubclient.api.renderMarkdown
import com.prism.githubclient.api.renderMarkdownRaw
import com.prism.githubclient.api.gitignoreTemplates
import com.prism.githubclient.api.gitignoreTemplate
import com.prism.githubclient.api.licenseTemplates
import com.prism.githubclient.api.licenseTemplate
import com.prism.githubclient.api.emojis
import com.prism.githubclient.api.rateLimit
import com.prism.githubclient.api.meta
import com.prism.githubclient.api.repoActivity
import com.prism.githubclient.api.codeownersErrors
import com.prism.githubclient.api.collaboratorPermission
import com.prism.githubclient.api.isPullMerged
import com.prism.githubclient.api.requestedReviewers
import com.prism.githubclient.api.submitPendingReview
import com.prism.githubclient.api.deletePendingReview
import com.prism.githubclient.api.issueBlockedBy
import com.prism.githubclient.api.addIssueBlockedBy
import com.prism.githubclient.api.removeIssueRelatesTo
import com.prism.githubclient.api.branchRef
import com.prism.githubclient.api.updateGitRef
import com.prism.githubclient.api.deleteGitRef
import com.prism.githubclient.api.generateReleaseNotesGet
import com.prism.githubclient.api.createSecurityAdvisory
import com.prism.githubclient.api.myInteractionLimit
import com.prism.githubclient.api.orgInvitations
import com.prism.githubclient.api.cancelOrgInvitation
import com.prism.githubclient.api.deleteOrganization
import com.prism.githubclient.api.jobStepLogs
import com.prism.githubclient.api.enterpriseActionsPermissions
import com.prism.githubclient.api.enterpriseRunners
import com.prism.githubclient.api.enterpriseAuditLog
import com.prism.githubclient.api.issueNodeId
import com.prism.githubclient.api.transferIssue
import com.prism.githubclient.api.setIssuePinned
import com.prism.githubclient.api.pinnedIssues
import com.prism.githubclient.api.issueTypes
import com.prism.githubclient.api.updateIssueType
import com.prism.githubclient.api.createLinkedBranch
import com.prism.githubclient.api.deleteIssueGraphQL
import com.prism.githubclient.api.pullReviewThreads
import com.prism.githubclient.api.setReviewThreadResolved
import com.prism.githubclient.api.convertPullToDraft
import com.prism.githubclient.api.enablePullAutoMerge
import com.prism.githubclient.api.pullFilesViewed
import com.prism.githubclient.api.setPullFileViewed
import com.prism.githubclient.api.mergeQueueEntries
import com.prism.githubclient.api.enqueuePull

private var passed = 0
private var failed = 0

private fun check(name: String, cond: Boolean) {
    if (cond) { passed++; println("PASS $name") }
    else { failed++; println("FAIL $name") }
}

private fun hex(s: String): ByteArray =
    s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

private fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }

private fun testPart1() {
    // ---- 白名单 ----
    check("wl api official", Whitelist.check("https://api.github.com/user").verdict == Whitelist.Verdict.OFFICIAL)
    check("wl suffix spoof reject", Whitelist.check("https://api.github.com.evil.com/user").verdict == Whitelist.Verdict.REJECT)
    check("wl evilgithub reject", Whitelist.check("https://evilgithub.com/").verdict == Whitelist.Verdict.REJECT)
    check("wl github-store reject", Whitelist.check("https://api.github-store.org/").verdict == Whitelist.Verdict.REJECT)
    check("wl http reject", Whitelist.check("http://api.github.com/user").verdict == Whitelist.Verdict.REJECT)
    check("wl userinfo reject", Whitelist.check("https://api.github.com@evil.com/").verdict == Whitelist.Verdict.REJECT)
    check("wl port reject", Whitelist.check("https://api.github.com:8443/user").verdict == Whitelist.Verdict.REJECT)
    check("wl trailing dot reject", Whitelist.check("https://api.github.com./user").verdict == Whitelist.Verdict.REJECT)
    check("wl private proxy reject", Whitelist.check("https://gh.dpik.top/https://github.com/a/b").verdict == Whitelist.Verdict.REJECT)
    check("wl azure no ctx reject", Whitelist.check("https://productionresultssa1.blob.core.windows.net/actions-results/x").verdict == Whitelist.Verdict.REJECT)
    check("wl azure ctx ok", Whitelist.check("https://productionresultssa1.blob.core.windows.net/actions-results/x", downloadContext = true).verdict == Whitelist.Verdict.DOWNLOAD_EXCEPTION)
    check("wl azure wrong path reject", Whitelist.check("https://productionresultssa1.blob.core.windows.net/other/x", downloadContext = true).verdict == Whitelist.Verdict.REJECT)
    check("wl lfs s3 ctx ok", Whitelist.check("https://github-cloud.s3.amazonaws.com/x", downloadContext = true).verdict == Whitelist.Verdict.DOWNLOAD_EXCEPTION)
    check("wl token only api", Whitelist.mayAttachToken("https://api.github.com/user") && !Whitelist.mayAttachToken("https://avatars.githubusercontent.com/u/1"))
    check("wl verification uri", Whitelist.isGithubWeb("https://github.com/login/device") && !Whitelist.isGithubWeb("https://github.com.evil.com/login"))

    // ---- 脱敏 ----
    check("redact ghp", !Redact.text("token ghp_1234567890abcdefghijklmnopqrstuv end").contains("ghp_123"))
    check("redact bearer", Redact.text("Authorization: Bearer abc.def").contains("***"))
    check("redact url query", Redact.url("https://objects.githubusercontent.com/x?sig=secret123") == "https://objects.githubusercontent.com/x")
    check("redact mask", Redact.mask("abcdefghij") == "ab****ij")

    // ---- 路径 ----
    check("path ok", (Paths.validateRepoPath("src/Main.kt") as? Paths.Result.Ok)?.normalized == "src/Main.kt")
    check("path traversal reject", Paths.validateRepoPath("../etc/passwd") is Paths.Result.Bad)
    check("path inner traversal reject", Paths.validateRepoPath("a/../../b") is Paths.Result.Bad)
    check("path absolute reject", Paths.validateRepoPath("/etc/passwd") is Paths.Result.Bad)
    check("path workflow flag", (Paths.validateRepoPath(".github/workflows/build.yml") as Paths.Result.Ok).isWorkflow)
    check("path sensitive flag", (Paths.validateRepoPath("certs/release.keystore") as Paths.Result.Ok).sensitiveName)
    check("path env flag", (Paths.validateRepoPath(".env") as Paths.Result.Ok).sensitiveName)
    check("filename sanitize", Paths.safeFileName("../../evil.sh") == "evil.sh")
    check("zip slip reject", !Paths.isInsideDir("/data/out", "../evil"))
    check("zip ok", Paths.isInsideDir("/data/out", "a/b.txt"))

    // ---- JSON ----
    val j = Json.parse("""{"id":123456789012345,"name":"a\nb","arr":[1,true,null],"o":{"x":1.5}}""") as Json.Obj
    check("json long id", j.long("id") == 123456789012345L)
    check("json string escape", j.str("name") == "a\nb")
    check("json render roundtrip", (Json.parse(j.render()) as Json.Obj).long("id") == 123456789012345L)
    check("json dup key reject", runCatching { Json.parse("""{"a":1,"a":2}""") }.isFailure)
    check("json deep reject", runCatching { Json.parse("[".repeat(100) + "]".repeat(100)) }.isFailure)
    check("json trailing reject", runCatching { Json.parse("{} garbage") }.isFailure)

    // ---- 分页/限流 ----
    val link = """<https://api.github.com/user/repos?page=2>; rel="next", <https://api.github.com/user/repos?page=5>; rel="last""""
    check("link next", HttpPolicy.nextPageUrl(link)?.contains("page=2") == true)
    check("link evil next reject", HttpPolicy.nextPageUrl("""<https://evil.com/x>; rel="next"""") == null)
    check("retry get 429", HttpPolicy.retryDelayMs("GET", 429, mapOf("retry-after" to "5"), 0, 0) == 5000L)
    check("retry post never", HttpPolicy.retryDelayMs("POST", 429, mapOf("retry-after" to "5"), 0, 0) == null)
    check("retry put never", HttpPolicy.retryDelayMs("PUT", 503, emptyMap(), 0, 0) == null)
    check("retry plain 403 no", HttpPolicy.retryDelayMs("GET", 403, mapOf("x-ratelimit-remaining" to "10"), 0, 0) == null)
    check("ratelimit 403 zero", HttpPolicy.isRateLimited(403, mapOf("x-ratelimit-remaining" to "0")))

    // ---- Blake2b RFC 7693 向量 ----
    check(
        "blake2b-512 abc",
        Blake2b.hash(64, "abc".toByteArray()).hex() ==
            "ba80a53f981c4d0d6a2797b69f12f6e94c212f14685ac4b74b12bb6fdbffa2d17d87c5392aab792dc252d5de4533cc9518d38aa8dbf1925ab92386edd4009923"
    )
    check(
        "blake2b-512 empty",
        Blake2b.hash(64).hex() ==
            "786a02f742015903c6c6fd852552d272912f4740e15847618a86e217f71f5419d25e1031afee585313896444934eb04b903a685b1448b755d56f701afe9be2ce"
    )

    // ---- X25519 RFC 7748 向量 ----
    val alicePriv = hex("77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a")
    val alicePub = hex("8520f0098930a754748b7ddcb43ef75a0dbf3a0d26381af4eba4a98eaa9b4e6a")
    val bobPub = hex("de9edb7d7b7dc1b4d35b61c2ece435373f8343c85b78674dadfc7e146f882b4f")
    check("x25519 alice pub", SealedBox.x25519(alicePriv, ByteArray(32).also { it[0] = 9 }).hex() == alicePub.hex())
    check(
        "x25519 shared",
        SealedBox.x25519(alicePriv, bobPub).hex() ==
            "4a5d9d5ba4ce2de1728e3bf480350f25e07e21c947d19e3376f09b3c1e161742"
    )

    // ---- XSalsa20Poly1305 NaCl secretbox 向量 ----
    val sbKey = hex("1b27556473e985d462cd51197a9a46c76009549eac6474f206c4ee0844f68389")
    val sbNonce = hex("69696ee955b62b73cd62bda875fc73d68219e0036b7a0b37")
    val sbPlain = hex(
        "be075fc53c81f2d5cf141316ebeb0c7b5228c52a4c62cbd44b66849b64244ffce5ecbaaf33bd751a1ac728d45e6c6129" +
            "6cdc3c01233561f41db66cce314adb310e3be8250c46f06dceea3a7fa1348057e2f6556ad6b1318a024a838f21af1fde" +
            "048977eb48f59ffd4924ca1c60902e52f0a089bc76897040e082f937763848645e0705"
    )
    val sbCipher = hex(
        "f3ffc7703f9400e52a7dfb4b3d3305d98e993b9f48681273c29650ba32fc76ce48332ea7164d96a4476fb8c531a1186a" +
            "c0dfc17c98dce87b4da7f011ec48c97271d2c20f9b928fe2270d6fb863d51738b48eeee314a7cc8ab932164548e526ae" +
            "90224368517acf eabd6bb3732bc0e9da99832b61ca01b6de56244a9e88d5f9b37973f622a43d14a6599b1f654cb45a74e355a5"
    )
    check("secretbox nacl vector", SealedBox.secretBox(sbPlain, sbNonce, sbKey).hex() == sbCipher.hex())

    // ---- sealed box：结构、负例、确定性 ----
    val recipientPriv = hex("77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a")
    val recipientPub = SealedBox.x25519(recipientPriv, ByteArray(32).also { it[0] = 9 })
    val sealed = SealedBox.seal("hello secrets".toByteArray(), recipientPub)
    check("seal length", sealed.size == 32 + 16 + 13)
    check("seal low-order reject", runCatching { SealedBox.seal("x".toByteArray(), ByteArray(32)) }.isFailure)
    check("seal bad len reject", runCatching { SealedBox.seal("x".toByteArray(), ByteArray(31)) }.isFailure)
    val s1 = SealedBox.seal("same".toByteArray(), recipientPub)
    val s2 = SealedBox.seal("same".toByteArray(), recipientPub)
    check("seal ephemeral random", !s1.contentEquals(s2))

    // 独立 Python 实现交叉验证（同临时密钥应得同一密文）
    val cross = SealedBox.sealWithEphemeral(
        "cross-check secret value".toByteArray(), recipientPub, ByteArray(32) { it.toByte() }
    )
    check(
        "seal cross-validation",
        cross.hex() == "8f40c5adb68f25624ae5b214ea767a6ec94d829d3d7b5e1ad1ba6f3e2138285f01bcd542b2029ab7a92d354d07e617ac81b70dda7bb2dd1ada3d04ff52e887abce681273187d7586"
    )
    // ---- Markdown ----
    val mdBlocks = Markdown.parse("# 标题\n\n正文 **粗** [链接](https://example.com)\n\n![徽章](https://img.shields.io/badge/x)\n\n![图](https://camo.githubusercontent.com/abc)\n\n```\ncode <b>\n```")
    check("md heading", mdBlocks.any { it is Markdown.Block.Heading })
    check("md external image blocked", mdBlocks.filterIsInstance<Markdown.Block.Image>().any { !it.allowed })
    check("md camo image allowed", mdBlocks.filterIsInstance<Markdown.Block.Image>().any { it.allowed })
    check("md html not rendered", Markdown.inline("<script>alert(1)</script>").contains("<script>"))
    // ---- Markdown 链接分类/相对路径/图片解析（v0.24.0）----
    run {
        val ctx = MarkdownLinks.Ctx("byJoey", "cfnew", "core-only", "docs")
        val T = MarkdownLinks
        check("mdlink anchor", T.classify("#协议与订阅", ctx) == MarkdownLinks.Target.Anchor("协议与订阅"))
        check("mdlink rel file", T.classify("../README.md", ctx) ==
            MarkdownLinks.Target.RepoFile("byJoey", "cfnew", "core-only", "README.md", null))
        check("mdlink rel sub anchor", T.classify("guide/start.md#安装", ctx) ==
            MarkdownLinks.Target.RepoFile("byJoey", "cfnew", "core-only", "docs/guide/start.md", "安装"))
        check("mdlink rel dir", T.classify("./assets/", ctx) ==
            MarkdownLinks.Target.RepoDir("byJoey", "cfnew", "core-only", "docs/assets"))
        check("mdlink rel escape blocked", T.classify("../../etc/passwd", ctx) is MarkdownLinks.Target.Blocked)
        check("mdlink root rel", T.classify("/README.md", ctx) ==
            MarkdownLinks.Target.RepoFile("byJoey", "cfnew", "core-only", "README.md", null))
        check("mdlink no ctx blocked", T.classify("README.md", null) is MarkdownLinks.Target.Blocked)
        check("mdlink github blob", T.classify("https://github.com/byJoey/cfnew/blob/main/src/a.kt#L10", null) ==
            MarkdownLinks.Target.RepoFile("byJoey", "cfnew", "main", "src/a.kt", "l10"))
        check("mdlink github tree", T.classify("https://github.com/byJoey/cfnew/tree/main/docs", null) ==
            MarkdownLinks.Target.RepoDir("byJoey", "cfnew", "main", "docs"))
        check("mdlink github issue", T.classify("https://github.com/byJoey/cfnew/issues/42", null) ==
            MarkdownLinks.Target.Issue("byJoey", "cfnew", 42))
        check("mdlink github pull", T.classify("https://github.com/byJoey/cfnew/pull/7", null) ==
            MarkdownLinks.Target.Issue("byJoey", "cfnew", 7))
        check("mdlink github repo home", T.classify("https://github.com/byJoey/cfnew", null) ==
            MarkdownLinks.Target.RepoHome("byJoey", "cfnew"))
        check("mdlink raw file", T.classify("https://raw.githubusercontent.com/byJoey/cfnew/main/README.md", null) ==
            MarkdownLinks.Target.RepoFile("byJoey", "cfnew", "main", "README.md", null))
        check("mdlink external host", T.classify("https://example.com/x", ctx) ==
            MarkdownLinks.Target.External("https://example.com/x", "example.com"))
        check("mdlink github other external", T.classify("https://github.com/byJoey/cfnew/releases", null)
            is MarkdownLinks.Target.External)
        check("mdlink javascript blocked", T.classify("javascript:alert(1)", ctx) is MarkdownLinks.Target.Blocked)
        check("mdlink mailto external", T.classify("mailto:a@b.com", ctx) is MarkdownLinks.Target.External)
        check("mdlink resolve dots", T.resolvePath("a/b", "./c/../d.md") == "a/b/d.md")
        check("mdlink resolve escape null", T.resolvePath("", "../x") == null)
        check("mdlink slug cn", T.slugify("协议与订阅") == "协议与订阅")
        check("mdlink slug punct", T.slugify("Hello, World! 快速 开始") == "hello-world-快速-开始")
        check("mdimg relative raw", T.resolveImage("../assets/logo.png", ctx) ==
            "https://raw.githubusercontent.com/byJoey/cfnew/core-only/assets/logo.png")
        check("mdimg camo allowed", T.resolveImage("https://camo.githubusercontent.com/abc", ctx) != null)
        check("mdimg user-images allowed", T.resolveImage("https://user-images.githubusercontent.com/1/x.png", ctx) != null)
        check("mdimg private-user-images allowed",
            T.resolveImage("https://private-user-images.githubusercontent.com/1/x.png", ctx) != null)
        check("mdimg badge external blocked", T.resolveImage("https://img.shields.io/badge/x", ctx) == null)
        check("mdimg blob to raw", T.resolveImage("https://github.com/byJoey/cfnew/blob/main/a.png", null) ==
            "https://raw.githubusercontent.com/byJoey/cfnew/main/a.png")
        check("mdimg data blocked", T.resolveImage("data:image/png;base64,xx", ctx) == null)
        // 行内 spans：链接/图片/代码/Issue 自动链接/引用式
        val sp = T.spans("看 [文档](docs/a.md) 与 `code #9` 及 #123、other/repo#45、**粗 [链](https://x.com)**",
            MarkdownLinks.Ctx("o", "r", "main"))
        check("mdspan link", sp.any { it.text == "文档" && it.link == "docs/a.md" })
        check("mdspan code no autolink", sp.any { it.code && it.text == "code #9" && it.link == null })
        check("mdspan issue same repo", sp.any { it.text == "#123" &&
            T.classify(it.link!!, MarkdownLinks.Ctx("o", "r", "main")) == MarkdownLinks.Target.Issue("o", "r", 123) })
        check("mdspan issue cross repo", sp.any { it.text == "other/repo#45" &&
            T.classify(it.link!!, null) == MarkdownLinks.Target.Issue("other", "repo", 45) })
        check("mdspan bold link", sp.any { it.bold && it.text == "链" && it.link == "https://x.com" })
        val badge = T.spans("[![构建](https://camo.githubusercontent.com/b)](https://github.com/o/r/actions)",
            MarkdownLinks.Ctx("o", "r", "main"))
        check("mdspan linked badge", badge.size == 1 && badge[0].imageUrl != null &&
            badge[0].link == "https://github.com/o/r/actions")
        val doc = Markdown.parseDoc("[指南][g]\n\n[g]: docs/guide.md \"标题\"")
        check("md ref link def", doc.refs["g"] == "docs/guide.md" &&
            T.spans(doc.blocks.filterIsInstance<Markdown.Block.Para>()[0].text, ctx, doc.refs)
                .any { it.link == "docs/guide.md" })
        val setext = Markdown.parse("大标题\n===\n\n正文")
        check("md setext heading", setext[0] is Markdown.Block.Heading &&
            (setext[0] as Markdown.Block.Heading).level == 1)
        // cfnew README「协议与订阅」表样本（2026-12-20 实查节选）
        val cfnew = Markdown.parse(
            "## 协议与订阅\n\n" +
            "| 功能 | 当前支持 |\n| --- | --- |\n" +
            "| 代理入站 | VLESS WebSocket、Trojan WebSocket、VLESS XHTTP。 |\n" +
            "| XHTTP | HTTP/2，使用 **`stream-one`**；不要改成 `packet-up`、`stream-up`。 |\n" +
            "| 出站 | 直连、ProxyIP 回退、SOCKS5、HTTP、HTTPS。 |\n" +
            "| 订阅格式 | Base64 / V2Ray、Clash、Stash、sing-box、Surge、Loon、Quantumult X。 |\n" +
            "| 家宽链式 | 开启 `jk` 后使用面板的“CLASH 家宽”订阅。 |\n"
        )
        val table = cfnew.filterIsInstance<Markdown.Block.Table>().single()
        check("cfnew table headers", table.headers == listOf("功能", "当前支持"))
        check("cfnew table rows", table.rows.size == 5 && table.rows[0][0] == "代理入站")
        check("cfnew table aligns", table.aligns == listOf("left", "left"))
        val cellSpans = T.spans(table.rows[1][1], ctx)
        check("cfnew table cell bold code", cellSpans.any { it.bold && it.code && it.text == "stream-one" })
        check("cfnew table cell code", T.spans(table.rows[4][1], ctx).any { it.code && it.text == "jk" })
        val alignTable = Markdown.parse("| a | b | c |\n| :--- | :---: | ---: |\n| [x](y.md) | ![i](a.png) | `c|d` |")
            .filterIsInstance<Markdown.Block.Table>().single()
        check("md table aligns3", alignTable.aligns == listOf("left", "center", "right"))
        check("md table cell link", T.spans(alignTable.rows[0][0], ctx).any { it.link == "y.md" })
        check("md table cell image", T.spans(alignTable.rows[0][1], ctx).any { it.imageUrl == "a.png" })
        check("md table code pipe", alignTable.rows[0][2] == "`c|d`")
    }
    // ---- Secrets 名称校验 ----
    check("secret name ok", SecretNames.validate("MY_KEY_1") == null)
    check("secret name digit start", SecretNames.validate("1KEY") != null)
    check("secret name github prefix", SecretNames.validate("github_token") != null)
    check("secret name dash", SecretNames.validate("MY-KEY") != null)
    check("secret name empty", SecretNames.validate("") != null)
    // ---- Zip 解包 ----
    fun makeZip(entries: List<Pair<String, String>>): ByteArray {
        val baos = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(baos).use { z ->
            for ((n, c) in entries) { z.putNextEntry(java.util.zip.ZipEntry(n)); z.write(c.toByteArray()); z.closeEntry() }
        }
        return baos.toByteArray()
    }
    val zipped = ZipExtract.extract(makeZip(listOf("a.txt" to "hi", "dir/b.txt" to "yo")))
    check("zip extract ok", zipped.size == 2 && zipped[0].bytes.toString(Charsets.UTF_8) == "hi")
    check("zip slip blocked", runCatching { ZipExtract.extract(makeZip(listOf("../evil.txt" to "x"))) }.isFailure)
    check("zip abs blocked", runCatching { ZipExtract.extract(makeZip(listOf("/etc/passwd" to "x"))) }.isFailure)
    check("zip entry limit", runCatching { ZipExtract.extract(makeZip(listOf("a" to "1", "b" to "2")), maxEntries = 1) }.isFailure)
    // ---- 软件签名 PKCS12 生成 ----
    val form = SigningForm(
        alias = "release", validityYears = 30, commonName = "Android",
        organizationalUnit = "Dev", organization = "Prism",
        locality = "Suzhou", state = "Jiangsu", country = "CN",
    )
    val storePw = "StorePass123".toCharArray()
    val keyPw = "KeyPass456".toCharArray()
    val gen = Pkcs12Keystore.generate(form, storePw, keyPw)
    check("p12 generated nonempty", gen.bytes.size > 1000)
    check("p12 fingerprint format", gen.fingerprintSha256.matches(Regex("([0-9A-F]{2}:){31}[0-9A-F]{2}")))
    // 标准实现读回：JVM KeyStore PKCS12
    val ks = java.security.KeyStore.getInstance("PKCS12")
    ks.load(java.io.ByteArrayInputStream(gen.bytes), storePw)
    check("p12 alias present", ks.containsAlias("release"))
    check("p12 is key entry", ks.isKeyEntry("release"))
    val cert = ks.getCertificate("release") as java.security.cert.X509Certificate
    check("p12 cert subject", cert.subjectX500Principal.name.contains("CN=Android"))
    check("p12 cert issuer=self", cert.issuerX500Principal == cert.subjectX500Principal)
    check("p12 cert country", cert.subjectX500Principal.name.contains("C=CN"))
    check("p12 cert sig alg", cert.sigAlgName == "SHA256withRSA")
    check("p12 cert rsa2048", (cert.publicKey as java.security.interfaces.RSAPublicKey).modulus.bitLength() == 2048)
    cert.verify(cert.publicKey) // 自签名验签，失败抛异常
    check("p12 cert self-verify", true)
    val years = (cert.notAfter.time - cert.notBefore.time) / (365L * 24 * 3600 * 1000)
    check("p12 validity ~30y", years in 29..31)
    check("p12 fingerprint matches cert",
        gen.fingerprintSha256.replace(":", "") ==
            java.security.MessageDigest.getInstance("SHA-256").digest(cert.encoded)
                .joinToString("") { "%02X".format(it) })
    // 私钥读回并与证书公钥配对（签名/验签）
    val priv = ks.getKey("release", keyPw) as java.security.PrivateKey
    check("p12 private key alg", priv.algorithm == "RSA")
    val signer = java.security.Signature.getInstance("SHA256withRSA")
    signer.initSign(priv); signer.update("hello".toByteArray())
    val sig = signer.sign()
    val verifier = java.security.Signature.getInstance("SHA256withRSA")
    verifier.initVerify(cert.publicKey); verifier.update("hello".toByteArray())
    check("p12 keypair sign/verify", verifier.verify(sig))
    // 错密码拒绝：钥匙库密码错（MAC 校验）、别名密码错（私钥袋解密）
    check("p12 wrong store pw reject", runCatching {
        java.security.KeyStore.getInstance("PKCS12")
            .load(java.io.ByteArrayInputStream(gen.bytes), "WrongPass999".toCharArray())
    }.isFailure)
    check("p12 wrong key pw reject", runCatching { ks.getKey("release", "WrongPass999".toCharArray()) }.isFailure)
    // 同密码（store=key）也可读回
    val gen2 = Pkcs12Keystore.generate(form.copy(alias = "key0", validityYears = 25), storePw, storePw)
    val ks2 = java.security.KeyStore.getInstance("PKCS12")
    ks2.load(java.io.ByteArrayInputStream(gen2.bytes), storePw)
    check("p12 same pw alias", ks2.containsAlias("key0") && ks2.getKey("key0", storePw) != null)
    // 校验规则
    check("sign form ok", SigningValidation.validateForm(form) == null)
    check("sign alias blank", SigningValidation.validateForm(form.copy(alias = " ")) != null)
    check("sign alias space", SigningValidation.validateForm(form.copy(alias = "a b")) != null)
    check("sign years range", SigningValidation.validateForm(form.copy(validityYears = 0)) != null)
    check("sign country bad", SigningValidation.validateForm(form.copy(country = "CHN")) != null)
    check("sign pw short", SigningValidation.validatePassword("x", "short".toCharArray()) != null)
    check("sign pw non-ascii", SigningValidation.validatePassword("x", "密码password123".toCharArray()) != null)
    check("sign pw space", SigningValidation.validatePassword("x", "has space123".toCharArray()) != null)
    val autoPw = SigningValidation.generatePassword()
    check("sign auto pw", autoPw.size == 24 && SigningValidation.validatePassword("x", autoPw) == null)
    check("sign auto pw random", !SigningValidation.generatePassword().contentEquals(autoPw))

    // ---- 页面缓存 ----
    class MemBackend : CacheBackend {
        val map = mutableMapOf<String, ByteArray>()
        override fun load(key: String) = map[key]
        override fun save(key: String, data: ByteArray) { map[key] = data }
        override fun delete(key: String) { map.remove(key) }
        override fun keys() = map.keys.toList()
        override fun clear() = map.clear()
        override fun totalBytes() = map.values.sumOf { it.size.toLong() }
    }
    var fakeNow = 1_000_000L
    val backendA = MemBackend()
    val cacheA = PageCache(backendA, clock = { fakeNow })
    val entry1 = CacheEntry("https://api.github.com/user/repos?page=1", "W/\"abc\"", "<https://api.github.com/user/repos?page=2>; rel=\"next\"", "[{\"id\":1}]", fakeNow)
    cacheA.put(entry1)
    check("cache put/get", cacheA.get(entry1.url)?.body == entry1.body)
    check("cache etag/link kept", cacheA.get(entry1.url)?.etag == "W/\"abc\"" && cacheA.get(entry1.url)?.link?.contains("next") == true)
    check("cache miss null", cacheA.get("https://api.github.com/nope") == null)
    // 新实例（模拟重启）从磁盘后端读回
    val cacheA2 = PageCache(backendA, clock = { fakeNow })
    check("cache disk roundtrip", cacheA2.get(entry1.url)?.body == entry1.body)
    // 账号隔离：另一账号后端看不到
    val cacheB = PageCache(MemBackend(), clock = { fakeNow })
    check("cache account isolation", cacheB.get(entry1.url) == null)
    // 304 touch 更新时间戳
    fakeNow += 60_000
    cacheA.touch(entry1.url)
    check("cache touch ts", cacheA.get(entry1.url)?.storedAtMs == fakeNow)
    // 失效：仓库写操作清该仓+仓库列表+通知，不动别的仓
    cacheA.put(CacheEntry("https://api.github.com/repos/o/r/issues", "e1", null, "[]", fakeNow))
    cacheA.put(CacheEntry("https://api.github.com/repos/o/r", "e2", null, "{}", fakeNow))
    cacheA.put(CacheEntry("https://api.github.com/repos/o/other/issues", "e3", null, "[]", fakeNow))
    cacheA.put(CacheEntry("https://api.github.com/notifications", "e4", null, "[]", fakeNow))
    val removed = cacheA.invalidatePrefixes(PageCache.invalidatePrefixesFor("https://api.github.com/repos/o/r/issues/1/comments"))
    check("cache invalidate repo", cacheA.get("https://api.github.com/repos/o/r/issues") == null && cacheA.get("https://api.github.com/repos/o/r") == null)
    check("cache invalidate list+notif", cacheA.get(entry1.url) == null && cacheA.get("https://api.github.com/notifications") == null)
    check("cache invalidate keeps other", cacheA.get("https://api.github.com/repos/o/other/issues") != null && removed >= 4)
    check("cache prefixes gist", PageCache.invalidatePrefixesFor("https://api.github.com/gists/abc").contains("https://api.github.com/gists"))
    check("cache prefixes search none", PageCache.invalidatePrefixesFor("https://api.github.com/search/repositories?q=x").isEmpty())
    // 淘汰：条数上限
    val smallBackend = MemBackend()
    val small = PageCache(smallBackend, maxEntries = 3, clock = { fakeNow })
    for (i in 1..5) { fakeNow += 1000; small.put(CacheEntry("https://api.github.com/x/$i", null, null, "{}", fakeNow)) }
    check("cache evict count", smallBackend.keys().size <= 3 && small.get("https://api.github.com/x/5") != null && small.get("https://api.github.com/x/1") == null)
    // 淘汰：字节上限
    val byteBackend = MemBackend()
    val byteCache = PageCache(byteBackend, maxDiskBytes = 400, clock = { fakeNow })
    for (i in 1..5) { fakeNow += 1000; byteCache.put(CacheEntry("https://api.github.com/y/$i", null, null, "{\"pad\":\"" + "x".repeat(120) + "\"}", fakeNow)) }
    check("cache evict bytes", byteBackend.totalBytes() <= 400 && byteCache.get("https://api.github.com/y/5") != null)
    // 清除与统计
    val (cnt, _) = small.stats()
    small.clear()
    check("cache clear", cnt in 1..3 && small.stats().first == 0 && small.get("https://api.github.com/x/5") == null)
    // 年龄标签
    check("cache age just", PageCache.ageLabel(fakeNow, fakeNow + 30_000).contains("刚刚"))
    check("cache age min", PageCache.ageLabel(fakeNow, fakeNow + 5 * 60_000).contains("5分钟前"))
    check("cache age hour", PageCache.ageLabel(fakeNow, fakeNow + 3 * 3600_000).contains("3小时前"))
    check("cache age day", PageCache.ageLabel(fakeNow, fakeNow + 2 * 86400_000).contains("2天前"))
    // 损坏条目不崩、视为无缓存
    val corruptBackend = MemBackend()
    val corrupt = PageCache(corruptBackend, clock = { fakeNow })
    corruptBackend.save(corrupt.keyOf("https://api.github.com/z"), "not-json".toByteArray())
    check("cache corrupt miss", corrupt.get("https://api.github.com/z") == null)

    // ---- ETag / SWR 模式（假 HTTP）----
    class FakeHttp : GithubHttp(tokenProvider = { "tok" }) {
        var requests = 0
        var lastIfNoneMatch: String? = null
        var responder: (String, String) -> HttpResponse = { _, _ ->
            HttpResponse(200, mapOf("etag" to "W/\"v1\""), "{\"login\":\"me\"}".toByteArray(), "")
        }
        override fun request(
            method: String, url: String, body: ByteArray?, contentType: String?,
            accept: String, extraHeaders: Map<String, String>,
            downloadContext: Boolean, maxBodyBytes: Int,
        ): HttpResponse {
            requests++
            lastIfNoneMatch = extraHeaders["If-None-Match"]
            return responder(method, url)
        }
    }
    val fake = FakeHttp()
    val apiT = GithubApi(fake)
    apiT.cache = PageCache(MemBackend(), clock = { fakeNow })
    apiT.fetchMode = GithubApi.FetchMode.CACHE_ONLY
    check("swr cache-only miss throws", runCatching { apiT.me() }.exceptionOrNull() is CacheMissException)
    check("swr cache-only no network", fake.requests == 0)
    apiT.fetchMode = GithubApi.FetchMode.NETWORK
    apiT.resetChanged()
    check("etag first fetch", apiT.me().login == "me" && fake.requests == 1 && apiT.dataChanged())
    // 第二次带 If-None-Match，服务器 304 → 沿用缓存、无变化标记
    fake.responder = { _, _ -> HttpResponse(304, emptyMap(), ByteArray(0), "") }
    apiT.resetChanged()
    check("etag 304 reuse", apiT.me().login == "me" && fake.lastIfNoneMatch == "W/\"v1\"" && !apiT.dataChanged())
    // 缓存遍命中且不发请求
    val beforeReq = fake.requests
    apiT.fetchMode = GithubApi.FetchMode.CACHE_ONLY
    apiT.resetCacheStamp()
    check("swr cache-only hit", apiT.me().login == "me" && fake.requests == beforeReq && apiT.oldestCacheStamp() != null)
    // 缓存遍禁止写
    check("swr cache-only write blocked", runCatching {
        apiT.addComment("o", "r", 1, "hi")
    }.exceptionOrNull() is CacheMissException && fake.requests == beforeReq)
    // 内容变化 → changed 标记
    apiT.fetchMode = GithubApi.FetchMode.NETWORK
    fake.responder = { _, _ -> HttpResponse(200, mapOf("etag" to "W/\"v2\""), "{\"login\":\"me2\"}".toByteArray(), "") }
    apiT.resetChanged()
    check("etag changed flag", apiT.me().login == "me2" && apiT.dataChanged())
    // 写操作成功后失效相关缓存
    apiT.cache!!.put(CacheEntry("https://api.github.com/repos/o/r/issues", "e", null, "[]", fakeNow))
    fake.responder = { _, _ -> HttpResponse(201, emptyMap(), "{\"id\":9,\"user\":{\"login\":\"me\"}}".toByteArray(), "") }
    apiT.addComment("o", "r", 1, "hi")
    check("write invalidates cache", apiT.cache!!.get("https://api.github.com/repos/o/r/issues") == null)
    // 缓存遍原始 GET 不发请求（主线程回放建视图防联网/动画线程崩溃的配套约束）
    apiT.fetchMode = GithubApi.FetchMode.CACHE_ONLY
    val beforeRaw = fake.requests
    check("swr cache-only raw blocked", runCatching {
        apiT.requestRaw("GET", "https://api.github.com/repos/o/r/vulnerability-alerts")
    }.exceptionOrNull() is CacheMissException && fake.requests == beforeRaw)
    apiT.fetchMode = GithubApi.FetchMode.NORMAL


    // ---- 工作流生成器 ----
    val wfForm = WorkflowForm(targetRepo = "owner/my-app", branch = "master", jdkVersion = "21",
        gradleVersion = "8.10.2", moduleDir = "android/app", apkDir = "android/app/build/outputs/apk")
    val wfYaml = WorkflowGen.generate(wfForm)
    check("wf fields injected", wfYaml.contains("branches: [master]") && wfYaml.contains("java-version: '21'")
        && wfYaml.contains("gradle-version: '8.10.2'") && wfYaml.contains("android/app/build.gradle")
        && wfYaml.contains("find android/app/build/outputs/apk") && wfYaml.contains("my-app-v\$VERSION.apk"))
    check("wf secrets names match signing", SigningSecrets.NAMES.all { wfYaml.contains("secrets.$it") }
        && SigningSecrets.NAMES.size == 5)
    check("wf template complete", WorkflowGen.validateYaml(wfYaml).isEmpty()
        && wfYaml.contains("actions/checkout@") && wfYaml.contains("gh release create"))
    check("wf no-release omits publish", !WorkflowGen.generate(wfForm.copy(publishRelease = false))
        .contains("gh release"))
    check("wf debug fallback derived", wfYaml.contains("assembleDebug"))
    check("wf form valid", WorkflowGen.validateForm(wfForm).isEmpty())
    check("wf form empty path blocked", WorkflowGen.validateForm(wfForm.copy(moduleDir = "")).isNotEmpty())
    check("wf form traversal blocked", WorkflowGen.validateForm(wfForm.copy(apkDir = "../out")).isNotEmpty())
    check("wf form bad repo blocked", WorkflowGen.validateForm(wfForm.copy(targetRepo = "noslash")).isNotEmpty())
    check("wf yaml missing secret blocked",
        WorkflowGen.validateYaml(wfYaml.replace("secrets.KEY_ALIAS", "secrets.OTHER")).isNotEmpty())
    check("wf yaml tab blocked", WorkflowGen.validateYaml(wfYaml.replace("  push:", "\tpush:")).isNotEmpty())


}

private fun testPart2() {
    // ---- 下载管理（v0.10.0）----
    check("dl state pause", DownloadLogic.canPause(DownloadStatus.DOWNLOADING)
        && DownloadLogic.canPause(DownloadStatus.QUEUED)
        && !DownloadLogic.canPause(DownloadStatus.DONE))
    check("dl state resume retry", DownloadLogic.canResume(DownloadStatus.PAUSED)
        && DownloadLogic.canRetry(DownloadStatus.FAILED)
        && DownloadLogic.canRetry(DownloadStatus.CANCELED)
        && !DownloadLogic.canResume(DownloadStatus.DONE))
    check("dl resume append", DownloadLogic.planResume(100, 206, "bytes 100-999/1000")
        == DownloadLogic.ResumePlan.APPEND)
    check("dl resume misalign restart", DownloadLogic.planResume(100, 206, "bytes 0-999/1000")
        == DownloadLogic.ResumePlan.RESTART)
    check("dl resume 200 restart", DownloadLogic.planResume(100, 200, null)
        == DownloadLogic.ResumePlan.RESTART)
    check("dl resume 416 complete", DownloadLogic.planResume(1000, 416, "bytes */1000")
        == DownloadLogic.ResumePlan.ALREADY_COMPLETE)
    check("dl resume 404 fail", DownloadLogic.planResume(100, 404, null)
        == DownloadLogic.ResumePlan.FAIL)
    check("dl content-range parse", DownloadLogic.parseContentRange("bytes 10-19/100")
        == Triple(10L, 19L, 100L)
        && DownloadLogic.parseContentRange("bytes 10-19/*")?.third == -1L
        && DownloadLogic.parseContentRange("garbage") == null)
    val dlRec = DownloadRecord(
        id = "abc12345", kind = DownloadKind.RELEASE_ASSET, owner = "o", repo = "r",
        refId = 42, fileName = "app-v1.apk", totalBytes = 1000, doneBytes = 500,
        status = DownloadStatus.PAUSED, createdAt = 1, updatedAt = 2,
    )
    val dlRound = DownloadLogic.decodeRecords(DownloadLogic.encodeRecords(listOf(dlRec)))
    check("dl record roundtrip", dlRound.size == 1 && dlRound[0] == dlRec)
    check("dl record no signed url", !DownloadLogic.encodeRecords(listOf(dlRec))
        .contains("http"))
    check("dl decode corrupt skip", DownloadLogic.decodeRecords("[{\"bad\":1}]").isEmpty()
        && DownloadLogic.decodeRecords("not json").isEmpty())
    check("dl local name safe", dlRec.copy(fileName = "../../evil.apk").localName
        == "abc12345-evil.apk" && dlRec.isApk && !dlRec.copy(fileName = "x.zip").isApk)
    check("dl dedupe key", dlRec.dedupeKey == dlRec.copy(id = "zz").dedupeKey
        && dlRec.dedupeKey != dlRec.copy(refId = 43).dedupeKey)
    check("dl percent fmt", DownloadLogic.percent(500, 1000) == 50
        && DownloadLogic.percent(10, -1) == null
        && DownloadLogic.fmtBytes(1536) == "1.5 KB"
        && DownloadLogic.fmtSpeed(2048) == "2.0 KB/s"
        && DownloadLogic.mimeOf("a.apk") == "application/vnd.android.package-archive")
    val dlApi = GithubApi(GithubHttp(tokenProvider = { null }))
    check("dl source rebuild asset", dlApi.downloadSource(dlRec).url
        == "https://api.github.com/repos/o/r/releases/assets/42")
    check("dl source rebuild file", dlApi.downloadSource(dlRec.copy(
        kind = DownloadKind.REPO_FILE, aux1 = "dir/a b.txt", aux2 = "main",
    )).url == "https://api.github.com/repos/o/r/contents/dir/a%20b.txt?ref=main")
    check("dl source rebuild archive", dlApi.downloadSource(dlRec.copy(
        kind = DownloadKind.ARCHIVE, aux1 = "zip", aux2 = "v1.0",
    )).url == "https://api.github.com/repos/o/r/zipball/v1.0")


    // ---- 全站时间规则（v0.10.0）：一天内相对，超过一天具体日期 ----
    val tz8 = java.util.TimeZone.getTimeZone("Asia/Shanghai")
    val nowMs = TimeFmt.parseIso("2026-12-19T12:00:00Z")!! // 北京时间 20:00
    check("time just now", TimeFmt.format(nowMs - 30_000, nowMs, zone = tz8) == "刚刚")
    check("time 59min", TimeFmt.format(nowMs - 59 * 60_000, nowMs, zone = tz8) == "59 分钟前")
    check("time 1hour", TimeFmt.format(nowMs - 60 * 60_000, nowMs, zone = tz8) == "1 小时前")
    check("time 23hour", TimeFmt.format(nowMs - 23 * 3600_000, nowMs, zone = tz8) == "23 小时前")
    check("time 24hour date", TimeFmt.format(nowMs - 24 * 3600_000, nowMs, zone = tz8)
        == "2026年12月18日")
    check("time date with time", TimeFmt.format(
        nowMs - 24 * 3600_000, nowMs, withTime = true, zone = tz8) == "2026年12月18日 20:00")
    check("time cross year", TimeFmt.formatIso("2025-12-31T16:30:00Z", nowMs, zone = tz8)
        == "2026年1月1日")
    check("time prev year", TimeFmt.formatIso("2025-06-01T00:00:00Z", nowMs, zone = tz8)
        == "2025年6月1日")
    check("time iso offset parse", TimeFmt.parseIso("2026-12-19T20:00:00+08:00") == nowMs
        && TimeFmt.parseIso("2026-12-19T12:00:00.500Z") == nowMs + 500
        && TimeFmt.parseIso("garbage") == null)
    check("time future due date", TimeFmt.format(nowMs + 3 * 24 * 3600_000L, nowMs, zone = tz8)
        == "2026年12月22日")
    check("time iso within day", TimeFmt.formatIso("2026-12-19T11:30:00Z", nowMs, zone = tz8)
        == "30 分钟前" && TimeFmt.formatIso(null, nowMs, zone = tz8) == "")

    // ---- 批量运维台/模板中心（v0.11.0）----
    val opsTpl = OpsTemplate(
        id = "tpl1", name = "安卓应用标准模板", createdAtMs = 1000, updatedAtMs = 2000,
        signingProfileId = "prof1", signingLabel = "通用签名",
        workflow = WorkflowForm(branch = "main", moduleDir = "app"),
        settings = RepoSettingsTemplate(
            description = "desc", topics = listOf("kotlin", "android"),
            hasIssues = true, hasWiki = false, allowSquashMerge = true,
        ),
        secrets = listOf(TemplateSecret("API_TOKEN")),
        variables = listOf(TemplateVariable("CHANNEL", "stable")),
    )
    val opsEncoded = OpsTemplates.encode(opsTpl)
    val opsRound = OpsTemplates.decode(opsEncoded)
    check("ops template roundtrip", opsRound == opsTpl)
    check("ops template no secret value", !opsEncoded.contains("value\"") ||
        opsEncoded.contains("\"CHANNEL\""))
    check("ops template secrets names only", opsEncoded.contains("API_TOKEN") &&
        !opsEncoded.contains("storePassword") && !opsEncoded.contains("keystore"))
    check("ops decode corrupt null", OpsTemplates.decode("not json") == null &&
        OpsTemplates.decode("{\"name\":\"x\"}") == null)
    check("ops validate ok", OpsTemplates.validate(opsTpl).isEmpty())
    check("ops validate empty blocked", OpsTemplates.validate(
        opsTpl.copy(
            signingProfileId = null, workflow = null,
            settings = RepoSettingsTemplate(), secrets = emptyList(), variables = emptyList(),
        )).isNotEmpty())
    check("ops validate secret clash signing", OpsTemplates.validate(
        opsTpl.copy(secrets = listOf(TemplateSecret("KEY_ALIAS")))).isNotEmpty())
    check("ops validate dup secret", OpsTemplates.validate(
        opsTpl.copy(secrets = listOf(TemplateSecret("A_TOKEN"), TemplateSecret("A_TOKEN"))))
        .isNotEmpty())
    check("ops validate bad names", OpsTemplates.validate(
        opsTpl.copy(
            secrets = listOf(TemplateSecret("1BAD")),
            variables = listOf(TemplateVariable("GITHUB_X", "v")),
        )).size >= 2)
    check("ops validate bad topic", OpsTemplates.validate(
        opsTpl.copy(settings = RepoSettingsTemplate(topics = listOf("Bad_Topic")))).isNotEmpty())
    val patch = opsTpl.settings.patchFields()
    check("ops settings patch fields", patch.str("description") == "desc" &&
        patch.bool("has_issues") == true && patch.bool("has_wiki") == false &&
        patch.bool("allow_squash_merge") == true && patch["topics"] == null &&
        patch["homepage"] == null)
    check("ops settings no dangerous fields", listOf(
        "private", "visibility", "archived", "name", "default_branch",
    ).all { patch[it] == null })
    check("ops settings empty patch", RepoSettingsTemplate().patchFields().map.isEmpty() &&
        RepoSettingsTemplate().isEmpty() && !opsTpl.settings.isEmpty())
    val plan = DeployPlanner.plan(opsTpl, listOf("o/a", "o/b", "o/a"))
    check("ops plan order and dedupe", plan.size == 10 &&
        plan.take(6).map { it.kind } == listOf(
            DeployKind.SIGNING, DeployKind.WORKFLOW, DeployKind.SETTINGS,
            DeployKind.SECRET, DeployKind.VARIABLE, DeployKind.SIGNING,
        ) && plan[3].entryName == "API_TOKEN" && plan.all { it.repo == "o/a" || it.repo == "o/b" })
    check("ops plan empty template", DeployPlanner.plan(
        opsTpl.copy(
            signingProfileId = null, workflow = null, settings = RepoSettingsTemplate(),
            secrets = emptyList(), variables = emptyList(),
        ), listOf("o/a")).isEmpty())
    val seen = mutableListOf<String>()
    val receipts = DeployPlanner.run(plan.take(6), executor = { item ->
        seen += item.key
        if (item.kind == DeployKind.WORKFLOW) throw IllegalStateException("boom")
    }, onReceipt = {})
    check("ops run receipts continue on failure", receipts.size == 6 &&
        receipts.count { it.ok } == 5 && seen.size == 6 &&
        receipts.first { !it.ok }.error == "boom")
    check("ops failed items retry set", DeployPlanner.failedItems(receipts)
        .map { it.kind } == listOf(DeployKind.WORKFLOW))

    // ---- 健康看板判定/汇总/排序/筛选 ----
    fun health(
        name: String, actions: ActionsHealth, alerts: Int? = 0,
        loaded: Boolean = true, pushed: String? = null, unavailable: Boolean = false,
    ) = RepoHealth(
        fullName = "o/$name", owner = "o", name = name, private = true,
        actions = actions, alerts = AlertHealth(alerts, unavailable = unavailable),
        pushedAt = pushed, loaded = loaded,
    )
    check("health actions state success", HealthJudge.actionsState("completed", "success") == ActionsHealth.SUCCESS)
    check("health actions state failure", HealthJudge.actionsState("completed", "failure") == ActionsHealth.FAILURE &&
        HealthJudge.actionsState("completed", "timed_out") == ActionsHealth.FAILURE)
    check("health actions state running", HealthJudge.actionsState("in_progress", null) == ActionsHealth.RUNNING &&
        HealthJudge.actionsState("queued", null) == ActionsHealth.RUNNING)
    check("health actions state cancelled gray", HealthJudge.actionsState("completed", "cancelled") == ActionsHealth.NONE)
    check("health level red on failure", health("a", ActionsHealth.FAILURE).level == HealthLevel.RED)
    check("health level yellow on alerts", health("b", ActionsHealth.SUCCESS, alerts = 3).level == HealthLevel.YELLOW)
    check("health level yellow on running", health("c", ActionsHealth.RUNNING).level == HealthLevel.YELLOW)
    check("health level green success no alerts", health("d", ActionsHealth.SUCCESS).level == HealthLevel.GREEN)
    check("health level green alerts unavailable not downgraded",
        health("e", ActionsHealth.SUCCESS, alerts = null, unavailable = true).level == HealthLevel.GREEN)
    check("health level gray no record", health("f", ActionsHealth.NONE).level == HealthLevel.GRAY)
    check("health level gray not loaded", health("g", ActionsHealth.SUCCESS, loaded = false).level == HealthLevel.GRAY)
    check("health level red beats alerts", health("h", ActionsHealth.FAILURE, alerts = 5).level == HealthLevel.RED)
    val healthList = listOf(
        health("green", ActionsHealth.SUCCESS, pushed = "2026-12-19T00:00:00Z"),
        health("red", ActionsHealth.FAILURE, pushed = "2026-12-01T00:00:00Z"),
        health("yellow", ActionsHealth.RUNNING, pushed = "2026-12-18T00:00:00Z"),
        health("gray", ActionsHealth.NONE, pushed = "2026-12-17T00:00:00Z"),
    )
    val summary = HealthJudge.summary(healthList)
    check("health summary counts", summary.red == 1 && summary.yellow == 1 &&
        summary.green == 1 && summary.gray == 1 && summary.total == 4)
    check("health filter abnormal", HealthJudge.filter(healthList, HealthJudge.Filter.ABNORMAL)
        .map { it.name } == listOf("red", "yellow"))
    check("health filter normal", HealthJudge.filter(healthList, HealthJudge.Filter.NORMAL)
        .map { it.name } == listOf("green"))
    check("health sort abnormal first", HealthJudge.sort(healthList, abnormalFirst = true)
        .map { it.name } == listOf("red", "yellow", "gray", "green"))
    check("health sort by pushed", HealthJudge.sort(healthList, abnormalFirst = false)
        .map { it.name } == listOf("green", "yellow", "gray", "red"))
    check("health batch sizes", HealthJudge.batchSizes(12, 5) == listOf(5, 5, 2) &&
        HealthJudge.batchSizes(0, 5).isEmpty() && HealthJudge.batchSizes(5, 5) == listOf(5))

    // ---- GraphQL 层 ----
    val gqlPayload = com.prism.githubclient.core.GraphQL.payload(
        "query(\$login:String!){user(login:\$login){login}}",
        Json.objOf("login" to "langzhe001"),
    ).render()
    check("gql payload vars", gqlPayload.contains("\"variables\"") && gqlPayload.contains("langzhe001"))
    check("gql payload no vars omitted",
        !com.prism.githubclient.core.GraphQL.payload("{viewer{login}}").render().contains("variables"))
    val gqlKey1 = com.prism.githubclient.core.GraphQL.cacheKey("{viewer{login}}")
    check("gql cache key stable", gqlKey1 == com.prism.githubclient.core.GraphQL.cacheKey("{viewer{login}}") &&
        gqlKey1.startsWith("gql://"))
    check("gql cache key vars differ", gqlKey1 != com.prism.githubclient.core.GraphQL.cacheKey(
        "{viewer{login}}", Json.objOf("x" to 1)))
    check("gql mutation detect", com.prism.githubclient.core.GraphQL.isMutation("mutation { addStar(input:{}) { starrable { id } } }") &&
        com.prism.githubclient.core.GraphQL.isMutation("# comment\n mutation Foo { x }") &&
        !com.prism.githubclient.core.GraphQL.isMutation("query { viewer { login } }") &&
        !com.prism.githubclient.core.GraphQL.isMutation("{ mutationCount }"))
    val gqlData = com.prism.githubclient.core.GraphQL.parseData(
        """{"data":{"viewer":{"login":"lz"},"rateLimit":{"cost":1,"remaining":4999,"resetAt":"2026-12-20T00:00:00Z"}}}""")
    check("gql parse data", gqlData.obj("viewer")?.str("login") == "lz")
    val gqlRl = com.prism.githubclient.core.GraphQL.rateLimitOf(gqlData)
    check("gql rate limit parse", gqlRl?.cost == 1L && gqlRl.remaining == 4999L &&
        !com.prism.githubclient.core.GraphQL.isLowPoints(gqlRl))
    check("gql low points", com.prism.githubclient.core.GraphQL.isLowPoints(
        com.prism.githubclient.core.GqlRateLimit(1, 50, null)))
    val gqlErr = runCatching {
        com.prism.githubclient.core.GraphQL.parseData(
            """{"data":null,"errors":[{"message":"API rate limit exceeded","type":"RATE_LIMITED"}]}""")
    }.exceptionOrNull()
    check("gql errors throw typed", gqlErr is com.prism.githubclient.core.GraphQLException &&
        gqlErr.type == "RATE_LIMITED")
    val gqlPartial = com.prism.githubclient.core.GraphQL.parseData(
        """{"data":{"viewer":{"login":"lz"}},"errors":[{"message":"partial"}]}""")
    check("gql partial data kept", gqlPartial.obj("viewer")?.str("login") == "lz")

    // ---- 贡献日历 ----
    check("contrib level tiers", com.prism.githubclient.api.ContributionParse.level(0) == 0 &&
        com.prism.githubclient.api.ContributionParse.level(2) == 1 &&
        com.prism.githubclient.api.ContributionParse.level(5) == 2 &&
        com.prism.githubclient.api.ContributionParse.level(8) == 3 &&
        com.prism.githubclient.api.ContributionParse.level(20) == 4)
    val calParsed = com.prism.githubclient.api.ContributionParse.calendar(
        Json.parse("""{"user":{"contributionsCollection":{"contributionCalendar":{"totalContributions":42,"weeks":[{"contributionDays":[{"date":"2026-12-18","contributionCount":3},{"date":"2026-12-19","contributionCount":0}]}]}}}}""") as Json.Obj)
    check("contrib calendar parse", calParsed?.total == 42L &&
        calParsed.weeks.size == 1 && calParsed.weeks[0][0].count == 3L &&
        calParsed.weeks[0][1].date == "2026-12-19")
    check("contrib calendar missing null",
        com.prism.githubclient.api.ContributionParse.calendar(Json.objOf()) == null)

    // ---- 置顶仓库 ----
    val pinned = com.prism.githubclient.api.PinnedParse.repos(
        Json.parse("""{"user":{"pinnedItems":{"nodes":[{"name":"Prism","nameWithOwner":"lz/Prism","description":"d","isPrivate":true,"stargazerCount":5,"forkCount":1,"primaryLanguage":{"name":"Kotlin"},"defaultBranchRef":{"name":"main"},"updatedAt":"2026-12-19T00:00:00Z"},null]}}}""") as Json.Obj)
    check("pinned parse", pinned.size == 1 && pinned[0].owner == "lz" &&
        pinned[0].language == "Kotlin" && pinned[0].private && pinned[0].stars == 5L)
    check("pinned empty", com.prism.githubclient.api.PinnedParse.repos(Json.objOf()).isEmpty())

    // ---- Discussions ----
    val disc = com.prism.githubclient.api.DiscussionParse.discussion(
        Json.parse("""{"id":"D_1","number":7,"title":"t","body":"b","closed":false,"upvoteCount":3,"viewerHasUpvoted":true,"author":{"login":"lz"},"category":{"name":"Q&A"},"comments":{"totalCount":2},"answer":{"id":"DC_1"},"createdAt":"2026-12-19T00:00:00Z"}""") as Json.Obj)
    check("discussion parse", disc.number == 7L && disc.category == "Q&A" &&
        disc.comments == 2L && disc.answerChosen && disc.viewerHasUpvoted)
    val discComment = com.prism.githubclient.api.DiscussionParse.comment(
        Json.parse("""{"id":"DC_1","body":"a","upvoteCount":1,"isAnswer":true,"author":{"login":"lz"},"createdAt":"2026-12-19T00:00:00Z"}""") as Json.Obj)
    check("discussion comment parse", discComment.isAnswer && discComment.author == "lz")
    val discCats = com.prism.githubclient.api.DiscussionParse.categories(
        Json.parse("""{"repository":{"discussionCategories":{"nodes":[{"id":"DIC_1","name":"Q&A","isAnswerable":true}]}}}""") as Json.Obj)
    check("discussion categories parse", discCats.size == 1 && discCats[0].isAnswerable)

    // ---- ProjectsV2 ----
    val boardParsed = com.prism.githubclient.api.ProjectParse.board(
        Json.parse("""{"node":{"title":"Roadmap","fields":{"nodes":[{"id":"F1","name":"Status","options":[{"id":"O1","name":"Todo"},{"id":"O2","name":"Done"}]}]},"items":{"nodes":[{"id":"I1","content":{"title":"a","number":3},"fieldValues":{"nodes":[{"name":"Todo","field":{"name":"Status"}}]}},{"id":"I2","content":{"title":"draft"},"fieldValues":{"nodes":[]}}]}}}""") as Json.Obj)
    check("project board parse", boardParsed?.title == "Roadmap" &&
        boardParsed.statusFieldId == "F1" && boardParsed.items.size == 2 &&
        boardParsed.items[0].title == "#3 a" && boardParsed.items[0].status == "Todo")
    val boardGroups = boardParsed?.let {
        com.prism.githubclient.api.ProjectParse.groupByStatus(it)
    } ?: emptyList()
    check("project board grouping", boardGroups.map { it.first } ==
        listOf("Todo", "Done", "未分类") && boardGroups[0].second.size == 1 &&
        boardGroups[1].second.isEmpty() && boardGroups[2].second.size == 1)
    val projectsParsed = com.prism.githubclient.api.ProjectParse.projects(
        (Json.parse("""[{"id":"P1","number":2,"title":"x","closed":false,"items":{"totalCount":9}}]""") as Json.Arr).items)
    check("projects list parse", projectsParsed.size == 1 &&
        projectsParsed[0].itemCount == 9L)

    // ---- Blame ----
    val blameRanges = com.prism.githubclient.api.BlameParse.ranges(
        Json.parse("""{"repository":{"object":{"blame":{"ranges":[{"startingLine":1,"endingLine":5,"commit":{"oid":"abcdef1234","messageHeadline":"init","committedDate":"2026-12-19T00:00:00Z","author":{"name":"lz","user":{"login":"langzhe001"}}}},{"startingLine":6,"endingLine":6,"commit":{"oid":"1234567","messageHeadline":"fix","author":{"name":"bot"}}}]}}}}""") as Json.Obj)
    check("blame parse", blameRanges.size == 2 && blameRanges[0].author == "langzhe001" &&
        blameRanges[1].author == "bot")
    check("blame line label", com.prism.githubclient.api.BlameParse.lineLabel(blameRanges[0]) == "L1–L5" &&
        com.prism.githubclient.api.BlameParse.lineLabel(blameRanges[1]) == "L6")

    // ---- Issue 层级 ----
    val hier = com.prism.githubclient.api.IssueHierarchyParse.hierarchy(
        Json.parse("""{"repository":{"issue":{"id":"I_1","parent":{"id":"I_0","number":1,"title":"epic","state":"OPEN"},"subIssues":{"totalCount":2,"nodes":[{"id":"I_2","number":2,"title":"a","state":"OPEN"},{"id":"I_3","number":3,"title":"b","state":"CLOSED"}]}}}}""") as Json.Obj)
    check("issue hierarchy parse", hier?.issueId == "I_1" &&
        hier.parent?.number == 1L && hier.subIssues.size == 2 &&
        hier.subIssues[1].state == "CLOSED")
    check("issue hierarchy missing null",
        com.prism.githubclient.api.IssueHierarchyParse.hierarchy(Json.objOf()) == null)

    // ---- 用户状态 ----
    val userStatus = com.prism.githubclient.api.UserStatusParse.status(
        Json.parse("""{"viewer":{"status":{"emoji":":rocket:","message":"shipping","indicatesLimitedAvailability":true}}}""") as Json.Obj)
    check("user status parse", userStatus?.busy == true &&
        com.prism.githubclient.api.UserStatusParse.label(userStatus)
            .contains("shipping"))
    check("user status empty label",
        com.prism.githubclient.api.UserStatusParse.label(null) == "未设置状态")


    // ---- 更新雷达 ----
    check("radar normalize plain", com.prism.githubclient.core.RadarLogic.normalizeRepoInput(" langzhe001/Prism ") == "langzhe001/Prism")
    check("radar normalize url", com.prism.githubclient.core.RadarLogic.normalizeRepoInput("https://github.com/a/b.git") == "a/b")
    check("radar normalize bad", com.prism.githubclient.core.RadarLogic.normalizeRepoInput("a/b/c") == null &&
        com.prism.githubclient.core.RadarLogic.normalizeRepoInput("../etc") == null &&
        com.prism.githubclient.core.RadarLogic.normalizeRepoInput("noslash") == null)
    check("radar add dedupe", com.prism.githubclient.core.RadarLogic.addRepo(listOf("a/b"), "A/B") == listOf("a/b"))
    val radarBase = com.prism.githubclient.core.RepoBaseline(releaseId = 5, releaseTag = "v1", runId = 9, runConclusion = "success")
    check("radar release first no event", com.prism.githubclient.core.RadarLogic.decideRelease("a/b", null, 6, "v2", 100) == null)
    check("radar release same no event", com.prism.githubclient.core.RadarLogic.decideRelease("a/b", radarBase, 5, "v1", 100) == null)
    check("radar release new event", com.prism.githubclient.core.RadarLogic.decideRelease("a/b", radarBase, 6, "v2", 100)?.title?.contains("v2") == true)
    check("radar release from none event", com.prism.githubclient.core.RadarLogic.decideRelease("a/b", com.prism.githubclient.core.RepoBaseline(), 6, "v1", 100) != null)
    check("radar run failure event", com.prism.githubclient.core.RadarLogic.decideRun("a/b", radarBase, 10, "failure", "build", 100) != null)
    check("radar run success no event", com.prism.githubclient.core.RadarLogic.decideRun("a/b", radarBase, 10, "success", "build", 100) == null)
    check("radar run same no event", com.prism.githubclient.core.RadarLogic.decideRun("a/b", radarBase, 9, "failure", "build", 100) == null)
    check("radar notif baseline no event", com.prism.githubclient.core.RadarLogic.decideNotifications(
        com.prism.githubclient.core.RadarState(), listOf(Triple("1", "a/b", "hi")), 100).isEmpty())
    check("radar notif increment", com.prism.githubclient.core.RadarLogic.decideNotifications(
        com.prism.githubclient.core.RadarState(notifBaselineDone = true, seenNotifIds = listOf("1")),
        listOf(Triple("1", "a/b", "old"), Triple("2", "a/b", "new")), 100).size == 1)
    check("radar backoff", com.prism.githubclient.core.RadarLogic.effectiveIntervalMinutes(60, 0) == 60 &&
        com.prism.githubclient.core.RadarLogic.effectiveIntervalMinutes(60, 2) == 240 &&
        com.prism.githubclient.core.RadarLogic.effectiveIntervalMinutes(360, 3) == 720)
    check("radar delay disabled null", com.prism.githubclient.core.RadarLogic.delayMs(
        com.prism.githubclient.core.RadarConfig(enabled = false, nextCheckAt = 1000), 500) == null)
    check("radar requests estimate", com.prism.githubclient.core.RadarLogic.requestsPerPoll(
        com.prism.githubclient.core.RadarConfig(repos = listOf("a/b", "c/d"))) == 5)
    val radarCfg = com.prism.githubclient.core.RadarConfig(enabled = true, intervalMinutes = 30,
        repos = listOf("a/b"), lastCheckAt = 7, nextCheckAt = 8)
    val radarCfgBack = com.prism.githubclient.core.RadarLogic.decodeConfig(
        Json.parse(com.prism.githubclient.core.RadarLogic.encodeConfig(radarCfg).render()) as Json.Obj)
    check("radar config roundtrip", radarCfgBack.enabled && radarCfgBack.intervalMinutes == 30 &&
        radarCfgBack.repos == listOf("a/b") && radarCfgBack.nextCheckAt == 8L)
    check("radar config bad interval fallback", com.prism.githubclient.core.RadarLogic.decodeConfig(
        Json.objOf("intervalMinutes" to 7)).intervalMinutes == 60)
    val radarStateBack = com.prism.githubclient.core.RadarLogic.decodeState(
        Json.parse(com.prism.githubclient.core.RadarLogic.encodeState(
            com.prism.githubclient.core.RadarState(mapOf("a/b" to radarBase), true, listOf("1"))).render()) as Json.Obj)
    check("radar state roundtrip", radarStateBack.baselines["a/b"]?.releaseId == 5L &&
        radarStateBack.notifBaselineDone && radarStateBack.seenNotifIds == listOf("1"))
    check("radar seen merge cap", com.prism.githubclient.core.RadarLogic.mergeSeenNotifIds(
        (1..250).map { it.toString() }, listOf("999")).size == 200)


    // ---- 离线包 ----
    val offPack = com.prism.githubclient.core.OfflinePack("p1", "a", "b", "v1", 100, listOf("d1", "d2"))
    val offDone = DownloadRecord(id = "d1", kind = DownloadKind.ARCHIVE, owner = "a", repo = "b",
        fileName = "b.zip", totalBytes = 1000, doneBytes = 1000, status = DownloadStatus.DONE)
    val offApk = DownloadRecord(id = "d2", kind = DownloadKind.RELEASE_ASSET, owner = "a", repo = "b",
        refId = 3, fileName = "app.apk", totalBytes = 2000, doneBytes = 500, status = DownloadStatus.DOWNLOADING)
    val offSummary = com.prism.githubclient.core.OfflineLogic.summarize(offPack, listOf(offDone, offApk))
    check("offline summarize active", offSummary.totalBytes == 3000L && offSummary.doneCount == 1 &&
        offSummary.activeCount == 1 && offSummary.statusLabel.contains("下载中"))
    check("offline summarize done", com.prism.githubclient.core.OfflineLogic.summarize(
        offPack, listOf(offDone, offApk.copy(status = DownloadStatus.DONE, doneBytes = 2000))
    ).statusLabel.contains("已完成"))
    check("offline summarize missing", com.prism.githubclient.core.OfflineLogic.summarize(
        offPack, emptyList()).missingCount == 2)
    check("offline zip safe", com.prism.githubclient.core.OfflineLogic.isSafeZipEntry("a-b-sha/src/Main.kt") &&
        !com.prism.githubclient.core.OfflineLogic.isSafeZipEntry("../evil") &&
        !com.prism.githubclient.core.OfflineLogic.isSafeZipEntry("/abs/path") &&
        !com.prism.githubclient.core.OfflineLogic.isSafeZipEntry("a/../../evil"))
    check("offline display path", com.prism.githubclient.core.OfflineLogic.displayPath("a-b-sha/src/Main.kt") == "src/Main.kt" &&
        com.prism.githubclient.core.OfflineLogic.displayPath("a-b-sha/") == "")
    check("offline text file", com.prism.githubclient.core.OfflineLogic.isTextFile("src/Main.kt", 100) &&
        com.prism.githubclient.core.OfflineLogic.isTextFile("README.md", 100) &&
        !com.prism.githubclient.core.OfflineLogic.isTextFile("app.apk", 100) &&
        !com.prism.githubclient.core.OfflineLogic.isTextFile("big.txt", 9999999))
    val offBack = com.prism.githubclient.core.OfflineLogic.decodePacks(
        com.prism.githubclient.core.OfflineLogic.encodePacks(listOf(offPack)))
    check("offline pack roundtrip", offBack.size == 1 && offBack[0].downloadIds == listOf("d1", "d2") &&
        offBack[0].version == "v1")
    check("offline decode corrupt skip", com.prism.githubclient.core.OfflineLogic.decodePacks("not json").isEmpty() &&
        com.prism.githubclient.core.OfflineLogic.decodePacks("[{\"id\":\"x\"}]").isEmpty())
    check("offline pack id safe", !com.prism.githubclient.core.OfflineLogic.packId("a", "b", "../v1", 100).contains("/"))

    // ---- 多账号 ----
    val vault0 = com.prism.githubclient.core.AccountVault()
        .upsert("Alice", "device", "tok-a", 100)
        .upsert("bob", "pat", "tok-b", 200)
    check("account upsert active", vault0.active?.login == "bob" && vault0.accounts.size == 2)
    check("account switch", vault0.switchTo("ALICE")?.active?.login == "Alice" &&
        vault0.switchTo("nobody") == null)
    val vaultRelogin = vault0.upsert("alice", "pat", "tok-a2", 300)
    check("account relogin replaces", vaultRelogin.accounts.size == 2 &&
        vaultRelogin.tokenOf("alice") == "tok-a2" &&
        vaultRelogin.accounts.first { it.id == "alice" }.addedAt == 100L)
    val vaultRemoved = vault0.remove("bob")
    check("account remove active falls back", vaultRemoved.active?.login == "Alice" &&
        vaultRemoved.tokenOf("bob") == null && vaultRemoved.accounts.size == 1)
    check("account remove last", vaultRemoved.remove("alice").activeId == null)
    val vaultBack = com.prism.githubclient.core.AccountLogic.decode(
        com.prism.githubclient.core.AccountLogic.encode(vault0))
    check("account vault roundtrip", vaultBack.accounts.map { it.login } == listOf("Alice", "bob") &&
        vaultBack.activeId == "bob" && vaultBack.tokenOf("alice") == "tok-a")
    check("account decode corrupt", com.prism.githubclient.core.AccountLogic.decode("not json").accounts.isEmpty() &&
        com.prism.githubclient.core.AccountLogic.decode(
            "{\"active\":\"ghost\",\"accounts\":[{\"login\":\"x\",\"token\":\"t\"}]}").activeId == "x")
    check("account isolation key", com.prism.githubclient.core.AccountLogic.isolationKey("A_B-c") == "ab-c" &&
        com.prism.githubclient.core.AccountLogic.isolationKey("") == "account")
    check("account belongs", com.prism.githubclient.core.AccountLogic.belongsTo("", "alice") &&
        com.prism.githubclient.core.AccountLogic.belongsTo("Alice", "alice") &&
        !com.prism.githubclient.core.AccountLogic.belongsTo("bob", "alice"))


    // ---- 代码阅读增强 ----
    check("codeview language", com.prism.githubclient.core.CodeView.languageOf("a/b/Main.kt") == "kotlin" &&
        com.prism.githubclient.core.CodeView.languageOf("x.yml") == "yaml" &&
        com.prism.githubclient.core.CodeView.languageOf("x.unknownext") == "text")
    check("codeview image", com.prism.githubclient.core.CodeView.isImageFile("a.PNG") &&
        !com.prism.githubclient.core.CodeView.isImageFile("a.kt"))
    val ktSrc = "fun main() { val s = \"hi // not comment\" // real\n println(42) }"
    val ktSpans = com.prism.githubclient.core.CodeView.highlight(ktSrc, "kotlin")
    check("highlight keyword", ktSpans.any {
        it.type == com.prism.githubclient.core.SpanType.KEYWORD &&
            ktSrc.substring(it.start, it.end) == "fun" })
    check("highlight string shields comment", ktSpans.any {
        it.type == com.prism.githubclient.core.SpanType.STRING &&
            ktSrc.substring(it.start, it.end).contains("not comment") } &&
        ktSpans.count { it.type == com.prism.githubclient.core.SpanType.COMMENT } == 1)
    check("highlight number+function", ktSpans.any {
        it.type == com.prism.githubclient.core.SpanType.NUMBER } &&
        ktSpans.any { it.type == com.prism.githubclient.core.SpanType.FUNCTION &&
            ktSrc.substring(it.start, it.end) == "println" })
    val pySpans = com.prism.githubclient.core.CodeView.highlight(
        "def f(x):\n    return x + 1  # 加一", "python")
    check("highlight python", pySpans.any {
        it.type == com.prism.githubclient.core.SpanType.KEYWORD } &&
        pySpans.any { it.type == com.prism.githubclient.core.SpanType.COMMENT })
    val jsonSpans = com.prism.githubclient.core.CodeView.highlight(
        "{\"name\": \"x\", \"n\": 3}", "json")
    check("highlight json key", jsonSpans.any {
        it.type == com.prism.githubclient.core.SpanType.PROPERTY } &&
        jsonSpans.any { it.type == com.prism.githubclient.core.SpanType.STRING })
    val yamlSpans = com.prism.githubclient.core.CodeView.highlight("name: test\n# 注释", "yaml")
    check("highlight yaml", yamlSpans.any {
        it.type == com.prism.githubclient.core.SpanType.PROPERTY } &&
        yamlSpans.any { it.type == com.prism.githubclient.core.SpanType.COMMENT })
    val blockSpans = com.prism.githubclient.core.CodeView.highlight(
        "/* block\ncomment */ int x;", "java")
    check("highlight block comment", blockSpans.first().type ==
        com.prism.githubclient.core.SpanType.COMMENT && blockSpans.any {
        it.type == com.prism.githubclient.core.SpanType.KEYWORD })
    val outlineMd = com.prism.githubclient.core.CodeView.outline(
        "# 标题\n正文\n## 二级\n```\n# 不是标题\n```", "markdown")
    check("outline markdown", outlineMd.size == 2 && outlineMd[0].level == 1 &&
        outlineMd[1].line == 2)
    val outlineKt = com.prism.githubclient.core.CodeView.outline(
        "class Foo {\n  fun bar() {}\n}\nobject Baz", "kotlin")
    check("outline code", outlineKt.map { it.title } == listOf("class Foo", "fun bar", "object Baz") &&
        outlineKt[1].level == 2)
    check("find all", com.prism.githubclient.core.CodeView.findAll("Ab ab AB", "ab") ==
        listOf(0, 3, 6) &&
        com.prism.githubclient.core.CodeView.findAll("abc", "").isEmpty())
    check("line of", com.prism.githubclient.core.CodeView.lineOf("a\nb\nc", 4) == 2)


}

private fun testPart3() {
    // ---- 组织域纯逻辑（v0.16.0）----
    run {
        val orig = Json.parse("""{"name":"Old","description":"d","members_can_create_repositories":true,"default_repository_permission":"read"}""") as Json.Obj
        val patch = com.prism.githubclient.core.OrgLogic.settingsPatch(orig,
            com.prism.githubclient.core.OrgLogic.SettingsForm(name = " New ", description = "d",
                membersCanCreateRepositories = false, defaultRepositoryPermission = "write"))
        check("org settings diff only changed", patch.str("name") == "New" && patch["description"] == null &&
            patch.bool("members_can_create_repositories") == false &&
            patch.str("default_repository_permission") == "write" && patch.map.size == 3)
        val none = com.prism.githubclient.core.OrgLogic.settingsPatch(orig,
            com.prism.githubclient.core.OrgLogic.SettingsForm(name = "Old"))
        check("org settings no change empty", none.map.isEmpty())
        val clear = com.prism.githubclient.core.OrgLogic.settingsPatch(orig,
            com.prism.githubclient.core.OrgLogic.SettingsForm(description = ""))
        check("org settings clear field sent", clear.str("description") == "")
        check("org settings bad permission reject", runCatching {
            com.prism.githubclient.core.OrgLogic.settingsPatch(orig,
                com.prism.githubclient.core.OrgLogic.SettingsForm(defaultRepositoryPermission = "owner"))
        }.isFailure)
    }
    check("org repo name ok", com.prism.githubclient.core.OrgLogic.validateRepoName("my-repo_1.0") == null)
    check("org repo name bad", com.prism.githubclient.core.OrgLogic.validateRepoName("a/b") != null &&
        com.prism.githubclient.core.OrgLogic.validateRepoName("x.git") != null &&
        com.prism.githubclient.core.OrgLogic.validateRepoName("  ") != null)
    check("org username validate", com.prism.githubclient.core.OrgLogic.validateUsername("@octo-cat") == null &&
        com.prism.githubclient.core.OrgLogic.validateUsername("-bad") != null &&
        com.prism.githubclient.core.OrgLogic.validateUsername("a--b") != null)
    check("org team name validate", com.prism.githubclient.core.OrgLogic.validateTeamName("Core Team") == null &&
        com.prism.githubclient.core.OrgLogic.validateTeamName("") != null)
    check("org parse repo ids", com.prism.githubclient.core.OrgLogic.parseRepoIds("1, 2\n2;3") == listOf(1L, 2L, 3L) &&
        com.prism.githubclient.core.OrgLogic.parseRepoIds("").isEmpty())
    check("org parse repo ids bad", runCatching {
        com.prism.githubclient.core.OrgLogic.parseRepoIds("1,abc") }.isFailure &&
        runCatching { com.prism.githubclient.core.OrgLogic.parseRepoIds("-5") }.isFailure)
    check("org visibility validate", com.prism.githubclient.core.OrgLogic.validateVisibility("selected", listOf(1L)) == null &&
        com.prism.githubclient.core.OrgLogic.validateVisibility("selected", emptyList()) != null &&
        com.prism.githubclient.core.OrgLogic.validateVisibility("all", listOf(1L)) != null &&
        com.prism.githubclient.core.OrgLogic.validateVisibility("bogus", emptyList()) != null)
    check("org highest team permission", com.prism.githubclient.core.OrgLogic.highestTeamPermission(
        Json.parse("""{"pull":true,"push":true,"admin":false}""") as Json.Obj) == "push" &&
        com.prism.githubclient.core.OrgLogic.highestTeamPermission(null) == null)
    check("org labels", com.prism.githubclient.core.OrgLogic.orgRoleLabel("admin").contains("管理员") &&
        com.prism.githubclient.core.OrgLogic.visibilityLabel("selected").contains("选定") &&
        com.prism.githubclient.core.OrgLogic.interactionLimitLabel("collaborators_only").contains("协作者"))
    run {
        val e = Json.parse("""{"action":"repo.create","actor":"alice","repo":"org/demo","@timestamp":1700000000000}""") as Json.Obj
        check("org audit summary", com.prism.githubclient.core.OrgLogic.auditSummary(e) ==
            "repo.create  ·  @alice  ·  org/demo")
        check("org audit time", com.prism.githubclient.core.OrgLogic.auditTimeMs(e) == 1700000000000L)
        val e2 = Json.parse("""{"action":"org.update_member","actor":"bob","user":"carol"}""") as Json.Obj
        check("org audit summary user target", com.prism.githubclient.core.OrgLogic.auditSummary(e2)
            .endsWith("@carol"))
    }


    // ---- 仓库长尾纯逻辑（v0.17.0）----
    run {
        val L = com.prism.githubclient.core.RepoTailLogic
        val dep = L.alertPatch(com.prism.githubclient.core.RepoTailLogic.AlertKind.DEPENDABOT, true, "not_used", " 未使用 ")
        check("tail dependabot dismiss payload", dep.str("state") == "dismissed" &&
            dep.str("dismissed_reason") == "not_used" && dep.str("dismissed_comment") == "未使用")
        val sec = L.alertPatch(com.prism.githubclient.core.RepoTailLogic.AlertKind.SECRET_SCANNING, true, "revoked", null)
        check("tail secret dismiss payload", sec.str("state") == "resolved" &&
            sec.str("resolution") == "revoked" && sec["resolution_comment"] == null)
        check("tail alert reopen payload", L.alertPatch(com.prism.githubclient.core.RepoTailLogic.AlertKind.CODE_SCANNING, false, null, null)
            .str("state") == "open")
        check("tail alert bad reason reject", runCatching {
            L.alertPatch(com.prism.githubclient.core.RepoTailLogic.AlertKind.DEPENDABOT, true, "revoked", null) }.isFailure &&
            runCatching { L.alertPatch(com.prism.githubclient.core.RepoTailLogic.AlertKind.CODE_SCANNING, true, null, null) }.isFailure)
        val tpl = L.dependabotTemplate("github-actions", "/", "weekly")
        check("tail dependabot template valid", L.validateDependabotYaml(tpl) == null &&
            tpl.contains("package-ecosystem"))
        check("tail dependabot yaml reject", L.validateDependabotYaml("version: 1\n") != null &&
            L.validateDependabotYaml(tpl.replace("weekly", "yearly")) != null &&
            L.validateDependabotYaml(tpl.replace("  -", "\t-")) != null)
        val form = com.prism.githubclient.core.RepoTailLogic.RulesetForm(name = "保护 main", rules = setOf("deletion", "pull_request", "required_status_checks"),
            requiredApprovals = 2, statusCheckContexts = listOf("build", "test"),
            bypassActorsText = "5:RepositoryRole:always")
        val payload = L.rulesetPayload(form)
        check("tail ruleset payload", payload.str("name") == "保护 main" &&
            payload.arr("rules").size == 3 &&
            payload.obj("conditions")?.obj("ref_name")?.arr("include")?.size == 1 &&
            payload.arr("bypass_actors").size == 1)
        val prRule = payload.arr("rules").mapNotNull { it as? Json.Obj }
            .first { it.str("type") == "pull_request" }
        check("tail ruleset pr params", prRule.obj("parameters")
            ?.long("required_approving_review_count") == 2L)
        check("tail ruleset reject empty", runCatching {
            L.rulesetPayload(com.prism.githubclient.core.RepoTailLogic.RulesetForm(name = "x", rules = emptySet())) }.isFailure &&
            runCatching { L.rulesetPayload(com.prism.githubclient.core.RepoTailLogic.RulesetForm(name = "x",
                rules = setOf("required_status_checks"))) }.isFailure &&
            runCatching { L.parseBypassActors("1:Bad:always") }.isFailure)
        val detail = Json.parse("""{"name":"r1","target":"branch","enforcement":"evaluate",
            "conditions":{"ref_name":{"include":["refs/heads/main"],"exclude":[]}},
            "rules":[{"type":"deletion"},{"type":"commit_message_pattern"}],
            "bypass_actors":[{"actor_id":2,"actor_type":"Team","bypass_mode":"pull_request"}]}""") as Json.Obj
        val back = L.rulesetFormFrom(detail)
        check("tail ruleset form roundtrip", back.name == "r1" && back.rules == setOf("deletion", "commit_message_pattern") &&
            back.includePatterns == listOf("refs/heads/main") &&
            back.bypassActorsText == "2:Team:pull_request" &&
            L.unsupportedRuleTypes(detail).isEmpty())
        val traffic = L.trafficSummary(Json.parse(
            """{"count":10,"uniques":4,"views":[{"timestamp":"2026-12-19T00:00:00Z","count":6,"uniques":3}]}""") as Json.Obj, "views")
        check("tail traffic summary", traffic.count == 10L && traffic.days[0].first == "2026-12-19")
        check("tail popular sort", L.popularSummary(listOf(
            Json.parse("""{"path":"/a","count":1,"uniques":1}""") as Json.Obj,
            Json.parse("""{"path":"/b","count":9,"uniques":2}""") as Json.Obj), "path")[0].first == "/b")
        val ca = L.commitActivitySummary(listOf(
            Json.parse("""{"total":3}""") as Json.Obj, Json.parse("""{"total":7}""") as Json.Obj))
        check("tail commit activity", ca.totalYear == 10L && ca.lastWeekTotal == 7L && ca.busiestWeekTotal == 7L)
        check("tail code frequency", L.codeFrequencySummary(
            L.numericRows(Json.parse("[[1,100,-30],[2,50,-10]]"))) == Triple(150L, 40L, 2))
        val punch = L.punchCardSummary(L.numericRows(Json.parse("[[1,9,5],[2,10,9],[2,11,1]]")))
        check("tail punch card", punch.total == 15L && punch.busiestDay == 2 && punch.busiestHour == 10)
        check("tail contributor stats", L.contributorStatsSummary(listOf(
            Json.parse("""{"total":2,"author":{"login":"a"}}""") as Json.Obj,
            Json.parse("""{"total":8,"author":null}""") as Json.Obj))[0] == ("匿名" to 8L))
        check("tail check labels", L.checkStateLabel("completed", "failure").contains("失败") &&
            L.isCheckFailure("completed", "failure") && !L.isCheckFailure("in_progress", null) &&
            L.combinedStatusLabel("pending").contains("待定"))
        check("tail annotation summary", L.annotationSummary(Json.parse(
            """{"path":"a.kt","start_line":3,"annotation_level":"failure","message":"boom"}""") as Json.Obj)
            == "a.kt:3 · failure · boom")
        check("tail autolink validate", L.validateAutolink("TICKET-", "https://x.example/t/<num>") == null &&
            L.validateAutolink("TICKET-", "https://x.example/t/") != null &&
            L.validateAutolink(" ", "https://x.example/<num>") != null)
        check("tail reviewers parse", L.parseReviewers("User:11\nTeam:22") ==
            listOf("User" to 11L, "Team" to 22L) &&
            runCatching { L.parseReviewers("User:0") }.isFailure &&
            runCatching { L.parseReviewers((1..7).joinToString("\n") { "User:$it" }) }.isFailure)
        val envPayload = L.environmentPayload(30, true, listOf("User" to 11L), "protected")
        check("tail env payload", envPayload.long("wait_timer") == 30L &&
            envPayload.arr("reviewers").size == 1 &&
            envPayload.obj("deployment_branch_policy")?.bool("protected_branches") == true)
        val envClear = L.environmentPayload(null, null, emptyList(), "none")
        check("tail env payload clear", envClear.arr("reviewers").isEmpty() &&
            envClear["deployment_branch_policy"] is Json.Null && envClear["wait_timer"] == null)
        val envDetail = L.environmentDetailSummary(Json.parse("""{"protection_rules":[
            {"type":"wait_timer","wait_timer":15},
            {"type":"required_reviewers","prevent_self_review":true,
             "reviewers":[{"type":"User","reviewer":{"id":11,"login":"alice"}}]}],
            "deployment_branch_policy":{"protected_branches":false,"custom_branch_policies":true}}""") as Json.Obj)
        check("tail env detail summary", envDetail.waitTimer == 15L && envDetail.preventSelfReview == true &&
            envDetail.reviewersText == "User:11" && envDetail.branchPolicy == "custom")
        check("tail merge validate", L.validateMerge("main", "feature/x") == null &&
            L.validateMerge("main", "main") != null && L.validateMerge("", "x") != null)
        val delivery = L.deliverySummary(Json.parse(
            """{"event":"push","status":"OK","status_code":200,"duration":120,"delivered_at":"2026-12-19T10:00:00Z"}""") as Json.Obj)
        check("tail delivery summary", delivery.first == "push" && delivery.second.contains("HTTP 200"))
        val advisory = L.advisorySummary(Json.parse(
            """{"ghsa_id":"GHSA-xxxx","summary":"漏洞","state":"published","severity":"high"}""") as Json.Obj)
        check("tail advisory summary", advisory.first == "漏洞" && advisory.second.contains("GHSA-xxxx"))
        val blob = L.decodeBlob(Json.parse(
            """{"size":5,"encoding":"base64","content":"aGVsbG8="}""") as Json.Obj)
        check("tail blob decode", blob.text == "hello" &&
            L.decodeBlob(Json.parse("""{"size":9999999,"encoding":"base64","content":""}""") as Json.Obj).text == null)
        check("tail asset name validate", L.validateAssetName("app-v1.apk") == null &&
            L.validateAssetName("a/b.apk") != null && L.validateAssetName("") != null)
    }


    // ---- 仓库长尾 API（v0.17.0，假 HTTP 记录请求）----
    run {
        class TailHttp : GithubHttp(tokenProvider = { "tok" }) {
            val calls = mutableListOf<Triple<String, String, String>>()
            var responder: (String, String) -> HttpResponse = { _, _ ->
                HttpResponse(200, emptyMap(), "{}".toByteArray(), "")
            }
            override fun request(
                method: String, url: String, body: ByteArray?, contentType: String?,
                accept: String, extraHeaders: Map<String, String>,
                downloadContext: Boolean, maxBodyBytes: Int,
            ): HttpResponse {
                calls.add(Triple(method, url, body?.toString(Charsets.UTF_8) ?: ""))
                return responder(method, url)
            }
        }
        val http = TailHttp()
        val api = GithubApi(http)
        fun last() = http.calls.last()
        api.updateDependabotAlert("o", "r", 7, true, "not_used", null)
        check("tail api dependabot patch", last().first == "PATCH" &&
            last().second.endsWith("/repos/o/r/dependabot/alerts/7") &&
            last().third.contains("\"dismissed_reason\":\"not_used\""))
        api.updateSecretScanningAlert("o", "r", 3, true, "revoked", "已吊销")
        check("tail api secret patch", last().second.endsWith("/secret-scanning/alerts/3") &&
            last().third.contains("\"state\":\"resolved\""))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(), "[]".toByteArray(), "") }
        api.securityAdvisories("o", "r")
        check("tail api advisories", last().first == "GET" && last().second.contains("/security-advisories"))
        http.responder = { _, _ -> HttpResponse(201, emptyMap(), "{\"id\":1,\"name\":\"x\"}".toByteArray(), "") }
        api.createRuleset("o", "r", com.prism.githubclient.core.RepoTailLogic.RulesetForm(name = "x"))
        check("tail api create ruleset", last().first == "POST" && last().second.endsWith("/rulesets"))
        api.updateRuleset("o", "r", 9, com.prism.githubclient.core.RepoTailLogic.RulesetForm(name = "x"))
        check("tail api update ruleset", last().first == "PUT" && last().second.endsWith("/rulesets/9"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(), "[]".toByteArray(), "") }
        api.branchRules("o", "r", "feature/x")
        check("tail api branch rules encoded", last().second.contains("/rules/branches/feature/x"))
        http.responder = { _, url ->
            if (url.contains("/traffic/")) HttpResponse(200, emptyMap(),
                "{\"count\":1,\"uniques\":1,\"views\":[],\"clones\":[]}".toByteArray(), "")
            else HttpResponse(200, emptyMap(), "[]".toByteArray(), "")
        }
        api.trafficViews("o", "r"); api.trafficClones("o", "r")
        api.trafficPopularPaths("o", "r"); api.trafficPopularReferrers("o", "r")
        check("tail api traffic endpoints", http.calls.takeLast(4).map { it.second.substringAfter("/traffic/").substringBefore("?") } ==
            listOf("views", "clones", "popular/paths", "popular/referrers"))
        // stats 202 重试：前两次 202，第三次 200
        var statsCalls = 0
        http.responder = { _, _ ->
            statsCalls++
            if (statsCalls < 3) HttpResponse(202, emptyMap(), ByteArray(0), "")
            else HttpResponse(200, emptyMap(), "[{\"total\":5}]".toByteArray(), "")
        }
        val activity = api.statsCommitActivity("o", "r")
        check("tail api stats 202 retry", activity?.size == 1 && statsCalls == 3)
        http.responder = { _, _ -> HttpResponse(202, emptyMap(), ByteArray(0), "") }
        check("tail api stats still computing null", api.statsPunchCard("o", "r") == null)
        http.responder = { _, url -> when {
            url.contains("/check-runs?") || url.contains("/check-suites/") ->
                HttpResponse(200, emptyMap(), "{\"total_count\":1,\"check_runs\":[{\"id\":2}]}".toByteArray(), "")
            url.contains("/annotations") -> HttpResponse(200, emptyMap(), "[]".toByteArray(), "")
            url.contains("/status") -> HttpResponse(200, emptyMap(), "{\"state\":\"success\",\"statuses\":[]}".toByteArray(), "")
            else -> HttpResponse(200, emptyMap(), "[]".toByteArray(), "")
        } }
        check("tail api check runs", api.commitCheckRuns("o", "r", "abc").first == 1L &&
            api.checkSuiteRuns("o", "r", 4).second.size == 1 &&
            api.commitCombinedStatus("o", "r", "abc").str("state") == "success")
        api.checkRunAnnotations("o", "r", 2)
        check("tail api annotations url", last().second.contains("/check-runs/2/annotations"))
        api.deployments("o", "r", "prod"); api.deploymentStatuses("o", "r", 8)
        check("tail api deployments", http.calls[http.calls.size - 2].second.contains("/deployments?per_page=50&environment=prod") &&
            last().second.contains("/deployments/8/statuses"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(), "{\"message\":\"ok\",\"sha\":\"s1\"}".toByteArray(), "") }
        check("tail api merge upstream", api.mergeUpstream("o", "r", "main") == "ok" &&
            last().second.endsWith("/merge-upstream"))
        api.mergeBranches("o", "r", "main", "feature", null)
        check("tail api merge branches", last().second.endsWith("/merges") &&
            last().third.contains("\"base\":\"main\""))
        check("tail api merge same reject", runCatching { api.mergeBranches("o", "r", "main", "main", null) }.isFailure)
        api.requestPagesBuild("o", "r")
        check("tail api pages build post", last().first == "POST" && last().second.endsWith("/pages/builds"))
        http.responder = { _, _ -> HttpResponse(404, emptyMap(), "{\"message\":\"no\"}".toByteArray(), "") }
        check("tail api latest build 404 null", api.latestPagesBuild("o", "r") == null &&
            api.privateVulnerabilityReporting("o", "r") == null)
        http.responder = { _, _ -> HttpResponse(200, emptyMap(), "[]".toByteArray(), "") }
        api.webhookDeliveries("o", "r", 5)
        check("tail api deliveries", last().second.contains("/hooks/5/deliveries"))
        http.responder = { _, _ -> HttpResponse(202, emptyMap(), ByteArray(0), "") }
        api.redeliverWebhook("o", "r", 5, 66)
        check("tail api redeliver", last().first == "POST" && last().second.endsWith("/hooks/5/deliveries/66/attempts"))
        http.responder = { _, _ -> HttpResponse(201, emptyMap(), "{\"id\":1}".toByteArray(), "") }
        api.createAutolink("o", "r", "T-", "https://x.example/<num>", true)
        check("tail api autolink create", last().third.contains("<num>") &&
            runCatching { api.createAutolink("o", "r", "T-", "https://x.example/", true) }.isFailure)
        api.deleteAutolink("o", "r", 1)
        check("tail api autolink delete", last().first == "DELETE" && last().second.endsWith("/autolinks/1"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(), "{\"enabled\":true}".toByteArray(), "") }
        check("tail api pvr get", api.privateVulnerabilityReporting("o", "r") == true)
        api.setPrivateVulnerabilityReporting("o", "r", true)
        check("tail api pvr put", last().first == "PUT")
        api.setPrivateVulnerabilityReporting("o", "r", false)
        check("tail api pvr delete", last().first == "DELETE")
        http.responder = { _, _ -> HttpResponse(200, emptyMap(), "{\"name\":\"prod\",\"protection_rules\":[]}".toByteArray(), "") }
        api.environmentDetail("o", "r", "prod")
        check("tail api env detail", last().second.endsWith("/environments/prod"))
        api.updateEnvironmentProtection("o", "r", "prod", null, null, listOf("User" to 11L), "none")
        check("tail api env protection put", last().first == "PUT" &&
            last().third.contains("\"deployment_branch_policy\":null"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"id\":1,\"body\":\"new\",\"user\":{\"login\":\"me\"}}".toByteArray(), "") }
        check("tail api commit comment patch", api.updateCommitComment("o", "r", 1, "new").body == "new" &&
            last().second.endsWith("/repos/o/r/comments/1"))
        api.deleteCommitComment("o", "r", 1)
        check("tail api commit comment delete", last().first == "DELETE")
        http.responder = { _, url -> when {
            url.contains("/teams") -> HttpResponse(200, emptyMap(), "[]".toByteArray(), "")
            url.contains("/git/blobs/") -> HttpResponse(200, emptyMap(),
                "{\"size\":5,\"encoding\":\"base64\",\"content\":\"aGVsbG8=\"}".toByteArray(), "")
            url.contains("/matching-refs/") -> HttpResponse(200, emptyMap(),
                "[{\"ref\":\"refs/heads/main\",\"object\":{\"sha\":\"s1\"}}]".toByteArray(), "")
            url.contains("/releases/assets/") -> HttpResponse(200, emptyMap(),
                "{\"id\":3,\"name\":\"b.apk\",\"size\":10,\"download_count\":1}".toByteArray(), "")
            url.contains("/releases/") -> HttpResponse(200, emptyMap(),
                "{\"id\":9,\"tag_name\":\"v1\",\"assets\":[]}".toByteArray(), "")
            else -> HttpResponse(200, emptyMap(), "{}".toByteArray(), "")
        } }
        api.repoTeams("o", "r")
        check("tail api repo teams", last().second.contains("/repos/o/r/teams"))
        check("tail api blob", api.gitBlob("o", "r", "abc").long("size") == 5L)
        check("tail api matching refs", api.matchingRefs("o", "r", "heads/ma") ==
            listOf("refs/heads/main" to "s1"))
        check("tail api release by id", api.releaseById("o", "r", 9).tag == "v1")
        check("tail api asset rename", api.renameReleaseAsset("o", "r", 3, "b.apk").name == "b.apk" &&
            last().first == "PATCH")
        // Dependabot 配置读改走 contents
        http.responder = { method, url -> when {
            method == "GET" && url.contains("/contents/") ->
                HttpResponse(200, emptyMap(),
                    "{\"sha\":\"sha1\",\"size\":10,\"content\":\"dmVyc2lvbjogMg==\"}".toByteArray(), "")
            else -> HttpResponse(200, emptyMap(), "{}".toByteArray(), "")
        } }
        val cfg = api.dependabotConfig("o", "r")
        check("tail api dependabot config read", cfg.sha == "sha1" && cfg.text == "version: 2")
        api.saveDependabotConfig("o", "r",
            com.prism.githubclient.core.RepoTailLogic.dependabotTemplate("npm", "/", "daily"),
            "sha1", "chore: dependabot")
        check("tail api dependabot config write", last().first == "PUT" &&
            last().second.contains("/contents/.github/dependabot.yml") &&
            last().third.contains("\"sha\":\"sha1\""))
    }


    // ---- Actions 长尾纯逻辑（v0.18.0）----
    run {
        val A = ActionsTailLogic
        check("act workflow path bare", A.normalizeWorkflowPath("build.yml") == ".github/workflows/build.yml")
        check("act workflow path full", A.normalizeWorkflowPath(".github/workflows/ci.yaml") == ".github/workflows/ci.yaml")
        check("act workflow path subdir reject", A.normalizeWorkflowPath(".github/workflows/sub/x.yml") == null)
        check("act workflow path ext reject", A.normalizeWorkflowPath("build.txt") == null)
        check("act workflow path traversal reject", A.normalizeWorkflowPath("../x.yml") == null &&
            A.normalizeWorkflowPath(".github/workflows/..yml") == null)
        check("act workflow yaml ok", A.validateWorkflowYaml(A.workflowTemplate("CI")) == null)
        check("act workflow yaml no jobs", A.validateWorkflowYaml("on: push\n") != null)
        check("act workflow yaml no on", A.validateWorkflowYaml("jobs:\n  a:\n    runs-on: ubuntu-latest\n") != null)
        check("act workflow yaml tab reject", A.validateWorkflowYaml("on: push\njobs:\n\ta:\n") != null)
        check("act workflow yaml quoted on", A.validateWorkflowYaml("\"on\": push\njobs:\n  a:\n    runs-on: ubuntu-latest\n") == null)
        check("act retention validate", A.validateRetentionDays(90) == null &&
            A.validateRetentionDays(0) != null && A.validateRetentionDays(401) != null)
        check("act cache limits validate", A.validateCacheSizeGb(10) == null &&
            A.validateCacheSizeGb(0) != null && A.validateCacheRetentionDays(365) == null &&
            A.validateCacheRetentionDays(366) != null)
        check("act id list", A.parseIdList("1, 2\n3;2") == listOf(1L, 2L, 3L) &&
            A.parseIdList("") == emptyList<Long>() && A.parseIdList("1,x") == null &&
            A.parseIdList("-3") == null)
        check("act patterns", A.parsePatterns("actions/*\n\nowner/repo@*\nactions/*") ==
            listOf("actions/*", "owner/repo@*") && A.parsePatterns("a b") == null)
        check("act selected payload", A.selectedActionsPayload(true, false, listOf("actions/*"))
            .render().contains("\"patterns_allowed\":[\"actions/*\"]"))
        check("act event type", A.validateEventType("deploy") == null &&
            A.validateEventType("") != null && A.validateEventType("x".repeat(101)) != null)
        check("act client payload", A.parseClientPayload("") == null &&
            A.parseClientPayload("{\"a\":1}")?.long("a") == 1L &&
            runCatching { A.parseClientPayload("[1]") }.isFailure &&
            runCatching {
                A.parseClientPayload((1..11).joinToString(",", "{", "}") { "\"k$it\":1" })
            }.isFailure)
        check("act attempts", A.attemptNumbers(3) == listOf(1L, 2L, 3L) &&
            A.attemptNumbers(0) == listOf(1L))
        check("act fmt bytes", A.fmtBytes(512) == "512 B" &&
            A.fmtBytes(1536).contains("KB") && A.fmtBytes(2L * 1024 * 1024 * 1024).contains("GB"))
        check("act fmt duration", A.fmtDurationMs(90_000) == "1 分 30 秒" &&
            A.fmtDurationMs(3_660_000) == "1 小时 1 分")
        val timing = Json.parse(
            "{\"run_duration_ms\":120000,\"billable\":{\"UBUNTU\":{\"total_ms\":60000}}}"
        ) as Json.Obj
        check("act timing lines", A.timingLines(timing).size == 2 &&
            A.timingLines(timing)[1].contains("UBUNTU"))
        val billing = Json.parse(
            "{\"total_minutes_used\":100,\"included_minutes\":2000," +
                "\"total_paid_minutes_used\":0,\"minutes_used_breakdown\":{\"UBUNTU\":80,\"MACOS\":0}}"
        ) as Json.Obj
        check("act billing lines", A.billingActionsLines(billing).any { it.contains("UBUNTU") } &&
            A.billingActionsLines(billing).none { it.contains("MACOS") })
        check("act state label", A.workflowStateLabel("disabled_fork").contains("fork"))
    }

    // ---- Actions 长尾 API（v0.18.0，假 HTTP 记录请求）----
    run {
        class ActHttp : GithubHttp(tokenProvider = { "tok" }) {
            val calls = mutableListOf<Triple<String, String, String>>()
            var responder: (String, String) -> HttpResponse = { _, _ ->
                HttpResponse(200, emptyMap(), "{}".toByteArray(), "")
            }
            override fun request(
                method: String, url: String, body: ByteArray?, contentType: String?,
                accept: String, extraHeaders: Map<String, String>,
                downloadContext: Boolean, maxBodyBytes: Int,
            ): HttpResponse {
                calls.add(Triple(method, url, body?.toString(Charsets.UTF_8) ?: ""))
                return responder(method, url)
            }
        }
        val http = ActHttp()
        val api = GithubApi(http)
        fun last() = http.calls.last()

        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"id\":5,\"name\":\"CI\",\"path\":\".github/workflows/ci.yml\",\"state\":\"active\"}".toByteArray(), "") }
        check("act api workflow by id", api.workflowById("o", "r", 5).state == "active" &&
            last().second.endsWith("/actions/workflows/5"))
        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.setWorkflowEnabled("o", "r", 5, false)
        check("act api workflow disable", last().first == "PUT" &&
            last().second.endsWith("/actions/workflows/5/disable"))
        api.setWorkflowEnabled("o", "r", 5, true)
        check("act api workflow enable", last().second.endsWith("/actions/workflows/5/enable"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"total_count\":1,\"workflow_runs\":[{\"id\":9,\"name\":\"CI\",\"status\":\"completed\"}]}".toByteArray(), "") }
        check("act api workflow runs", api.workflowRunsOf("o", "r", 5, 1).size == 1 &&
            last().second.contains("/actions/workflows/5/runs?per_page=30"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"billable\":{\"UBUNTU\":{\"total_ms\":1000}}}".toByteArray(), "") }
        api.workflowTiming("o", "r", 5)
        check("act api workflow timing", last().second.endsWith("/actions/workflows/5/timing"))

        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            ("{\"id\":9,\"name\":\"CI\",\"status\":\"waiting\",\"run_number\":3,\"run_attempt\":2," +
                "\"workflow_id\":5,\"head_sha\":\"abc123\",\"actor\":{\"login\":\"me\"}}").toByteArray(), "") }
        val detail = api.runDetail("o", "r", 9)
        check("act api run detail", detail.runAttempt == 2L && detail.actor == "me" &&
            last().second.endsWith("/actions/runs/9"))
        api.runAttemptDetail("o", "r", 9, 1)
        check("act api attempt detail", last().second.endsWith("/actions/runs/9/attempts/1"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            ("{\"total_count\":1,\"jobs\":[{\"id\":7,\"name\":\"build\",\"status\":\"completed\"," +
                "\"conclusion\":\"success\",\"runner_name\":\"runner-1\",\"labels\":[\"self-hosted\"],\"steps\":[]}]}").toByteArray(), "") }
        val attemptJobs = api.runAttemptJobs("o", "r", 9, 1)
        check("act api attempt jobs", attemptJobs[0].runnerName == "runner-1" &&
            attemptJobs[0].labels == listOf("self-hosted") &&
            last().second.contains("/attempts/1/jobs"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"run_duration_ms\":5000,\"billable\":{}}".toByteArray(), "") }
        api.runTiming("o", "r", 9)
        check("act api run timing", last().second.endsWith("/actions/runs/9/timing"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"id\":7,\"name\":\"build\",\"status\":\"completed\",\"run_id\":9,\"steps\":[]}".toByteArray(), "") }
        check("act api job detail", api.jobDetail("o", "r", 7).runId == 9L &&
            last().second.endsWith("/actions/jobs/7"))
        http.responder = { _, _ -> HttpResponse(201, emptyMap(), ByteArray(0), "") }
        api.rerunJob("o", "r", 7)
        check("act api job rerun", last().first == "POST" &&
            last().second.endsWith("/actions/jobs/7/rerun"))
        api.approveRun("o", "r", 9)
        check("act api approve run", last().second.endsWith("/actions/runs/9/approve"))
        api.forceCancelRun("o", "r", 9)
        check("act api force cancel", last().second.endsWith("/actions/runs/9/force-cancel"))
        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.deleteRunLogs("o", "r", 9)
        check("act api delete run logs", last().first == "DELETE" &&
            last().second.endsWith("/actions/runs/9/logs"))

        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            ("[{\"environment\":{\"id\":11,\"name\":\"prod\"},\"wait_timer\":0," +
                "\"current_user_can_approve\":true," +
                "\"reviewers\":[{\"type\":\"User\",\"reviewer\":{\"login\":\"me\"}}]}]").toByteArray(), "") }
        val pending = api.pendingDeployments("o", "r", 9)
        check("act api pending deployments", pending[0].environmentName == "prod" &&
            pending[0].canApprove && pending[0].reviewers == listOf("me"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(), "[]".toByteArray(), "") }
        api.reviewPendingDeployments("o", "r", 9, listOf(11), "approved", "ok")
        check("act api review pending", last().first == "POST" &&
            last().third.contains("\"environment_ids\":[11]") &&
            last().third.contains("\"state\":\"approved\""))
        check("act api review state reject",
            runCatching { api.reviewPendingDeployments("o", "r", 9, listOf(11), "maybe", null) }.isFailure)

        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.repositoryDispatch("o", "r", "deploy-prod",
            ActionsTailLogic.parseClientPayload("{\"env\":\"prod\"}"))
        check("act api repo dispatch", last().second.endsWith("/repos/o/r/dispatches") &&
            last().third.contains("\"event_type\":\"deploy-prod\"") &&
            last().third.contains("\"client_payload\":{\"env\":\"prod\"}"))
        check("act api dispatch blank reject",
            runCatching { api.repositoryDispatch("o", "r", "", null) }.isFailure)

        // 权限细项（仓库）
        api.setRepoActionsPermissions("o", "r", true, "selected", true)
        check("act api repo perms put", last().first == "PUT" &&
            last().second.endsWith("/actions/permissions") &&
            last().third.contains("\"allowed_actions\":\"selected\"") &&
            last().third.contains("\"sha_pinning_required\":true"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"access_level\":\"organization\"}".toByteArray(), "") }
        check("act api repo access get", api.repoActionsAccess("o", "r")
            .str("access_level") == "organization")
        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.setRepoActionsAccess("o", "r", "none")
        check("act api repo access put", last().second.endsWith("/permissions/access") &&
            last().third.contains("\"access_level\":\"none\""))
        check("act api access invalid reject",
            runCatching { api.setRepoActionsAccess("o", "r", "world") }.isFailure)
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"github_owned_allowed\":true,\"verified_allowed\":false,\"patterns_allowed\":[\"actions/*\"]}".toByteArray(), "") }
        api.repoSelectedActions("o", "r")
        check("act api repo selected get", last().second.endsWith("/permissions/selected-actions"))
        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.setRepoSelectedActions("o", "r", true, false, listOf("actions/*"))
        check("act api repo selected put", last().third.contains("\"patterns_allowed\":[\"actions/*\"]"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(), "{\"days\":90}".toByteArray(), "") }
        check("act api repo retention get", api.repoArtifactRetention("o", "r").long("days") == 90L)
        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.setRepoArtifactRetention("o", "r", 30)
        check("act api repo retention put", last().second.endsWith("/artifact-and-log-retention") &&
            last().third.contains("\"days\":30"))
        check("act api retention invalid reject",
            runCatching { api.setRepoArtifactRetention("o", "r", 0) }.isFailure)
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"approval_policy\":\"first_time_contributors\"}".toByteArray(), "") }
        api.repoForkApproval("o", "r")
        check("act api repo fork approval get",
            last().second.endsWith("/permissions/fork-pr-contributor-approval"))
        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.setRepoForkApproval("o", "r", "all_external_contributors")
        check("act api repo fork approval put",
            last().third.contains("\"approval_policy\":\"all_external_contributors\""))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"run_workflows_from_fork_pull_requests\":false}".toByteArray(), "") }
        api.repoForkPrivate("o", "r")
        check("act api repo fork private get",
            last().second.endsWith("/permissions/fork-pr-workflows-private-repos"))
        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.setRepoForkPrivate("o", "r", true, false, false, null)
        check("act api repo fork private put",
            last().third.contains("\"run_workflows_from_fork_pull_requests\":true") &&
            !last().third.contains("require_approval"))

        // 权限细项（组织）
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"enabled_repositories\":\"selected\",\"allowed_actions\":\"all\"}".toByteArray(), "") }
        api.orgActionsPermissions("org1")
        check("act api org perms get", last().second.endsWith("/orgs/org1/actions/permissions"))
        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.setOrgActionsPermissions("org1", "selected", "selected", null)
        check("act api org perms put", last().third.contains("\"enabled_repositories\":\"selected\""))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"total_count\":1,\"repositories\":[{\"id\":3,\"name\":\"r\",\"full_name\":\"org1/r\",\"owner\":{\"login\":\"org1\"}}]}".toByteArray(), "") }
        check("act api org selected repos", api.orgActionsSelectedRepos("org1")[0].id == 3L &&
            last().second.contains("/permissions/repositories"))
        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.setOrgActionsSelectedRepos("org1", listOf(3, 4))
        check("act api org selected repos put",
            last().third.contains("\"selected_repository_ids\":[3,4]"))
        api.addOrgActionsSelectedRepo("org1", 5)
        check("act api org selected repo add", last().first == "PUT" &&
            last().second.endsWith("/permissions/repositories/5"))
        api.removeOrgActionsSelectedRepo("org1", 5)
        check("act api org selected repo remove", last().first == "DELETE")
        http.responder = { _, _ -> HttpResponse(200, emptyMap(), "{}".toByteArray(), "") }
        api.orgSelectedActions("org1")
        check("act api org selected get",
            last().second.endsWith("/orgs/org1/actions/permissions/selected-actions"))
        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.setOrgSelectedActions("org1", false, true, emptyList())
        check("act api org selected put", last().third.contains("\"verified_allowed\":true"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"default_workflow_permissions\":\"read\",\"can_approve_pull_request_reviews\":false}".toByteArray(), "") }
        api.orgWorkflowPermissions("org1")
        check("act api org workflow perm get",
            last().second.endsWith("/orgs/org1/actions/permissions/workflow"))
        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.setOrgWorkflowPermissions("org1", "write", true)
        check("act api org workflow perm put",
            last().third.contains("\"default_workflow_permissions\":\"write\""))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(), "{\"days\":60}".toByteArray(), "") }
        api.orgArtifactRetention("org1")
        check("act api org retention get",
            last().second.contains("/orgs/org1/actions/permissions/artifact-and-log-retention"))
        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.setOrgArtifactRetention("org1", 60)
        check("act api org retention put", last().first == "PUT")
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"approval_policy\":\"first_time_contributors_new_to_github\"}".toByteArray(), "") }
        api.orgForkApproval("org1")
        check("act api org fork approval get",
            last().second.contains("/orgs/org1/actions/permissions/fork-pr-contributor-approval"))
        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.setOrgForkApproval("org1", "first_time_contributors")
        check("act api org fork approval put", last().first == "PUT")
        http.responder = { _, _ -> HttpResponse(200, emptyMap(), "{}".toByteArray(), "") }
        api.orgForkPrivate("org1")
        check("act api org fork private get",
            last().second.contains("/orgs/org1/actions/permissions/fork-pr-workflows-private-repos"))
        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.setOrgForkPrivate("org1", false, false, false, true)
        check("act api org fork private put",
            last().third.contains("\"require_approval_for_fork_pr_workflows\":true"))

        // 缓存
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"full_name\":\"o/r\",\"active_caches_size_in_bytes\":1024,\"active_caches_count\":2}".toByteArray(), "") }
        check("act api repo cache usage", api.repoCacheUsage("o", "r")
            .long("active_caches_count") == 2L &&
            last().second.endsWith("/actions/cache/usage"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"total_active_caches_size_in_bytes\":2048,\"total_active_caches_count\":3}".toByteArray(), "") }
        api.orgCacheUsage("org1")
        check("act api org cache usage", last().second.endsWith("/orgs/org1/actions/cache/usage"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"total_count\":1,\"repository_cache_usages\":[{\"full_name\":\"org1/r\",\"active_caches_count\":1}]}".toByteArray(), "") }
        check("act api org cache by repo", api.orgCacheUsageByRepo("org1").size == 1 &&
            last().second.contains("/actions/cache/usage-by-repository"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            ("{\"total_count\":1,\"actions_caches\":[{\"id\":8,\"key\":\"deps-1\"," +
                "\"ref\":\"refs/heads/main\",\"size_in_bytes\":512}]}").toByteArray(), "") }
        val caches = api.repoCaches("o", "r", "deps", "refs/heads/main")
        check("act api caches list", caches[0].key == "deps-1" &&
            last().second.contains("/actions/caches?key=deps") &&
            last().second.contains("ref=refs%2Fheads%2Fmain"))
        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.deleteRepoCache("o", "r", 8)
        check("act api cache delete", last().first == "DELETE" &&
            last().second.endsWith("/actions/caches/8"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"total_count\":2,\"actions_caches\":[]}".toByteArray(), "") }
        check("act api cache delete by key", api.deleteRepoCachesByKey("o", "r", "deps-1", null) == 2L &&
            last().second.contains("/actions/caches?key=deps-1"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"max_cache_size_gb\":10}".toByteArray(), "") }
        api.repoCacheStorageLimit("o", "r")
        check("act api repo cache storage get",
            last().second.endsWith("/actions/cache/storage-limit"))
        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.setRepoCacheStorageLimit("o", "r", 20)
        check("act api repo cache storage put", last().third.contains("\"max_cache_size_gb\":20"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"max_cache_retention_days\":7}".toByteArray(), "") }
        api.repoCacheRetentionLimit("o", "r")
        check("act api repo cache retention get",
            last().second.endsWith("/actions/cache/retention-limit"))
        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.setRepoCacheRetentionLimit("o", "r", 14)
        check("act api repo cache retention put",
            last().third.contains("\"max_cache_retention_days\":14"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"max_cache_size_gb\":150}".toByteArray(), "") }
        api.orgCacheStorageLimit("org1")
        check("act api org cache storage organizations path",
            last().second.contains("/organizations/org1/actions/cache/storage-limit"))
        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.setOrgCacheStorageLimit("org1", 150)
        check("act api org cache storage put", last().first == "PUT")
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"max_cache_retention_days\":80}".toByteArray(), "") }
        api.orgCacheRetentionLimit("org1")
        check("act api org cache retention organizations path",
            last().second.contains("/organizations/org1/actions/cache/retention-limit"))
        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.setOrgCacheRetentionLimit("org1", 80)
        check("act api org cache retention put", last().first == "PUT")

        // Runner（仓库/组织）
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            ("{\"total_count\":1,\"runners\":[{\"id\":4,\"name\":\"box\",\"os\":\"linux\"," +
                "\"status\":\"online\",\"busy\":false,\"labels\":[{\"name\":\"self-hosted\"}]}]}").toByteArray(), "") }
        check("act api repo runners", api.repoRunners("o", "r")[0].labels == listOf("self-hosted") &&
            last().second.contains("/repos/o/r/actions/runners"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"id\":4,\"name\":\"box\",\"os\":\"linux\",\"status\":\"online\",\"busy\":true,\"labels\":[]}".toByteArray(), "") }
        check("act api repo runner detail", api.repoRunner("o", "r", 4).busy &&
            last().second.endsWith("/actions/runners/4"))
        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.deleteRepoRunner("o", "r", 4)
        check("act api repo runner delete", last().first == "DELETE")
        http.responder = { _, _ -> HttpResponse(201, emptyMap(),
            "{\"token\":\"REGTOKEN\",\"expires_at\":\"2026-12-20T03:00:00Z\"}".toByteArray(), "") }
        check("act api repo runner reg token",
            api.repoRunnerRegistrationToken("o", "r").first == "REGTOKEN" &&
            last().second.endsWith("/actions/runners/registration-token"))
        api.repoRunnerRemoveToken("o", "r")
        check("act api repo runner remove token",
            last().second.endsWith("/actions/runners/remove-token"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            ("[{\"os\":\"linux\",\"architecture\":\"x64\",\"filename\":\"actions-runner.tar.gz\"," +
                "\"sha256_checksum\":\"abc\"}]").toByteArray(), "") }
        check("act api repo runner downloads", api.repoRunnerDownloads("o", "r")[0].sha256 == "abc" &&
            last().second.endsWith("/actions/runners/downloads"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"total_count\":0,\"runners\":[]}".toByteArray(), "") }
        api.orgRunners("org1")
        check("act api org runners", last().second.contains("/orgs/org1/actions/runners"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"id\":4,\"name\":\"box\",\"os\":\"linux\",\"status\":\"offline\",\"busy\":false,\"labels\":[]}".toByteArray(), "") }
        api.orgRunner("org1", 4)
        check("act api org runner detail", last().second.endsWith("/orgs/org1/actions/runners/4"))
        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.deleteOrgRunner("org1", 4)
        check("act api org runner delete", last().first == "DELETE")
        http.responder = { _, _ -> HttpResponse(201, emptyMap(),
            "{\"token\":\"ORGTOKEN\",\"expires_at\":\"2026-12-20T03:00:00Z\"}".toByteArray(), "") }
        check("act api org runner reg token",
            api.orgRunnerRegistrationToken("org1").first == "ORGTOKEN")
        api.orgRunnerRemoveToken("org1")
        check("act api org runner remove token",
            last().second.endsWith("/orgs/org1/actions/runners/remove-token"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(), "[]".toByteArray(), "") }
        api.orgRunnerDownloads("org1")
        check("act api org runner downloads",
            last().second.endsWith("/orgs/org1/actions/runners/downloads"))

        // Runner 组
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            ("{\"total_count\":1,\"runner_groups\":[{\"id\":2,\"name\":\"Default\"," +
                "\"visibility\":\"all\",\"default\":true,\"allows_public_repositories\":false}]}").toByteArray(), "") }
        check("act api runner groups", api.orgRunnerGroups("org1")[0].isDefault &&
            last().second.contains("/orgs/org1/actions/runner-groups"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"id\":2,\"name\":\"Default\",\"visibility\":\"all\",\"default\":true}".toByteArray(), "") }
        api.orgRunnerGroup("org1", 2)
        check("act api runner group detail", last().second.endsWith("/runner-groups/2"))
        http.responder = { _, _ -> HttpResponse(201, emptyMap(),
            "{\"id\":6,\"name\":\"builders\",\"visibility\":\"selected\"}".toByteArray(), "") }
        check("act api runner group create",
            api.createOrgRunnerGroup("org1", "builders", "selected", false, listOf(3)).id == 6L &&
            last().third.contains("\"selected_repository_ids\":[3]"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"id\":6,\"name\":\"builders2\",\"visibility\":\"all\"}".toByteArray(), "") }
        api.updateOrgRunnerGroup("org1", 6, "builders2", "all", true)
        check("act api runner group update", last().first == "PATCH" &&
            last().third.contains("\"allows_public_repositories\":true"))
        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.deleteOrgRunnerGroup("org1", 6)
        check("act api runner group delete", last().first == "DELETE" &&
            last().second.endsWith("/runner-groups/6"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"total_count\":0,\"runners\":[]}".toByteArray(), "") }
        api.orgRunnerGroupRunners("org1", 6)
        check("act api group runners", last().second.contains("/runner-groups/6/runners"))
        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.setOrgRunnerGroupRunners("org1", 6, listOf(4, 5))
        check("act api group runners set", last().third.contains("\"runner_ids\":[4,5]"))
        api.addRunnerToGroup("org1", 6, 4)
        check("act api group runner add", last().first == "PUT" &&
            last().second.endsWith("/runner-groups/6/runners/4"))
        api.removeRunnerFromGroup("org1", 6, 4)
        check("act api group runner remove", last().first == "DELETE")
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"total_count\":0,\"repositories\":[]}".toByteArray(), "") }
        api.orgRunnerGroupRepos("org1", 6)
        check("act api group repos", last().second.contains("/runner-groups/6/repositories"))
        http.responder = { _, _ -> HttpResponse(204, emptyMap(), ByteArray(0), "") }
        api.setOrgRunnerGroupRepos("org1", 6, listOf(3))
        check("act api group repos set",
            last().third.contains("\"selected_repository_ids\":[3]"))
        api.addRepoToRunnerGroup("org1", 6, 3)
        check("act api group repo add", last().second.endsWith("/runner-groups/6/repositories/3"))
        api.removeRepoFromRunnerGroup("org1", 6, 3)
        check("act api group repo remove", last().first == "DELETE")

        // 账单用量 + 尝试日志下载来源
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"total_minutes_used\":10,\"included_minutes\":2000}".toByteArray(), "") }
        api.orgBillingActions("org1")
        check("act api org billing actions",
            last().second.endsWith("/orgs/org1/settings/billing/actions"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "{\"days_left_in_billing_cycle\":5}".toByteArray(), "") }
        api.orgBillingSharedStorage("org1")
        check("act api org billing storage",
            last().second.endsWith("/orgs/org1/settings/billing/shared-storage"))
        val attemptSource = api.downloadSource(DownloadRecord(
            id = "x", kind = com.prism.githubclient.core.DownloadKind.RUN_LOGS,
            owner = "o", repo = "r", refId = 9, aux1 = "2",
            fileName = "logs.zip",
        ))
        check("act attempt logs source",
            attemptSource.url.endsWith("/actions/runs/9/attempts/2/logs"))
        val runSource = api.downloadSource(DownloadRecord(
            id = "x", kind = com.prism.githubclient.core.DownloadKind.RUN_LOGS,
            owner = "o", repo = "r", refId = 9, fileName = "logs.zip",
        ))
        check("act run logs source unchanged",
            runSource.url.endsWith("/actions/runs/9/logs"))
    }

}

private fun testPart4() {
    // ---- 用户与社交长尾逻辑（v0.19.0）----
    run {
        val L = UserSocialLogic
        check("soc email ok", L.validateEmail("a.b+tag@example.com") == null)
        check("soc email bad", L.validateEmail("not-an-email") != null &&
            L.validateEmail("a@b") != null && L.validateEmail("") != null)
        check("soc social url ok", L.validateSocialUrl("https://twitter.com/octocat") == null)
        check("soc social url http reject", L.validateSocialUrl("http://twitter.com/octocat") != null)
        check("soc social url userinfo reject",
            L.validateSocialUrl("https://user@twitter.com/octocat") != null)
        check("soc social provider guess",
            L.socialProviderGuess("https://x.com/octocat") == "twitter" &&
            L.socialProviderGuess("https://example.com/me") == "generic")
        // 构造合法 ssh-ed25519 公钥 blob（线格式：长度+类型+长度+32字节）
        val typeBytes = "ssh-ed25519".toByteArray()
        val blob = java.io.ByteArrayOutputStream().apply {
            write(byteArrayOf(0, 0, 0, typeBytes.size.toByte()))
            write(typeBytes)
            write(byteArrayOf(0, 0, 0, 32))
            write(ByteArray(32) { it.toByte() })
        }.toByteArray()
        val pub = "ssh-ed25519 " + java.util.Base64.getEncoder().encodeToString(blob) + " me@host"
        check("soc ssh key ok", L.validateSshPublicKey(pub) == null)
        check("soc ssh fingerprint", L.sshFingerprint(pub)?.startsWith("SHA256:") == true &&
            L.sshFingerprint(pub)!!.length == 50)
        check("soc ssh private reject",
            L.validateSshPublicKey("-----BEGIN OPENSSH PRIVATE KEY-----") != null)
        check("soc ssh type mismatch reject",
            L.validateSshPublicKey(pub.replaceFirst("ssh-ed25519", "ssh-rsa")) != null)
        check("soc ssh bad b64 reject", L.validateSshPublicKey("ssh-ed25519 !!!") != null)
        check("soc gpg ok", L.validateGpgPublicKey(
            "-----BEGIN PGP PUBLIC KEY BLOCK-----\nabc\n-----END PGP PUBLIC KEY BLOCK-----") == null)
        check("soc gpg private reject", L.validateGpgPublicKey(
            "-----BEGIN PGP PRIVATE KEY BLOCK-----") != null)
        check("soc reaction validate", L.validateReaction("+1") == null &&
            L.validateReaction("bogus") != null)
        val tq = L.trendingQuery(7, "Kotlin", nowMs = 1767225600000L) // 2026-01-01 UTC
        check("soc trending query", tq == "created:>2025-12-25 stars:>0 language:Kotlin")
        check("soc trending query clamp", L.trendingQuery(9999, null, 1767225600000L)
            .startsWith("created:>2025-01-01"))
        check("soc timeline label", L.timelineLabel("closed", "octocat") == "@octocat 关闭了" &&
            L.timelineLabel("weird_event", null) == "weird_event")
        check("soc lists toggle add",
            L.listsAfterToggle(listOf("a", "b"), "c", add = true) == listOf("a", "b", "c"))
        check("soc lists toggle remove keeps others",
            L.listsAfterToggle(listOf("a", "b"), "a", add = false) == listOf("b"))
        check("soc list name validate", L.validateListName("待读") == null &&
            L.validateListName(" ") != null)
        check("soc package type", L.validatePackageType("npm") == null &&
            L.validatePackageType("bogus") != null)
        check("soc human bytes", L.humanBytes(512) == "512 B" &&
            L.humanBytes(1536) == "1.5 KB" && L.humanBytes(-1) == "未知")
        check("soc billing label", L.billingLabel("total_minutes_used") == "已用分钟数" &&
            L.billingLabel("unknown_key") == "unknown_key")
        check("soc thread sub label", L.threadSubscriptionLabel(true, true) == "已静音此线程" &&
            L.threadSubscriptionLabel(false, false) == "未订阅")
        check("soc invitation label", L.invitationPermissionLabel("admin") == "管理员")
        check("soc key title", L.validateKeyTitle("笔记本") == null &&
            L.validateKeyTitle("") != null)
    }

    // ---- 用户与社交长尾 API（v0.19.0，假 HTTP 记录请求）----
    run {
        class SocHttp : GithubHttp(tokenProvider = { "tok" }) {
            val calls = mutableListOf<Triple<String, String, String>>()
            var lastHeaders: Map<String, String> = emptyMap()
            var responder: (String, String) -> HttpResponse = { _, _ ->
                HttpResponse(200, emptyMap(), "{}".toByteArray(), "")
            }
            override fun request(
                method: String, url: String, body: ByteArray?, contentType: String?,
                accept: String, extraHeaders: Map<String, String>,
                downloadContext: Boolean, maxBodyBytes: Int,
            ): HttpResponse {
                calls.add(Triple(method, url, body?.toString(Charsets.UTF_8) ?: ""))
                lastHeaders = extraHeaders
                return responder(method, url)
            }
        }
        val http = SocHttp()
        val api = GithubApi(http)
        fun last() = http.calls.last()
        fun arr(json: String) = HttpResponse(200, emptyMap(), json.toByteArray(), "")
        fun empty204() = HttpResponse(204, emptyMap(), ByteArray(0), "")

        // 封锁
        http.responder = { _, _ -> arr("[{\"login\":\"bad\",\"avatar_url\":null}]") }
        check("soc api blocks list", api.blockedUsers()[0].login == "bad" &&
            last().second.contains("/user/blocks"))
        http.responder = { _, _ -> empty204() }
        check("soc api is blocked", api.isBlocked("bad") &&
            last().second.endsWith("/user/blocks/bad"))
        http.responder = { _, _ -> HttpResponse(404, emptyMap(),
            "{\"message\":\"Not Found\"}".toByteArray(), "") }
        check("soc api not blocked", !api.isBlocked("good"))
        http.responder = { _, _ -> empty204() }
        api.blockUser("bad")
        check("soc api block", last().first == "PUT")
        api.unblockUser("bad")
        check("soc api unblock", last().first == "DELETE")

        // 邮箱
        http.responder = { _, _ -> arr(
            "[{\"email\":\"a@example.com\",\"primary\":true,\"verified\":true,\"visibility\":\"private\"}]") }
        val emails = api.myEmails()
        check("soc api emails", emails[0].primary && emails[0].visibility == "private" &&
            last().second.contains("/user/emails"))
        api.addEmails(listOf("b@example.com"))
        check("soc api add email", last().first == "POST" &&
            last().third.contains("\"emails\":[\"b@example.com\"]"))
        http.responder = { _, _ -> empty204() }
        api.deleteEmails(listOf("b@example.com"))
        check("soc api delete email", last().first == "DELETE" &&
            last().third.contains("b@example.com"))
        http.responder = { _, _ -> arr("[]") }
        api.setEmailVisibility("public")
        check("soc api email visibility", last().first == "PATCH" &&
            last().second.endsWith("/user/email/visibility") &&
            last().third.contains("\"visibility\":\"public\""))

        // 社交账号
        http.responder = { _, _ -> arr("[{\"provider\":\"twitter\",\"url\":\"https://twitter.com/me\"}]") }
        check("soc api social list", api.mySocialAccounts()[0].provider == "twitter")
        api.socialAccountsOf("octocat")
        check("soc api social of user", last().second.contains("/users/octocat/social_accounts"))
        api.addSocialAccounts(listOf("https://example.com/me"))
        check("soc api social add", last().first == "POST" &&
            last().third.contains("\"account_urls\""))
        http.responder = { _, _ -> empty204() }
        api.deleteSocialAccounts(listOf("https://example.com/me"))
        check("soc api social delete", last().first == "DELETE")

        // SSH / GPG / 签名密钥（模型不带全文）
        val typeBytes = "ssh-ed25519".toByteArray()
        val blob = java.io.ByteArrayOutputStream().apply {
            write(byteArrayOf(0, 0, 0, typeBytes.size.toByte())); write(typeBytes)
            write(byteArrayOf(0, 0, 0, 32)); write(ByteArray(32) { 1 })
        }.toByteArray()
        val pub = "ssh-ed25519 " + java.util.Base64.getEncoder().encodeToString(blob)
        http.responder = { _, _ -> arr(
            "[{\"id\":5,\"title\":\"lap\",\"key\":\"$pub\",\"created_at\":\"2026-01-01T00:00:00Z\"}]") }
        val sshKeys = api.mySshKeys()
        check("soc api ssh keys fingerprint only",
            sshKeys[0].fingerprint?.startsWith("SHA256:") == true &&
            last().second.contains("/user/keys"))
        http.responder = { _, _ -> arr("{\"id\":5,\"title\":\"lap\",\"key\":\"$pub\"}") }
        api.mySshKey(5)
        check("soc api ssh key detail", last().second.endsWith("/user/keys/5"))
        http.responder = { _, _ -> HttpResponse(201, emptyMap(),
            "{\"id\":6,\"title\":\"lap\",\"key\":\"$pub\"}".toByteArray(), "") }
        api.addSshKey("lap", pub)
        check("soc api ssh key add", last().first == "POST" &&
            last().third.contains("\"title\":\"lap\""))
        http.responder = { _, _ -> empty204() }
        api.deleteSshKey(6)
        check("soc api ssh key delete", last().first == "DELETE" &&
            last().second.endsWith("/user/keys/6"))
        http.responder = { _, _ -> arr(
            "[{\"id\":7,\"name\":\"me\",\"key_id\":\"ABC\",\"fingerprint\":\"FP\"," +
            "\"can_sign\":true,\"emails\":[{\"email\":\"a@example.com\"}],\"raw_key\":\"SECRET\"}]") }
        val gpg = api.myGpgKeys()
        check("soc api gpg keys no raw", gpg[0].canSign && gpg[0].emailCount == 1 &&
            gpg[0].fingerprint == "FP")
        http.responder = { _, _ -> arr("{\"id\":7,\"key_id\":\"ABC\"}") }
        api.myGpgKey(7)
        check("soc api gpg detail", last().second.endsWith("/user/gpg_keys/7"))
        http.responder = { _, _ -> HttpResponse(201, emptyMap(),
            "{\"id\":8,\"key_id\":\"DEF\"}".toByteArray(), "") }
        api.addGpgKey(null, "-----BEGIN PGP PUBLIC KEY BLOCK-----x")
        check("soc api gpg add", last().third.contains("\"armored_public_key\""))
        http.responder = { _, _ -> empty204() }
        api.deleteGpgKey(8)
        check("soc api gpg delete", last().second.endsWith("/user/gpg_keys/8"))
        http.responder = { _, _ -> arr("[{\"id\":9,\"title\":\"sign\",\"key\":\"$pub\"}]") }
        check("soc api signing keys", api.mySshSigningKeys()[0].id == 9L &&
            last().second.contains("/user/ssh_signing_keys"))
        http.responder = { _, _ -> arr("{\"id\":9,\"title\":\"sign\",\"key\":\"$pub\"}") }
        api.mySshSigningKey(9)
        check("soc api signing detail", last().second.endsWith("/user/ssh_signing_keys/9"))
        http.responder = { _, _ -> HttpResponse(201, emptyMap(),
            "{\"id\":10,\"title\":\"sign\",\"key\":\"$pub\"}".toByteArray(), "") }
        api.addSshSigningKey("sign", pub)
        check("soc api signing add", last().first == "POST")
        http.responder = { _, _ -> empty204() }
        api.deleteSshSigningKey(10)
        check("soc api signing delete", last().second.endsWith("/user/ssh_signing_keys/10"))

        // 仓库邀请
        http.responder = { _, _ -> arr(
            "[{\"id\":3,\"repository\":{\"full_name\":\"o/r\"},\"inviter\":{\"login\":\"boss\"}," +
            "\"permissions\":\"write\",\"created_at\":\"2026-01-01T00:00:00Z\"}]") }
        val inv = api.myRepoInvitations()
        check("soc api invitations", inv[0].repoFullName == "o/r" && inv[0].permission == "write")
        http.responder = { _, _ -> empty204() }
        api.acceptRepoInvitation(3)
        check("soc api invitation accept", last().first == "PATCH" &&
            last().second.endsWith("/user/repository_invitations/3"))
        api.declineRepoInvitation(3)
        check("soc api invitation decline", last().first == "DELETE")

        // Packages / 账单
        http.responder = { _, _ -> arr(
            "[{\"id\":1,\"name\":\"pkg\",\"package_type\":\"npm\",\"visibility\":\"public\",\"version_count\":2}]") }
        check("soc api packages", api.myPackages("npm")[0].versionCount == 2L &&
            last().second.contains("/user/packages?package_type=npm"))
        http.responder = { _, _ -> arr("{\"total_minutes_used\":10}") }
        for (kind in listOf("actions", "packages", "shared-storage", "usage")) {
            api.userBilling("me", kind)
        }
        check("soc api billing kinds", http.calls.takeLast(4).map {
            it.second.substringAfter("/settings/billing/")
        } == listOf("actions", "packages", "shared-storage", "usage"))

        // 通知标完成 / 线程订阅
        http.responder = { _, _ -> empty204() }
        api.markNotificationDone("42")
        check("soc api notif done", last().first == "DELETE" &&
            last().second.endsWith("/notifications/threads/42"))
        http.responder = { _, _ -> arr("{\"subscribed\":true,\"ignored\":false,\"reason\":\"manual\"}") }
        check("soc api thread sub get", api.threadSubscription("42")?.subscribed == true &&
            last().second.endsWith("/notifications/threads/42/subscription"))
        api.setThreadSubscription("42", ignored = true)
        check("soc api thread sub mute", last().first == "PUT" &&
            last().third.contains("\"ignored\":true"))
        http.responder = { _, _ -> empty204() }
        api.deleteThreadSubscription("42")
        check("soc api thread sub delete", last().first == "DELETE")

        // 订阅仓库
        http.responder = { _, _ -> arr(
            "[{\"id\":1,\"full_name\":\"o/r\",\"name\":\"r\",\"owner\":{\"login\":\"o\"}}]") }
        check("soc api subscriptions", api.mySubscriptions()[0].fullName == "o/r" &&
            last().second.contains("/user/subscriptions"))
        http.responder = { _, _ -> arr("{\"subscribed\":true,\"ignored\":true}") }
        check("soc api subscription of", api.mySubscriptionOf("o", "r")?.ignored == true &&
            last().second.endsWith("/user/subscriptions/o/r"))
        api.setMySubscription("o", "r", ignored = false)
        check("soc api subscription set", last().first == "PUT")
        http.responder = { _, _ -> empty204() }
        api.deleteMySubscription("o", "r")
        check("soc api subscription delete", last().first == "DELETE")

        // Gist 评论改删 / 提交历史
        http.responder = { _, _ -> arr(
            "{\"id\":11,\"user\":{\"login\":\"me\"},\"body\":\"hi2\",\"created_at\":\"2026-01-01T00:00:00Z\"}") }
        check("soc api gist comment update",
            api.updateGistComment("g1", 11, "hi2").body == "hi2" &&
            last().first == "PATCH" && last().second.endsWith("/gists/g1/comments/11"))
        http.responder = { _, _ -> empty204() }
        api.deleteGistComment("g1", 11)
        check("soc api gist comment delete", last().first == "DELETE")
        http.responder = { _, _ -> arr(
            "[{\"version\":\"abc123\",\"committed_at\":\"2026-01-01T00:00:00Z\"," +
            "\"change_status\":{\"additions\":3,\"deletions\":1},\"user\":{\"login\":\"me\"}}]") }
        check("soc api gist commits", api.gistCommits("g1")[0].additions == 3L &&
            last().second.endsWith("/gists/g1/commits?per_page=100"))

        // 全站事件 / Feed（不回含令牌 URL）
        http.responder = { _, _ -> arr(
            "[{\"type\":\"PushEvent\",\"actor\":{\"login\":\"a\"},\"repo\":{\"name\":\"o/r\"}," +
            "\"created_at\":\"2026-01-01T00:00:00Z\",\"payload\":{\"size\":2,\"ref\":\"refs/heads/main\"}}]") }
        check("soc api public events", api.publicEvents()[0].summary.contains("推送了 2") &&
            last().second.contains("/events?"))
        http.responder = { _, _ -> arr(
            "{\"timeline_url\":\"https://github.com/timeline\"," +
            "\"current_user_url\":\"https://github.com/me.private.atom?token=SECRET\"}") }
        val feeds = api.feedKinds()
        check("soc api feed kinds no token url",
            feeds == listOf("current_user", "timeline") &&
            feeds.none { it.contains("SECRET") })

        // Lists GraphQL 解析与 mutation
        val listsData = Json.parse(
            "{\"viewer\":{\"lists\":{\"nodes\":[{\"id\":\"L1\",\"name\":\"待读\"," +
            "\"description\":null,\"isPrivate\":true,\"items\":{\"totalCount\":1,\"nodes\":[" +
            "{\"id\":\"R1\",\"nameWithOwner\":\"o/r\"}]}}]}}}"
        ) as Json.Obj
        val parsedLists = UserListParse.lists(listsData)
        check("soc lists parse", parsedLists[0].isPrivate &&
            parsedLists[0].items[0].label == "o/r" && parsedLists[0].items[0].isRepo)
        http.responder = { _, _ -> arr(
            "{\"data\":{\"viewer\":{\"lists\":{\"nodes\":[]}},\"rateLimit\":{}}}") }
        api.myUserLists()
        check("soc api lists query", last().second.endsWith("/graphql") &&
            last().third.contains("lists(first: 100)"))
        http.responder = { _, _ -> arr(
            "{\"data\":{\"createUserList\":{\"list\":{\"id\":\"L2\"}}}}") }
        check("soc api list create", api.createUserList("新", null, false) == "L2" &&
            last().third.contains("createUserList"))
        http.responder = { _, _ -> arr(
            "{\"data\":{\"updateUserList\":{\"list\":{\"id\":\"L2\"}}}}") }
        api.updateUserList("L2", "改名", "desc", true)
        check("soc api list update", last().third.contains("updateUserList") &&
            last().third.contains("\"isPrivate\":true"))
        http.responder = { _, _ -> arr(
            "{\"data\":{\"deleteUserList\":{\"clientMutationId\":null}}}") }
        api.deleteUserList("L2")
        check("soc api list delete", last().third.contains("deleteUserList"))
        http.responder = { _, _ -> arr("{\"data\":{\"repository\":{\"id\":\"R9\"}}}") }
        check("soc api repo node id", api.repoNodeId("o", "r") == "R9")
        http.responder = { _, _ -> arr(
            "{\"data\":{\"updateUserListsForItem\":{\"lists\":[{\"id\":\"L1\"}]}}}") }
        api.setListsForItem("R9", listOf("L1", "L2"))
        check("soc api set lists for item", last().third.contains("updateUserListsForItem") &&
            last().third.contains("\"listIds\":[\"L1\",\"L2\"]"))

        // Discussions 搜索 / 赞助
        http.responder = { _, _ -> arr(
            "{\"data\":{\"search\":{\"nodes\":[{\"number\":4,\"title\":\"问\",\"createdAt\":\"2026-01-01T00:00:00Z\"," +
            "\"author\":{\"login\":\"a\"},\"category\":{\"name\":\"Q&A\"},\"comments\":{\"totalCount\":2}," +
            "\"repository\":{\"nameWithOwner\":\"o/r\"}}]},\"rateLimit\":{}}}") }
        val dh = api.searchDiscussions("问")
        check("soc api discussion search", dh[0].repoFullName == "o/r" && dh[0].comments == 2L &&
            last().third.contains("type: DISCUSSION"))
        val sponsorData = Json.parse(
            "{\"user\":{\"login\":\"me\",\"isSponsorable\":true,\"viewerIsSponsoring\":false," +
            "\"sponsors\":{\"totalCount\":5},\"sponsorshipsAsMaintainer\":{\"totalCount\":1}," +
            "\"sponsorsListing\":{\"slug\":\"me\",\"activeGoal\":{\"title\":\"目标\",\"percentComplete\":40}," +
            "\"tiers\":{\"nodes\":[{\"name\":\"基础\",\"monthlyPriceInDollars\":5,\"isOneTime\":false}]}}}}"
        ) as Json.Obj
        val sponsor = SponsorParse.info(sponsorData)
        check("soc sponsor parse", sponsor?.sponsorCount == 5L &&
            sponsor.tiers[0].monthlyDollars == 5L && sponsor.goalPercent == 40L)
        http.responder = { _, _ -> arr("{\"data\":${sponsorData.render()}}") }
        check("soc api sponsor info", api.sponsorInfo("me")?.isSponsorable == true)

        // 撤销应用授权（Basic 认证，secret 不进 URL/body）
        http.responder = { _, _ -> empty204() }
        api.revokeAppAuthorization("cid", "csecret", "tok123", wholeGrant = false)
        check("soc api revoke token", last().first == "DELETE" &&
            last().second.endsWith("/applications/cid/token") &&
            http.lastHeaders["Authorization"]?.startsWith("Basic ") == true &&
            !last().second.contains("csecret") && !last().third.contains("csecret"))
        api.revokeAppAuthorization("cid", "csecret", "tok123", wholeGrant = true)
        check("soc api revoke grant", last().second.endsWith("/applications/cid/grant"))

        // 趋势近似
        http.responder = { _, _ -> arr(
            "{\"items\":[{\"id\":1,\"full_name\":\"o/new\",\"name\":\"new\",\"owner\":{\"login\":\"o\"}," +
            "\"stargazers_count\":99}]}") }
        check("soc api trending", api.trendingRepos(7, null)[0].stars == 99L &&
            last().second.contains("/search/repositories") &&
            last().second.contains("sort=stars"))

        // Issue/PR 长尾：评论改删
        http.responder = { _, _ -> arr(
            "{\"id\":21,\"user\":{\"login\":\"me\"},\"body\":\"x\",\"created_at\":\"2026-01-01T00:00:00Z\"}") }
        api.updateIssueComment("o", "r", 21, "x")
        check("soc api issue comment update", last().first == "PATCH" &&
            last().second.endsWith("/repos/o/r/issues/comments/21"))
        http.responder = { _, _ -> empty204() }
        api.deleteIssueComment("o", "r", 21)
        check("soc api issue comment delete", last().first == "DELETE")
        http.responder = { _, _ -> arr(
            "{\"id\":22,\"user\":{\"login\":\"me\"},\"body\":\"y\",\"path\":\"a.kt\",\"line\":3}") }
        check("soc api pull comment update",
            api.updatePullComment("o", "r", 22, "y").line == 3L &&
            last().second.endsWith("/repos/o/r/pulls/comments/22"))
        http.responder = { _, _ -> empty204() }
        api.deletePullComment("o", "r", 22)
        check("soc api pull comment delete", last().first == "DELETE")

        // 反应明细/添加/撤销
        http.responder = { _, _ -> arr(
            "[{\"id\":31,\"content\":\"+1\",\"user\":{\"login\":\"me\"}}]") }
        check("soc api issue reactions detail",
            api.issueReactionDetails("o", "r", 1)[0].id == 31L)
        http.responder = { _, _ -> empty204() }
        api.deleteIssueReaction("o", "r", 1, 31)
        check("soc api issue reaction delete",
            last().second.endsWith("/issues/1/reactions/31"))
        http.responder = { _, _ -> arr(
            "[{\"id\":32,\"content\":\"heart\",\"user\":{\"login\":\"me\"}}]") }
        check("soc api issue comment reactions",
            api.issueCommentReactions("o", "r", 21)[0].content == "heart" &&
            last().second.endsWith("/issues/comments/21/reactions?per_page=100"))
        http.responder = { _, _ -> HttpResponse(201, emptyMap(), "{}".toByteArray(), "") }
        api.addIssueCommentReaction("o", "r", 21, "heart")
        check("soc api issue comment reaction add", last().first == "POST" &&
            last().third.contains("\"content\":\"heart\""))
        http.responder = { _, _ -> empty204() }
        api.deleteIssueCommentReaction("o", "r", 21, 32)
        check("soc api issue comment reaction delete",
            last().second.endsWith("/issues/comments/21/reactions/32"))
        http.responder = { _, _ -> arr(
            "[{\"id\":33,\"content\":\"eyes\",\"user\":{\"login\":\"me\"}}]") }
        check("soc api pull comment reactions",
            api.pullCommentReactions("o", "r", 22)[0].id == 33L &&
            last().second.contains("/pulls/comments/22/reactions"))
        http.responder = { _, _ -> HttpResponse(201, emptyMap(), "{}".toByteArray(), "") }
        api.addPullCommentReaction("o", "r", 22, "eyes")
        check("soc api pull comment reaction add", last().first == "POST")
        http.responder = { _, _ -> empty204() }
        api.deletePullCommentReaction("o", "r", 22, 33)
        check("soc api pull comment reaction delete",
            last().second.endsWith("/pulls/comments/22/reactions/33"))

        // 行内评论新建/回复、撤销评审请求、驳回评审
        http.responder = { _, _ -> HttpResponse(201, emptyMap(),
            "{\"id\":41,\"user\":{\"login\":\"me\"},\"body\":\"nit\",\"path\":\"a.kt\",\"line\":3}"
                .toByteArray(), "") }
        api.createPullReviewComment("o", "r", 2, "nit", "sha123", "a.kt", 3)
        check("soc api inline comment create", last().first == "POST" &&
            last().second.endsWith("/pulls/2/comments") &&
            last().third.contains("\"commit_id\":\"sha123\"") &&
            last().third.contains("\"side\":\"RIGHT\""))
        api.replyPullReviewComment("o", "r", 2, 41, "ok")
        check("soc api inline comment reply",
            last().second.endsWith("/pulls/2/comments/41/replies"))
        http.responder = { _, _ -> empty204() }
        api.removeRequestedReviewers("o", "r", 2, listOf("rev1"))
        check("soc api remove reviewers", last().first == "DELETE" &&
            last().second.endsWith("/pulls/2/requested_reviewers") &&
            last().third.contains("\"reviewers\":[\"rev1\"]"))
        http.responder = { _, _ -> arr("{\"id\":51,\"state\":\"DISMISSED\"}") }
        api.dismissReview("o", "r", 2, 51, "已过期")
        check("soc api dismiss review", last().first == "PUT" &&
            last().second.endsWith("/pulls/2/reviews/51/dismissals") &&
            last().third.contains("\"event\":\"DISMISS\""))

        // 时间线/事件、我的 Issue、标签搜索
        http.responder = { _, _ -> arr(
            "[{\"event\":\"closed\",\"actor\":{\"login\":\"me\"},\"created_at\":\"2026-01-01T00:00:00Z\"}," +
            "{\"event\":\"commented\",\"user\":{\"login\":\"a\"},\"body\":\"hi\"}]") }
        val timeline = api.issueTimeline("o", "r", 1)
        check("soc api timeline", timeline.size == 2 && timeline[1].body == "hi" &&
            last().second.endsWith("/issues/1/timeline?per_page=100"))
        api.issueEvents("o", "r", 1)
        check("soc api issue events", last().second.endsWith("/issues/1/events?per_page=100"))
        http.responder = { _, _ -> arr(
            "[{\"number\":8,\"title\":\"t\",\"state\":\"open\",\"user\":{\"login\":\"me\"}," +
            "\"comments\":1,\"created_at\":\"2026-01-01T00:00:00Z\",\"labels\":[]," +
            "\"repository_url\":\"https://api.github.com/repos/o/r\"}]") }
        val mine = api.myIssues("assigned", "open")
        check("soc api my issues", mine[0].repoFullName == "o/r" &&
            last().second.contains("/issues?filter=assigned"))
        http.responder = { _, _ -> arr(
            "{\"items\":[{\"name\":\"bug\",\"color\":\"d73a4a\",\"description\":\"缺陷\"}]}") }
        check("soc api label search", api.searchLabels(99, "bug")[0].name == "bug" &&
            last().second.contains("/search/labels") &&
            last().second.contains("repository_id=99"))
    }


}

private fun testPart5() {
    // ---- 长尾第 5 批纯逻辑（v0.20.0）----
    run {
        val L = com.prism.githubclient.core.FinalTailLogic
        check("final cs state", L.codespaceStateLabel("Available").contains("运行") &&
            L.codespaceStateLabel("Shutdown") == "已停止" &&
            L.codespaceStateLabel("Weird") == "Weird" &&
            L.codespaceCanStart("Shutdown") && !L.codespaceCanStart("Available") &&
            L.codespaceCanStop("Available") && !L.codespaceCanStop("Shutdown"))
        check("final cs create validate", L.validateCodespaceCreate("main", 30, 100) == null &&
            L.validateCodespaceCreate("main", 1, null) != null &&
            L.validateCodespaceCreate("a b", null, null) != null)
        check("final secret visibility", L.validateSecretVisibility("all", emptyList()) == null &&
            L.validateSecretVisibility("selected", emptyList()) != null &&
            L.validateSecretVisibility("selected", listOf(1L)) == null &&
            L.validateSecretVisibility("bogus", emptyList()) != null)
        check("final parse repo ids", L.parseRepoIds("1, 2,3") == listOf(1L, 2L, 3L) &&
            L.parseRepoIds("1,x") == null && L.parseRepoIds("") == emptyList<Long>())
        check("final ref validate", L.validateRefName("heads/feature-x") == null &&
            L.validateRefName("/heads/x") != null &&
            L.validateRefName("heads/../x") != null &&
            L.validateRefName("heads/a b") != null &&
            L.validateRefName("tags/v1.lock") != null)
        check("final sha validate", L.validateSha("0123456789abcdef0123456789abcdef01234567") == null &&
            L.validateSha("xyz") != null && L.validateSha("abc") != null)
        val form = com.prism.githubclient.core.FinalTailLogic.AdvisoryForm(
            summary = "s", description = "d", severity = "high",
            packageEcosystem = "npm", packageName = "pkg",
            vulnerableVersionRange = "<1.0", patchedVersions = "1.0",
            cwes = listOf("cwe-79"),
        )
        check("final advisory validate", L.validateAdvisory(form) == null &&
            L.validateAdvisory(form.copy(severity = "bogus")) != null &&
            L.validateAdvisory(form.copy(packageName = null)) != null &&
            L.validateAdvisory(form.copy(cwes = listOf("79"))) != null)
        val payload = L.advisoryPayload(form).render()
        check("final advisory payload", payload.contains("\"severity\":\"high\"") &&
            payload.contains("\"ecosystem\":\"npm\"") &&
            payload.contains("\"CWE-79\""))
        check("final automerge validate", L.validateAutoMergeMethod("SQUASH") == null &&
            L.validateAutoMergeMethod("squash") != null)
        val buckets = L.parseRateLimit(Json.parse(
            """{"resources":{"core":{"limit":5000,"remaining":4000,"used":1000,"reset":123},"search":{"limit":30,"remaining":30,"used":0,"reset":99}}}"""
        ) as Json.Obj)
        check("final rate parse", buckets.size == 2 && buckets[0].name == "core" &&
            L.ratePercentLabel(buckets[0]).contains("80%"))
        check("final template validate", L.validateTemplateName("Node") == null &&
            L.validateTemplateName("a/b") != null && L.validateTemplateName("") != null)
        check("final enterprise slug", L.validateEnterpriseSlug("my-ent1") == null &&
            L.validateEnterpriseSlug("-bad") != null &&
            L.validateEnterpriseSlug("Bad") != null)
        check("final issue numbers", L.parseIssueNumbers("#1, 2 3") == listOf(1L, 2L, 3L) &&
            L.parseIssueNumbers("0") == null)
    }

    // ---- 长尾第 5 批 API（v0.20.0，假 HTTP 记录请求）----
    run {
        class FinalHttp : GithubHttp(tokenProvider = { "tok" }) {
            val calls = mutableListOf<Triple<String, String, String>>()
            var responder: (String, String) -> HttpResponse = { _, _ ->
                HttpResponse(200, emptyMap(), "{}".toByteArray(), "")
            }
            override fun request(
                method: String, url: String, body: ByteArray?, contentType: String?,
                accept: String, extraHeaders: Map<String, String>,
                downloadContext: Boolean, maxBodyBytes: Int,
            ): HttpResponse {
                calls.add(Triple(method, url, body?.toString(Charsets.UTF_8) ?: ""))
                return responder(method, url)
            }
        }
        val http = FinalHttp()
        val api = GithubApi(http)
        fun last() = http.calls.last()
        fun obj(body: String) = HttpResponse(200, emptyMap(), body.toByteArray(), "")
        fun arr(body: String) = HttpResponse(200, emptyMap(), body.toByteArray(), "")
        fun empty204() = HttpResponse(204, emptyMap(), ByteArray(0), "")

        // Codespaces 实例
        http.responder = { _, _ -> obj(
            """{"total_count":1,"codespaces":[{"name":"cs-1","state":"Available","repository":{"full_name":"o/r"},"git_status":{"ref":"main"}}]}"""
        ) }
        val css = api.myCodespaces()
        check("final api my codespaces", css.size == 1 && css[0].name == "cs-1" &&
            css[0].repoFullName == "o/r" &&
            last().second.contains("/user/codespaces"))
        http.responder = { _, _ -> obj("""{"name":"cs-1","state":"Shutdown"}""") }
        api.codespace("cs-1")
        check("final api codespace detail", last().second.endsWith("/user/codespaces/cs-1"))
        api.startCodespace("cs-1")
        check("final api codespace start", last().first == "POST" &&
            last().second.endsWith("/user/codespaces/cs-1/start"))
        api.stopCodespace("cs-1")
        check("final api codespace stop", last().second.endsWith("/user/codespaces/cs-1/stop"))
        http.responder = { _, _ -> empty204() }
        api.deleteCodespace("cs-1")
        check("final api codespace delete", last().first == "DELETE" &&
            last().second.endsWith("/user/codespaces/cs-1"))
        http.responder = { _, _ -> obj("""{"id":7}""") }
        check("final api codespace export", api.exportCodespace("cs-1") == 7L &&
            last().second.endsWith("/user/codespaces/cs-1/exports"))
        http.responder = { _, _ -> obj("""{"codespaces":[]}""") }
        api.repoCodespaces("o", "r")
        check("final api repo codespaces", last().second.contains("/repos/o/r/codespaces"))
        http.responder = { _, _ -> obj(
            """{"machines":[{"name":"basic","display_name":"Basic","cpus":2,"memory_in_bytes":8589934592}]}"""
        ) }
        val machines = api.repoCodespaceMachines("o", "r")
        check("final api cs machines", machines[0].memoryGb == 8L &&
            last().second.endsWith("/repos/o/r/codespaces/machines"))
        http.responder = { _, _ -> HttpResponse(201, emptyMap(),
            """{"name":"cs-2","state":"Provisioning"}""".toByteArray(), "") }
        api.createRepoCodespace("o", "r", ref = "dev", idleTimeoutMinutes = 30)
        check("final api cs create", last().first == "POST" &&
            last().second.endsWith("/repos/o/r/codespaces") &&
            last().third.contains("\"ref\":\"dev\"") &&
            last().third.contains("\"idle_timeout_minutes\":30"))
        http.responder = { _, _ -> obj("""{"codespaces":[]}""") }
        api.orgCodespaces("org1")
        check("final api org codespaces", last().second.contains("/orgs/org1/codespaces"))

        // Secrets 作用域（sealed box 真加密，公钥用全零 32 字节仅验路径与字段）
        val pubB64 = java.util.Base64.getEncoder().encodeToString(ByteArray(32) { 7 })
        http.responder = { _, url -> when {
            url.endsWith("/public-key") -> obj("""{"key_id":"k1","key":"$pubB64"}""")
            else -> HttpResponse(201, emptyMap(), ByteArray(0), "")
        } }
        api.putUserCodespaceSecret("MY_SECRET", "v".toCharArray(), listOf(11L))
        check("final api user cs secret put", last().first == "PUT" &&
            last().second.endsWith("/user/codespaces/secrets/MY_SECRET") &&
            last().third.contains("\"key_id\":\"k1\"") &&
            last().third.contains("\"selected_repository_ids\":[11]") &&
            !last().third.contains("\"v\""))
        api.putOrgCodespaceSecret("org1", "S1", "v".toCharArray(), "selected", listOf(2L))
        check("final api org cs secret put", last().second
            .endsWith("/orgs/org1/codespaces/secrets/S1") &&
            last().third.contains("\"visibility\":\"selected\""))
        api.putRepoDependabotSecret("o", "r", "DB_SECRET", "v".toCharArray())
        check("final api repo dependabot secret put", last().second
            .endsWith("/repos/o/r/dependabot/secrets/DB_SECRET"))
        api.putOrgDependabotSecret("org1", "S2", "v".toCharArray(), "private")
        check("final api org dependabot secret put", last().second
            .endsWith("/orgs/org1/dependabot/secrets/S2") &&
            last().third.contains("\"visibility\":\"private\""))
        http.responder = { _, _ -> obj(
            """{"total_count":1,"secrets":[{"name":"A","visibility":"all"}]}"""
        ) }
        check("final api org cs secrets list",
            api.orgCodespaceSecrets("org1")[0].visibility == "all" &&
            last().second.contains("/orgs/org1/codespaces/secrets"))
        http.responder = { _, _ -> empty204() }
        api.deleteUserCodespaceSecret("A")
        check("final api user cs secret delete",
            last().second.endsWith("/user/codespaces/secrets/A"))
        api.deleteOrgDependabotSecret("org1", "S2")
        check("final api org dependabot secret delete",
            last().second.endsWith("/orgs/org1/dependabot/secrets/S2"))
        api.addOrgCodespaceSecretRepo("org1", "S1", 5L)
        check("final api org cs secret repo add", last().first == "PUT" &&
            last().second.endsWith("/orgs/org1/codespaces/secrets/S1/repositories/5"))
        api.removeOrgDependabotSecretRepo("org1", "S2", 5L)
        check("final api org dependabot secret repo remove", last().first == "DELETE" &&
            last().second.endsWith("/orgs/org1/dependabot/secrets/S2/repositories/5"))

        // 本仓组织 Secrets/Variables 只读 + 环境变量详情
        http.responder = { _, _ -> obj("""{"total_count":0,"secrets":[]}""") }
        api.repoOrganizationSecrets("o", "r")
        check("final api repo org secrets",
            last().second.contains("/repos/o/r/actions/organization-secrets"))
        http.responder = { _, _ -> obj(
            """{"total_count":1,"variables":[{"name":"V","value":"x"}]}"""
        ) }
        check("final api repo org variables",
            api.repoOrganizationVariables("o", "r")[0].value == "x" &&
            last().second.contains("/actions/organization-variables"))
        http.responder = { _, _ -> obj("""{"name":"V","value":"y"}""") }
        check("final api env variable detail",
            api.envVariableDetail("o", "r", "prod", "V")?.value == "y" &&
            last().second.endsWith("/environments/prod/variables/V"))

        // Markdown / 模板 / Emoji / 限流 / Meta
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "<h1>hi</h1>".toByteArray(), "") }
        check("final api markdown", api.renderMarkdown("# hi", "gfm", "o/r") == "<h1>hi</h1>" &&
            last().second.endsWith("/markdown") &&
            last().third.contains("\"mode\":\"gfm\""))
        api.renderMarkdownRaw("# hi")
        check("final api markdown raw", last().second.endsWith("/markdown/raw") &&
            last().third == "# hi")
        http.responder = { _, _ -> arr("""["Node","Python"]""") }
        check("final api gitignore list", api.gitignoreTemplates() == listOf("Node", "Python"))
        http.responder = { _, _ -> obj("""{"name":"Node","source":"node_modules/"}""") }
        check("final api gitignore one", api.gitignoreTemplate("Node") == "node_modules/" &&
            last().second.endsWith("/gitignore/templates/Node"))
        http.responder = { _, _ -> arr("""[{"key":"mit","name":"MIT License","spdx_id":"MIT"}]""") }
        check("final api licenses", api.licenseTemplates()[0].key == "mit")
        http.responder = { _, _ -> obj("""{"key":"mit","name":"MIT","body":"Permission is hereby"}""") }
        check("final api license one", api.licenseTemplate("mit").body!!.contains("Permission"))
        http.responder = { _, _ -> obj("""{"rocket":"https://github.githubassets.com/x.png"}""") }
        check("final api emojis", api.emojis()["rocket"]!!.contains("githubassets"))
        http.responder = { _, _ -> obj(
            """{"resources":{"core":{"limit":5000,"remaining":1,"used":4999,"reset":1}}}"""
        ) }
        check("final api rate limit", api.rateLimit()[0].remaining == 1L &&
            last().second.endsWith("/rate_limit"))
        http.responder = { _, _ -> obj("""{"verifiable_password_authentication":true}""") }
        api.meta()
        check("final api meta", last().second.endsWith("/meta"))

        // 仓库杂项单项
        http.responder = { _, _ -> arr("""[{"activity_type":"push","actor":{"login":"me"}}]""") }
        check("final api repo activity", api.repoActivity("o", "r").size == 1 &&
            last().second.contains("/repos/o/r/activity"))
        http.responder = { _, _ -> obj("""{"errors":[{"line":1,"message":"bad"}]}""") }
        check("final api codeowners errors", api.codeownersErrors("o", "r").size == 1)
        http.responder = { _, _ -> obj("""{"permission":"admin"}""") }
        check("final api collaborator permission",
            api.collaboratorPermission("o", "r", "me") == "admin" &&
            last().second.endsWith("/collaborators/me/permission"))
        http.responder = { _, _ -> empty204() }
        check("final api pull merged", api.isPullMerged("o", "r", 3) &&
            last().second.endsWith("/pulls/3/merge"))
        http.responder = { _, _ -> obj("""{"users":[{"login":"a"}],"teams":[{"slug":"t"}]}""") }
        val (reqUsers, reqTeams) = api.requestedReviewers("o", "r", 3)
        check("final api requested reviewers", reqUsers == listOf("a") && reqTeams == listOf("t"))
        http.responder = { _, _ -> empty204() }
        api.submitPendingReview("o", "r", 3, 9, "APPROVE")
        check("final api submit pending review", last().first == "POST" &&
            last().second.endsWith("/pulls/3/reviews/9/events") &&
            last().third.contains("\"event\":\"APPROVE\""))
        api.deletePendingReview("o", "r", 3, 9)
        check("final api delete pending review", last().first == "DELETE" &&
            last().second.endsWith("/pulls/3/reviews/9"))

        // 依赖与关联
        http.responder = { _, _ -> arr(
            """[{"number":2,"title":"t","state":"open","user":{"login":"me"},"comments":0,"created_at":"2026-01-01T00:00:00Z","labels":[]}]"""
        ) }
        check("final api blocked by", api.issueBlockedBy("o", "r", 1)[0].number == 2L &&
            last().second.contains("/issues/1/dependencies/blocked_by"))
        http.responder = { _, _ -> HttpResponse(201, emptyMap(), "{}".toByteArray(), "") }
        api.addIssueBlockedBy("o", "r", 1, 999L)
        check("final api add blocked by", last().first == "POST" &&
            last().third.contains("\"issue_id\":999"))
        http.responder = { _, _ -> empty204() }
        api.removeIssueRelatesTo("o", "r", 1, 999L)
        check("final api remove relates", last().first == "DELETE" &&
            last().second.endsWith("/issues/1/relates_to/999"))

        // ref / generate-notes GET / 安全公告
        http.responder = { _, _ -> obj("""{"object":{"sha":"abc123"}}""") }
        check("final api branch ref", api.branchRef("o", "r", "feature/x") == "abc123" &&
            last().second.endsWith("/git/ref/heads/feature/x"))
        http.responder = { _, _ -> obj("""{}""") }
        api.updateGitRef("o", "r", "heads/feature-x",
            "0123456789abcdef0123456789abcdef01234567", force = true)
        check("final api update ref", last().first == "PATCH" &&
            last().second.endsWith("/git/refs/heads/feature-x") &&
            last().third.contains("\"force\":true"))
        http.responder = { _, _ -> empty204() }
        api.deleteGitRef("o", "r", "tags/v1")
        check("final api delete ref", last().first == "DELETE" &&
            last().second.endsWith("/git/refs/tags/v1"))
        http.responder = { _, _ -> obj("""{"body":"notes"}""") }
        check("final api generate notes get",
            api.generateReleaseNotesGet("o", "r", "v2", previousTag = "v1") == "notes" &&
            last().first == "GET" &&
            last().second.contains("/releases/generate-notes?tag_name=v2") &&
            last().second.contains("previous_tag_name=v1"))
        http.responder = { _, _ -> HttpResponse(201, emptyMap(),
            """{"ghsa_id":"GHSA-x"}""".toByteArray(), "") }
        val created = api.createSecurityAdvisory("o", "r",
            com.prism.githubclient.core.FinalTailLogic.AdvisoryForm(
                summary = "s", description = "d", severity = "low",
            ))
        check("final api create advisory", created.str("ghsa_id") == "GHSA-x" &&
            last().first == "POST" &&
            last().second.endsWith("/repos/o/r/security-advisories"))

        // 用户互动限制 / 组织邀请 / 删组织 / 单步日志
        http.responder = { _, _ -> obj("""{"limit":"collaborators_only","expires_at":"2026-01-01T00:00:00Z"}""") }
        check("final api my interaction limit",
            api.myInteractionLimit()?.str("limit") == "collaborators_only" &&
            last().second.endsWith("/user/interaction-limits"))
        http.responder = { _, _ -> arr("""[{"id":3,"email":"a@b.c","role":"direct_member"}]""") }
        check("final api org invitations", api.orgInvitations("org1").size == 1 &&
            last().second.contains("/orgs/org1/invitations"))
        http.responder = { _, _ -> empty204() }
        api.cancelOrgInvitation("org1", 3)
        check("final api cancel org invitation", last().first == "DELETE" &&
            last().second.endsWith("/orgs/org1/invitations/3"))
        api.deleteOrganization("org1")
        check("final api delete org", last().first == "DELETE" &&
            last().second.endsWith("/orgs/org1"))
        http.responder = { _, _ -> HttpResponse(200, emptyMap(),
            "step log".toByteArray(), "") }
        check("final api step logs", api.jobStepLogs("o", "r", 10, 2) == "step log" &&
            last().second.endsWith("/actions/jobs/10/steps/2/logs"))

        // 企业只读
        http.responder = { _, _ -> obj("""{"enabled_repositories":"all"}""") }
        api.enterpriseActionsPermissions("ent1")
        check("final api enterprise permissions",
            last().second.endsWith("/enterprises/ent1/actions/permissions"))
        http.responder = { _, _ -> obj(
            """{"total_count":1,"runners":[{"id":1,"name":"r1","os":"linux","status":"online","busy":false,"labels":[]}]}"""
        ) }
        check("final api enterprise runners",
            api.enterpriseRunners("ent1")[0].name == "r1" &&
            last().second.contains("/enterprises/ent1/actions/runners"))
        http.responder = { _, _ -> arr("""[{"action":"repo.create","actor":"me"}]""") }
        check("final api enterprise audit log",
            api.enterpriseAuditLog("ent1")[0].str("action") == "repo.create" &&
            last().second.contains("/enterprises/ent1/audit-log"))

        // GraphQL Issue/PR 高级操作（验 mutation 名与变量）
        http.responder = { _, _ -> obj(
            """{"data":{"repository":{"issue":{"id":"I1"}}}}"""
        ) }
        check("final gql issue node id", api.issueNodeId("o", "r", 1) == "I1")
        http.responder = { _, _ -> obj(
            """{"data":{"transferIssue":{"issue":{"id":"I1","number":42}}}}"""
        ) }
        check("final gql transfer issue", api.transferIssue("I1", "R2") == 42L &&
            last().third.contains("transferIssue") &&
            last().third.contains("TransferIssueInput"))
        http.responder = { _, _ -> obj("""{"data":{"pinIssue":{"issue":{"id":"I1"}}}}""") }
        api.setIssuePinned("I1", true)
        check("final gql pin issue", last().third.contains("pinIssue"))
        http.responder = { _, _ -> obj(
            """{"data":{"repository":{"pinnedIssues":{"nodes":[{"issue":{"id":"I1","number":1,"title":"t","state":"OPEN"}}]}}}}"""
        ) }
        check("final gql pinned issues", api.pinnedIssues("o", "r")[0].number == 1L)
        http.responder = { _, _ -> obj(
            """{"data":{"repository":{"issueTypes":{"nodes":[{"id":"T1","name":"Bug"}]}}}}"""
        ) }
        check("final gql issue types", api.issueTypes("o", "r")[0].name == "Bug")
        http.responder = { _, _ -> obj(
            """{"data":{"updateIssueIssueType":{"issue":{"id":"I1"}}}}"""
        ) }
        api.updateIssueType("I1", null)
        check("final gql clear issue type", last().third.contains("updateIssueIssueType") &&
            last().third.contains("\"issueTypeId\":null"))
        http.responder = { _, _ -> obj(
            """{"data":{"createLinkedBranch":{"linkedBranch":{"id":"LB1","ref":{"name":"1-fix"}}}}}"""
        ) }
        check("final gql linked branch",
            api.createLinkedBranch("I1",
                "0123456789abcdef0123456789abcdef01234567") == "1-fix" &&
            last().third.contains("createLinkedBranch"))
        http.responder = { _, _ -> obj(
            """{"data":{"deleteIssue":{"clientMutationId":null}}}"""
        ) }
        api.deleteIssueGraphQL("I1")
        check("final gql delete issue", last().third.contains("deleteIssue"))
        http.responder = { _, _ -> obj(
            """{"data":{"repository":{"pullRequest":{"reviewThreads":{"nodes":[{"id":"RT1","isResolved":false,"isOutdated":false,"path":"a.kt","comments":{"totalCount":2,"nodes":[{"author":{"login":"me"},"body":"nit"}]}}]}}}}}"""
        ) }
        val threads = api.pullReviewThreads("o", "r", 3)
        check("final gql review threads", threads.size == 1 &&
            threads[0].path == "a.kt" && threads[0].commentCount == 2L)
        http.responder = { _, _ -> obj(
            """{"data":{"resolveReviewThread":{"thread":{"id":"RT1","isResolved":true}}}}"""
        ) }
        api.setReviewThreadResolved("RT1", true)
        check("final gql resolve thread", last().third.contains("resolveReviewThread"))
        http.responder = { _, _ -> obj(
            """{"data":{"convertPullRequestToDraft":{"pullRequest":{"id":"P1","isDraft":true}}}}"""
        ) }
        api.convertPullToDraft("P1")
        check("final gql convert draft", last().third.contains("convertPullRequestToDraft"))
        http.responder = { _, _ -> obj(
            """{"data":{"enablePullRequestAutoMerge":{"pullRequest":{"id":"P1"}}}}"""
        ) }
        api.enablePullAutoMerge("P1", "SQUASH")
        check("final gql enable automerge",
            last().third.contains("enablePullRequestAutoMerge") &&
            last().third.contains("\"mergeMethod\":\"SQUASH\""))
        http.responder = { _, _ -> obj(
            """{"data":{"repository":{"pullRequest":{"files":{"nodes":[{"path":"a.kt","viewerViewedState":"VIEWED"}]}}}}}"""
        ) }
        check("final gql files viewed",
            api.pullFilesViewed("o", "r", 3)[0].viewedState == "VIEWED")
        http.responder = { _, _ -> obj(
            """{"data":{"markFileAsViewed":{"pullRequest":{"id":"P1"}}}}"""
        ) }
        api.setPullFileViewed("P1", "a.kt", true)
        check("final gql mark viewed", last().third.contains("markFileAsViewed"))
        http.responder = { _, _ -> obj(
            """{"data":{"repository":{"mergeQueue":{"entries":{"nodes":[{"position":1,"state":"QUEUED","pullRequest":{"number":3,"title":"t"}}]}}}}}"""
        ) }
        check("final gql merge queue",
            api.mergeQueueEntries("o", "r", "main")[0].pullRequestNumber == 3L)
        http.responder = { _, _ -> obj(
            """{"data":{"enqueuePullRequest":{"mergeQueueEntry":{"position":1,"state":"QUEUED"}}}}"""
        ) }
        api.enqueuePull("P1")
        check("final gql enqueue", last().third.contains("enqueuePullRequest"))
    }


    // ---- 刷新令牌（v0.20.1）----
    run {
        val now = 1_700_000_000_000L
        val grant = RefreshLogic.parseGrant(
            Json.parse(
                """{"access_token":"a1","refresh_token":"r1","expires_in":28800,""" +
                    """"refresh_token_expires_in":15897600,"token_type":"bearer"}"""
            ) as Json.Obj, now,
        )
        check("refresh parse grant", grant?.accessToken == "a1" && grant.refreshToken == "r1")
        check("refresh parse access expiry", grant?.accessExpiresAtMs == now + 28800_000L)
        check("refresh parse refresh expiry", grant?.refreshExpiresAtMs == now + 15897600_000L)
        val longGrant = RefreshLogic.parseGrant(
            Json.parse("""{"access_token":"a2"}""") as Json.Obj, now,
        )
        check("refresh parse long-lived", longGrant?.refreshToken == null && longGrant?.accessExpiresAtMs == 0L)
        check("refresh parse no access null",
            RefreshLogic.parseGrant(Json.parse("""{"error":"bad_refresh_token"}""") as Json.Obj, now) == null)
        check("refresh needs within skew",
            RefreshLogic.needsRefresh(now + 4 * 60_000, now) &&
                !RefreshLogic.needsRefresh(now + 6 * 60_000, now) &&
                RefreshLogic.needsRefresh(now - 1, now))
        check("refresh long-lived never needs", !RefreshLogic.needsRefresh(0, now))
        check("refresh expired judge",
            RefreshLogic.refreshExpired(now - 1, now) && !RefreshLogic.refreshExpired(now + 1, now) &&
                !RefreshLogic.refreshExpired(0, now))
        check("refresh permanent failure",
            RefreshLogic.isPermanentFailure("bad_refresh_token") &&
                RefreshLogic.isPermanentFailure("invalid_grant") &&
                !RefreshLogic.isPermanentFailure("temporarily_unavailable") &&
                !RefreshLogic.isPermanentFailure(null))

        // 保险库：刷新信息往返、多账号隔离、轮换、重登清理、移除清理、旧格式兼容
        var vault = AccountVault()
            .upsert("Alice", "device", "a1", now, TokenGrant("a1", "r1", now + 1000, now + 2000))
            .upsert("bob", "pat", "p1", now)
        val decoded = AccountLogic.decode(AccountLogic.encode(vault))
        check("vault refresh roundtrip",
            decoded.grantOf("alice")?.refreshToken == "r1" &&
                decoded.grantOf("alice")?.accessExpiresAtMs == now + 1000 &&
                decoded.grantOf("bob")?.refreshToken == null)
        vault = vault.updateGrant("alice", TokenGrant("a2", "r2", now + 3000, now + 4000))
        check("vault rotation saved",
            vault.tokenOf("alice") == "a2" && vault.grantOf("alice")?.refreshToken == "r2" &&
                vault.tokenOf("bob") == "p1")
        vault = vault.updateGrant("alice", TokenGrant("a3", null, now + 5000, 0))
        check("vault rotation keeps old refresh when absent",
            vault.grantOf("alice")?.refreshToken == "r2" &&
                vault.grantOf("alice")?.refreshExpiresAtMs == now + 4000)
        val relogin = vault.upsert("alice", "pat", "p9", now)
        check("vault relogin clears refresh", relogin.grantOf("alice")?.refreshToken == null)
        val removed = vault.remove("alice")
        check("vault remove clears refresh",
            removed.grantOf("alice") == null && removed.refreshTokens.isEmpty())
        val oldFormat = AccountLogic.decode(
            """{"active":"alice","accounts":[{"login":"alice","kind":"device","addedAt":1,"token":"a1"}]}"""
        )
        check("vault old format compat",
            oldFormat.tokenOf("alice") == "a1" && oldFormat.grantOf("alice")?.refreshToken == null)

        // 并发合并：8 线程同时续期，网络刷新只执行一次
        val gate = RefreshGate()
        val refreshCount = java.util.concurrent.atomic.AtomicInteger(0)
        val sharedToken = java.util.concurrent.atomic.AtomicReference("old")
        val threads = (1..8).map {
            Thread {
                gate.exclusive {
                    if (sharedToken.get() == "old") {
                        refreshCount.incrementAndGet()
                        Thread.sleep(30)
                        sharedToken.set("new")
                    }
                }
            }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        check("refresh gate merges concurrent", refreshCount.get() == 1 && sharedToken.get() == "new")

        // GithubHttp：401 自动续期重试一次；续期失败不重试；非 api 域不触发
        var currentToken = "old"
        var refreshCalls = 0
        var proactiveCalls = 0
        class AuthHttp(
            provider: () -> String?,
            refresher: (Boolean, String?) -> Boolean,
        ) : GithubHttp(tokenProvider = provider, authRefresher = refresher) {
            var calls = 0
            var responder: () -> HttpResponse = { HttpResponse(200, emptyMap(), ByteArray(0), "") }
            override fun executeOnce(
                method: String, startUrl: String, body: ByteArray?, contentType: String?,
                accept: String, extraHeaders: Map<String, String>,
                downloadContext: Boolean, maxBodyBytes: Int,
            ): HttpResponse {
                calls++
                // 模拟 executeOnce 内 provideToken 记录所用令牌
                return responder()
            }
        }
        val authHttp = AuthHttp({ currentToken }) { force, used ->
            if (!force) { proactiveCalls++; false } else {
                refreshCalls++
                if (used == "old" || used == null) { currentToken = "new"; true } else false
            }
        }
        authHttp.responder = {
            if (currentToken == "old") HttpResponse(401, emptyMap(), ByteArray(0), "")
            else HttpResponse(200, emptyMap(), "{}".toByteArray(), "")
        }
        // lastUsedToken 由真实 executeOnce 记录；替身不记录时 used=null，续期仍应重试
        val resp401 = authHttp.request("GET", "https://api.github.com/user")
        check("http 401 refresh retry", resp401.status == 200 && authHttp.calls == 2 && refreshCalls == 1)
        check("http proactive refresh called", proactiveCalls == 1)
        currentToken = "old"
        val failHttp = AuthHttp({ currentToken }) { force, _ -> if (!force) false else false }
        failHttp.responder = { HttpResponse(401, emptyMap(), ByteArray(0), "") }
        val respFail = failHttp.request("GET", "https://api.github.com/user")
        check("http 401 refresh fail no retry", respFail.status == 401 && failHttp.calls == 1)
        var nonApiRefresh = 0
        val webHttp = AuthHttp({ "old" }) { _, _ -> nonApiRefresh++; true }
        webHttp.responder = { HttpResponse(401, emptyMap(), ByteArray(0), "") }
        webHttp.request("POST", "https://github.com/login/oauth/access_token")
        check("http non-api no refresh", nonApiRefresh == 0 && webHttp.calls == 1)
    }

    // 登录失效引导（v0.20.2）：401 必须有重登+切换入口，其他错误不走失效引导
    run {
        check("auth guide 401 expired", com.prism.githubclient.core.AuthGuide.isAuthExpired(401))
        check("auth guide 403 not expired", !com.prism.githubclient.core.AuthGuide.isAuthExpired(403))
        check("auth guide null not expired", !com.prism.githubclient.core.AuthGuide.isAuthExpired(null))
        check("auth guide 401 actions",
            com.prism.githubclient.core.AuthGuide.actions(401) ==
                listOf("重新登录", "切换账号"))
        check("auth guide non-401 no actions",
            com.prism.githubclient.core.AuthGuide.actions(500).isEmpty())
    }

    // 全量 scope（v0.22.0）：功能相关全给、权限错误中文提示
    run {
        val full = com.prism.githubclient.core.Scopes.FULL
        check("scope full core", listOf("repo","workflow","delete_repo","admin:org","project","gist","notifications","user","read:org").all { it in full })
        check("scope full string", com.prism.githubclient.core.Scopes.FULL_STRING == full.joinToString(" "))
        check("scope no dup", full.size == full.toSet().size)
        val err = "Your token has not been granted the required scopes to execute this query. The 'id' field requires one of the following scopes: ['read:project'], but your token has only been granted the: ['read:user', 'repo', 'workflow'] scopes."
        check("scope error detect", com.prism.githubclient.core.Scopes.isScopeError(err))
        check("scope missing parse", com.prism.githubclient.core.Scopes.missingScopes(err) == listOf("read:project"))
        check("scope friendly zh", com.prism.githubclient.core.Scopes.friendlyScopeError(err).contains("重新登录"))
        check("scope normal err not scope", !com.prism.githubclient.core.Scopes.isScopeError("Not Found"))
    }

    // Markdown 表格与任务列表（v0.22.0）
    run {
        val md = "# 标题\n\n| 功能 | 当前支持 |\n| --- | :---: |\n| 代理入站 | VLESS |\n| 出站 | 直连 |\n\n- [x] 已完成\n- [ ] 待办\n  - 子项\n\n普通 | 不是表格\n"
        val blocks = com.prism.githubclient.core.Markdown.parse(md)
        val table = blocks.filterIsInstance<com.prism.githubclient.core.Markdown.Block.Table>().singleOrNull()
        check("md table parsed", table != null && table.headers == listOf("功能", "当前支持"))
        check("md table rows", table?.rows?.size == 2 && table.rows[0] == listOf("代理入站", "VLESS"))
        check("md table align", table?.aligns == listOf("left", "center"))
        val items = blocks.filterIsInstance<com.prism.githubclient.core.Markdown.Block.ListItem>()
        check("md task checked", items.any { it.checked == true && it.text == "已完成" })
        check("md task unchecked", items.any { it.checked == false })
        check("md nested depth", items.any { it.depth == 1 && it.text == "子项" })
        check("md pipe para not table", blocks.filterIsInstance<com.prism.githubclient.core.Markdown.Block.Table>().size == 1)
        check("md split escaped pipe", com.prism.githubclient.core.Markdown.splitRow("| a \\| b | c |") == listOf("a | b", "c"))
        check("md split code pipe", com.prism.githubclient.core.Markdown.splitRow("| `a|b` | c |") == listOf("`a|b`", "c"))
    }

    // 仓库权限显隐（v0.22.0）
    run {
        val A = com.prism.githubclient.core.RepoAccess
        check("access owner admin", A.showAdmin(A.resolve("me", "me", null)))
        check("access other readonly", !A.showAdmin(A.resolve("byJoey", "me", null)) && !A.showWrite(A.resolve("byJoey", "me", null)))
        check("access push write not admin", A.showWrite(A.resolve("x", "me", com.prism.githubclient.core.RepoAccess.Perms(false, true, true))) && !A.showAdmin(A.resolve("x", "me", com.prism.githubclient.core.RepoAccess.Perms(false, true, true))))
        check("access admin implies push", A.showWrite(A.resolve("x", "me", com.prism.githubclient.core.RepoAccess.Perms(true, false, true))))
        check("access case insensitive owner", A.showAdmin(A.resolve("Me", "me", null)))
    }


    // 主题设置与令牌（v0.23.0）
    run {
        val T = com.prism.githubclient.core.ThemeSettingsLogic
        check("theme default auto vivid", T.DEFAULT.mode == com.prism.githubclient.core.ThemeSettingsLogic.Mode.AUTO && T.DEFAULT.color == com.prism.githubclient.core.ThemeSettingsLogic.ColorStyle.VIVID)
        check("theme resolve auto dark", T.resolveDark(T.DEFAULT, true) && !T.resolveDark(T.DEFAULT, false))
        check("theme resolve manual light", !T.resolveDark(T.DEFAULT.copy(mode = com.prism.githubclient.core.ThemeSettingsLogic.Mode.LIGHT), true))
        check("theme resolve manual dark", T.resolveDark(T.DEFAULT.copy(mode = com.prism.githubclient.core.ThemeSettingsLogic.Mode.DARK), false))
        check("theme pure only dark", T.isPureBlack(T.DEFAULT.copy(mode = com.prism.githubclient.core.ThemeSettingsLogic.Mode.DARK, black = com.prism.githubclient.core.ThemeSettingsLogic.BlackMode.PURE), false)
            && !T.isPureBlack(T.DEFAULT.copy(mode = com.prism.githubclient.core.ThemeSettingsLogic.Mode.LIGHT, black = com.prism.githubclient.core.ThemeSettingsLogic.BlackMode.PURE), true))
        val light = T.tokens(T.DEFAULT.copy(mode = com.prism.githubclient.core.ThemeSettingsLogic.Mode.LIGHT), true)
        check("theme light bg e9eff9", light.bg == 0xFFE9EFF9.toInt() && !light.dark)
        check("theme light bg flat solid", light.bgTop == light.bg && light.bgBottom == light.bg)
        check("theme light surface white", light.surface == 0xFFFFFFFF.toInt())
        check("theme light accentSoft solid", T.alphaOf(light.accentSoft) == 255)
        check("theme light accent vivid blue", light.accent == 0xFF3565D6.toInt())
        val pure = T.tokens(T.DEFAULT.copy(mode = com.prism.githubclient.core.ThemeSettingsLogic.Mode.DARK, black = com.prism.githubclient.core.ThemeSettingsLogic.BlackMode.PURE), false)
        check("theme pure bg black", pure.bg == 0xFF000000.toInt() && pure.pureBlack)
        check("theme pure surface visible", pure.surface != pure.bg)
        val darkStd = T.tokens(T.DEFAULT.copy(mode = com.prism.githubclient.core.ThemeSettingsLogic.Mode.DARK), false)
        check("theme dark std not black", darkStd.bg != 0xFF000000.toInt() && darkStd.dark)
        check("theme dark surface differs bg", darkStd.surface != darkStd.bg)
        check("theme dark accentSoft solid", T.alphaOf(darkStd.accentSoft) == 255)
        val gNone = T.tokens(T.DEFAULT.copy(glass = com.prism.githubclient.core.ThemeSettingsLogic.Glass.NONE), false)
        val gStd = T.tokens(T.DEFAULT.copy(glass = com.prism.githubclient.core.ThemeSettingsLogic.Glass.STANDARD), false)
        val gExt = T.tokens(T.DEFAULT.copy(glass = com.prism.githubclient.core.ThemeSettingsLogic.Glass.EXTREME), false)
        check("theme content surface solid all glass tiers", T.alphaOf(gNone.surface) == 255
            && T.alphaOf(gStd.surface) == 255 && T.alphaOf(gExt.surface) == 255)
        check("theme glass bar alpha order", T.alphaOf(gNone.barBg) == 255
            && T.alphaOf(gExt.barBg) < T.alphaOf(gStd.barBg))
        check("theme glass stroke order", T.alphaOf(gNone.glassStroke) == 0
            && T.alphaOf(gExt.glassStroke) > T.alphaOf(gStd.glassStroke))
        check("theme glass none flat bg", gNone.bgTop == gNone.bg && gNone.bgBottom == gNone.bg)
        check("theme flat bg all glass tiers", gStd.bgTop == gStd.bg && gStd.bgBottom == gStd.bg
            && gExt.bgTop == gExt.bg && gExt.bgBottom == gExt.bg
            && darkStd.bgTop == darkStd.bg && darkStd.bgBottom == darkStd.bg
            && pure.bgTop == pure.bg && pure.bgBottom == pure.bg)
        val soft = T.tokens(T.DEFAULT.copy(color = com.prism.githubclient.core.ThemeSettingsLogic.ColorStyle.SOFT), false)
        val mono = T.tokens(T.DEFAULT.copy(color = com.prism.githubclient.core.ThemeSettingsLogic.ColorStyle.MONO), false)
        check("theme color styles differ", soft.accent != light.accent && mono.accent != light.accent)
        check("theme mono accent gray", ((mono.accent shr 16) and 0xFF) == ((mono.accent shr 8) and 0xFF)
            && ((mono.accent shr 8) and 0xFF) == (mono.accent and 0xFF))
        val monoDark = T.tokens(T.DEFAULT.copy(mode = com.prism.githubclient.core.ThemeSettingsLogic.Mode.DARK, color = com.prism.githubclient.core.ThemeSettingsLogic.ColorStyle.MONO), false)
        check("theme mono dark onaccent black", monoDark.onAccent == 0xFF000000.toInt())
        val custom = com.prism.githubclient.core.ThemeSettingsLogic.Settings(com.prism.githubclient.core.ThemeSettingsLogic.Mode.DARK, com.prism.githubclient.core.ThemeSettingsLogic.BlackMode.PURE, com.prism.githubclient.core.ThemeSettingsLogic.BarStyle.FIXED,
            com.prism.githubclient.core.ThemeSettingsLogic.Glass.EXTREME, com.prism.githubclient.core.ThemeSettingsLogic.Font.SERIF, 1.125f, com.prism.githubclient.core.ThemeSettingsLogic.ColorStyle.SOFT)
        check("theme persist roundtrip", T.fromMap(T.toMap(custom)) == custom)
        check("theme persist invalid fallback", T.fromMap(mapOf("mode" to "XX", "textScale" to "abc")) == T.DEFAULT)
        check("theme persist empty fallback", T.fromMap(emptyMap()) == T.DEFAULT)
        check("theme scale clamp snap", T.clampScale(9f) == 1.25f && T.clampScale(0.1f) == 0.85f
            && T.clampScale(1.06f) == 1.0f)
        check("theme scale label", T.scaleLabel(1.25f) == "大" && T.scaleLabel(1.0f) == "标准")
        check("theme summary", T.summary(T.DEFAULT).contains("自动") && T.summary(T.DEFAULT).contains("鲜明"))
        check("theme bar selected mist blue", light.barSelected == 0xFFDEE8FF.toInt())
        check("theme divider hairline light", light.divider == 0xFFE1E7F2.toInt())
        check("theme withAlpha", T.alphaOf(T.withAlpha(0xFF007AFF.toInt(), 128)) == 128)
    }

    // 仓库列表图标自适应（UI4 Slice B）：候选链/头像校验/首字母语言色片
    run {
        val R = com.prism.githubclient.core.RepoIconLogic
        val cands = R.candidates("octo", "hello", "main", "https://avatars.githubusercontent.com/u/1?v=4")
        check("repoicon raw icon first", cands.first() ==
            "https://raw.githubusercontent.com/octo/hello/main/icon.png")
        check("repoicon raw logo second", cands[1] ==
            "https://raw.githubusercontent.com/octo/hello/main/logo.png")
        check("repoicon avatar last sized", cands.last() ==
            "https://avatars.githubusercontent.com/u/1?v=4&s=96" && cands.size == 3)
        check("repoicon avatar derived from login",
            R.candidates("octo", "hello", "dev", null).last() ==
                "https://github.com/octo.png?size=96")
        check("repoicon evil avatar url dropped",
            R.avatarUrl("octo", "https://evil.example.com/a.png") ==
                "https://github.com/octo.png?size=96")
        check("repoicon http avatar dropped",
            R.avatarUrl("octo", "http://avatars.githubusercontent.com/u/1") ==
                "https://github.com/octo.png?size=96")
        check("repoicon bad login no avatar", R.avatarUrl("-bad-", null) == null)
        check("repoicon bad repo no raw chain",
            R.candidates("octo", "../etc", "main", null).none { "raw.githubusercontent" in it })
        check("repoicon branch slash kept",
            R.candidates("octo", "hello", "feature/x", null).first()
                .contains("/feature/x/icon.png"))
        check("repoicon segment encoded", R.encodeSegment("a b+c") == "a%20b%2Bc")
        check("repoicon initial skips symbols", R.initial(".github-io", "octo") == "G")
        check("repoicon initial owner fallback", R.initial("---", "octo") == "O")
        check("repoicon initial unknown", R.initial(null, null) == "?")
        val kt = R.chip("octo", "hello", "Kotlin", dark = false)
        val py = R.chip("octo", "hello", "Python", dark = false)
        check("repoicon chip language colors differ", kt.bg != py.bg && kt.fg != py.fg)
        check("repoicon chip deterministic", kt == R.chip("octo", "hello", "Kotlin", dark = false))
        check("repoicon chip dark differs", kt.bg != R.chip("octo", "hello", "Kotlin", dark = true).bg)
        check("repoicon chip no-lang varied by repo",
            (1..8).map { R.chip("octo", "repo$it", null, dark = false).bg }.toSet().size > 1)
        check("repoicon lang color known/unknown",
            R.languageColorArgb("Kotlin") == 0xFFA97BFF.toInt()
                && R.languageColorArgb("Brainfuck") == null
                && R.languageColorArgb(null) == null)
    }


}

private fun testPart6() {
    // ---- v0.38.0 下载方式：默认外部 / 存储解析 / 外部链接组装与白名单 ----
    run {
        val L = DownloadMethodLogic
        check("dlmethod default external", L.DEFAULT == DownloadMethod.EXTERNAL_BROWSER)
        check("dlmethod stored null default", L.fromStored(null) == DownloadMethod.EXTERNAL_BROWSER)
        check("dlmethod stored blank default", L.fromStored("") == DownloadMethod.EXTERNAL_BROWSER)
        check("dlmethod stored garbage default", L.fromStored("EXTERNAL") == DownloadMethod.EXTERNAL_BROWSER)
        check("dlmethod stored internal", L.fromStored("INTERNAL") == DownloadMethod.INTERNAL)
        check("dlmethod stored external", L.fromStored("EXTERNAL_BROWSER") == DownloadMethod.EXTERNAL_BROWSER)
        check("dlmethod roundtrip", DownloadMethod.entries.all { L.fromStored(L.toStored(it)) == it })
        check("dlmethod subtitle external", L.entrySubtitle(DownloadMethod.EXTERNAL_BROWSER).contains("外部浏览器"))
        check("dlmethod subtitle internal", L.entrySubtitle(DownloadMethod.INTERNAL).contains("下载中心"))
        fun rec(kind: DownloadKind, aux1: String = "", aux2: String = "") = DownloadRecord(
            id = "", kind = kind, owner = "octo", repo = "demo",
            refId = 7, aux1 = aux1, aux2 = aux2, fileName = "f.zip",
        )
        val signed = "https://objects.githubusercontent.com/github-production-release-asset/1/abc?sig=x"
        check("dlmethod signed asset ok",
            L.externalUrl(rec(DownloadKind.RELEASE_ASSET), signed) == signed)
        check("dlmethod signed artifact azure ok",
            L.externalUrl(rec(DownloadKind.ARTIFACT),
                "https://productionresultssa1.blob.core.windows.net/actions-results/x?sig=y") != null)
        check("dlmethod evil location reject",
            L.externalUrl(rec(DownloadKind.RELEASE_ASSET), "https://evil.com/x.apk") == null)
        check("dlmethod http location reject",
            L.externalUrl(rec(DownloadKind.RELEASE_ASSET), "http://objects.githubusercontent.com/x") == null)
        check("dlmethod no redirect asset null",
            L.externalUrl(rec(DownloadKind.RELEASE_ASSET), null) == null)
        check("dlmethod no redirect archive null",
            L.externalUrl(rec(DownloadKind.ARCHIVE, "zip", "main"), null) == null)
        check("dlmethod repo file web fallback",
            L.externalUrl(rec(DownloadKind.REPO_FILE, "docs/a b.md", "main"), null) ==
                "https://github.com/octo/demo/raw/main/docs/a%20b.md")
        check("dlmethod repo file branch slash kept",
            L.webFallbackUrl(rec(DownloadKind.REPO_FILE, "x.kt", "feat/a")) ==
                "https://github.com/octo/demo/raw/feat/a/x.kt")
        check("dlmethod repo file blank path null",
            L.webFallbackUrl(rec(DownloadKind.REPO_FILE, "", "main")) == null)
        check("dlmethod signed beats fallback",
            L.externalUrl(rec(DownloadKind.REPO_FILE, "x.kt", "main"), signed) == signed)
    }
    // ---- v0.25.0 返回体验：保留判定 / 滚动恢复 / 无变化判定 ----
    run {
        val N = com.prism.githubclient.core.NavState
        check("nav reuse fresh entry", !N.shouldRebuild(true, 1000, 2000, 3, 3, 1, 1))
        check("nav rebuild no view", N.shouldRebuild(false, 1000, 2000, 3, 3, 1, 1))
        check("nav rebuild after write", N.shouldRebuild(true, 1000, 2000, 3, 4, 1, 1))
        check("nav rebuild after theme", N.shouldRebuild(true, 1000, 2000, 3, 3, 1, 2))
        check("nav rebuild stale", N.shouldRebuild(true, 0, N.MAX_ENTRY_AGE_MS + 1, 3, 3, 1, 1))
        check("nav reuse at age edge", !N.shouldRebuild(true, 0, N.MAX_ENTRY_AGE_MS, 3, 3, 1, 1))
        check("nav scroll same height", N.restoreY(500, 2000, 2000, 800) == 500)
        check("nav scroll near height exact", N.restoreY(500, 2000, 2040, 800) == 500)
        check("nav scroll scaled taller", N.restoreY(500, 2000, 4000, 800) == 1000)
        check("nav scroll scaled shorter clamp", N.restoreY(1100, 2000, 1000, 800) == 200)
        check("nav scroll zero stays", N.restoreY(0, 2000, 4000, 800) == 0)
        check("nav scroll no overflow", N.restoreY(500, 2000, 700, 800) == 0)
        check("nav scroll unknown height clamp", N.restoreY(5000, 0, 2000, 800) == 1200)
        check("nav refresh unchanged keep",
            N.decideRefresh(true, false, false, false) == com.prism.githubclient.core.NavState.RefreshAction.KEEP_CLEAR_STAMP)
        check("nav refresh changed redraw",
            N.decideRefresh(true, true, false, false) == com.prism.githubclient.core.NavState.RefreshAction.REDRAW_PRESERVE_SCROLL)
        check("nav refresh no cache redraw",
            N.decideRefresh(false, true, false, false) == com.prism.githubclient.core.NavState.RefreshAction.REDRAW_PRESERVE_SCROLL)
        check("nav refresh cache netfail silent",
            N.decideRefresh(true, false, true, false) == com.prism.githubclient.core.NavState.RefreshAction.KEEP_SILENT)
        check("nav refresh no cache error",
            N.decideRefresh(false, false, true, false) == com.prism.githubclient.core.NavState.RefreshAction.SHOW_ERROR)
        check("nav refresh auth beats unchanged",
            N.decideRefresh(true, false, true, true) == com.prism.githubclient.core.NavState.RefreshAction.SHOW_AUTH_CARD)
        check("nav refresh auth no cache",
            N.decideRefresh(false, false, true, true) == com.prism.githubclient.core.NavState.RefreshAction.SHOW_AUTH_CARD)
        check("nav stamp slot reserved", N.STAMP_SLOT_DP > 0 && N.IMAGE_PLACEHOLDER_DP >= 120)
    }



    // ---- IDE-1 编辑器纯逻辑 ----
    run {
        val E = com.prism.githubclient.core.EditorLogic
        val d1 = com.prism.githubclient.core.EditorLogic.Doc(E.localKey("a.kt"), "a.kt", com.prism.githubclient.core.EditorLogic.DocKind.LOCAL_FILE, "a.kt", text = "x", savedText = "x")
        val d2 = com.prism.githubclient.core.EditorLogic.Doc(E.repoKey("o", "r", "main", "b.py"), "b.py", com.prism.githubclient.core.EditorLogic.DocKind.REPO_FILE,
            "b.py", "o", "r", "main", "sha1", text = "y", savedText = "")
        var ses = E.open(com.prism.githubclient.core.EditorLogic.Session(), d1)
        ses = E.open(ses, d2)
        check("editor open two tabs", ses.docs.size == 2 && ses.active == 1)
        ses = E.open(ses, d1.copy(text = "changed"))
        check("editor reopen focuses keeps state", ses.docs.size == 2 && ses.active == 0
            && ses.docs[0].text == "x")
        check("editor dirty count", E.dirtyCount(ses) == 1 && E.tabLabel(d2).startsWith("●"))
        ses = E.close(ses, 0)
        check("editor close active shifts", ses.docs.size == 1 && ses.active == 0)
        ses = E.close(ses, 0)
        check("editor close last empty", ses.docs.isEmpty() && ses.active == -1)
        check("editor close others", E.closeOthers(
            E.open(E.open(com.prism.githubclient.core.EditorLogic.Session(), d1), d2), 1).docs.size == 1)
        check("editor activate invalid noop", E.activate(E.open(com.prism.githubclient.core.EditorLogic.Session(), d1), 9).active == 0)

        val fo = com.prism.githubclient.core.EditorLogic.FindOptions()
        check("editor find plain", E.findAll("foo Foo foo", "foo", fo)?.size == 3)
        check("editor find case", E.findAll("foo Foo foo", "foo",
            com.prism.githubclient.core.EditorLogic.FindOptions(caseSensitive = true))?.size == 2)
        check("editor find whole word", E.findAll("foo foobar foo", "foo",
            com.prism.githubclient.core.EditorLogic.FindOptions(wholeWord = true))?.size == 2)
        check("editor find regex", E.findAll("a1 b22 c333", "[0-9]+",
            com.prism.githubclient.core.EditorLogic.FindOptions(regex = true))?.map { it.end - it.start } == listOf(1, 2, 3))
        check("editor find bad regex null", E.findAll("x", "(", com.prism.githubclient.core.EditorLogic.FindOptions(regex = true)) == null)
        check("editor find empty query", E.findAll("x", "", fo)?.isEmpty() == true)
        val hits = E.findAll("a a a", "a", fo)!!
        check("editor next hit wrap", E.nextHit(hits, 5) == 0 && E.nextHit(hits, 0) == 0)
        check("editor prev hit wrap", E.nextHit(hits, 0, forward = false) == 2)
        check("editor replace all", E.replaceAll("foo foo", "foo", "bar", fo)
            ?.let { it.text == "bar bar" && it.count == 2 } == true)
        check("editor replace regex group", E.replaceAll("a1 b2", "([a-z])([0-9])", "$2$1",
            com.prism.githubclient.core.EditorLogic.FindOptions(regex = true))?.text == "1a 2b")
        check("editor replace literal dollar", E.replaceAll("foo", "foo", "$1", fo)?.text == "$1")
        check("editor replace one cursor", E.replaceOne("foo foo", hits[0].let {
            E.findAll("foo foo", "foo", fo)!![1] }, "longer")
            .let { it.text == "foo longer" && it.cursor == 10 })

        check("editor prefix", E.prefixAt("val coun", 8) == ("coun" to 4))
        check("editor prefix none", E.prefixAt("val ", 4).first == "")
        val comp = E.completions("val counter = 1\nval count = coun", 32, "kotlin")
        check("editor completion identifiers", comp.contains("counter") && comp.contains("count"))
        check("editor completion keyword", E.completions("pri", 3, "kotlin").contains("private"))
        check("editor completion empty prefix", E.completions("val ", 4, "kotlin").isEmpty())
        check("editor apply completion", E.applyCompletion("val coun", 8, "counter")
            .let { it.text == "val counter" && it.cursor == 11 })

        check("editor symbol pair cursor", E.insertSymbol("x", 1, 1, "{ }")
            .let { it.text == "x{}" && it.cursor == 2 })
        check("editor symbol wrap selection", E.insertSymbol("abc", 0, 3, "( )")
            .let { it.text == "(abc)" && it.cursor == 5 })
        check("editor symbol tab", E.insertSymbol("x", 0, 0, "Tab").text == "    x")
        check("editor symbol arrow", E.insertSymbol("a", 1, 1, "->").text == "a->")
        check("editor comment toggle on", E.toggleLineComment("val x = 1", 0, "kotlin")
            .text == "// val x = 1")
        check("editor comment toggle off", E.toggleLineComment("// val x = 1", 3, "kotlin")
            .text == "val x = 1")
        check("editor comment python", E.toggleLineComment("  print(1)", 2, "python")
            .text == "  # print(1)")
        check("editor duplicate line", E.duplicateLine("a\nb", 0).text == "a\na\nb")
        check("editor move line down", E.moveLine("a\nb\nc", 0, up = false).text == "b\na\nc")
        check("editor move line up edge", E.moveLine("a\nb", 0, up = true).text == "a\nb")
        check("editor newline indent brace", E.newlineIndent("fun f() {", 9) == "    ")
        check("editor newline indent keep", E.newlineIndent("    val x", 9) == "    ")

        val h = com.prism.githubclient.core.EditorLogic.History(cap = 3)
        h.pushDiscrete(com.prism.githubclient.core.EditorLogic.Snapshot("a", 1), 1000)
        h.pushDiscrete(com.prism.githubclient.core.EditorLogic.Snapshot("ab", 2), 2000)
        check("editor history undo", h.undo(com.prism.githubclient.core.EditorLogic.Snapshot("abc", 3))?.text == "ab")
        check("editor history redo", h.redo(com.prism.githubclient.core.EditorLogic.Snapshot("ab", 2))?.text == "abc")
        val h2 = com.prism.githubclient.core.EditorLogic.History()
        h2.push(com.prism.githubclient.core.EditorLogic.Snapshot("a", 1), 1000)
        h2.push(com.prism.githubclient.core.EditorLogic.Snapshot("ab", 2), 1200)
        h2.push(com.prism.githubclient.core.EditorLogic.Snapshot("abc", 3), 1400)
        check("editor history coalesce", h2.undo(com.prism.githubclient.core.EditorLogic.Snapshot("abcd", 4))?.text == "a")

        check("editor autosave local due", E.shouldAutosave(true, 0, 3000, false,
            com.prism.githubclient.core.EditorLogic.DocKind.LOCAL_FILE))
        check("editor autosave repo never", !E.shouldAutosave(true, 0, 99999, false,
            com.prism.githubclient.core.EditorLogic.DocKind.REPO_FILE))
        check("editor autosave not dirty", !E.shouldAutosave(false, 0, 99999, false,
            com.prism.githubclient.core.EditorLogic.DocKind.LOCAL_FILE))
        check("editor autosave too soon", !E.shouldAutosave(true, 2500, 3000, false,
            com.prism.githubclient.core.EditorLogic.DocKind.SCRATCH))

        val drafts = E.encodeDrafts(listOf(d1.copy(text = "draft\nline", cursor = 3), d2), d1.key)
        val (decoded, activeKey) = E.decodeDrafts(drafts)
        check("editor draft roundtrip", decoded.size == 2 && decoded[0].text == "draft\nline"
            && decoded[0].cursor == 3 && decoded[1].sha == "sha1" && activeKey == d1.key)
        check("editor draft corrupt empty", E.decodeDrafts("{bad").first.isEmpty())
        check("editor draft docs filter", E.draftDocs(
            E.open(E.open(com.prism.githubclient.core.EditorLogic.Session(), d1), d2)).map { it.key } == listOf(d2.key))

        val tree = E.sortTree(listOf(
            com.prism.githubclient.core.EditorLogic.TreeEntry("b.txt", false), com.prism.githubclient.core.EditorLogic.TreeEntry("src", true),
            com.prism.githubclient.core.EditorLogic.TreeEntry(".hidden", false), com.prism.githubclient.core.EditorLogic.TreeEntry("A.txt", false)))
        check("editor tree sort dirs first", tree.map { it.name } == listOf("src", "A.txt", "b.txt"))
        check("editor filename ok", E.validateFileName("Main.kt") == null)
        check("editor filename traversal", E.validateFileName("../x") != null)
        check("editor text file ext", E.isTextFile("a.kt") && E.isTextFile("README")
            && !E.isTextFile("a.png"))
        check("editor binary detect", E.looksBinary(byteArrayOf(1, 0, 2))
            && !E.looksBinary("hello".toByteArray()))
        check("editor line col", E.lineCol("ab\ncde", 5) == (2 to 3))
        check("editor status line", E.statusLine(d2, 1, 1).contains("o/r@main"))
    }



    // ---- v0.27.0 规则集 push/模式 + 公告发布 ----
    run {
        val L = com.prism.githubclient.core.RepoTailLogic
        val pushForm = com.prism.githubclient.core.RepoTailLogic.RulesetForm(
            name = "push 守卫", target = "push",
            rules = setOf("file_path_restriction", "max_file_size",
                "max_file_path_length", "file_extension_restriction"),
            restrictedPathsText = ".github/workflows/*, secrets/*",
            maxFilePathLength = 200, restrictedExtensionsText = ".exe, dll",
            maxFileSizeMb = 50,
        )
        val pushPayload = L.rulesetPayload(pushForm)
        check("ruleset push payload", pushPayload.str("target") == "push"
            && pushPayload.obj("conditions") == null
            && pushPayload.arr("rules").size == 4)
        val sizeRule = pushPayload.arr("rules").mapNotNull { it as? Json.Obj }
            .first { it.str("type") == "max_file_size" }
        check("ruleset push size param",
            sizeRule.obj("parameters")?.long("max_file_size") == 50L)
        val extRule = pushPayload.arr("rules").mapNotNull { it as? Json.Obj }
            .first { it.str("type") == "file_extension_restriction" }
        check("ruleset push ext normalized", extRule.obj("parameters")
            ?.arr("restricted_file_extensions")
            ?.mapNotNull { (it as? Json.Str)?.value } == listOf("exe", "dll"))
        check("ruleset push rejects branch rule", runCatching {
            L.rulesetPayload(pushForm.copy(rules = setOf("deletion")))
        }.isFailure)
        check("ruleset branch rejects push rule", runCatching {
            L.rulesetPayload(pushForm.copy(target = "branch",
                rules = setOf("max_file_size")))
        }.isFailure)
        check("ruleset size range", runCatching {
            L.rulesetPayload(pushForm.copy(maxFileSizeMb = 101))
        }.isFailure)
        val patternForm = com.prism.githubclient.core.RepoTailLogic.RulesetForm(
            name = "分支命名", target = "branch",
            rules = setOf("branch_name_pattern", "commit_message_pattern"),
            patternOperator = "regex", patternText = "^(feat|fix)/.*",
            patternNegate = false,
        )
        val patternPayload = L.rulesetPayload(patternForm)
        val patternRule = patternPayload.arr("rules").mapNotNull { it as? Json.Obj }
            .first { it.str("type") == "branch_name_pattern" }
        check("ruleset pattern params", patternRule.obj("parameters")
            ?.str("operator") == "regex"
            && patternRule.obj("parameters")?.str("pattern") == "^(feat|fix)/.*")
        check("ruleset pattern bad regex", runCatching {
            L.rulesetPayload(patternForm.copy(patternText = "("))
        }.isFailure)
        check("ruleset pattern target mismatch", runCatching {
            L.rulesetPayload(patternForm.copy(target = "tag"))
        }.isFailure)
        val detail = Json.parse(
            "{\"name\":\"p\",\"target\":\"push\",\"enforcement\":\"active\"," +
            "\"rules\":[{\"type\":\"max_file_size\",\"parameters\":{\"max_file_size\":25}}," +
            "{\"type\":\"file_path_restriction\",\"parameters\":" +
            "{\"restricted_file_paths\":[\"a/*\"]}}]}") as Json.Obj
        val back = L.rulesetFormFrom(detail)
        check("ruleset push form roundtrip", back.target == "push"
            && back.maxFileSizeMb == 25 && back.restrictedPathsText == "a/*"
            && back.rules == setOf("max_file_size", "file_path_restriction"))
    }


    // ---- v0.28.0 主密钥判定 + 口令加密导出导入 ----
    run {
        val M = com.prism.githubclient.core.MasterKeyLogic
        check("keycount none", M.status(0) == com.prism.githubclient.core.MasterKeyLogic.Status.NONE)
        check("keycount ok one", M.status(1) == com.prism.githubclient.core.MasterKeyLogic.Status.OK
            && M.statusText(1).contains("1 把"))
        check("keycount excess", M.status(4) == com.prism.githubclient.core.MasterKeyLogic.Status.EXCESS
            && M.statusText(4).contains("超额"))
        check("keycount guidance no delete", M.EXCESS_GUIDANCE.contains("绝不删除")
            && M.EXCESS_GUIDANCE.contains("卸载"))
        check("keycount master alias stable", M.MASTER_ALIAS == "github_token_key_v1"
            && M.legacyAliases.size == 3 && M.MASTER_ALIAS !in M.legacyAliases)
        check("keycount single creation alias", M.creationAliases == listOf(M.MASTER_ALIAS)
            && M.creationAliases.none { it in M.legacyAliases })

        val X = com.prism.githubclient.core.ExportLogic
        val entries = mapOf(
            "accounts-meta.json" to "{\"active\":\"lz\"}",
            "signing/a.json" to "{\"id\":\"a\"}",
            "templates/t.json" to "{}",
            "radar/radar-x.json" to "{}",
            "theme.json" to "{}",
            "downloads-records.json" to "[]",
            "editor-workspace/note.md" to "# hi\n中文",
        )
        val envelope = X.encryptExport(entries, "correct horse", 123456789L)
        check("export envelope no plaintext", !envelope.contains("note.md")
            && !envelope.contains("中文") && envelope.contains("prism-github-export"))
        check("export roundtrip", X.decryptExport(envelope, "correct horse") == entries)
        check("export wrong password", runCatching {
            X.decryptExport(envelope, "wrong password")
        }.isFailure)
        check("export tamper detected", runCatching {
            val tampered = envelope.replaceFirst(
                Regex("\"data\":\"[A-Za-z0-9+/=]{8}"),
                "\"data\":\"AAAAAAAA",
            )
            X.decryptExport(tampered, "correct horse")
        }.isFailure)
        check("export short password rejected", runCatching {
            X.encryptExport(entries, "short", 0L)
        }.isFailure)
        check("export entry whitelist", X.validateEntryName("signing/a.json")
            && !X.validateEntryName("../evil")
            && !X.validateEntryName("etc/passwd")
            && !X.validateEntryName("/abs/path"))
        check("export pack rejects bad entry", runCatching {
            X.packPlain(mapOf("../evil" to "x"), 0L)
        }.isFailure)
        val plain = X.packPlain(entries, 1L)
        check("export unpack integrity", X.unpackPlain(plain) == entries)
        check("export unpack tamper", runCatching {
            X.unpackPlain(plain.replace("# hi", "# ho"))
        }.isFailure)
        check("export summary categories", X.summarize(entries).let {
            it["签名档案"] == 1 && it["账号配置（不含令牌）"] == 1
                && it["编辑器本地文件"] == 1
        })
        check("export random salt differs",
            X.encryptExport(entries, "correct horse", 1L) !=
                X.encryptExport(entries, "correct horse", 1L))
    }

    // ---- v0.29 编辑器懂格式 ----
    run {
        val F = com.prism.githubclient.core.FormatLogic
        check("format json pretty", F.format("{\"a\":[1,2]}", "json")
            .contains("\"a\": ["))
        check("format json invalid tidy", F.format("{bad}  ", "json") == "{bad}\n")
        check("format kotlin reindent", F.format(
            "fun main() {\nprintln(1)\nif (true) {\nprintln(2)\n}\n}", "kotlin")
            .contains("\n    println(1)\n    if"))
        check("format python keeps indent", F.format(
            "def f():\n        return 1  \n", "python")
            == "def f():\n        return 1\n")
        check("check brackets ok", F.check(
            "fun f() { val s = \"}\" /* } */ }", "kotlin").isEmpty())
        check("check bracket unclosed", F.check("fun f() {", "kotlin")
            .any { it.message.contains("未闭合") })
        check("check quote unclosed", F.check("val s = \"abc", "kotlin")
            .any { it.message.contains("引号") })
        check("check json error", F.check("{bad}", "json")
            .any { it.message.contains("JSON") })
        check("check yaml tab", F.check("a:\n\tb: 1", "yaml")
            .any { it.message.contains("制表符") })
        check("check yaml ok", F.check("name: x\non:\n  push:\n", "yaml").isEmpty())
        check("check html tags", F.check("<div><span></div>", "html")
            .any { it.message.contains("无配对") })
        check("check html void ok", F.check(
            "<div><br><img src=\"x\"></div>", "html").isEmpty())
        check("matching bracket", F.matchingBracket("f(a(b)c)", 1) == 7)
        check("matching bracket reverse", F.matchingBracket("f(a(b)c)", 8) == 1)
        check("php completions", com.prism.githubclient.core.EditorLogic.completions(
            "<?php ec", 8, "php").contains("echo"))
        check("html language", com.prism.githubclient.core.CodeView.languageOf("index.html") == "html")
    }

    // ---- v0.30 Actions 云端运行 ----
    run {
        val C = com.prism.githubclient.core.CloudRun
        check("cloud detect node", C.detect(listOf("package.json", "index.js"))
            ?.language == "javascript")
        check("cloud detect python", C.detect(listOf("main.py", "requirements.txt"))
            ?.command?.contains("pip install") == true)
        check("cloud detect android", C.detect(listOf("build.gradle"))
            ?.language == "android")
        check("cloud detect none", C.detect(listOf("README.md")) == null)
        check("cloud plan kotlin", C.planForFile("Main.kt")?.command
            ?.contains("kotlinc") == true)
        check("cloud plan php", C.planForFile("index.php")?.language == "php")
        val yaml = C.workflowYaml(C.planForFile("index.js")!!)
        check("cloud yaml valid", C.validate(yaml).isEmpty()
            && yaml.contains("setup-node") && yaml.contains("node index.js"))
        check("cloud yaml override", C.workflowYaml(
            C.planForFile("main.py")!!, "python -m pytest")
            .contains("python -m pytest"))
        check("cloud yaml android artifact", C.workflowYaml(
            C.detect(listOf("build.gradle"))!!).contains("upload-artifact"))
    }

    // ---- v0.31 语言项目模板 ----
    run {
        val T = com.prism.githubclient.core.ProjectTemplates
        check("templates count", T.all.size == 8)
        check("template node files", T.byId("node")!!.files
            .containsKey("package.json"))
        check("template has workflow", T.all.filter { it.id != "web" }
            .all { it.files.containsKey(
                com.prism.githubclient.core.CloudRun.WORKFLOW_PATH) })
        check("template entry detect", T.all.all { t ->
            com.prism.githubclient.core.CloudRun.detect(t.files.keys.toList()) != null
                || t.id == "web" })
        check("template format clean", T.all.all { t ->
            t.files.all { (path, content) ->
                com.prism.githubclient.core.FormatLogic.check(
                    content,
                    com.prism.githubclient.core.CodeView.languageOf(path),
                ).isEmpty() } })
    }

    // ---- v0.31.1 启动降级 ----
    run {
        val S = com.prism.githubclient.core.StartupLogic
        val ok = S.runStep("主题") { }
        check("startup ok step", ok.ok && S.failureNotice(listOf(ok)) == null)
        val bad = S.runStep("密钥") { throw IllegalStateException("boom") }
        check("startup bad step captured", !bad.ok && bad.error!!.contains("boom"))
        val err = S.runStep("下载") { throw StackOverflowError() }
        check("startup error captured", !err.ok)
        check("startup notice lists failed",
            S.failureNotice(listOf(ok, bad))!!.contains("密钥"))
        check("startup dest login", S.destination(null) == "login"
            && S.destination(" ") == "login")
        check("startup dest shell", S.destination("tok") == "shell")
    }


    // ---- v0.33.0 路由注册表：每条 push/tab/entry 路由 -> handler ----
    // 静态守卫：tools/parse_gate.py --registry-check 对照 MainActivity+ui 源码
    // 抽取 push/tab 路由并核对 handler 有 fun 定义；JVM 测试不泵 UI。
    run {
        val routes = listOf(
            "entry:login" to "showLogin",
            "entry:shell" to "showShell",
            "push:#\${d.number}" to "discussionDetailView",
            "push:#\${issue.number}" to "issueDetailPlusView",
            "push:#\${issue.number}" to "issueDetailView",
            "push:#\${pr.number}" to "pullDetailView",
            "push:#\${t.number}" to "issueDetailView",
            "push:\$displayName 仓库权限" to "orgTeamReposView",
            "push:\$displayName 成员" to "orgTeamMembersView",
            "push:\${h.fullName} Actions" to "actionsHomeView",
            "push:\${h.fullName} Releases" to "releasesHomeView",
            "push:\${item.name} 可见仓" to "orgSelectedReposView",
            "push:\${t.owner}/\${t.repo}" to "repoDetailView",
            "push:<dynamic:b.name>" to "branchFileTreeView",
            "push:<dynamic:cat.title>" to "repoCategoryView",
            "push:<dynamic:cs.displayName ?: cs.name>" to "codespaceDetailView",
            "push:<dynamic:e.displayPath.substringAfterLast('/')>" to "offlineZipTextView",
            "push:<dynamic:e.repo>" to "repoDetailView",
            "push:<dynamic:ghsa>" to "securityAdvisoryDetailView",
            "push:<dynamic:group.name>" to "orgRunnerGroupDetailView",
            "push:<dynamic:h.fullName>" to "repoDetailView",
            "push:<dynamic:item.name>" to "branchFileTreeView",
            "push:<dynamic:item.name>" to "branchFileView",
            "push:<dynamic:item.name>" to "fileTreeView",
            "push:<dynamic:item.name>" to "fileView",
            "push:<dynamic:lic.name>" to "templateTextView",
            "push:<dynamic:name>" to "templateTextView",
            "push:<dynamic:normalized>" to "actionsHomeView",
            "push:<dynamic:normalized>" to "releasesHomeView",
            "push:<dynamic:normalized>" to "repoDetailView",
            "push:<dynamic:org.login>" to "orgDetailView",
            "push:<dynamic:pack.fullName>" to "offlineDetailView",
            "push:<dynamic:path.substringAfterLast('/')>" to "branchFileView",
            "push:<dynamic:pj.title>" to "projectBoardView",
            "push:<dynamic:r.str(\"name\") ?: \"规则集\">" to "rulesetDetailView",
            "push:<dynamic:rel.name?.takeIf { it.isNotBlank() } ?: rel.tag>" to "releaseDetailView",
            "push:<dynamic:repo.fullName>" to "repoDetailView",
            "push:<dynamic:shortSha(c.sha)>" to "commitDetailView",
            "push:<dynamic:t.path.ifEmpty { \"\${t.owner}/\${t.repo}\" }>" to "fileTreeView",
            "push:<dynamic:t.path.substringAfterLast('/')>" to "fileView",
            "push:<dynamic:team.name>" to "orgTeamDetailView",
            "push:<dynamic:team.name>" to "teamMembersView",
            "push:<dynamic:wf.name.ifBlank { wf.path }>" to "workflowDetailView",
            "push:@\${member.login}" to "userProfileView",
            "push:@\${u.login}" to "userProfileView",
            "push:@\${user.login}" to "userProfileView",
            "push:Actions" to "actionsHomeView",
            "push:Actions" to "actionsView",
            "push:Actions 权限细项" to "repoActionsPermsView",
            "push:Actions 缓存" to "repoCacheView",
            "push:Actions 长尾" to "actionsTailHubView",
            "push:Autolinks" to "autolinksView",
            "push:Blame" to "blameView",
            "push:Check 与部署" to "checksDeploymentsView",
            "push:Codespaces" to "codespacesHubView",
            "push:Codespaces" to "repoCodespacesView",
            "push:Codespaces Secrets" to "userCodespaceSecretsView",
            "push:Dependabot Secrets" to "repoDependabotSecretsView",
            "push:Dependabot 配置" to "dependabotConfigView",
            "push:Deploy Keys" to "deployKeysView",
            "push:Discussions" to "discussionsView",
            "push:Emoji 表" to "emojisView",
            "push:GPG 密钥" to "gpgKeysView",
            "push:Gist" to "gistDetailView",
            "push:Gist 提交历史" to "gistCommitsView",
            "push:Git 对象工具" to "gitToolsView",
            "push:GitHub Pages" to "pagesView",
            "push:Issue / PR" to "issuesHomeView",
            "push:Issue 高级操作" to "issueAdvancedView",
            "push:Job 详情" to "jobDetailView",
            "push:Markdown 渲染" to "markdownRenderView",
            "push:Meta" to "metaView",
            "push:PR 高级操作" to "pullAdvancedView",
            "push:Projects" to "repoProjectsView",
            "push:Ref 工具" to "gitRefToolsView",
            "push:Releases" to "releasesHomeView",
            "push:Runner 组" to "orgRunnerGroupsView",
            "push:SSH 签名密钥" to "sshKeysView",
            "push:SSH 认证密钥" to "sshKeysView",
            "push:Secrets / Variables" to "secretsView",
            "push:WebDAV 备份" to "webDavBackupView",
            "push:Webhook" to "webhooksView",
            "push:gitignore 模板" to "gitignoreTemplatesView",
            "push:job 日志" to "jobLogView",
            "push:repository_dispatch" to "repoDispatchView",
            "push:上传文件" to "uploadView",
            "push:下发模板" to "opsDeployView",
            "push:下载管理" to "downloadsView",
            "push:主题" to "themeSettingsView",
            "push:互动限制" to "orgInteractionLimitView",
            "push:仓库团队" to "repoTeamsView",
            "push:仓库活动" to "repoActivityView",
            "push:仓库设置" to "repoSettingsView",
            "push:仓库邀请" to "repoInvitationsView",
            "push:仓库长尾" to "repoTailHubView",
            "push:企业只读" to "enterpriseView",
            "push:企业审计日志" to "enterpriseAuditLogView",
            "push:保险库" to "vaultView",
            "push:健康看板" to "healthBoardView",
            "push:全站动态" to "publicEventsView",
            "push:公开成员" to "orgPublicMembersView",
            "push:分支" to "branchesView",
            "push:分支保护" to "branchProtectionView",
            "push:分支生效规则" to "branchRulesView",
            "push:动态" to "receivedEventsView",
            "push:动态" to "repoEventsView",
            "push:动态" to "userEventsView",
            "push:协作者与邀请" to "collaboratorsView",
            "push:可见仓库" to "secretReposView",
            "push:同步与合并" to "mergeToolsView",
            "push:告警处置" to "alertDisposeView",
            "push:回复行内评论" to "editTextView",
            "push:团队管理" to "orgTeamsManageView",
            "push:在组织建仓" to "orgCreateRepoView",
            "push:安全" to "repoSecurityView",
            "push:安全公告" to "securityAdvisoriesView",
            "push:审计日志" to "orgAuditLogView",
            "push:封锁名单" to "blockedUsersView",
            "push:封锁名单" to "orgBlocksView",
            "push:工作流生成器" to "signingWorkflowView",
            "push:平台工具" to "platformToolsView",
            "push:彩蛋" to "octocatZenView",
            "push:待审部署" to "pendingDeploymentsView",
            "push:成员管理" to "orgMembersManageView",
            "push:我的 Codespaces" to "myCodespacesView",
            "push:我的 Issue" to "myIssuesView",
            "push:我的 Packages" to "myPackagesView",
            "push:我的 Projects" to "myProjectsView",
            "push:我的组织" to "orgsView",
            "push:我的资料" to "userProfileView",
            "push:手动触发" to "dispatchView",
            "push:批量运维台" to "opsHomeView",
            "push:投递记录" to "webhookDeliveriesView",
            "push:推送签名到仓库" to "signingPushView",
            "push:提交历史" to "commitsView",
            "push:搜索" to "searchHomeView",
            "push:撤销反应" to "issueReactionUndoView",
            "push:撤销应用授权" to "revokeAppView",
            "push:数据与密钥" to "dataKeyView",
            "push:文件" to "fileTreeView",
            "push:文件操作" to "fileActionsView",
            "push:文件清单" to "offlineZipListView",
            "push:新仓向导" to "opsWizardView",
            "push:新建 Discussion" to "newDiscussionView",
            "push:新建 Gist" to "gistEditView",
            "push:新建 Issue" to "createIssueView",
            "push:新建 PR" to "createPullView",
            "push:新建 Release" to "releaseEditView",
            "push:新建仓库" to "createRepoView",
            "push:新建安全公告" to "createAdvisoryView",
            "push:新建工作流文件" to "workflowFileEditView",
            "push:新建文件" to "newFileView",
            "push:新建标签" to "labelFormView",
            "push:新建模板" to "opsTemplateEditView",
            "push:新建行内评论" to "newInlineCommentView",
            "push:新建规则集" to "rulesetEditView",
            "push:新建里程碑" to "milestoneFormView",
            "push:时间线" to "issueTimelineView",
            "push:更新雷达" to "radarView",
            "push:标签" to "labelsView",
            "push:比较" to "compareView",
            "push:洞察" to "repoInsightsView",
            "push:流量与统计" to "trafficStatsView",
            "push:环境" to "environmentsView",
            "push:环境 \${item.name}" to "envSecretsView",
            "push:环境保护 \${item.name}" to "environmentProtectionView",
            "push:环境变量详情" to "envVariableDetailView",
            "push:生成签名" to "signingFormView",
            "push:用户与社交" to "userSocialHubView",
            "push:社交账号链接" to "socialAccountsView",
            "push:离线包" to "offlineView",
            "push:私密漏洞报告" to "privateVulnView",
            "push:线程订阅" to "threadSubscriptionView",
            "push:组织 Actions" to "orgActionsHubView",
            "push:组织 Actions 权限" to "orgActionsPermsView",
            "push:组织 Codespaces" to "orgCodespacesView",
            "push:组织 Codespaces Secrets" to "orgCodespaceSecretsView",
            "push:组织 Dependabot Secrets" to "orgDependabotSecretsView",
            "push:组织 Runner" to "orgRunnersView",
            "push:组织 Secrets / Variables" to "orgSecretsView",
            "push:组织 Secrets 只读" to "repoOrgSecretsReadView",
            "push:组织用量" to "orgBillingView",
            "push:组织缓存" to "orgCacheView",
            "push:组织设置" to "orgSettingsView",
            "push:组织邀请" to "orgInvitationsView",
            "push:经典 Projects" to "orgClassicProjectsView",
            "push:编辑" to "editFileView",
            "push:编辑 Gist" to "gistEditView",
            "push:编辑 Gist 评论" to "editTextView",
            "push:编辑 Issue" to "editIssueView",
            "push:编辑 Release" to "releaseEditView",
            "push:编辑列表" to "editUserListView",
            "push:编辑器" to "editorView",
            "push:编辑工作流文件" to "workflowFileEditView",
            "push:编辑标签" to "labelFormView",
            "push:编辑模板" to "opsTemplateEditView",
            "push:编辑行内评论" to "editTextView",
            "push:编辑规则集" to "rulesetEditView",
            "push:编辑评论" to "editTextView",
            "push:编辑资料" to "editProfileView",
            "push:编辑里程碑" to "milestoneFormView",
            "push:自定义 Lists" to "userListsView",
            "push:自托管 Runner" to "repoRunnersView",
            "push:订阅的仓库" to "subscriptionsView",
            "push:许可证模板" to "licenseTemplatesView",
            "push:评论反应" to "commentReactionsView",
            "push:贡献者 / Star / Fork" to "repoSocialView",
            "push:账单用量" to "billingView",
            "push:账号管理" to "accountsView",
            "push:赞助与成就" to "sponsorView",
            "push:趋势近似" to "trendingView",
            "push:软件签名" to "signingHomeView",
            "push:运行详情" to "runDetailView",
            "push:运行长尾" to "runTailView",
            "push:选择指派人" to "assigneeSelectView",
            "push:选择标签" to "labelSelectView",
            "push:选择里程碑" to "milestoneSelectView",
            "push:通知" to "notificationsView",
            "push:邮箱与可见性" to "emailsView",
            "push:里程碑" to "milestonesView",
            "push:锁定对话" to "lockIssueView",
            "push:限流额度" to "rateLimitView",
            "push:驳回评审" to "dismissReviewView",
            "push:高级设置" to "repoAdminView",
            "tab:Gist" to "gistsHomeView",
            "tab:我的" to "meView",
            "tab:我的仓库" to "repoListView",
            "tab:搜索" to "searchHomeView",
            "tab:通知" to "notificationsView",
        )
        check("route registry size", routes.size == 229)
        check("route registry unique", routes.toSet().size == routes.size)
        check("route registry handlers named", routes.all {
            it.second.isNotBlank() && it.second.all { c -> c.isLetterOrDigit() } })
        check("route registry titles named", routes.all { it.first.isNotBlank() })
        check("route registry tabs", routes.count { it.first.startsWith("tab:") } == 5)
        check("route registry entry", routes.any { it.second == "showLogin" }
            && routes.any { it.second == "showShell" })
    }

}

fun main() {
    testPart1()
    testPart2()
    testPart3()
    testPart4()
    testPart5()
    testPart6()
    println("RESULT passed=$passed failed=$failed")
    if (failed > 0) kotlin.system.exitProcess(1)
}
