package com.paygate.relay

import android.content.Context

/** 配置存本地。服务器地址、设备编号、DEVICE_SECRET 三样。 */
object Config {
    private const val PREF = "paygate_relay"

    fun baseUrl(ctx: Context): String =
        prefs(ctx).getString("base_url", "")!!.trim().trimEnd('/')

    fun deviceId(ctx: Context): String =
        prefs(ctx).getString("device_id", "phone-01")!!.trim()

    fun deviceSecret(ctx: Context): String =
        prefs(ctx).getString("device_secret", "")!!.trim()

    fun save(ctx: Context, base: String, id: String, secret: String) {
        prefs(ctx).edit()
            .putString("base_url", base.trim().trimEnd('/'))
            .putString("device_id", id.trim())
            .putString("device_secret", secret.trim())
            .apply()
    }

    fun isReady(ctx: Context): Boolean =
        baseUrl(ctx).isNotEmpty() && deviceSecret(ctx).isNotEmpty() && deviceId(ctx).isNotEmpty()

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
}
