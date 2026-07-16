package com.paygate.relay

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 事件流。原始通知和上报结果都写进一个文件，界面读出来给你看，
 * 主要用来对照真实通知调金额识别。
 */
object EventLog {
    private const val FILE = "events.log"
    private const val MAX_LINES = 120

    @Volatile
    var onChange: (() -> Unit)? = null

    private val fmt = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US)

    @Synchronized
    fun add(ctx: Context, line: String) {
        val f = File(ctx.filesDir, FILE)
        val stamped = "${fmt.format(Date())}  $line"
        val old = if (f.exists()) f.readLines() else emptyList()
        val tail = (old + stamped).takeLast(MAX_LINES)
        f.writeText(tail.joinToString("\n"))
        onChange?.invoke()
    }

    fun read(ctx: Context): String {
        val f = File(ctx.filesDir, FILE)
        if (!f.exists()) return "(暂无事件)"
        return f.readLines().reversed().joinToString("\n")
    }

    fun clear(ctx: Context) {
        File(ctx.filesDir, FILE).delete()
        onChange?.invoke()
    }
}

/** 界面要显示的运行状态。 */
object Status {
    @Volatile var lastHeartbeat: Long = 0
    @Volatile var lastHeartbeatOk: Boolean = false
    @Volatile var serviceRunning: Boolean = false
}
