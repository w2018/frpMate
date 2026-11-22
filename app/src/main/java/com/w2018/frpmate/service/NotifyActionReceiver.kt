package com.w2018.frpmate.service

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import com.w2018.frpmate.MainActivity
import com.w2018.frpmate.ui.Ui

/** 通知栏自定义操作按钮的处理（复制服务器地址 / 打开应用）。 */
class NotifyActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_COPY_SERVER -> {
                val server = intent.getStringExtra(EXTRA_SERVER).orEmpty()
                if (server.isNotBlank()) {
                    val cm = context.getSystemService(ClipboardManager::class.java)
                    cm?.setPrimaryClip(ClipData.newPlainText("frps", server))
                    Ui.toast("已复制服务器地址 $server")
                }
            }
            ACTION_OPEN_APP -> runCatching {
                context.startActivity(
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    companion object {
        const val ACTION_COPY_SERVER = "com.w2018.frpmate.action.COPY_SERVER"
        const val ACTION_OPEN_APP = "com.w2018.frpmate.action.OPEN_APP"
        const val EXTRA_SERVER = "server"
    }
}