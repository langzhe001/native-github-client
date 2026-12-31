package com.prism.githubclient

import com.prism.githubclient.core.ExportLogic
import com.prism.githubclient.core.Json
import com.prism.githubclient.core.MasterKeyLogic
import com.prism.githubclient.vault.VaultLogic
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Vault 切片纯逻辑单测（信封格式/KDF 参数/保留/冲突/哈希/WebDAV
 * 地址与 PROPFIND 解析/自动备份判定）。独立入口，不改 TestMain：
 * 编译后运行 com.prism.githubclient.VaultTest。
 */
object VaultTest {
    private var passed = 0
    private var failed = 0

    private fun check(name: String, cond: Boolean) {
        if (cond) { passed++; println("PASS $name") }
        else { failed++; println("FAIL $name") }
    }

    private fun fails(block: () -> Unit): Boolean =
        runCatching { block() }.isFailure

    /** 按 v1 规格手工造旧信封（210k、无 AAD、无内嵌哈希、旧规范化）。 */
    private fun legacyV1Envelope(
        entries: Map<String, String>, password: String,
    ): String {
        val canonical = entries.toSortedMap().entries
            .joinToString("\n") { "${it.key}\n${it.value}" }
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val plain = Json.objOf(
            "magic" to ExportLogic.MAGIC, "v" to 1, "createdAt" to 1L,
            "sha256" to hash,
            "entries" to Json.objOf(
                *entries.map { it.key to it.value }.toTypedArray(),
            ),
        ).render()
        val salt = ByteArray(16) { it.toByte() }
        val iv = ByteArray(12) { (it + 1).toByte() }
        val spec = PBEKeySpec(password.toCharArray(), salt, 210_000, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(spec).encoded
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"),
            GCMParameterSpec(128, iv),
        )
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val b64 = Base64.getEncoder()
        return Json.objOf(
            "magic" to ExportLogic.MAGIC, "v" to 1,
            "kdf" to "PBKDF2WithHmacSHA256", "iterations" to 210_000,
            "salt" to b64.encodeToString(salt),
            "iv" to b64.encodeToString(iv),
            "data" to b64.encodeToString(ct),
        ).render()
    }

    fun run(): Int {
        val entries = mapOf(
            "accounts-meta.json" to "{\"active\":\"lz\"}",
            "signing/a.json" to "{\"id\":\"a\"}",
            "templates/t.json" to "{}",
            "theme.json" to "{}",
            "editor-workspace/note.md" to "# hi\n中文",
        )
        val pw = "correct horse battery"

        // ---- KDF 参数与口令策略 ----
        check("kdf iterations >=310k", ExportLogic.KDF_ITERATIONS >= 310_000)
        check("kdf min v2 >=310k", ExportLogic.KDF_MIN_ITERATIONS_V2 >= 310_000)
        check("passphrase min 12", ExportLogic.MIN_PASSWORD_LEN == 12 &&
            ExportLogic.validatePassword("short") != null &&
            ExportLogic.validatePassword("12345678901") != null &&
            ExportLogic.validatePassword("123456789012") == null &&
            ExportLogic.validatePassword("            ") != null)

        // ---- v2 信封格式 ----
        val envelope = ExportLogic.encryptExport(entries, pw, 123L)
        val head = Json.parse(envelope) as Json.Obj
        check("envelope v2", head.long("v") == 2L)
        check("envelope kdf name", head.str("kdf") == "PBKDF2WithHmacSHA256")
        check("envelope iterations", head.long("iterations") ==
            ExportLogic.KDF_ITERATIONS.toLong())
        check("envelope salt 32B",
            Base64.getDecoder().decode(head.str("salt")).size == 32)
        check("envelope iv 12B",
            Base64.getDecoder().decode(head.str("iv")).size == 12)
        check("envelope embedded sha256",
            ExportLogic.verifySha256Hex(
                Base64.getDecoder().decode(head.str("data")), head.str("sha256")))
        check("envelope no plaintext", !envelope.contains("note.md") &&
            !envelope.contains("中文"))
        check("envelope roundtrip",
            ExportLogic.decryptExport(envelope, pw) == entries)
        check("envelope wrong passphrase",
            fails { ExportLogic.decryptExport(envelope, "wrong passphrase!") })
        check("envelope random salt/iv differs",
            ExportLogic.encryptExport(entries, pw, 123L) != envelope)
        // AAD 绑定：改迭代数（降级）即失败，哪怕仍在验收区间
        check("envelope aad iteration tamper", fails {
            ExportLogic.decryptExport(
                envelope.replace(
                    "\"iterations\":${ExportLogic.KDF_ITERATIONS}",
                    "\"iterations\":310000",
                ), pw,
            )
        })
        check("envelope downgrade below floor", fails {
            ExportLogic.decryptExport(
                envelope.replace(
                    "\"iterations\":${ExportLogic.KDF_ITERATIONS}",
                    "\"iterations\":10000",
                ), pw,
            )
        })
        check("envelope data tamper hash", fails {
            ExportLogic.decryptExport(
                envelope.replaceFirst(
                    Regex("\"data\":\"[A-Za-z0-9+/=]{8}"),
                    "\"data\":\"AAAAAAAA",
                ), pw,
            )
        })
        check("envelope future version reject", fails {
            ExportLogic.decryptExport(
                envelope.replace("\"v\":2", "\"v\":99"), pw)
        })
        check("envelope bad kdf reject", fails {
            ExportLogic.decryptExport(
                envelope.replace("PBKDF2WithHmacSHA256", "PBKDF2WithHmacSHA1"),
                pw,
            )
        })

        // ---- v1 只读兼容 ----
        val legacy = legacyV1Envelope(entries, "old short pw")
        check("legacy v1 decrypt",
            ExportLogic.decryptExport(legacy, "old short pw") == entries)
        check("legacy v1 wrong pw",
            fails { ExportLogic.decryptExport(legacy, "nope nope nope") })

        // ---- 条目名与完整性规范化 ----
        check("entry name ok", ExportLogic.validateEntryName("signing/a.json") &&
            ExportLogic.validateEntryName("editor-workspace/a..b.md") &&
            ExportLogic.validateEntryName("theme.json"))
        check("entry name traversal", !ExportLogic.validateEntryName("../evil") &&
            !ExportLogic.validateEntryName("signing/../evil") &&
            !ExportLogic.validateEntryName("signing//a.json") &&
            !ExportLogic.validateEntryName("/abs") &&
            !ExportLogic.validateEntryName("signing/") &&
            !ExportLogic.validateEntryName("etc/passwd") &&
            !ExportLogic.validateEntryName("theme.json/extra"))
        // 长度前缀规范化：拼接歧义的两组条目哈希必须不同
        val amb1 = mapOf("theme.json" to "x\nsigning/a.json\ny")
        val amb2 = mapOf("theme.json" to "x", "signing/a.json" to "y")
        check("integrity no splice ambiguity",
            ExportLogic.integrityOf(amb1) != ExportLogic.integrityOf(amb2))
        check("sha256 verify", ExportLogic.verifySha256Hex(
            "abc".toByteArray(),
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
        ) && !ExportLogic.verifySha256Hex("abc".toByteArray(), "00") &&
            !ExportLogic.verifySha256Hex("abc".toByteArray(), null))

        // ---- 恢复预览/冲突策略 ----
        val current = mapOf(
            "theme.json" to "{\"old\":1}",
            "templates/t.json" to "{}",
            "radar/radar-x.json" to "{}",
        )
        val incoming = mapOf(
            "theme.json" to "{\"new\":2}",
            "templates/t.json" to "{}",
            "signing/a.json" to "{\"id\":\"a\"}",
        )
        val over = VaultLogic.planRestore(
            incoming, current, VaultLogic.ConflictStrategy.OVERWRITE)
        check("conflict overwrite plan",
            over.conflicts == listOf("theme.json") &&
                over.added == listOf("signing/a.json") &&
                over.unchanged == listOf("templates/t.json") &&
                over.toApply.keys == setOf("theme.json", "signing/a.json"))
        val skip = VaultLogic.planRestore(
            incoming, current, VaultLogic.ConflictStrategy.SKIP_EXISTING)
        check("conflict skip plan",
            skip.skipped == listOf("theme.json") &&
                skip.toApply.keys == setOf("signing/a.json"))
        check("conflict fail plan", fails {
            VaultLogic.planRestore(
                incoming, current, VaultLogic.ConflictStrategy.FAIL_ON_CONFLICT)
        })
        check("conflict fail no conflict ok",
            VaultLogic.planRestore(
                mapOf("theme.json" to "{\"old\":1}"), current,
                VaultLogic.ConflictStrategy.FAIL_ON_CONFLICT,
            ).toApply.isEmpty())
        check("preview decrypt no apply",
            VaultLogic.previewRestore(envelope, pw, current).entries == entries)

        // ---- 回滚 ----
        var applied = false
        var restored: String? = null
        check("rollback on apply failure", fails {
            VaultLogic.applyWithRollback(
                snapshot = { "snap" },
                apply = { applied = true; throw IllegalStateException("boom") },
                restore = { restored = it },
            )
        } && applied && restored == "snap")
        var okRestored = false
        VaultLogic.applyWithRollback(
            snapshot = { "snap" }, apply = { }, restore = { okRestored = true })
        check("no rollback on success", !okRestored)

        // ---- 备份命名/保留 ----
        val names = (1..7).map { i ->
            VaultLogic.backupName("2026123${i}T000000Z", "00000$i")
        }
        check("backup name valid", names.all { VaultLogic.isBackupName(it) } &&
            !VaultLogic.isBackupName("prism-github-vault-x.json") &&
            !VaultLogic.isBackupName("../prism-github-vault-20261231T000000Z-abcdef.json"))
        val plan = VaultLogic.retentionPlan(
            names + names.map { VaultLogic.sidecarName(it) } +
                listOf("other.txt", VaultLogic.sidecarName(
                    VaultLogic.backupName("20260101T000000Z", "ffffff"))),
        )
        check("retention keep 5", plan.keep.size == 5 &&
            plan.keep == names.sortedDescending().take(5))
        check("retention delete expired+sidecars+orphan",
            plan.delete.size == 2 + 2 + 1 &&
                "other.txt" !in plan.delete &&
                plan.keep.none { it in plan.delete })
        check("retention under limit",
            VaultLogic.retentionPlan(names.take(3)).delete.isEmpty())

        // ---- WebDAV 地址校验 ----
        val ep = VaultLogic.validateWebDavUrl("https://dav.example.com:8443/remote.php/dav")
        check("webdav url normalize",
            ep.baseUrl == "https://dav.example.com:8443/remote.php/dav/" &&
                ep.host == "dav.example.com")
        check("webdav url default port dropped",
            VaultLogic.validateWebDavUrl("https://dav.example.com:443/dav")
                .baseUrl == "https://dav.example.com/dav/")
        check("webdav http refused", fails {
            VaultLogic.validateWebDavUrl("http://dav.example.com/dav") })
        check("webdav userinfo refused", fails {
            VaultLogic.validateWebDavUrl("https://u:p@dav.example.com/dav") })
        check("webdav query refused", fails {
            VaultLogic.validateWebDavUrl("https://dav.example.com/dav?x=1") })
        check("webdav traversal refused", fails {
            VaultLogic.validateWebDavUrl("https://dav.example.com/../dav") })
        check("webdav file url",
            VaultLogic.fileUrl(ep, names[0]) == ep.baseUrl + names[0] &&
                fails { VaultLogic.fileUrl(ep, "../evil") })
        check("basic auth header",
            VaultLogic.basicAuthHeader("user", "p@ss") ==
                "Basic " + Base64.getEncoder()
                    .encodeToString("user:p@ss".toByteArray(Charsets.UTF_8)) &&
                fails { VaultLogic.basicAuthHeader("a:b", "x") })

        // ---- PROPFIND 解析 ----
        val xml = """<?xml version="1.0"?><d:multistatus xmlns:d="DAV:">""" +
            """<d:response><d:href>/dav/</d:href></d:response>""" +
            """<d:response><d:href>/dav/${names[0]}</d:href></d:response>""" +
            """<d:response><d:href>https://dav.example.com/dav/a%20b.json</d:href></d:response>""" +
            """</d:multistatus>"""
        check("propfind parse",
            VaultLogic.parsePropfindNames(xml) == listOf(names[0], "a b.json"))

        // ---- 自动备份判定 ----
        val now = 10L * VaultLogic.AUTO_BACKUP_MIN_INTERVAL_MS
        check("auto disabled", VaultLogic.autoBackupDecision(
            false, true, 0, now, true) ==
            VaultLogic.AutoBackupDecision.DISABLED)
        check("auto not configured", VaultLogic.autoBackupDecision(
            true, false, 0, now, true) ==
            VaultLogic.AutoBackupDecision.NOT_CONFIGURED)
        check("auto needs passphrase", VaultLogic.autoBackupDecision(
            true, true, 0, now, false) ==
            VaultLogic.AutoBackupDecision.NEEDS_PASSPHRASE)
        check("auto too soon", VaultLogic.autoBackupDecision(
            true, true, now - 1000, now, true) ==
            VaultLogic.AutoBackupDecision.TOO_SOON)
        check("auto run first", VaultLogic.autoBackupDecision(
            true, true, 0, now, true) == VaultLogic.AutoBackupDecision.RUN)
        check("auto run after interval", VaultLogic.autoBackupDecision(
            true, true, now - VaultLogic.AUTO_BACKUP_MIN_INTERVAL_MS, now, true) ==
            VaultLogic.AutoBackupDecision.RUN)

        // ---- 主密钥口径 ----
        check("master single creation alias",
            MasterKeyLogic.creationAliases == listOf(MasterKeyLogic.MASTER_ALIAS) &&
                MasterKeyLogic.legacyAliases.none {
                    it in MasterKeyLogic.creationAliases
                })
        check("master excess notice warn only",
            MasterKeyLogic.excessNotice(listOf(MasterKeyLogic.MASTER_ALIAS)) == null &&
                MasterKeyLogic.excessNotice(
                    listOf(MasterKeyLogic.MASTER_ALIAS, "signing_profiles_key_v1"),
                )!!.contains("绝不删除"))

        println("VAULT RESULT passed=$passed failed=$failed")
        return failed
    }

    @JvmStatic
    fun main(args: Array<String>) {
        if (run() > 0) kotlin.system.exitProcess(1)
    }
}
