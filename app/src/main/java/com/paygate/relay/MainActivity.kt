package com.paygate.relay

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.format.DateFormat
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var etBase: EditText
    private lateinit var etId: EditText
    private lateinit var etSecret: EditText
    private lateinit var tvStatus: TextView
    private lateinit var tvLog: TextView
    private val ui = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        etBase = findViewById(R.id.et_base)
        etId = findViewById(R.id.et_id)
        etSecret = findViewById(R.id.et_secret)
        tvStatus = findViewById(R.id.tv_status)
        tvLog = findViewById(R.id.tv_log)

        etBase.setText(Config.baseUrl(this))
        etId.setText(Config.deviceId(this))
        etSecret.setText(Config.deviceSecret(this))

        findViewById<Button>(R.id.btn_save).setOnClickListener {
            Config.save(this, etBase.text.toString(), etId.text.toString(), etSecret.text.toString())
            Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show()
            refresh()
        }
        findViewById<Button>(R.id.btn_perm).setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        findViewById<Button>(R.id.btn_battery).setOnClickListener {
            openBatterySettings()
        }
        findViewById<Button>(R.id.btn_start).setOnClickListener {
            if (!Config.isReady(this)) {
                Toast.makeText(this, "先填服务器地址和密钥并保存", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            requestPostNotif()
            HeartbeatService.start(this)
            Toast.makeText(this, "监听已启动", Toast.LENGTH_SHORT).show()
            refresh()
        }
        findViewById<Button>(R.id.btn_stop).setOnClickListener {
            HeartbeatService.stop(this)
            refresh()
        }
        findViewById<Button>(R.id.btn_test).setOnClickListener {
            if (!Config.isReady(this)) {
                Toast.makeText(this, "先填服务器地址和密钥并保存", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            Reporter.heartbeat(this)
            Toast.makeText(this, "已发一次心跳，看下面日志", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btn_clear).setOnClickListener {
            EventLog.clear(this)
        }

        EventLog.onChange = { ui.post { refresh() } }
    }

    private fun requestPostNotif() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    private fun openBatterySettings() {
        try {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        } catch (e: Exception) {
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:$packageName")
                )
            )
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onDestroy() {
        super.onDestroy()
        EventLog.onChange = null
    }

    private fun notifAccessGranted(): Boolean {
        val flat = Settings.Secure.getString(
            contentResolver, "enabled_notification_listeners"
        ).orEmpty()
        return flat.contains(packageName)
    }

    private fun refresh() {
        val hb = if (Status.lastHeartbeat == 0L) "从未"
        else DateFormat.format("HH:mm:ss", Status.lastHeartbeat).toString() +
                (if (Status.lastHeartbeatOk) "  成功" else "  失败")
        tvStatus.text = buildString {
            append("通知使用权  ")
            append(if (notifAccessGranted()) "已授予" else "未授予，点下面①去开")
            append("\n前台服务  ")
            append(if (Status.serviceRunning) "运行中" else "未运行")
            append("\n最近心跳  ")
            append(hb)
        }
        tvLog.text = EventLog.read(this)
    }
}
