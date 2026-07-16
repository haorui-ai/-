package com.paygate.relay

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** 读通知的核心。授权通知使用权后，系统会把每条通知回调到这里。 */
class PayNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName ?: return
        // 只看支付宝和微信，别的应用一律忽略
        AmountParser.channelOf(pkg) ?: return

        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val full = listOf(title, text, big).filter { it.isNotBlank() }.joinToString(" ")
        if (full.isBlank()) return

        val channel = AmountParser.channelOf(pkg)
        // 不管认不认得出，先把原文记下来，方便你回来调正则
        EventLog.add(this, "[$channel 原文] $full")

        val payment = AmountParser.parse(pkg, full)
        if (payment != null) {
            Reporter.onPayment(this, payment, full)
        }
    }

    override fun onListenerConnected() {
        Status.serviceRunning = true
        // 监听连上就顺手把前台服务拉起来，后台上下文启动可能被系统拦，包一层
        if (Config.isReady(this)) {
            try { HeartbeatService.start(this) } catch (e: Exception) { }
        }
        EventLog.onChange?.invoke()
    }
}
