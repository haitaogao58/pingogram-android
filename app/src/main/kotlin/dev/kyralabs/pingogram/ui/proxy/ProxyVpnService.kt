package dev.kyralabs.pingogram.ui.proxy

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.IpPrefix
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetAddress

/**
 * Stage 5.2: the VpnService behind GLOBAL/CUSTOM proxy modes. The sing-box
 * core owns routing; this service only materialises what the core asks for
 * through the platform interface: [openTun] turns the core's tun options
 * JSON into a [Builder] and hands back the interface fd (the Go side
 * `Dup`s it, so the [ParcelFileDescriptor] kept here must stay open for
 * the life of the connection), and [protectFd] keeps the core's own
 * outbound sockets out of the TUN.
 *
 * Lifecycle is driven by [ProxyEngine]: [start] parks an onReady callback
 * in [pendingStart] and starts the service in the foreground;
 * [onStartCommand] shows the notification first, then runs the callback,
 * and the engine starts the core from there so its `openTun` call lands
 * back in this already-running service. [stop] is the engine-initiated
 * shutdown; a system revoke (another VPN took over, user turned it off in
 * system settings) arrives as [onRevoke] and is reported through
 * [onRevoked] — stopping the core itself is the engine's job.
 */
class ProxyVpnService : VpnService() {

    @Volatile private var tunPfd: ParcelFileDescriptor? = null
    @Volatile private var revoked = false

    override fun onCreate() {
        super.onCreate()
        instance = this
        createNotificationChannel()
        ProxyLog.log("vpn", "VPN 服务已创建")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        instance = this
        revoked = false
        // Foreground first even on the stop path: a startForegroundService
        // that never goes foreground crashes the process on newer Android.
        startForegroundWithNotification()
        val callback = pendingStart
        pendingStart = null
        if (callback == null) {
            // Stage 7.5: nobody asked for this start — a sticky restart
            // after the process was killed, or the system's always-on
            // VPN. The user did not tap connect in this process, so the
            // service must not sit in the foreground holding the VPN
            // slot against their external proxy app. Stop at once;
            // reconnecting is the proxy page's explicit button (or the
            // opt-in auto-restore, which comes through the engine and
            // therefore always carries a callback).
            ProxyLog.log("vpn", "VPN 服务无引擎回调启动（非用户连接），立即停止，不抢 VPN 通道")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        ProxyLog.log("vpn", "VPN 服务已前台运行，通知引擎启动核心")
        runCatching { callback(this) }
            .onFailure { ProxyLog.log("vpn", "引擎启动回调异常：${it.message ?: it.javaClass.simpleName}") }
        return START_NOT_STICKY
    }

    override fun onRevoke() {
        revoked = true
        ProxyLog.log("vpn", "VPN 被系统收回（其他 VPN 接管或用户在系统设置关闭）")
        closeTun()
        runCatching { onRevoked?.invoke() }
            .onFailure { ProxyLog.log("vpn", "onRevoked 回调异常：${it.message ?: it.javaClass.simpleName}") }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        closeTun()
        if (instance === this) instance = null
        ProxyLog.log("vpn", if (revoked) "VPN 服务已销毁（被收回）" else "VPN 服务已销毁")
        super.onDestroy()
    }

    /** Engine-initiated shutdown: drop the TUN, leave foreground, stop. */
    internal fun shutdown() {
        closeTun()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun closeTun() {
        val pfd = tunPfd ?: return
        tunPfd = null
        runCatching { pfd.close() }
        ProxyLog.log("vpn", "TUN 接口已关闭")
    }

    /**
     * Builds the TUN interface from the core's tun options. Every field is
     * read defensively (`opt*`, per-entry try/catch): the JSON is produced
     * by sing-tun's marshaller, whose exact shapes (prefix strings vs
     * objects) have changed across versions, and a parse surprise must
     * degrade to a logged skip, not a dead connection.
     */
    internal fun openTun(singTunOptionsJson: String, tunPlatformOptionsJson: String): Int {
        val options = runCatching { JSONObject(singTunOptionsJson) }.getOrElse {
            ProxyLog.log("vpn", "tun 选项 JSON 解析失败，使用默认参数：${it.message}")
            JSONObject()
        }
        // Platform options (currently unused) are accepted and ignored.
        runCatching { JSONObject(tunPlatformOptionsJson) }

        val builder = Builder().setSession("BGlass 代理").setBlocking(false)

        val mtu = options.optAnyInt("mtu", "MTU")
        if (mtu > 0) builder.setMtu(mtu)

        var hasV4 = false
        var hasV6 = false
        fun addAddresses(array: JSONArray?) {
            if (array == null) return
            for (i in 0 until array.length()) {
                val (address, prefix) = parsePrefix(array.opt(i)) ?: continue
                runCatching { builder.addAddress(address, prefix) }
                    .onSuccess { if (address.contains(':')) hasV6 = true else hasV4 = true }
                    .onFailure { ProxyLog.log("vpn", "addAddress 失败（$address/$prefix）：${it.message}") }
            }
        }
        addAddresses(options.optAnyArray("inet4_address", "Inet4Address"))
        addAddresses(options.optAnyArray("inet6_address", "Inet6Address"))
        if (!hasV4 && !hasV6) addAddresses(options.optAnyArray("address", "Address"))
        if (!hasV4 && !hasV6) {
            ProxyLog.log("vpn", "tun 选项无接口地址，使用默认 172.19.0.1/30")
            runCatching { builder.addAddress("172.19.0.1", 30) }
            hasV4 = true
        }

        val autoRoute = options.optAnyBoolean("auto_route", "AutoRoute")
        val routeAddress = options.optAnyArray("route_address", "RouteAddress")
        var routesAdded = 0
        if (routeAddress != null) {
            for (i in 0 until routeAddress.length()) {
                val (address, prefix) = parsePrefix(routeAddress.opt(i)) ?: continue
                runCatching { builder.addRoute(address, prefix) }
                    .onSuccess { routesAdded++ }
                    .onFailure { ProxyLog.log("vpn", "addRoute 失败（$address/$prefix）：${it.message}") }
            }
        }
        if (autoRoute && routesAdded == 0) {
            if (hasV4) runCatching { builder.addRoute("0.0.0.0", 0) }
            if (hasV6) runCatching { builder.addRoute("::", 0) }
        }

        val routeExclude = options.optAnyArray("route_exclude_address", "RouteExcludeAddress")
        if (routeExclude != null && routeExclude.length() > 0) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                for (i in 0 until routeExclude.length()) {
                    val (address, prefix) = parsePrefix(routeExclude.opt(i)) ?: continue
                    runCatching {
                        builder.excludeRoute(IpPrefix(InetAddress.getByName(address), prefix))
                    }.onFailure {
                        ProxyLog.log("vpn", "excludeRoute 失败（$address/$prefix）：${it.message}")
                    }
                }
            } else {
                ProxyLog.log("vpn", "系统低于 Android 13，route_exclude_address 已忽略")
            }
        }

        // DNS of TUN-captured apps is hijacked by the core (hijack-dns) and
        // answered through the node; this server address is what apps send
        // their queries to, so it must exist inside the TUN routing.
        builder.addDnsServer("1.1.1.1")

        val include = stringList(options.optAnyArray("include_package", "IncludePackage"))
        val exclude = stringList(options.optAnyArray("exclude_package", "ExcludePackage"))
        if (include.isNotEmpty()) {
            var added = 0
            include.forEach { packageName ->
                try {
                    builder.addAllowedApplication(packageName)
                    added++
                } catch (e: PackageManager.NameNotFoundException) {
                    ProxyLog.log("vpn", "include 应用不存在，已跳过：$packageName")
                }
            }
            ProxyLog.log("vpn", "TUN 仅代理 $added 个勾选应用")
        } else if (exclude.isNotEmpty()) {
            var added = 0
            exclude.forEach { packageName ->
                try {
                    builder.addDisallowedApplication(packageName)
                    added++
                } catch (e: PackageManager.NameNotFoundException) {
                    ProxyLog.log("vpn", "exclude 应用不存在，已跳过：$packageName")
                }
            }
            ProxyLog.log("vpn", "TUN 代理全部应用（排除 $added 个）")
        } else {
            ProxyLog.log("vpn", "TUN 代理全部应用")
        }

        val established = builder.establish()
            ?: throw IllegalStateException(
                "VPN 建立失败：系统拒绝或权限已被收回，请到代理页重新连接并允许 VPN 请求",
            )
        val previous = tunPfd
        tunPfd = established
        runCatching { previous?.close() }
        ProxyLog.log(
            "vpn",
            "TUN 已建立（mtu=${if (mtu > 0) mtu else "默认"}, auto_route=$autoRoute, " +
                "v4=$hasV4, v6=$hasV6, fd=${established.fd}）",
        )
        return established.fd
    }

    // Stage 5.9 (external review #1): the core marshals sing-tun's
    // tun.Options with Go's json.Marshal; depending on the sing-tun
    // version the keys are snake_case tags or bare PascalCase field
    // names (AutoRoute/IncludePackage/...). Reading only snake_case
    // silently dropped auto_route and the per-app filter, so every
    // field is read under both spellings.
    private fun JSONObject.optAnyArray(snake: String, pascal: String): JSONArray? =
        optJSONArray(snake) ?: optJSONArray(pascal)

    private fun JSONObject.optAnyBoolean(snake: String, pascal: String): Boolean =
        if (has(snake)) optBoolean(snake) else optBoolean(pascal)

    private fun JSONObject.optAnyInt(snake: String, pascal: String): Int =
        if (has(snake)) optInt(snake) else optInt(pascal)

    /** "172.19.0.1/30", "::1/126", or {"address": …, "prefix": …} shapes. */
    private fun parsePrefix(value: Any?): Pair<String, Int>? = when (value) {
        is String -> {
            val address = value.substringBefore('/').trim()
            val prefix = value.substringAfter('/', "").trim().toIntOrNull()
                ?: if (address.contains(':')) 128 else 32
            if (address.isEmpty()) null else address to prefix
        }
        is JSONObject -> {
            val address = value.optString("address").trim()
            val prefix = when {
                value.has("prefix") -> value.optInt("prefix")
                value.has("prefix_length") -> value.optInt("prefix_length")
                value.has("bits") -> value.optInt("bits")
                else -> if (address.contains(':')) 128 else 32
            }
            if (address.isEmpty()) null else address to prefix
        }
        else -> null
    }

    private fun stringList(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return (0 until array.length())
            .mapNotNull { array.optString(it).trim().ifBlank { null } }
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "代理 VPN", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "BGlass 代理全局/自定义模式运行状态" },
        )
    }

    private fun startForegroundWithNotification() {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val contentIntent = launchIntent?.let {
            PendingIntent.getActivity(
                this, 0, it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        val notification: Notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("BGlass 代理运行中")
            .setContentText("流量正经代理节点转发，点按打开应用")
            .setSmallIcon(applicationInfo.icon)
            .setOngoing(true)
            .apply { if (contentIntent != null) setContentIntent(contentIntent) }
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val CHANNEL_ID = "proxy_vpn"
        private const val NOTIFICATION_ID = 5201

        @Volatile
        var instance: ProxyVpnService? = null
            private set

        /** Run by the service once it is foreground; consumed on delivery. */
        @Volatile
        var pendingStart: ((ProxyVpnService) -> Unit)? = null

        /** Set by [ProxyEngine]; invoked when the system revokes the VPN. */
        @Volatile
        var onRevoked: (() -> Unit)? = null

        fun start(context: Context, onReady: (ProxyVpnService) -> Unit) {
            pendingStart = onReady
            ProxyLog.log("vpn", "请求启动 VPN 服务")
            ContextCompat.startForegroundService(
                context, Intent(context, ProxyVpnService::class.java),
            )
        }

        fun stop(context: Context) {
            pendingStart = null
            val running = instance
            if (running != null) {
                ProxyLog.log("vpn", "请求停止 VPN 服务")
                running.shutdown()
            }
            runCatching { context.stopService(Intent(context, ProxyVpnService::class.java)) }
        }

        /** True when a running service protected [fd] from the TUN. */
        fun protectFd(fd: Int): Boolean =
            instance?.let { runCatching { it.protect(fd) }.getOrDefault(false) } == true

        /** Core `openTun` callback entry; fails in Chinese without a service. */
        fun openTun(singTunOptionsJson: String, tunPlatformOptionsJson: String): Int {
            val service = instance
                ?: throw IllegalStateException(
                    "VPN 服务未启动，无法建立 TUN：请先授予 VPN 权限并在代理页重新连接",
                )
            return service.openTun(singTunOptionsJson, tunPlatformOptionsJson)
        }
    }
}
