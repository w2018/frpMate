package com.w2018.frpmate.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.w2018.frpmate.core.Prefs

/**
 * 开机自启：仅在用户打开「开机自启」时拉起前台服务。
 * Android 10+ 仍可能被系统的「自启动管理」（华为/小米等）拦截，设置页会给出提示。
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != "android.intent.action.QUICKBOOT_POWERON" &&
            action != "android.intent.action.MY_PACKAGE_REPLACED"
        ) {
            return
        }
        if (!Prefs.autoStart) return
        Log.i("Frp2A", "boot receiver: autoStart -> requestStart")
        runCatching { FrpcService.requestStart(context) }
            .onFailure { Log.w("Frp2A", "boot start failed", it) }
    }
}