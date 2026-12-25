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

internal enum class Page(val title: String) { Home("首页"), Servers("服务器"), Import("订阅"), Settings("设置") }

internal class FrankModel(app: Application) : AndroidViewModel(app) {
    private val storage = Subscription(app)
    private val prefs = app.getSharedPreferences("appearance", 0)
    var reduced by mutableStateOf(prefs.getBoolean("reduce", false))
        private set
    var page by mutableStateOf(Page.Import)
    var profile by mutableStateOf<Profile?>(null)
        private set
    var loading by mutableStateOf(true)
        private set
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var input by mutableStateOf("")

    init {
        viewModelScope.launch {
            profile = withContext(Dispatchers.IO) { storage.loadOrNull() }
            if (profile != null) page = Page.Home
            loading = false
        }
    }

    fun motion(value: Boolean) {
        reduced = value
        prefs.edit().putBoolean("reduce", value).apply()
    }

    fun save(index: Int? = null) {
        if (busy || Connection.status.value.phase != Phase.Idle) return
        val link = input.trim()
        val old = profile
        busy = true
        message = null
        viewModelScope.launch {
            try {
                profile = withContext(Dispatchers.IO) {
                    if (index == null) storage.importProfile(link) else {
                        checkNotNull(old)
                        storage.select(index)
                        Profile(old.url, old.nodes, index)
                    }
                }
                input = ""
                Connection.status.value = Status()
                page = if (index == null) Page.Servers else Page.Home
            } catch (e: ImportFailure) {
                message = e.reason
            } catch (_: LinkageError) {
                message = "代理核心无法载入，请检查安装包。"
            } catch (_: Exception) {
                message = "保存失败，请检查订阅与设备存储后重试。"
            } finally {
                busy = false
            }
        }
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
        if (model.busy) return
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
