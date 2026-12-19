package com.prism.githubclient.crypto

import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 软件签名钥匙生成：纯 Kotlin 手写 ASN.1 DER，生成标准 PKCS#12（.p12）钥匙文件。
 *
 * - RSA 2048 + SHA256withRSA 自签名 X.509 v3 证书（Gradle/apksigner 通用）。
 * - 私钥袋 pkcs8ShroudedKeyBag：PBES2（PBKDF2-HMAC-SHA256 + AES-256-CBC）加密，
 *   与现代 JDK keytool 默认算法一致；证书袋明文（证书本身非秘密）。
 * - 完整性 MAC：HMAC-SHA256，密钥经 PKCS#12 KDF（ID=3）从钥匙库密码派生。
 * - 只用框架 java.security / javax.crypto，不引入任何第三方/二进制库，不联网。
 * - 密码限 ASCII 可打印字符：PBKDF2 口令字节在各实现间对非 ASCII 编码不一致
 *   （UTF-8 / BMPString 两种口径），限 ASCII 保证 JVM/Android/OpenSSL 互读。
 */

data class SigningForm(
    val alias: String,
    val validityYears: Int,
    val commonName: String,
    val organizationalUnit: String = "",
    val organization: String = "",
    val locality: String = "",
    val state: String = "",
    val country: String = "",
) {
    /** DN 摘要（展示用），如 CN=Android, O=Prism, C=CN。 */
    fun dnSummary(): String = listOf(
        "CN" to commonName, "OU" to organizationalUnit, "O" to organization,
        "L" to locality, "ST" to state, "C" to country,
    ).filter { it.second.isNotBlank() }.joinToString(", ") { "${it.first}=${it.second.trim()}" }
}

object SigningValidation {
    /** 返回错误文案，合法返回 null。 */
    fun validateForm(form: SigningForm): String? {
        val alias = form.alias.trim()
        if (alias.isEmpty()) return "别名不能为空"
        if (alias.length > 64) return "别名不能超过 64 个字符"
        if (alias.any { it.isWhitespace() }) return "别名不能包含空格"
        if (form.validityYears !in 1..100) return "有效期须为 1–100 年"
        if (form.commonName.isBlank()) return "姓名（CN）不能为空"
        val c = form.country.trim()
        if (c.isNotEmpty() && !(c.length == 2 && c.all { it in 'A'..'Z' || it in 'a'..'z' })) {
            return "国家代码须为 2 位字母，如 CN"
        }
        for ((label, v) in listOf(
            "姓名" to form.commonName, "部门" to form.organizationalUnit,
            "组织" to form.organization, "城市" to form.locality, "省份" to form.state,
        )) {
            if (v.length > 64) return "$label 不能超过 64 个字符"
        }
        return null
    }

    fun validatePassword(label: String, password: CharArray): String? {
        if (password.size < 8) return "$label 至少 8 位"
        if (password.size > 128) return "$label 不能超过 128 位"
        if (password.any { it.code !in 0x21..0x7E }) {
            return "$label 只能用 ASCII 可打印字符且不能含空格（保证各工具互读）"
        }
        return null
    }

    /** 自动生成强密码：24 位字母数字（约 142 bit），无易混字符。 */
    fun generatePassword(random: SecureRandom = SecureRandom()): CharArray {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789"
        return CharArray(24) { alphabet[random.nextInt(alphabet.length)] }
    }
}

data class GeneratedKeystore(
    val bytes: ByteArray,
    val certDer: ByteArray,
    /** 证书 SHA-256 指纹，冒号分隔大写十六进制。 */
    val fingerprintSha256: String,
    val notAfterEpochMs: Long,
)

object Pkcs12Keystore {
    private const val PBKDF2_ITERATIONS = 100_000
    private const val MAC_ITERATIONS = 100_000

    /**
     * 生成 PKCS#12 钥匙文件。[storePassword] 保护文件完整性（MAC），
     * [keyPassword] 加密私钥袋；两者可不同。调用方负责清零密码 CharArray。
     */
    fun generate(
        form: SigningForm,
        storePassword: CharArray,
        keyPassword: CharArray,
        random: SecureRandom = SecureRandom(),
        nowEpochMs: Long = System.currentTimeMillis(),
    ): GeneratedKeystore {
        SigningValidation.validateForm(form)?.let { throw IllegalArgumentException(it) }
        SigningValidation.validatePassword("钥匙库密码", storePassword)?.let { throw IllegalArgumentException(it) }
        SigningValidation.validatePassword("别名密码", keyPassword)?.let { throw IllegalArgumentException(it) }

        val keyPair = KeyPairGenerator.getInstance("RSA").apply {
            initialize(2048, random)
        }.generateKeyPair()

        val notBeforeMs = nowEpochMs - 24L * 3600 * 1000 // 回拨一天容忍时钟偏差
        val notAfterMs = nowEpochMs + form.validityYears.toLong() * 365L * 24 * 3600 * 1000
        val certDer = buildCertificate(form, keyPair, notBeforeMs, notAfterMs, random)
        val privateKeyInfo = keyPair.private.encoded
            ?: throw IllegalStateException("私钥编码失败")

        val alias = form.alias.trim()
        val localKeyId = MessageDigest.getInstance("SHA-1").digest(certDer)
        val attributes = Der.setOf(
            listOf(
                Der.seq(Der.oid(1, 2, 840, 113549, 1, 9, 20), Der.setOf(listOf(Der.bmpString(alias)))),
                Der.seq(Der.oid(1, 2, 840, 113549, 1, 9, 21), Der.setOf(listOf(Der.octetString(localKeyId)))),
            )
        )

        // ---- pkcs8ShroudedKeyBag ----
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val iv = ByteArray(16).also { random.nextBytes(it) }
        val keyBytes = pbkdf2HmacSha256(asciiBytes(keyPassword), salt, PBKDF2_ITERATIONS, 32)
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(iv))
        val encryptedKey = cipher.doFinal(privateKeyInfo)
        keyBytes.fill(0)
        privateKeyInfo.fill(0)

        val pbes2Params = Der.seq(
            Der.seq( // keyDerivationFunc: PBKDF2
                Der.oid(1, 2, 840, 113549, 1, 5, 12),
                Der.seq(
                    Der.octetString(salt),
                    Der.integer(PBKDF2_ITERATIONS.toLong()),
                    Der.integer(32),
                    Der.seq(Der.oid(1, 2, 840, 113549, 2, 9), Der.nullDer()), // hmacWithSHA256
                ),
            ),
            Der.seq( // encryptionScheme: aes256-CBC
                Der.oid(2, 16, 840, 1, 101, 3, 4, 1, 42),
                Der.octetString(iv),
            ),
        )
        val encryptedPrivateKeyInfo = Der.seq(
            Der.seq(Der.oid(1, 2, 840, 113549, 1, 5, 13), pbes2Params), // PBES2
            Der.octetString(encryptedKey),
        )
        val keyBag = Der.seq(
            Der.oid(1, 2, 840, 113549, 1, 12, 10, 1, 2), // pkcs8ShroudedKeyBag
            Der.explicit(0, encryptedPrivateKeyInfo),
            attributes,
        )

        // ---- certBag ----
        val certBag = Der.seq(
            Der.oid(1, 2, 840, 113549, 1, 12, 10, 1, 3), // certBag
            Der.explicit(
                0,
                Der.seq(
                    Der.oid(1, 2, 840, 113549, 1, 9, 22, 1), // x509Certificate
                    Der.explicit(0, Der.octetString(certDer)),
                ),
            ),
            attributes,
        )

        val safeContents = Der.seq(keyBag, certBag)
        val authenticatedSafe = Der.seq(dataContentInfo(safeContents))
        val authSafe = dataContentInfo(authenticatedSafe)

        // ---- MacData: HMAC-SHA256，PKCS#12 KDF 派生 ----
        val macSalt = ByteArray(16).also { random.nextBytes(it) }
        val macKey = pkcs12Kdf(storePassword, macSalt, MAC_ITERATIONS, id = 3, keyLen = 32)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(macKey, "HmacSHA256"))
        val macValue = mac.doFinal(authenticatedSafe)
        macKey.fill(0)
        val macData = Der.seq(
            Der.seq(
                Der.seq(Der.oid(2, 16, 840, 1, 101, 3, 4, 2, 1), Der.nullDer()), // sha256
                Der.octetString(macValue),
            ),
            Der.octetString(macSalt),
            Der.integer(MAC_ITERATIONS.toLong()),
        )

        val pfx = Der.seq(Der.integer(3), authSafe, macData)
        val fingerprint = MessageDigest.getInstance("SHA-256").digest(certDer)
            .joinToString(":") { "%02X".format(it) }
        return GeneratedKeystore(pfx, certDer, fingerprint, notAfterMs)
    }

    /** ContentInfo ::= SEQUENCE { contentType data, [0] EXPLICIT OCTET STRING } */
    private fun dataContentInfo(content: ByteArray): ByteArray = Der.seq(
        Der.oid(1, 2, 840, 113549, 1, 7, 1),
        Der.explicit(0, Der.octetString(content)),
    )

    private fun buildCertificate(
        form: SigningForm,
        keyPair: java.security.KeyPair,
        notBeforeMs: Long,
        notAfterMs: Long,
        random: SecureRandom,
    ): ByteArray {
        val name = distinguishedName(form)
        val serialBytes = ByteArray(8).also { random.nextBytes(it) }
        serialBytes[0] = (serialBytes[0].toInt() and 0x7F).toByte() // 正数
        if (serialBytes.all { it == 0.toByte() }) serialBytes[7] = 1
        val algId = Der.seq(Der.oid(1, 2, 840, 113549, 1, 1, 11), Der.nullDer()) // sha256WithRSAEncryption
        val spki = keyPair.public.encoded ?: throw IllegalStateException("公钥编码失败")
        // SubjectKeyIdentifier: SHA-1(公钥 BIT STRING 内容)，与 keytool 一致
        val pubBits = extractSpkiBitString(spki)
        val skid = MessageDigest.getInstance("SHA-1").digest(pubBits)
        val extensions = Der.explicit(
            3,
            Der.seq(
                Der.seq( // BasicConstraints CA:false，critical
                    Der.oid(2, 5, 29, 19),
                    Der.booleanDer(true),
                    Der.octetString(Der.seq()),
                ),
                Der.seq( // SubjectKeyIdentifier
                    Der.oid(2, 5, 29, 14),
                    Der.octetString(Der.octetString(skid)),
                ),
            ),
        )
        val tbs = Der.seq(
            Der.explicit(0, Der.integer(2)), // v3
            Der.integer(BigInteger(1, serialBytes)),
            algId,
            name, // issuer = subject（自签名）
            Der.seq(Der.time(notBeforeMs), Der.time(notAfterMs)),
            name,
            spki,
            extensions,
        )
        val signer = Signature.getInstance("SHA256withRSA")
        signer.initSign(keyPair.private, random)
        signer.update(tbs)
        val signature = signer.sign()
        return Der.seq(tbs, algId, Der.bitString(signature))
    }

    private fun distinguishedName(form: SigningForm): ByteArray {
        val rdns = mutableListOf<ByteArray>()
        fun rdn(oid: IntArray, value: String, printable: Boolean = false) {
            val v = value.trim()
            if (v.isEmpty()) return
            rdns.add(
                Der.setOf(
                    listOf(
                        Der.seq(
                            Der.oid(*oid),
                            if (printable) Der.printableString(v.uppercase()) else Der.utf8String(v),
                        )
                    )
                )
            )
        }
        rdn(intArrayOf(2, 5, 4, 3), form.commonName) // CN
        rdn(intArrayOf(2, 5, 4, 11), form.organizationalUnit) // OU
        rdn(intArrayOf(2, 5, 4, 10), form.organization) // O
        rdn(intArrayOf(2, 5, 4, 7), form.locality) // L
        rdn(intArrayOf(2, 5, 4, 8), form.state) // ST
        rdn(intArrayOf(2, 5, 4, 6), form.country, printable = true) // C
        return Der.seq(*rdns.toTypedArray())
    }

    /** 从 SubjectPublicKeyInfo DER 中取出 BIT STRING 的内容字节（跳过 unused-bits 字节）。 */
    private fun extractSpkiBitString(spki: ByteArray): ByteArray {
        var pos = 0
        fun readLen(): Int {
            val first = spki[pos++].toInt() and 0xFF
            if (first < 0x80) return first
            var len = 0
            repeat(first and 0x7F) { len = (len shl 8) or (spki[pos++].toInt() and 0xFF) }
            return len
        }
        fun skipTlv() {
            pos++ // tag
            val len = readLen()
            pos += len
        }
        pos++ // outer SEQUENCE tag
        readLen()
        skipTlv() // AlgorithmIdentifier
        pos++ // BIT STRING tag
        val len = readLen()
        val unused = spki[pos].toInt()
        require(unused == 0) { "公钥 BIT STRING 非整字节" }
        return spki.copyOfRange(pos + 1, pos + len)
    }

    private fun asciiBytes(password: CharArray): ByteArray =
        ByteArray(password.size) { password[it].code.toByte() }

    /** PBKDF2-HMAC-SHA256 手写实现，避免各平台 SecretKeyFactory 口令编码差异。 */
    private fun pbkdf2HmacSha256(
        password: ByteArray, salt: ByteArray, iterations: Int, keyLen: Int,
    ): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(password, "HmacSHA256"))
        val out = ByteArray(keyLen)
        var offset = 0
        var block = 1
        while (offset < keyLen) {
            mac.update(salt)
            mac.update(byteArrayOf(
                (block ushr 24).toByte(), (block ushr 16).toByte(),
                (block ushr 8).toByte(), block.toByte(),
            ))
            var u = mac.doFinal()
            val t = u.copyOf()
            repeat(iterations - 1) {
                u = mac.doFinal(u)
                for (i in t.indices) t[i] = (t[i].toInt() xor u[i].toInt()).toByte()
            }
            val take = minOf(t.size, keyLen - offset)
            t.copyInto(out, offset, 0, take)
            offset += take
            block++
        }
        return out
    }

    /** PKCS#12 KDF（RFC 7292 B.2），SHA-256：u=32, v=64。密码 BMPString+终止符。 */
    private fun pkcs12Kdf(
        password: CharArray, salt: ByteArray, iterations: Int, id: Int, keyLen: Int,
    ): ByteArray {
        val u = 32
        val v = 64
        val d = ByteArray(v) { id.toByte() }
        fun expand(src: ByteArray): ByteArray {
            if (src.isEmpty()) return ByteArray(0)
            val size = v * ((src.size + v - 1) / v)
            return ByteArray(size) { src[it % src.size] }
        }
        val bmp = ByteArray((password.size + 1) * 2)
        for (i in password.indices) {
            bmp[i * 2] = (password[i].code ushr 8).toByte()
            bmp[i * 2 + 1] = password[i].code.toByte()
        } // 末尾两字节为 0 终止符
        val iBuf = expand(salt) + expand(bmp)
        bmp.fill(0)
        val c = (keyLen + u - 1) / u
        val out = ByteArray(c * u)
        val digest = MessageDigest.getInstance("SHA-256")
        for (blockIdx in 0 until c) {
            digest.update(d)
            digest.update(iBuf)
            var a = digest.digest()
            repeat(iterations - 1) { a = digest.digest(a) }
            a.copyInto(out, blockIdx * u)
            if (blockIdx == c - 1) break
            // B = A 重复填满 v 字节；I 的每个 v 字节块加 B+1（大整数）
            val b = ByteArray(v) { a[it % u] }
            var j = 0
            while (j < iBuf.size) {
                var carry = 1
                for (k in v - 1 downTo 0) {
                    val sum = (iBuf[j + k].toInt() and 0xFF) + (b[k].toInt() and 0xFF) + carry
                    iBuf[j + k] = sum.toByte()
                    carry = sum ushr 8
                }
                j += v
            }
        }
        iBuf.fill(0)
        return out.copyOf(keyLen)
    }
}

/** 最小 ASN.1 DER 编码器（只编码本文件需要的类型）。 */
internal object Der {
    private fun length(len: Int): ByteArray {
        if (len < 0x80) return byteArrayOf(len.toByte())
        val bytes = mutableListOf<Byte>()
        var v = len
        while (v > 0) {
            bytes.add(0, (v and 0xFF).toByte())
            v = v ushr 8
        }
        return byteArrayOf((0x80 or bytes.size).toByte()) + bytes.toByteArray()
    }

    fun tlv(tag: Int, content: ByteArray): ByteArray =
        byteArrayOf(tag.toByte()) + length(content.size) + content

    fun seq(vararg parts: ByteArray): ByteArray =
        tlv(0x30, parts.fold(ByteArray(0)) { acc, p -> acc + p })

    /** SET OF：DER 要求按编码字节序排序。 */
    fun setOf(parts: List<ByteArray>): ByteArray {
        val sorted = parts.sortedWith { a, b ->
            val n = minOf(a.size, b.size)
            var r = 0
            for (i in 0 until n) {
                r = (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)
                if (r != 0) break
            }
            if (r != 0) r else a.size - b.size
        }
        return tlv(0x31, sorted.fold(ByteArray(0)) { acc, p -> acc + p })
    }

    fun explicit(tagNo: Int, content: ByteArray): ByteArray = tlv(0xA0 or tagNo, content)

    fun oid(vararg arcs: Int): ByteArray {
        val body = mutableListOf<Byte>()
        body.add((arcs[0] * 40 + arcs[1]).toByte())
        for (arc in arcs.drop(2)) {
            val stack = mutableListOf<Byte>()
            var v = arc
            stack.add((v and 0x7F).toByte())
            v = v ushr 7
            while (v > 0) {
                stack.add(0, ((v and 0x7F) or 0x80).toByte())
                v = v ushr 7
            }
            body.addAll(stack)
        }
        return tlv(0x06, body.toByteArray())
    }

    fun integer(value: Long): ByteArray = integer(BigInteger.valueOf(value))

    fun integer(value: BigInteger): ByteArray = tlv(0x02, value.toByteArray())

    fun octetString(bytes: ByteArray): ByteArray = tlv(0x04, bytes)

    fun bitString(bytes: ByteArray): ByteArray = tlv(0x03, byteArrayOf(0) + bytes)

    fun nullDer(): ByteArray = byteArrayOf(0x05, 0x00)

    fun booleanDer(value: Boolean): ByteArray =
        tlv(0x01, byteArrayOf(if (value) 0xFF.toByte() else 0))

    fun utf8String(s: String): ByteArray = tlv(0x0C, s.toByteArray(Charsets.UTF_8))

    fun printableString(s: String): ByteArray = tlv(0x13, s.toByteArray(Charsets.US_ASCII))

    fun bmpString(s: String): ByteArray = tlv(0x1E, s.toByteArray(Charsets.UTF_16BE))

    /** 2049 年前 UTCTime，之后 GeneralizedTime（RFC 5280）。 */
    fun time(epochMs: Long): ByteArray {
        val instant = Instant.ofEpochMilli(epochMs)
        val year = instant.atZone(ZoneOffset.UTC).year
        return if (year < 2050) {
            val fmt = DateTimeFormatter.ofPattern("yyMMddHHmmss'Z'").withZone(ZoneOffset.UTC)
            tlv(0x17, fmt.format(instant).toByteArray(Charsets.US_ASCII))
        } else {
            val fmt = DateTimeFormatter.ofPattern("yyyyMMddHHmmss'Z'").withZone(ZoneOffset.UTC)
            tlv(0x18, fmt.format(instant).toByteArray(Charsets.US_ASCII))
        }
    }
}
