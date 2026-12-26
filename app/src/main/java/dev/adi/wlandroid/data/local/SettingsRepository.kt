package dev.adi.wlandroid.data.local

import android.content.Context
import dev.adi.wlandroid.core.model.AppSettings
import dev.adi.wlandroid.core.model.AppThemeMode
import dev.adi.wlandroid.core.model.SavedWolDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class SettingsRepository(context: Context) {
    private val prefs = context.getSharedPreferences("wlandroid_settings", Context.MODE_PRIVATE)
    private val wolPrefs = context.getSharedPreferences("wlandroid_wol_devices", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun load(): AppSettings {
        val themeName = prefs.getString("theme_mode", AppThemeMode.LIGHT.name)
        val theme = AppThemeMode.entries.firstOrNull { it.name == themeName } ?: AppThemeMode.LIGHT
        return AppSettings(
            themeMode = theme,
            compactDensity = prefs.getBoolean("compact_density", false),
            showCopyToast = prefs.getBoolean("show_copy_toast", true),
            keepScreenOn = prefs.getBoolean("keep_screen_on", false),
            defaultPingHost = prefs.getString("default_ping_host", "1.1.1.1")?.ifBlank { "1.1.1.1" } ?: "1.1.1.1",
            dashboardPingIntervalSec = prefs.getInt("dashboard_ping_interval_sec", 1).coerceIn(1, 5),
            mobileRefreshIntervalSec = prefs.getInt("mobile_refresh_interval_sec", 2).coerceIn(1, 30),
            defaultPingCount = prefs.getInt("default_ping_count", 60).coerceIn(15, 120),
            lookupTracerouteGeo = prefs.getBoolean("lookup_traceroute_geo", true),
            lanConcurrency = prefs.getInt("lan_concurrency", 24).coerceIn(8, 64),
            lanTimeoutMs = prefs.getInt("lan_timeout_ms", 200).coerceIn(100, 800),
            portConcurrency = prefs.getInt("port_concurrency", 48).coerceIn(16, 128),
            portTimeoutMs = prefs.getInt("port_timeout_ms", 350).coerceIn(150, 1500),
            grabPortBanners = prefs.getBoolean("grab_port_banners", true),
            saveLocationEnabled = prefs.getBoolean("save_location_enabled", false),
            saveLocationLanScan = prefs.getBoolean("save_location_lan_scan", true),
            saveLocationPortScan = prefs.getBoolean("save_location_port_scan", true),
            saveLocationTraceroute = prefs.getBoolean("save_location_traceroute", true),
            saveLocationDns = prefs.getBoolean("save_location_dns", true),
            saveLocationWhois = prefs.getBoolean("save_location_whois", true)
        )
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        val raw = transform(_settings.value)
        val updated = raw.copy(
            defaultPingHost = raw.defaultPingHost.trim().ifBlank { "1.1.1.1" },
            dashboardPingIntervalSec = raw.dashboardPingIntervalSec.coerceIn(1, 5),
            mobileRefreshIntervalSec = raw.mobileRefreshIntervalSec.coerceIn(1, 30),
            defaultPingCount = raw.defaultPingCount.coerceIn(15, 120),
            lanConcurrency = raw.lanConcurrency.coerceIn(8, 64),
            lanTimeoutMs = raw.lanTimeoutMs.coerceIn(100, 800),
            portConcurrency = raw.portConcurrency.coerceIn(16, 128),
            portTimeoutMs = raw.portTimeoutMs.coerceIn(150, 1500)
        )
        _settings.value = updated
        saveToPrefs(updated)
    }

    fun resetToDefaults(): AppSettings {
        val defaults = AppSettings()
        _settings.value = defaults
        saveToPrefs(defaults)
        return defaults
    }

    private fun saveToPrefs(updated: AppSettings) {
        prefs.edit()
            .putString("theme_mode", updated.themeMode.name)
            .putBoolean("compact_density", updated.compactDensity)
            .putBoolean("show_copy_toast", updated.showCopyToast)
            .putBoolean("keep_screen_on", updated.keepScreenOn)
            .putString("default_ping_host", updated.defaultPingHost)
            .putInt("dashboard_ping_interval_sec", updated.dashboardPingIntervalSec)
            .putInt("mobile_refresh_interval_sec", updated.mobileRefreshIntervalSec)
            .putInt("default_ping_count", updated.defaultPingCount)
            .putBoolean("lookup_traceroute_geo", updated.lookupTracerouteGeo)
            .putInt("lan_concurrency", updated.lanConcurrency)
            .putInt("lan_timeout_ms", updated.lanTimeoutMs)
            .putInt("port_concurrency", updated.portConcurrency)
            .putInt("port_timeout_ms", updated.portTimeoutMs)
            .putBoolean("grab_port_banners", updated.grabPortBanners)
            .putBoolean("save_location_enabled", updated.saveLocationEnabled)
            .putBoolean("save_location_lan_scan", updated.saveLocationLanScan)
            .putBoolean("save_location_port_scan", updated.saveLocationPortScan)
            .putBoolean("save_location_traceroute", updated.saveLocationTraceroute)
            .putBoolean("save_location_dns", updated.saveLocationDns)
            .putBoolean("save_location_whois", updated.saveLocationWhois)
            .apply()
    }

    fun getSavedWolDevices(): List<SavedWolDevice> {
        val raw = wolPrefs.getString("devices_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val mac = obj.optString("mac").trim().uppercase()
                    if (mac.isBlank()) continue
                    add(
                        SavedWolDevice(
                            mac = mac,
                            label = obj.optString("label").ifBlank { "Saved Device" },
                            broadcastIp = obj.optString("broadcastIp").ifBlank { "255.255.255.255" },
                            port = obj.optInt("port", 9).coerceIn(1, 65535),
                            vendor = obj.optString("vendor").takeIf { it.isNotBlank() && it != "null" },
                            lastSentMs = obj.optLong("lastSentMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun upsertSavedWolDevice(device: SavedWolDevice): List<SavedWolDevice> {
        val normalizedMac = device.mac.trim().uppercase()
        val current = getSavedWolDevices().filterNot { it.mac.equals(normalizedMac, ignoreCase = true) }
        val updated = listOf(device.copy(mac = normalizedMac)) + current
        saveWolList(updated.take(50))
        return getSavedWolDevices()
    }

    fun deleteSavedWolDevice(mac: String): List<SavedWolDevice> {
        val updated = getSavedWolDevices().filterNot { it.mac.equals(mac.trim(), ignoreCase = true) }
        saveWolList(updated)
        return updated
    }

    private fun saveWolList(list: List<SavedWolDevice>) {
        val arr = JSONArray()
        list.forEach { d ->
            arr.put(
                JSONObject().apply {
                    put("mac", d.mac)
                    put("label", d.label)
                    put("broadcastIp", d.broadcastIp)
                    put("port", d.port)
                    put("vendor", d.vendor ?: "")
                    put("lastSentMs", d.lastSentMs)
                }
            )
        }
        wolPrefs.edit().putString("devices_json", arr.toString()).apply()
    }
}
