package app.frank.vpn

import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
internal fun FrankScreen(model: FrankModel, state: Status, toggle: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Backdrop()
        if (model.loading) {
            CircularProgressIndicator(Modifier.align(Alignment.Center), color = Ice)
            return@Box
        }
        Column(Modifier.safeDrawingPadding().imePadding().widthIn(max = 580.dp).fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                FrankMark(32.dp)
                Spacer(Modifier.width(10.dp))
                Text("Frank", color = Snow, fontSize = 23.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.7).sp)
                Spacer(Modifier.weight(1f))
                Text("Kitty Network", color = Mist, fontSize = 12.sp)
            }
            val locked = state.phase != Phase.Idle || model.busy
            Box(Modifier.weight(1f)) {
                when (model.page) {
                    Page.Home -> Home(model, state, toggle)
                    Page.Servers -> Servers(model, locked)
                    Page.Import -> ImportPage(model, locked)
                    Page.Settings -> SettingsPage(model)
                }
            }
            Navigation(model.page) { model.page = it }
        }
    }
}

@Composable
private fun Navigation(selected: Page, select: (Page) -> Unit) {
    val icons = listOf(Glyph.Home, Glyph.Servers, Glyph.Subscription, Glyph.Settings)
    GlassBox(Modifier.padding(horizontal = 20.dp, vertical = 12.dp).fillMaxWidth(), RoundedCornerShape(36.dp), strong = true) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(6.dp)) {
            val width = maxWidth / 4
            val x by animateDpAsState(width * selected.ordinal, tween(if (LocalReduceMotion.current) 0 else 330), label = "lens")
            val lens = Modifier.offset(x = x).width(width).height(58.dp)
            if (Build.VERSION.SDK_INT >= 31) {
                Canvas(lens.blur(15.dp)) { drawCircle(Ice.copy(alpha = .34f), size.height * .44f, center + Offset(0f, size.height * .24f)) }
            }
            Box(lens.glassSurface(RoundedCornerShape(32.dp), .21f))
            Row(Modifier.fillMaxWidth()) {
                Page.entries.forEach { page ->
                    val color = if (page == selected) Ice else Mist
                    Column(Modifier.weight(1f).height(58.dp).clip(RoundedCornerShape(32.dp))
                        .clickable(role = Role.Tab) { select(page) },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Icon(icons[page.ordinal], null, Modifier.size(22.dp), color)
                        Text(page.title, color = color, fontSize = 11.sp, lineHeight = 16.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun Home(model: FrankModel, state: Status, toggle: () -> Unit) {
    val node = model.profile?.current
    val phase = state.phase
    val action = when (phase) {
        Phase.Idle -> when {
            node == null -> "导入订阅"
            state.error != null -> "重新连接"
            else -> "一键连接"
        }
        Phase.Protected -> "断开连接"
        Phase.Stopping -> "正在断开"
        else -> "取消连接"
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val chartHeight = (maxHeight - 264.dp).coerceIn(195.dp, 410.dp)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(bottom = 12.dp),
            verticalArrangement = Arrangement.SpaceEvenly, horizontalAlignment = Alignment.CenterHorizontally) {
            ConnectionMap(node?.name.orEmpty(), phase, action, chartHeight, toggle)
            val title = when (phase) {
                Phase.Idle -> if (state.error == null) "未连接" else "连接失败"
                Phase.Permission -> "等待授权"
                Phase.Starting -> "正在连接"
                Phase.Checking -> "验证连接中"
                Phase.Protected -> "已保护"
                Phase.Stopping -> "正在断开"
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, fontSize = 31.sp, fontWeight = FontWeight.SemiBold, color = Snow)
                Spacer(Modifier.height(5.dp))
                val detail = when (phase) {
                    Phase.Idle -> state.error ?: if (node == null) "先导入 Kitty Network 订阅" else "点按连接，保护网络流量"
                    Phase.Permission -> "请在系统提示中允许 VPN 连接"
                    Phase.Starting -> "正在建立 VPN 隧道"
                    Phase.Checking -> "正在通过所选节点验证 DNS 和网络"
                    Phase.Protected -> elapsed(state.since)
                    Phase.Stopping -> "正在关闭 VPN 隧道"
                }
                Text(detail, Modifier.padding(horizontal = 24.dp), color = if (phase == Phase.Protected) Ice else Mist,
                    fontSize = 14.sp, textAlign = TextAlign.Center, letterSpacing = if (phase == Phase.Protected) 2.sp else 0.sp)
            }
            Spacer(Modifier.height(12.dp))
            Column(Modifier.padding(horizontal = 22.dp)) {
                NodeRow(node, false, phase == Phase.Idle) { model.page = if (node == null) Page.Import else Page.Servers }
                Spacer(Modifier.height(14.dp))
                GlassButton(action, Modifier.fillMaxWidth(), accent = phase == Phase.Idle, enabled = phase != Phase.Stopping && !model.busy, onClick = toggle)
            }
        }
    }
}

@Composable
private fun elapsed(since: Long): String {
    var seconds by remember(since) { mutableLongStateOf((SystemClock.elapsedRealtime() - since) / 1000) }
    LaunchedEffect(since) {
        while (true) {
            delay(1000)
            seconds = (SystemClock.elapsedRealtime() - since) / 1000
        }
    }
    return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
}

@Composable
private fun NodeRow(node: Node?, selected: Boolean, enabled: Boolean, click: () -> Unit) {
    GlassBox(Modifier.fillMaxWidth(), RoundedCornerShape(22.dp), if (selected) .24f else .05f) {
        Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = click).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Glyph.Servers, null, Modifier.size(23.dp), Ice)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(node?.name ?: "尚未选择节点", color = Snow, fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(node?.protocol?.uppercase(Locale.ROOT) ?: "导入 Clash 订阅", color = Mist, fontSize = 11.sp, lineHeight = 18.sp)
            }
            if (selected) Icon(Glyph.Check, "已选中", Modifier.size(22.dp), Ice)
            else if (enabled) Icon(Glyph.Chevron, null, Modifier.size(17.dp), Mist)
        }
    }
}

@Composable
private fun Servers(model: FrankModel, locked: Boolean) {
    val profile = model.profile
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(22.dp, 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { SectionTitle("服务器") }
        if (profile == null) {
            item { Text("导入订阅后，在这里选择连接节点。", color = Mist) }
            item { GlassButton("前往订阅", Modifier.fillMaxWidth(), true) { model.page = Page.Import } }
        } else {
            item { Text(if (locked) "断开连接后可切换节点" else "${profile.nodes.size} 个节点 · 点按选择", color = Mist, fontSize = 14.sp) }
            model.message?.let { item { Text(it, color = Ice) } }
            itemsIndexed(profile.nodes) { index, node ->
                NodeRow(node, index == profile.selected, !locked) { model.save(index) }
            }
        }
    }
}

@Composable
private fun ImportPage(model: FrankModel, locked: Boolean) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        SectionTitle("订阅")
        GlassBox(Modifier.fillMaxWidth(), RoundedCornerShape(30.dp), tint = .15f) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Glyph.Subscription, null, Modifier.size(25.dp), Ice)
                    Text("Kitty Network", Modifier.padding(start = 10.dp), color = Snow, fontWeight = FontWeight.SemiBold, fontSize = 19.sp)
                }
                val profile = model.profile
                Text(when {
                    locked && !model.busy -> "请先断开 VPN，再导入订阅。"
                    profile == null -> "复制 Kitty 后台的 Clash 订阅链接，粘贴到下方即可导入节点。"
                    else -> "已导入 ${profile.nodes.size} 个节点。重新导入将替换本机订阅。"
                }, color = Mist, fontSize = 14.sp, lineHeight = 22.sp)
                OutlinedTextField(value = model.input, onValueChange = { model.input = it },
                    enabled = !locked, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
                    label = { Text("HTTPS 订阅链接") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = PasswordVisualTransformation(),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Snow, unfocusedTextColor = Snow,
                        unfocusedBorderColor = Mist.copy(alpha = .35f), unfocusedLabelColor = Mist))
                GlassButton(if (model.busy) "正在导入…" else "导入订阅", Modifier.fillMaxWidth(), true, !locked && model.input.isNotBlank()) { model.save() }
                model.message?.let { Text(it, color = Ice, fontSize = 14.sp) }
            }
        }
        Text("链接和节点凭据仅加密保存在本机。", color = Mist, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 6.dp))
    }
}

@Composable
private fun SettingsPage(model: FrankModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        SectionTitle("设置")
        GlassBox(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Switch) { model.motion(!model.reduced) }.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 14.dp)) {
                    Text("减少动态效果", color = Snow, fontWeight = FontWeight.Medium)
                    Text("关闭地图缩放和流光波纹", color = Mist, fontSize = 13.sp)
                }
                Switch(checked = model.reduced, onCheckedChange = model::motion, colors = SwitchDefaults.colors(
                    checkedThumbColor = Ink, checkedTrackColor = Ice, uncheckedTrackColor = Color.Transparent, uncheckedThumbColor = Mist, uncheckedBorderColor = Faint))
            }
        }
    }
}
