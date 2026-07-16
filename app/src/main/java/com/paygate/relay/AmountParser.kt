package com.paygate.relay

import java.math.BigDecimal
import java.math.RoundingMode

data class Payment(val channel: String, val amount: String)

/**
 * 从通知文字里认出通道和金额。
 *
 * 这块是整个方案最脆的地方。支付宝或微信一改版，到账通知的文案变了，
 * 下面的关键词和正则就可能失效。App 会把每条支付宝/微信的原始通知记进日志，
 * 你务必对着自己手机上真实的到账通知，回来调这里的关键词和正则。
 */
object AmountParser {

    // 支付宝和微信的包名一般是固定的
    private const val PKG_ALIPAY = "com.eg.android.AlipayGphone"
    private const val PKG_WECHAT = "com.tencent.mm"

    // 只处理到账类通知，避免把你自己付出去的钱也当成收款上报。
    // 按你手机上真实通知里的措辞增减。
    private val INCOME_KEYWORDS = listOf("收款", "到账")

    // 金额提取。先找 "数字 元"，再找 "¥ 数字"。
    private val RE_YUAN = Regex("""([0-9]+(?:\.[0-9]{1,2})?)\s*元""")
    private val RE_YEN = Regex("""[¥￥]\s*([0-9]+(?:\.[0-9]{1,2})?)""")

    fun channelOf(pkg: String): String? = when (pkg) {
        PKG_ALIPAY -> "alipay"
        PKG_WECHAT -> "wxpay"
        else -> null
    }

    fun parse(pkg: String, text: String): Payment? {
        val channel = channelOf(pkg) ?: return null
        if (INCOME_KEYWORDS.none { text.contains(it) }) return null
        val raw = RE_YUAN.find(text)?.groupValues?.get(1)
            ?: RE_YEN.find(text)?.groupValues?.get(1)
            ?: return null
        val amount = try {
            BigDecimal(raw).setScale(2, RoundingMode.HALF_UP).toPlainString()
        } catch (e: Exception) {
            return null
        }
        if (BigDecimal(amount) <= BigDecimal.ZERO) return null
        return Payment(channel, amount)
    }
}
