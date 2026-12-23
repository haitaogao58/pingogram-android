package dev.kyralabs.pingogram.feature.settings.ui

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

// Stage 7.4 保活引导（BGlass 中文文案按 GlassSettingsSection 先例硬编码，避免与并行改动撞 strings 文件）：
// 「保持连接」默认开启后，划掉后台还能不能活主要看系统电池优化与厂商自启动管理，这里给两行直达入口。

/**
 * 后台保活的两行引导，自包含：忽略电池优化的状态与放行按钮（系统对话框，已放行显示「已放行」），以及
 * 自启动/后台管理入口（厂商自启动页优先，失败兜底应用详情）。从系统设置回来（ON_RESUME）自动刷新状态。
 * 调用方应与「保持连接」开关同条件展示（foss 构建才有 REQUEST_IGNORE_BATTERY_OPTIMIZATIONS 权限）。
 */
@Composable
fun KeepAliveControls() {
    val context = LocalContext.current
    var batteryExempt by remember { mutableStateOf(context.isIgnoringBatteryOptimizations()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    batteryExempt = context.isIgnoringBatteryOptimizations()
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    SettingsGroup(title = "划掉后台保活") {
        item(key = "keep_alive_battery") { shapes ->
            SettingsRow(
                title = "忽略电池优化",
                shapes = shapes,
                supportingContent = {
                    Text(
                        if (batteryExempt) {
                            "已放行，系统不会因省电掐断后台连接"
                        } else {
                            "未放行，划掉后台后可能被系统省电杀掉、收不到消息"
                        },
                    )
                },
                trailingContent = { Text(if (batteryExempt) "已放行" else "去放行") },
                onClick = {
                    if (batteryExempt) context.openBatteryOptimizationSettings() else context.requestBatteryExemption()
                },
            )
        }
        item(key = "keep_alive_autostart") { shapes ->
            SettingsRow(
                title = "自启动与后台管理",
                shapes = shapes,
                supportingContent = {
                    Text("在系统/厂商设置里允许自启动与后台运行，重启和划掉后台后也能自己回来收消息")
                },
                trailingContent = { Text("去设置") },
                onClick = { context.openAutostartSettings() },
            )
        }
    }
}

private fun Context.isIgnoringBatteryOptimizations(): Boolean =
    getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(packageName) == true

/** 系统「忽略电池优化」对话框；个别系统没有该对话框时退到电池优化列表，再退到应用详情，绝不崩。 */
private fun Context.requestBatteryExemption() {
    val request =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.fromParts("package", packageName, null))
    if (!startFirst(request)) openBatteryOptimizationSettings()
}

private fun Context.openBatteryOptimizationSettings() {
    if (!startFirst(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) openAppDetails()
}

private fun Context.openAppDetails() {
    startFirst(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
}

/**
 * 厂商自启动页（按制造商优先），全部打不开时兜底应用详情（一加/OPPO 的应用详情里也有「自启动/耗电管理」）。
 * 组件名是各厂商公开的设置页入口，版本间可能改名，所以逐个 try、失败不崩。
 */
private fun Context.openAutostartSettings() {
    val manufacturer = Build.MANUFACTURER.lowercase()
    val candidates =
        autostartComponents.filter { (makers, _) -> makers.any { manufacturer.contains(it) } } +
            autostartComponents.filter { (makers, _) -> makers.none { manufacturer.contains(it) } }
    for ((_, component) in candidates) {
        if (startFirst(Intent().setComponent(component))) return
    }
    openAppDetails()
}

/** 厂商自启动/后台管理页：制造商关键词 to 组件。 */
private val autostartComponents: List<Pair<List<String>, ComponentName>> =
    listOf(
        // 一加 / OPPO / realme（ColorOS、OxygenOS）
        listOf("oneplus", "oppo", "realme") to
            ComponentName(
                "com.coloros.safecenter",
                "com.coloros.safecenter.permission.startup.StartupAppListActivity",
            ),
        listOf("oneplus", "oppo", "realme") to
            ComponentName(
                "com.oneplus.security",
                "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity",
            ),
        listOf("oneplus", "oppo", "realme") to
            ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
        // 小米 / 红米（MIUI、HyperOS）
        listOf("xiaomi", "redmi", "poco") to
            ComponentName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity",
            ),
        // vivo / iQOO
        listOf("vivo", "iqoo") to
            ComponentName(
                "com.vivo.permissionmanager",
                "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
            ),
        listOf("vivo", "iqoo") to
            ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
        // 华为 / 荣耀
        listOf("huawei", "honor") to
            ComponentName(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            ),
        // 三星（智能管理器电池页）
        listOf("samsung") to
            ComponentName(
                "com.samsung.android.lool",
                "com.samsung.android.sm.ui.battery.BatteryActivity",
            ),
    )

/** 打开 [intent]，成功返回 true；页面不存在或被系统拒绝（SecurityException）返回 false，交给兜底。 */
private fun Context.startFirst(intent: Intent): Boolean =
    try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
