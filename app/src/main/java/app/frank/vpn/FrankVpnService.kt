package app.frank.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.Executors

internal enum class Phase { Idle, Permission, Starting, Checking, Protected, Stopping }
internal data class Status(val phase: Phase = Phase.Idle, val since: Long = 0, val error: String? = null)

// Activity and service share one process. State is only assigned on its main thread.
internal object Connection {
    val status = MutableStateFlow(Status())
    var service: FrankVpnService? = null

    fun authorized(context: Context) {
        if (status.value.phase in setOf(Phase.Starting, Phase.Checking, Phase.Protected, Phase.Stopping)) return
        status.value = Status(Phase.Starting)
        try {
            context.startForegroundService(Intent(context, FrankVpnService::class.java).setAction("app.frank.CONNECT"))
        } catch (_: Exception) {
            status.value = Status(error = "无法启动 VPN 服务，请重试。")
        }
    }

    fun cancel() {
        when (status.value.phase) {
            Phase.Idle, Phase.Stopping -> return
            Phase.Permission -> status.value = Status()
            else -> {
                status.value = Status(Phase.Stopping)
                service?.finishTunnel(null)
            }
        }
    }
}

class FrankVpnService : VpnService() {
    private val main = Handler(Looper.getMainLooper())
    private val status = Connection.status
    private var closing = false
    private var lastError: String? = null
    private var tun: ParcelFileDescriptor? = null
    @Volatile private var cancelled = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != "app.frank.CONNECT") {
            stopSelf()
            return START_NOT_STICKY
        }
        if (Connection.service === this) return START_NOT_STICKY
        Connection.service = this
        try {
            val channel = NotificationChannel(CHANNEL, "VPN 连接", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
            startForeground(ID, notification("正在连接…"))
            if (status.value.phase == Phase.Starting) worker.execute { connect() }
            else finishTunnel(null)
        } catch (_: Exception) {
            finishTunnel("无法启动前台服务，请检查系统权限。")
        }
        return START_NOT_STICKY
    }

    private fun connect() {
        var failure = "无法读取节点，请重新导入订阅。"
        try {
            val node = checkNotNull(Subscription(this).loadOrNull()).current
            if (cancelled) return
            failure = "无法建立 VPN，请检查系统 VPN 授权。"
            // The app's own UID is excluded so the core's upstream sockets do not re-enter TUN.
            val established = Builder().setSession("Frank").setMtu(1400)
                .addAddress("198.18.0.1", 30).addAddress("fdfe:dcba:9876::1", 126)
                .addDnsServer("198.18.0.2").addRoute("0.0.0.0", 0).addRoute("::", 0)
                .addDisallowedApplication(packageName).establish() ?: error("no permission")
            tun = established
            if (cancelled) return
            failure = "代理核心启动失败，请换一个节点重试。"
            // The native side duplicates this FD and owns that duplicate until Stop.
            check(Core.start(filesDir.path.encodeToByteArray(), node.data.encodeToByteArray(), established.fd))
            if (cancelled) return
            main.post {
                if (cancelled) return@post
                status.value = Status(Phase.Checking)
                runCatching { (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(ID, notification("正在验证连接…")) }
            }
            failure = "节点或 DNS 验证失败，请检查网络或换一个节点。"
            check(Core.verify())
            main.post {
                if (cancelled) return@post
                if (prepare(this) != null) {
                    finishTunnel(REVOKED)
                    return@post
                }
                status.value = Status(Phase.Protected, SystemClock.elapsedRealtime())
                runCatching { (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(ID, notification("已保护 · 流量正在加密转发")) }
            }
        } catch (_: SecurityException) {
            main.post { if (!cancelled) finishTunnel(REVOKED) }
        } catch (_: Exception) {
            main.post { if (!cancelled) finishTunnel(failure) }
        } catch (_: LinkageError) {
            main.post { if (!cancelled) finishTunnel("此设备无法加载代理核心。") }
        }
    }

    internal fun finishTunnel(reason: String?) {
        if (closing) return
        closing = true
        cancelled = true
        lastError = reason
        status.value = Status(Phase.Stopping)
        runCatching { Core.interrupt() }
        worker.execute {
            runCatching { Core.stop() }
            main.post {
                runCatching { tun?.close() }
                tun = null
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    override fun onRevoke() {
        main.post { if (Connection.service === this) finishTunnel(REVOKED) }
    }

    override fun onDestroy() {
        if (Connection.service === this) {
            if (!closing) finishTunnel("VPN 服务已停止。")
            Connection.service = null
            runCatching { tun?.close() }
            tun = null
            status.value = Status(error = lastError)
        }
        super.onDestroy()
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL).setContentTitle("Frank").setContentText(text)
            .setSmallIcon(R.drawable.status_vpn).setContentIntent(open).setOngoing(true)
            .setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE).build()
    }

    private companion object {
        const val ID = 10
        const val CHANNEL = "vpn"
        const val REVOKED = "VPN 授权已撤回，请重新允许连接。"
        val worker = Executors.newSingleThreadExecutor()
    }
}
