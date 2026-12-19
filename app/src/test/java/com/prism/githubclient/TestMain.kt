package com.prism.githubclient

import com.prism.githubclient.core.HttpPolicy
import com.prism.githubclient.core.Markdown
import com.prism.githubclient.core.Json
import com.prism.githubclient.core.Paths
import com.prism.githubclient.core.Redact
import com.prism.githubclient.core.SigningSecrets
import com.prism.githubclient.core.Whitelist
import com.prism.githubclient.core.WorkflowForm
import com.prism.githubclient.core.WorkflowGen
import com.prism.githubclient.core.DownloadKind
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
import com.prism.githubclient.net.HttpResponse

private var passed = 0
private var failed = 0

private fun check(name: String, cond: Boolean) {
    if (cond) { passed++; println("PASS $name") }
    else { failed++; println("FAIL $name") }
}

private fun hex(s: String): ByteArray =
    s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

private fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }

fun main() {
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
        check("tail ruleset form roundtrip", back.name == "r1" && back.rules == setOf("deletion") &&
            back.includePatterns == listOf("refs/heads/main") &&
            back.bypassActorsText == "2:Team:pull_request" &&
            L.unsupportedRuleTypes(detail) == listOf("commit_message_pattern"))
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

    println("RESULT passed=$passed failed=$failed")
    if (failed > 0) kotlin.system.exitProcess(1)
}
