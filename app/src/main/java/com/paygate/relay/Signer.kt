package com.paygate.relay

import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * 和服务端 app/sign.py 里的 device_sign 完全一致。
 * sign = HMAC-SHA256(secret, "device_id|channel|amount|ts|nonce")，小写十六进制。
 * 心跳时 amount 位固定填 "hb"。
 */
object Signer {
    private val rnd = SecureRandom()

    fun sign(
        deviceId: String, channel: String, amount: String,
        ts: Long, nonce: String, secret: String
    ): String {
        val raw = "$deviceId|$channel|$amount|$ts|$nonce"
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val bytes = mac.doFinal(raw.toByteArray(Charsets.UTF_8))
        return hex(bytes)
    }

    fun nonce(): String {
        val b = ByteArray(8)
        rnd.nextBytes(b)
        return hex(b)
    }

    // 字节要先和 0xFF 掩一下，不然负字节会被符号扩展成 8 位十六进制，签名就错了
    private fun hex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
}
