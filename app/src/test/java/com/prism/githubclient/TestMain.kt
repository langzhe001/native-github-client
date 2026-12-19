package com.prism.githubclient

import com.prism.githubclient.core.HttpPolicy
import com.prism.githubclient.core.Markdown
import com.prism.githubclient.core.Json
import com.prism.githubclient.core.Paths
import com.prism.githubclient.core.Redact
import com.prism.githubclient.core.Whitelist
import com.prism.githubclient.crypto.Blake2b
import com.prism.githubclient.crypto.SealedBox
import com.prism.githubclient.api.SecretNames
import com.prism.githubclient.api.ZipExtract
import com.prism.githubclient.crypto.Pkcs12Keystore
import com.prism.githubclient.crypto.SigningForm
import com.prism.githubclient.crypto.SigningValidation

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
    println("RESULT passed=$passed failed=$failed")
    if (failed > 0) kotlin.system.exitProcess(1)
}
