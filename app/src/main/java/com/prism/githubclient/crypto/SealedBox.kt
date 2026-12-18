package com.prism.githubclient.crypto

import java.math.BigInteger
import java.security.SecureRandom

/**
 * LibSodium crypto_box_seal 纯 Kotlin 实现（GitHub Secrets 加密）：
 * X25519（RFC 7748）+ XSalsa20Poly1305（secretbox）+ Blake2b-24 nonce 派生。
 * 临时密钥每条新生成；拒低阶点/全零共享密钥。侧信道残余见方案审查文件。
 */
object SealedBox {
    private val P: BigInteger = BigInteger.TWO.pow(255) - BigInteger.valueOf(19)
    private val A24: BigInteger = BigInteger.valueOf(121665) // (486662-2)/4
    private val BASE_U: ByteArray = ByteArray(32).also { it[0] = 9 }

    /** 低阶点黑名单（libsodium 同款，含全零与小阶点编码）。 */
    private val LOW_ORDER: Set<String> = setOf(
        "0000000000000000000000000000000000000000000000000000000000000000",
        "0100000000000000000000000000000000000000000000000000000000000000",
        "e0eb7a7c3b41b8ae1656e3faf19fc46ada098deb9c32b1fd866205165f49b800",
        "5f9c95bca3508c24b1d0b1559c83ef5b04455cc4581c8e86d8224eddd09f1157",
        "ecffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff7f",
        "edffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff7f",
        "eeffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff7f",
    )

    fun seal(message: ByteArray, recipientPublicKey: ByteArray): ByteArray {
        val ephSecret = ByteArray(32).also { SecureRandom().nextBytes(it) }
        try {
            return sealWithEphemeral(message, recipientPublicKey, ephSecret)
        } finally {
            ephSecret.fill(0)
        }
    }

    /** 确定性临时密钥版本，仅供测试向量/交叉验证。 */
    internal fun sealWithEphemeral(message: ByteArray, recipientPublicKey: ByteArray, ephSecret: ByteArray): ByteArray {
        require(recipientPublicKey.size == 32) { "公钥须 32 字节" }
        require(ephSecret.size == 32) { "临时密钥须 32 字节" }
        rejectLowOrder(recipientPublicKey)
        val ephPublic = x25519(ephSecret, BASE_U)
        val shared = x25519(ephSecret, recipientPublicKey)
        require(shared.any { it != 0.toByte() }) { "共享密钥全零，拒绝" }
        val nonce = Blake2b.hash(24, ephPublic, recipientPublicKey)
        val boxKey = hsalsa20(shared, ByteArray(16)) // crypto_box 预计算：HSalsa20(shared, 0)
        val cipher = secretBox(message, nonce, boxKey)
        return ephPublic + cipher
    }

    private fun rejectLowOrder(pk: ByteArray) {
        val masked = pk.copyOf()
        masked[31] = (masked[31].toInt() and 0x7f).toByte()
        val hex = masked.joinToString("") { "%02x".format(it) }
        require(hex !in LOW_ORDER) { "公钥为低阶点，拒绝" }
    }

    // ---- X25519 (RFC 7748 Montgomery ladder, BigInteger 实现) ----
    internal fun x25519(scalar: ByteArray, uCoord: ByteArray): ByteArray {
        val k = scalar.copyOf()
        k[0] = (k[0].toInt() and 248).toByte()
        k[31] = ((k[31].toInt() and 63) or 64).toByte()
        val n = leToBig(k)
        val uMasked = uCoord.copyOf()
        uMasked[31] = (uMasked[31].toInt() and 0x7f).toByte()
        val x1 = leToBig(uMasked).mod(P)
        var x2 = BigInteger.ONE
        var z2 = BigInteger.ZERO
        var x3 = x1
        var z3 = BigInteger.ONE
        var swap = 0
        for (t in 254 downTo 0) {
            val bit = if (n.testBit(t)) 1 else 0
            swap = swap xor bit
            if (swap == 1) {
                val tx = x2; x2 = x3; x3 = tx
                val tz = z2; z2 = z3; z3 = tz
            }
            swap = bit
            val a = (x2 + z2).mod(P)
            val aa = a.multiply(a).mod(P)
            val b = (x2 - z2).mod(P)
            val bb = b.multiply(b).mod(P)
            val e = (aa - bb).mod(P)
            val c = (x3 + z3).mod(P)
            val d = (x3 - z3).mod(P)
            val da = d.multiply(a).mod(P)
            val cb = c.multiply(b).mod(P)
            x3 = (da + cb).pow(2).mod(P)
            z3 = x1.multiply((da - cb).pow(2)).mod(P)
            x2 = aa.multiply(bb).mod(P)
            z2 = e.multiply(aa.add(A24.multiply(e))).mod(P)
        }
        if (swap == 1) {
            val tx = x2; x2 = x3; x3 = tx
            val tz = z2; z2 = z3; z3 = tz
        }
        val result = x2.multiply(z2.modPow(P - BigInteger.TWO, P)).mod(P)
        return bigToLe(result, 32)
    }

    private fun leToBig(le: ByteArray): BigInteger {
        var v = BigInteger.ZERO
        for (i in le.indices.reversed()) v = v.shiftLeft(8).or(BigInteger.valueOf(le[i].toLong() and 0xff))
        return v
    }

    private fun bigToLe(v: BigInteger, len: Int): ByteArray {
        val out = ByteArray(len)
        var x = v
        for (i in 0 until len) {
            out[i] = x.and(BigInteger.valueOf(0xff)).toByte()
            x = x.shiftRight(8)
        }
        return out
    }

    // ---- Salsa20 / HSalsa20 ----
    private fun load32(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xff) or ((b[off + 1].toInt() and 0xff) shl 8) or
            ((b[off + 2].toInt() and 0xff) shl 16) or ((b[off + 3].toInt() and 0xff) shl 24)

    private fun store32(out: ByteArray, off: Int, v: Int) {
        out[off] = v.toByte(); out[off + 1] = (v ushr 8).toByte()
        out[off + 2] = (v ushr 16).toByte(); out[off + 3] = (v ushr 24).toByte()
    }

    private fun quarterRound(x: IntArray, a: Int, b: Int, c: Int, d: Int) {
        x[b] = x[b] xor ((x[a] + x[d]).rotateLeft(7))
        x[c] = x[c] xor ((x[b] + x[a]).rotateLeft(9))
        x[d] = x[d] xor ((x[c] + x[b]).rotateLeft(13))
        x[a] = x[a] xor ((x[d] + x[c]).rotateLeft(18))
    }

    private fun salsaCore(input: IntArray, rounds: Int): IntArray {
        val x = input.copyOf()
        repeat(rounds / 2) {
            quarterRound(x, 0, 4, 8, 12); quarterRound(x, 5, 9, 13, 1)
            quarterRound(x, 10, 14, 2, 6); quarterRound(x, 15, 3, 7, 11)
            quarterRound(x, 0, 1, 2, 3); quarterRound(x, 5, 6, 7, 4)
            quarterRound(x, 10, 11, 8, 9); quarterRound(x, 15, 12, 13, 14)
        }
        return x
    }

    private fun state(key: ByteArray, nonce: ByteArray, counter: Long): IntArray {
        val x = IntArray(16)
        x[0] = 0x61707865; x[5] = 0x3320646e; x[10] = 0x79622d32; x[15] = 0x6b206574
        for (i in 0 until 4) x[1 + i] = load32(key, i * 4)
        for (i in 0 until 4) x[11 + i] = load32(key, 16 + i * 4)
        x[6] = load32(nonce, 0); x[7] = load32(nonce, 4)
        x[8] = counter.toInt(); x[9] = (counter ushr 32).toInt()
        return x
    }

    internal fun hsalsa20(key: ByteArray, nonce16: ByteArray): ByteArray {
        require(key.size == 32 && nonce16.size == 16)
        val x = IntArray(16)
        x[0] = 0x61707865; x[5] = 0x3320646e; x[10] = 0x79622d32; x[15] = 0x6b206574
        for (i in 0 until 4) x[1 + i] = load32(key, i * 4)
        for (i in 0 until 4) x[11 + i] = load32(key, 16 + i * 4)
        for (i in 0 until 4) x[6 + i] = load32(nonce16, i * 4)
        val y = salsaCore(x, 20)
        val out = ByteArray(32)
        val idx = intArrayOf(0, 5, 10, 15, 6, 7, 8, 9)
        // HSalsa20 输出不变字，不加减输入（与 Salsa20 流不同）
        for (i in idx.indices) store32(out, i * 4, y[idx[i]])
        return out
    }

    private fun salsa20Stream(key: ByteArray, nonce8: ByteArray, length: Int): ByteArray {
        val out = ByteArray(length)
        var counter = 0L
        var pos = 0
        while (pos < length) {
            val st = state(key, nonce8, counter++)
            val y = salsaCore(st, 20)
            val block = ByteArray(64)
            for (i in 0 until 16) store32(block, i * 4, y[i] + st[i])
            val n = minOf(64, length - pos)
            block.copyInto(out, pos, 0, n)
            pos += n
        }
        return out
    }

    // ---- XSalsa20Poly1305 secretbox ----
    internal fun secretBox(message: ByteArray, nonce24: ByteArray, key: ByteArray): ByteArray {
        require(nonce24.size == 24 && key.size == 32)
        val subKey = hsalsa20(key, nonce24.copyOfRange(0, 16))
        val nonce8 = ByteArray(8)
        nonce24.copyOfRange(16, 24).copyInto(nonce8)
        val stream = salsa20Stream(subKey, nonce8, 32 + message.size)
        val polyKey = stream.copyOfRange(0, 32)
        val cipher = ByteArray(message.size)
        for (i in message.indices) cipher[i] = (message[i].toInt() xor stream[32 + i].toInt()).toByte()
        val tag = poly1305(cipher, polyKey)
        stream.fill(0); subKey.fill(0)
        return tag + cipher
    }

    internal fun poly1305(msg: ByteArray, key: ByteArray): ByteArray {
        require(key.size == 32)
        val rBytes = key.copyOfRange(0, 16)
        rBytes[3] = (rBytes[3].toInt() and 15).toByte()
        rBytes[7] = (rBytes[7].toInt() and 15).toByte()
        rBytes[11] = (rBytes[11].toInt() and 15).toByte()
        rBytes[15] = (rBytes[15].toInt() and 15).toByte()
        rBytes[4] = (rBytes[4].toInt() and 252).toByte()
        rBytes[8] = (rBytes[8].toInt() and 252).toByte()
        rBytes[12] = (rBytes[12].toInt() and 252).toByte()
        val r = leToBig(rBytes)
        val s = leToBig(key.copyOfRange(16, 32))
        val prime = BigInteger.TWO.pow(130) - BigInteger.valueOf(5)
        var acc = BigInteger.ZERO
        var pos = 0
        while (pos < msg.size) {
            val n = minOf(16, msg.size - pos)
            val block = msg.copyOfRange(pos, pos + n) + byteArrayOf(1)
            acc = acc.add(leToBig(block)).multiply(r).mod(prime)
            pos += n
        }
        val tag = acc.add(s).mod(BigInteger.TWO.pow(128))
        return bigToLe(tag, 16)
    }
}
