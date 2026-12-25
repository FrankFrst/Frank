package app.frank.vpn

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal enum class Page(val title: String) { Home("首页"), Servers("服务器"), Import("订阅"), Settings("设置") }

internal class FrankModel(app: Application) : AndroidViewModel(app) {
    private val storage = Subscription(app)
    private val prefs = app.getSharedPreferences("appearance", 0)
    private val nodePrefs = app.getSharedPreferences("node_state", 0)
    var reduced by mutableStateOf(prefs.getBoolean("reduce", false))
        private set
    var page by mutableStateOf(Page.Import)
    var profile by mutableStateOf<Profile?>(null)
        private set
    var loading by mutableStateOf(true)
        private set
    var busy by mutableStateOf(false)
        private set
    var testing by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var testMessage by mutableStateOf<String?>(null)
        private set
    var input by mutableStateOf("")
    var search by mutableStateOf("")
    var favoritesOnly by mutableStateOf(false)
    var latencySort by mutableStateOf(false)
    var favorites by mutableStateOf(nodePrefs.getStringSet("favorites", mutableSetOf<String>())?.toSet() ?: emptySet())
        private set
    var measurements by mutableStateOf<Map<String, Long?>>(emptyMap())
        private set
    private var measurementProfile by mutableStateOf<String?>(null)
    private var measurementComplete by mutableStateOf(false)

    init {
        viewModelScope.launch {
            profile = withContext(Dispatchers.IO) { storage.loadOrNull() }
            profile?.let(::restoreMeasurements)
            if (profile != null) page = Page.Home
            loading = false
        }
    }

    fun motion(value: Boolean) {
        reduced = value
        prefs.edit().putBoolean("reduce", value).apply()
    }

    fun save(index: Int? = null, afterSave: (() -> Unit)? = null) {
        if (busy || testing || Connection.status.value.phase != Phase.Idle) return
        val link = input.trim()
        val old = profile
        busy = true
        message = null
        var saved = false
        viewModelScope.launch {
            try {
                profile = withContext(Dispatchers.IO) {
                    if (index == null) storage.importProfile(link) else {
                        checkNotNull(old)
                        storage.select(index)
                        Profile(old.url, old.nodes, index)
                    }
                }
                profile?.takeIf { index == null }?.let(::restoreMeasurements)
                input = ""
                Connection.status.value = Status()
                page = if (index == null) Page.Servers else Page.Home
                if (index != null) testMessage = null
                saved = true
            } catch (e: ImportFailure) {
                message = e.reason
            } catch (_: LinkageError) {
                message = "代理核心无法载入，请检查安装包。"
            } catch (_: Exception) {
                message = "保存失败，请检查订阅与设备存储后重试。"
            } finally {
                busy = false
            }
            if (saved) afterSave?.invoke()
        }
    }

    fun isFavorite(node: Node) = node.id in favorites

    fun toggleFavorite(node: Node) {
        val updated = favorites.toMutableSet().apply {
            if (!add(node.id)) remove(node.id)
        }
        favorites = updated
        nodePrefs.edit().putStringSet("favorites", updated).apply()
    }

    fun hasCurrentMeasurements(target: Profile) = measurementComplete && measurementProfile == target.fingerprint

    fun wasMeasured(target: Profile, node: Node) = hasCurrentMeasurements(target) && measurements.containsKey(node.id)

    fun latency(target: Profile, node: Node) = if (wasMeasured(target, node)) measurements[node.id] else null

    fun allLatestFailed(target: Profile) = hasCurrentMeasurements(target) && target.nodes.none { measurements[it.id] != null }

    fun measureAll() = runMeasurement(null)

    fun quickConnect(connect: () -> Unit) {
        val current = profile ?: return
        if (busy || testing || Connection.status.value.phase != Phase.Idle) return
        if (!hasCurrentMeasurements(current)) {
            runMeasurement(connect)
            return
        }
        val fastest = fastestIndex(current, measurements)
        if (fastest == null) {
            testMessage = "全部节点测速失败，请重试。"
        } else {
            save(fastest, connect)
        }
    }

    private fun runMeasurement(after: (() -> Unit)?) {
        val target = profile ?: return
        if (busy || testing || Connection.status.value.phase != Phase.Idle) return
        testing = true
        testMessage = if (after != null) "尚无测速数据，先测试全部节点…" else null
        viewModelScope.launch {
            var fastest: Int? = null
            try {
                val request = JSONArray().apply {
                    target.nodes.forEach { put(JSONObject().put("id", it.id).put("data", it.data)) }
                }.toString()
                val response = withContext(Dispatchers.IO) {
                    Core.probe(getApplication<Application>().filesDir.absolutePath.encodeToByteArray(), request.encodeToByteArray())
                        ?: error("测速未返回结果")
                }
                val array = JSONArray(response.decodeToString())
                val tested = buildMap<String, Long?> {
                    for (i in 0 until array.length()) {
                        val row = array.getJSONObject(i)
                        val id = row.optString("id")
                        if (id.isNotEmpty()) put(id, row.optLong("delayMs", -1).takeIf { it >= 0 })
                    }
                }
                if (profile?.fingerprint != target.fingerprint) return@launch
                val complete = target.nodes.associate { it.id to tested[it.id] }
                measurements = complete
                measurementProfile = target.fingerprint
                measurementComplete = true
                persistMeasurements(target, complete)
                val available = complete.values.count { it != null }
                testMessage = if (available == 0) "全部节点测速失败，请重试。" else "测速完成 · $available/${target.nodes.size} 个节点可用"
                if (after != null) {
                    fastest = fastestIndex(target, complete)
                    if (fastest == null) testMessage = "全部节点测速失败，请点按“重试测速”。"
                }
            } catch (_: LinkageError) {
                if (profile?.fingerprint == target.fingerprint) failMeasurement(target, "测速核心无法载入，请重试。")
            } catch (_: Exception) {
                if (profile?.fingerprint == target.fingerprint) failMeasurement(target, "测速失败，所有节点暂不可用，请重试。")
            } finally {
                testing = false
            }
            fastest?.let { save(it, after) }
        }
    }

    private fun fastestIndex(target: Profile, values: Map<String, Long?>): Int? = target.nodes.indices
        .mapNotNull { index -> values[target.nodes[index].id]?.let { index to it } }
        .minByOrNull { it.second }?.first

    private fun failMeasurement(target: Profile, text: String) {
        val failed = target.nodes.associate { it.id to null }
        measurements = failed
        measurementProfile = target.fingerprint
        measurementComplete = true
        persistMeasurements(target, failed)
        testMessage = text
    }

    private fun persistMeasurements(target: Profile, values: Map<String, Long?>) {
        val results = JSONObject().apply { values.forEach { (id, delay) -> put(id, delay ?: JSONObject.NULL) } }
        val record = JSONObject().put("profile", target.fingerprint)
            .put("testedAt", System.currentTimeMillis()).put("values", results)
        nodePrefs.edit().putString("latest_measurements", record.toString()).apply()
    }

    private fun restoreMeasurements(target: Profile) {
        measurements = emptyMap()
        measurementProfile = null
        measurementComplete = false
        testMessage = null
        val raw = nodePrefs.getString("latest_measurements", null) ?: return
        val record = runCatching { JSONObject(raw) }.getOrNull() ?: return
        if (record.optString("profile") != target.fingerprint) return
        val values = record.optJSONObject("values") ?: return
        if (!target.nodes.all { values.has(it.id) }) return
        measurements = target.nodes.associate { node ->
            node.id to if (values.isNull(node.id)) null else values.optLong(node.id, -1).takeIf { it >= 0 }
        }
        measurementProfile = target.fingerprint
        measurementComplete = true
        if (measurements.values.all { it == null }) testMessage = "上次测速全部失败，可重试。"
    }
}

class MainActivity : ComponentActivity() {
    private val model by viewModels<FrankModel>()
    private val consent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (Connection.status.value.phase == Phase.Permission) {
            if (it.resultCode == RESULT_OK) Connection.authorized(this)
            else Connection.status.value = Status(error = "未获得 VPN 授权，点按可重新申请。")
        }
    }
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Android permits a foreground VPN even when notifications are hidden.
        prepareTunnel()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent {
            val state by Connection.status.collectAsState()
            FrankTheme(model.reduced) { FrankScreen(model, state, ::toggle) }
        }
    }

    private fun toggle() {
        if (Connection.status.value.phase != Phase.Idle) {
            Connection.cancel()
            return
        }
        if (model.busy || model.testing) return
        if (model.profile == null) {
            model.page = Page.Import
            return
        }
        Connection.status.value = Status(Phase.Permission)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED && !getPreferences(0).getBoolean("asked", false)) {
            getPreferences(0).edit().putBoolean("asked", true).apply()
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else prepareTunnel()
    }

    private fun prepareTunnel() {
        if (Connection.status.value.phase != Phase.Permission) return
        try {
            val intent = VpnService.prepare(this)
            if (intent == null) Connection.authorized(this) else consent.launch(intent)
        } catch (_: Exception) {
            Connection.status.value = Status(error = "系统无法申请 VPN 授权，请检查设备设置。")
        }
    }
}
