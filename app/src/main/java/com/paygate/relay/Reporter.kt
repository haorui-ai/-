package com.paygate.relay

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

/**
 * 负责把收款上报到服务端，带一个落盘的重传队列。
 *
 * 关键点。服务端对上报有 ±300 秒的时间窗，超了签名就过不了。所以
 *   1. 捕获时就把整包(含 ts 和 nonce)写进队列，重传时用同一个 ts，
 *      这样服务端能靠 ts 去重，不会重复发货。
 *   2. 超过时间窗还没成功的，直接丢弃并高亮提示你去后台人工核对，
 *      因为它再也签不过了。
 * 所有网络操作都排在同一个单线程执行器上，天然串行，不会打架。
 */
object Reporter {
    private const val QUEUE = "queue.jsonl"
    private const val WINDOW_SEC = 280L   // 服务端是 300，留 20 秒余量给时钟误差和网络延迟
    private val io = Executors.newSingleThreadExecutor()

    /** 捕获到一笔收款，立刻签名入队并触发一次发送。 */
    fun onPayment(ctx: Context, p: Payment, rawText: String) {
        val ts = System.currentTimeMillis() / 1000
        val obj = JSONObject()
            .put("channel", p.channel)
            .put("amount", p.amount)
            .put("ts", ts)
            .put("nonce", Signer.nonce())
            .put("raw", rawText.take(500))
        enqueue(ctx, obj)
        EventLog.add(ctx, "捕获 ${p.channel} ${p.amount} 元，准备上报")
        io.submit { flush(ctx) }
    }

    /** 让执行器跑一次队列，供心跳定时器调用。 */
    fun kick(ctx: Context) {
        io.submit { flush(ctx) }
    }

    fun heartbeat(ctx: Context) {
        io.submit {
            if (!Config.isReady(ctx)) return@submit
            val ts = System.currentTimeMillis() / 1000
            val nonce = Signer.nonce()
            val id = Config.deviceId(ctx)
            val secret = Config.deviceSecret(ctx)
            val sign = Signer.sign(id, "alipay", "hb", ts, nonce, secret)
            val (code, _) = post(
                ctx, "/api/device/heartbeat",
                mapOf(
                    "device_id" to id, "channel" to "alipay",
                    "ts" to ts.toString(), "nonce" to nonce, "sign" to sign
                )
            )
            Status.lastHeartbeat = System.currentTimeMillis()
            Status.lastHeartbeatOk = code == 200
            EventLog.onChange?.invoke()
        }
    }

    @Synchronized
    private fun flush(ctx: Context) {
        if (!Config.isReady(ctx)) return
        val f = File(ctx.filesDir, QUEUE)
        if (!f.exists()) return
        val now = System.currentTimeMillis() / 1000
        val id = Config.deviceId(ctx)
        val secret = Config.deviceSecret(ctx)
        val remaining = ArrayList<String>()

        for (line in f.readLines()) {
            if (line.isBlank()) continue
            val obj = try { JSONObject(line) } catch (e: Exception) { continue }
            val ts = obj.getLong("ts")
            val channel = obj.getString("channel")
            val amount = obj.getString("amount")

            if (now - ts > WINDOW_SEC) {
                EventLog.add(ctx, "⚠️ $channel $amount 元 上报超时未成功，请到后台人工核对这笔款")
                continue
            }

            val nonce = obj.getString("nonce")
            val sign = Signer.sign(id, channel, amount, ts, nonce, secret)
            val (code, body) = post(
                ctx, "/api/device/push",
                mapOf(
                    "device_id" to id, "channel" to channel, "amount" to amount,
                    "ts" to ts.toString(), "nonce" to nonce, "sign" to sign,
                    "raw" to obj.optString("raw", "")
                )
            )
            when {
                code == 200 -> {
                    when {
                        body.contains("\"matched\":true") ->
                            EventLog.add(ctx, "✅ $channel $amount 元 上报成功，已匹配订单")
                        body.contains("\"matched\":false") ->
                            EventLog.add(ctx, "❓ $channel $amount 元 上报成功，但对不上订单，进了人工池")
                        body.contains("\"dedup\":true") -> { /* 已报过，静默出队 */ }
                        else -> EventLog.add(ctx, "$channel $amount 元 上报返回 $body")
                    }
                    // 200 一律视为处理完成，出队
                }
                code == 403 -> {
                    EventLog.add(ctx, "被拒(403) $channel $amount 元  $body  检查密钥和手机时间")
                    remaining.add(line)   // 窗口内继续重试
                }
                else -> remaining.add(line)   // 网络异常或 5xx，下次重试
            }
        }

        if (remaining.isEmpty()) f.delete() else f.writeText(remaining.joinToString("\n"))
    }

    @Synchronized
    private fun enqueue(ctx: Context, obj: JSONObject) {
        val f = File(ctx.filesDir, QUEUE)
        val old = if (f.exists()) f.readText() else ""
        f.writeText(if (old.isBlank()) obj.toString() else old + "\n" + obj.toString())
    }

    /** 返回 (httpCode, body)。code 小于等于 0 表示网络异常。 */
    private fun post(ctx: Context, path: String, form: Map<String, String>): Pair<Int, String> {
        val url = Config.baseUrl(ctx) + path
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8000
                readTimeout = 8000
                doOutput = true
                setRequestProperty(
                    "Content-Type",
                    "application/x-www-form-urlencoded; charset=utf-8"
                )
            }
            val body = form.entries.joinToString("&") {
                URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            code to text
        } catch (e: Exception) {
            -1 to (e.message ?: "network error")
        } finally {
            conn?.disconnect()
        }
    }
}
