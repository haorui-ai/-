package com.paygate.relay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * 前台常驻服务。两件事。
 *   1. 每隔 25 秒给服务端发一次心跳，让后台知道这部手机还活着。
 *   2. 顺手跑一次重传队列。
 * 常驻前台也让进程更不容易被系统回收。
 */
class HeartbeatService : Service() {

    private var sched: ScheduledExecutorService? = null
    private val channelId = "paygate_relay_fg"
    private val notifId = 1001

    override fun onCreate() {
        super.onCreate()
        startForegroundCompat()
        sched = Executors.newSingleThreadScheduledExecutor().also {
            it.scheduleWithFixedDelay({
                try {
                    Reporter.heartbeat(applicationContext)
                    Reporter.kick(applicationContext)
                } catch (e: Exception) { }
            }, 0, 25, TimeUnit.SECONDS)
        }
        Status.serviceRunning = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        Status.serviceRunning = false
        sched?.shutdownNow()
    }

    private fun startForegroundCompat() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(channelId, "收款监听", NotificationManager.IMPORTANCE_LOW)
        )
        val n: Notification = Notification.Builder(this, channelId)
            .setContentTitle("收款监听运行中")
            .setContentText("正在监听支付宝和微信到账通知")
            .setSmallIcon(R.drawable.ic_launcher)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(notifId, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(notifId, n)
        }
    }

    companion object {
        fun start(ctx: Context) {
            val i = Intent(ctx, HeartbeatService::class.java)
            ctx.startForegroundService(i)
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, HeartbeatService::class.java))
        }
    }
}
