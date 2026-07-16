package com.paygate.relay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 开机后自动把监听服务拉起来。 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && Config.isReady(context)) {
            try { HeartbeatService.start(context) } catch (e: Exception) { }
        }
    }
}
