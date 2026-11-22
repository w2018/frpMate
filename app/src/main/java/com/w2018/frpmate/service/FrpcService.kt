package com.w2018.frpmate.service

import android.app.Notification
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.ServiceCompat
import com.w2018.frpmate.App
import com.w2018.frpmate.core.AppState
import com.w2018.frpmate.core.Backup
import com.w2018.frpmate.core.ConfigStore
import com.w2018.frpmate.core.EngineState
import com.w2018.frpmate.core.NoticeServer
import com.w2018.frpmate.core.Notifications
import com.w2018.frpmate.core.Prefs
import com.w2018.frpmate.core.TrafficStore
import kotlinx.coroutines.launch

/**
 * 前台保活服务：真正启动/停止内核，并按间隔刷新通知（运行时长、代理状态）。
 *
 * 与设置项的对应关系：
 * - 前台常驻服务(keepAlive)：关 → START_NOT_STICKY + 静默通知渠道，允许系统回收
 * - 省电模式(powerSave)：刷新周期 1s → 3s，重连退避 12s → 30s，不统计流量
 * - 断线自动重连(reconnect)：内核进入 error 后按退避重试
 * - 连接状态通知(notifyEnabled)：关 → 通知内容降级为最简
 * 另外每小时检查一次自动备份计划。
 */
class FrpcService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var lastRetryAt = 0L
    private var lastAutoBackupAt = 0L
    private var lastNotifKey = ""
    private var lastHeartbeatAt = 0L
    private var lastTrafficSampleAt = 0L
    private var reviving = false

    /** 主循环最近一次 tick 的时间，用于看门狗检测 ticker 是否卡死。 */
    private var lastTickAt = 0L

    /** 网络恢复：清零退避并（若在错误态）立即重连，避免等下一个 tick。 */
    private val netCb = object : ConnectivityManager.NetworkCallback() {
        private var lostAt = 0L

        /** 网络可用/属性变化都算「网络变了」：通话后短暂断网恢复时系统常只回调这里。 */
        private fun kick(reason: String) {
            failCount = 0
            giveUp = false
            lastRetryAt = 0L
            if (!Prefs.reconnect || AppState.saverPaused || AppState.userStopped) return
            android.util.Log.i(TAG, "network changed: $reason")
            AppState.onNetworkChanged()
            wakeBriefly()
        }

        override fun onAvailable(network: Network) {
            // 刚丢失不到 3 秒又恢复的抖动，也要触发；这里不再区分
            kick("available")
        }

        override fun onLost(network: Network) {
            lostAt = System.currentTimeMillis()
            // 网络丢失：通知要马上反映「连接失败」，否则用户看到的是上一次的成功状态
            runCatching { pushNotificationIfChanged(force = true) }
        }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            val usable = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            if (usable) kick("capabilities")
            else if (System.currentTimeMillis() - lostAt > 1_000) {
                runCatching { pushNotificationIfChanged(force = true) }
            }
        }
    }

    /** 电量变化（sticky 广播，只能动态注册）：交给状态机算档位。 */
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            intent?.let { com.w2018.frpmate.core.TierController.onBatteryChanged(this@FrpcService, it) }
        }
    }
    private var netRegistered = false
    private var batteryRegistered = false

    // 重连退避：连续失败越多，间隔越长；超过上限就停下等用户手动重连，避免连接风暴
    private var failCount = 0
    private var giveUp = false

    /** 当前省电档位的参数表（档一=常规，档二=均衡，档三=极限暂停）。 */
    private val spec: com.w2018.frpmate.core.TierSpec
        get() = com.w2018.frpmate.core.PowerTiers.of(Prefs.powerTier)

    /** 刷新周期：前台/后台各一档；档位越高越省。 */
    private val tickInterval: Long
        get() = if (App.foreground) spec.tickFg else spec.tickBg

    private val baseRetry: Long
        get() = spec.retryBase

    /** 指数退避：base/2base/4base…；封顶当前档位上限。 */
    private fun currentBackoff(): Long {
        val steps = failCount.coerceIn(0, 5)
        val ms = baseRetry shl steps
        return ms.coerceAtMost(spec.retryMax)
    }

    private val ticker = object : Runnable {
        override fun run() {
            // 单次异常不能让定时链断掉，否则通知会永远停在旧状态
            try {
                lastTickAt = android.os.SystemClock.elapsedRealtime()
                // 档位判定要跟得上插拔充电器/电量跳变：每个 tick 主动读一次电量，不依赖广播
                com.w2018.frpmate.core.TierController.refresh(this@FrpcService)
                // 多实例：刷新所有实例状态，并对已激活但掉线的实例按退避自动重启
                AppState.maintain()
                pushNotificationIfChanged()
                maybeAutoBackup()
                // 流量统计始终记录；按当前档位降采样，但绝不停止统计
                val sampleInterval = spec.sampleMs
                val nowMs = android.os.SystemClock.elapsedRealtime()
                if (nowMs - lastTrafficSampleAt >= sampleInterval) {
                    lastTrafficSampleAt = nowMs
                    TrafficStore.record(
                        this@FrpcService,
                        throttleSaveMs = sampleInterval.coerceAtLeast(5_000L),
                    )
                }
            } catch (t: Throwable) {
                Log.w(TAG, "tick failed", t)
            } finally {
                handler.postDelayed(this, tickInterval)
            }
        }
    }

    /**
     * 看门狗：定时心跳检测。
     * 1. 记录最近一次心跳时间，确认主循环仍在跑；
     * 2. 若内核意外变成 STOPPED（服务仍在运行，说明不是用户主动停），尝试复活一次；
     * 3. 只做「保活」，绝不为了省电而主动断开 frp。
     */
    private val watchdog = object : Runnable {
        override fun run() {
            // 极限省电（暂停）期间不复活，避免把刚停掉的连接又拉起来
            if (Prefs.powerTier == 3 || AppState.saverPaused) {
                handler.postDelayed(this, watchdogInterval)
                return
            }
            try {
                lastHeartbeatAt = android.os.SystemClock.elapsedRealtime()
                // ticker 卡死检测：超过 3 个周期没有 tick，重挂一次主循环
                if (lastTickAt > 0 && lastHeartbeatAt - lastTickAt > 3 * tickInterval) {
                    Log.w(TAG, "watchdog: ticker stalled ${lastHeartbeatAt - lastTickAt}ms, restarting")
                    handler.removeCallbacks(ticker)
                    handler.post(ticker)
                }
                val runningCount = AppState.runningCount()
                val enabledCount = ConfigStore.servers.count { it.enabled }
                Log.i(TAG, "watchdog heartbeat: running=$runningCount enabled=$enabledCount")
                if (runningCount == 0 && enabledCount > 0 && !reviving && !AppState.userStopped) {
                    // 服务仍在、有已激活的服务器但一个都没跑起来：拉起来（不断开语义：尽量维持在线）
                    reviving = true
                    Log.w(TAG, "watchdog: no instance running, reviving $enabledCount")
                    AppState.startAll()
                    handler.postDelayed({ reviving = false }, 15_000L)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "watchdog failed", t)
            } finally {
                handler.postDelayed(this, watchdogInterval)
            }
        }
    }

    private val watchdogInterval: Long
        get() = spec.watchdogMs

    /** 「断线自动重连」：内核处于 error 时按指数退避重试，连续失败过多则暂停等用户手动重连。 */
    private fun autoReconnectIfNeeded() {
        // 用户主动「一键全部停止」后，不再自动重连
        if (AppState.userStopped) return
        // 极限省电（暂停）期间绝不自动重连
        if (Prefs.powerTier == 3 || AppState.saverPaused) return
        val state = AppState.status.state
        // 「连接中」卡死：内核在跑但 20s 内没登录成功（AppState.timedOut=true），按退避重启一次
        if (AppState.timedOut) {
            if (!Prefs.reconnect || giveUp) return
            val t = android.os.SystemClock.elapsedRealtime()
            if (t - lastRetryAt < currentBackoff()) return
            lastRetryAt = t
            failCount++
            if (failCount > 6) {
                giveUp = true
                Log.w(TAG, "auto reconnect gave up after $failCount timeouts")
                return
            }
            Log.i(TAG, "connection timeout, restart #$failCount")
            wakeBriefly()
            AppState.start()
            return
        }
        // 连上了：清零失败计数，下一次断开重新开始退避
        if (state == EngineState.RUNNING) {
            failCount = 0
            giveUp = false
            return
        }
        if (!Prefs.reconnect || giveUp) return
        if (state != EngineState.ERROR) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastRetryAt < currentBackoff()) return
        lastRetryAt = now
        failCount++
        if (failCount > 6) {
            // 连续失败太多，停下自动重连，把状态留给用户判断，防止每几秒一次的连接风暴
            giveUp = true
            Log.w(TAG, "auto reconnect gave up after $failCount failures")
            return
        }
        Log.i(TAG, "auto reconnect #$failCount")
        wakeBriefly()
        AppState.start()
    }

    /** 短暂持有 CPU 唤醒锁，确保重连/刷新那一瞬间 CPU 不休眠；到点自动释放，绝不长期持有。 */
    private fun wakeBriefly(ms: Long = 1000L) {
        if (Prefs.powerTier == 3) return
        runCatching {
            val pm = getSystemService(android.os.PowerManager::class.java) ?: return
            val wl = pm.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "frp2a:tick")
            wl.setReferenceCounted(false)
            wl.acquire(ms)
        }
    }

    /** 每小时检查一次自动备份（Wi-Fi 限制、频率都由 Backup 内部判断）。 */
    private fun maybeAutoBackup() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastAutoBackupAt < 3600_000L) return
        lastAutoBackupAt = now
        App.scope.launch { runCatching { Backup.autoBackupIfDue(this@FrpcService) } }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        // 通知渠道在这里确保存在（应用首启不建渠道，避免在用户同意协议前弹系统权限框）
        Notifications.createChannel(this)
        // 网络恢复回调 + 电量广播（动态注册）
        runCatching {
            val cm = getSystemService(ConnectivityManager::class.java)
            cm?.registerDefaultNetworkCallback(netCb)
            netRegistered = true
        }
        runCatching {
            registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            batteryRegistered = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.i(TAG, "onStartCommand action=${intent?.action}")
        when (intent?.action) {
            ACTION_STOP -> {
                handler.removeCallbacks(ticker)
                handler.removeCallbacks(watchdog)
                AlarmWatchdog.cancel(this)
                // 由 startForegroundService 唤起时必须先进入前台，否则系统抛 ForegroundServiceDidNotStartInTime
                startInForeground()
                AppState.stop()
                stopSelf()
            }
            else -> {
                // 极限省电（暂停）期间被 START_STICKY 静默拉起（intent 为空）时不自动恢复；
                // 用户点「恢复」会带 ACTION_START，需放行。
                if (Prefs.powerTier == 3 && AppState.saverPaused && intent?.action == null) {
                    Log.i(TAG, "onStartCommand: paused by power saver, not starting")
                    stopSelf()
                    return START_NOT_STICKY
                }
                // 用户主动启动：重置退避计数，允许重新自动重连
                failCount = 0
                giveUp = false
                lastRetryAt = 0L
                startInForeground()
                AppState.saverPaused = false
                // 手动恢复：仅在用户关掉了自动挡位时才强制定回档一；
                // 自动挡位下必须交给电量判定，否则会在低电量时「手动启动→自动暂停」来回打架
                if (!Prefs.tierAuto && Prefs.powerTier == 3) Prefs.powerTier = 1
                wakeBriefly()
                AppState.start()
                AlarmWatchdog.schedule(this)
                handler.removeCallbacks(ticker)
                handler.post(ticker)
                handler.removeCallbacks(watchdog)
                handler.post(watchdog)
            }
        }
        return if (Prefs.keepAlive) START_STICKY else START_NOT_STICKY
    }

    private fun startInForeground() {
        val n = buildNotification()
        ServiceCompat.startForeground(
            this,
            Notifications.ID,
            n,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            },
        )
    }

    /** 内容没变就不重复 notify，省电模式下令通知更新更少、更省电。 */
    private fun pushNotificationIfChanged(force: Boolean = false) {
        val key = notificationKey()
        if (!force && key == lastNotifKey) return
        lastNotifKey = key
        val n = buildNotification()
        val nm = getSystemService(android.app.NotificationManager::class.java)
        nm?.notify(Notifications.ID, n)
    }

    /** 通知去重键：必须包含每一台实例的状态，否则多台时只反映聚合结果、看不到变化。 */
    private fun notificationKey(): String {
        val link = AppState.linkState()
        val up = if (Prefs.powerTier < 2 && link == EngineState.RUNNING) AppState.uptimeText() else ""
        val per = ConfigStore.servers.joinToString(";") { s ->
            val st = AppState.statusOf(s.id)
            val px = st.proxies.joinToString(",") { it.name + "=" + it.status }
            "${s.id}:${st.state}:${AppState.connectedOf(s.id)}:$px"
        }
        return "$link|$up|$per|${Prefs.tierAuto}|${Prefs.powerTier}|${Prefs.notifyStyle}|${Prefs.notifyLevel}|${Prefs.notifyEnabled}"
    }

    private fun buildNotification(): Notification {
        val link = AppState.linkState()
        val stateText = when (link) {
            EngineState.RUNNING -> "已连接"
            EngineState.STARTING -> "连接中"
            EngineState.ERROR -> "连接失败"
            EngineState.STOPPED -> "已断开"
        }
        val tier = if (Prefs.tierAuto) Prefs.powerTier.coerceIn(1, 3) else 1

        // 逐台构造：正在跑（或正在启动）的实例各一条，通知与界面说的是同一件事
        val servers = ConfigStore.servers
            .filter { AppState.isRunning(it.id) || AppState.statusOf(it.id).state == EngineState.STARTING }
            .map { s ->
                val st = AppState.statusOf(s.id)
                NoticeServer(
                    name = s.name,
                    addr = "${s.serverAddr}:${s.serverPort}",
                    connected = AppState.connectedOf(s.id),
                    onlineProxies = st.proxies.count { it.status.equals("online", true) },
                    totalProxies = st.proxies.size,
                )
            }

        val anyConnected = servers.any { it.connected }
        val active = servers.isNotEmpty()
        val traffic = if (link == EngineState.RUNNING && Prefs.notifyShowTraffic && tier < 2) {
            val pair = com.w2018.frpmate.core.Traffic.sinceStart()
            "↑ ${com.w2018.frpmate.core.Traffic.human(pair.first)}  ↓ ${com.w2018.frpmate.core.Traffic.human(pair.second)}"
        } else null

        return Notifications.build(
            ctx = this,
            stateText = stateText,
            anyConnected = anyConnected,
            active = active,
            servers = servers,
            uptime = AppState.uptimeText(),
            traffic = traffic,
            powerMark = when {
                !Prefs.tierAuto -> ""
                tier >= 2 -> "⚡省电${tier}级 · "
                else -> "⚡ "
            },
            tier = tier,
        )
    }

override fun onDestroy() {
        Log.i(TAG, "onDestroy")
        handler.removeCallbacks(ticker)
        handler.removeCallbacks(watchdog)
        AlarmWatchdog.cancel(this)
        if (netRegistered) runCatching { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(netCb) }
        if (batteryRegistered) runCatching { unregisterReceiver(batteryReceiver) }
        netRegistered = false
        batteryRegistered = false
        AppState.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "Frp2A"
        const val ACTION_START = "com.w2018.frpmate.action.START"
        const val ACTION_STOP = "com.w2018.frpmate.action.STOP"

        /** 供 UI 使用：请求启动/停止前台服务。 */
        fun requestStart(ctx: android.content.Context) {
            Log.i(TAG, "requestStart")
            val i = Intent(ctx, FrpcService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun requestStop(ctx: android.content.Context) {
            val i = Intent(ctx, FrpcService::class.java).setAction(ACTION_STOP)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i) else ctx.startService(i)
        }

        /** 极限省电：暂停 frp 并停前台服务（与主动停止同一路径，但调用前已置 saverPaused）。 */
        fun requestPause(ctx: android.content.Context) = requestStop(ctx)
    }
}