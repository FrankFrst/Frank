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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
            val locked = state.phase != Phase.Idle || model.busy || model.testing
            Box(Modifier.weight(1f)) {
                when (model.page) {
                    Page.Home -> Home(model, state, toggle)
                    Page.Servers -> Servers(model, locked, toggle)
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
                NodeRow(node, false, phase == Phase.Idle && !model.busy && !model.testing) { model.page = if (node == null) Page.Import else Page.Servers }
                Spacer(Modifier.height(14.dp))
                GlassButton(action, Modifier.fillMaxWidth(), accent = phase == Phase.Idle, enabled = phase != Phase.Stopping && !model.busy && !model.testing, onClick = toggle)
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
private fun Servers(model: FrankModel, locked: Boolean, connect: () -> Unit) {
    val profile = model.profile
    val collapsed = remember(profile?.fingerprint) { mutableStateMapOf<String, Boolean>() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(22.dp, 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { SectionTitle("服务器") }
        if (profile == null) {
            item { Text("导入订阅后，在这里选择连接节点。", color = Mist) }
            item { GlassButton("前往订阅", Modifier.fillMaxWidth(), true) { model.page = Page.Import } }
        } else {
            val query = model.search.trim()
            val visible = profile.nodes.mapIndexed { index, node -> VisibleNode(index, node) }
                .filter { query.isBlank() || it.node.name.contains(query, ignoreCase = true) }
                .filter { !model.favoritesOnly || model.isFavorite(it.node) }
            val grouped = visible.groupBy { regionFor(it.node.name) }
            val regions = if (model.latencySort) {
                grouped.keys.sortedWith(compareBy<String> { region ->
                    grouped[region].orEmpty().mapNotNull { model.latency(profile, it.node) }.minOrNull() ?: Long.MAX_VALUE
                }.thenBy { it })
            } else grouped.keys.sorted()

            item {
                Text(when {
                    model.testing -> "正在测速 ${profile.nodes.size} 个节点…"
                    locked -> "断开连接后可切换节点"
                    else -> "${visible.size} / ${profile.nodes.size} 个节点 · 点按选择"
                }, color = Mist, fontSize = 14.sp)
            }
            item {
                OutlinedTextField(
                    value = model.search,
                    onValueChange = { model.search = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    placeholder = { Text("搜索节点名称", color = Faint) },
                    leadingIcon = { Icon(Glyph.Search, null, Modifier.size(20.dp), Mist) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Snow, unfocusedTextColor = Snow, cursorColor = Ice,
                        focusedBorderColor = Ice.copy(alpha = .65f), unfocusedBorderColor = Mist.copy(alpha = .32f),
                        focusedLabelColor = Ice, unfocusedLabelColor = Mist,
                    ),
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ServerFilter("全部", !model.favoritesOnly, Modifier.weight(1f)) { model.favoritesOnly = false }
                    ServerFilter("收藏", model.favoritesOnly, Modifier.weight(1f)) { model.favoritesOnly = true }
                }
            }
            item {
                GlassButton(
                    if (model.testing) "正在测速…" else "连接最快节点",
                    Modifier.fillMaxWidth(), accent = true, enabled = !locked,
                ) { model.quickConnect(connect) }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassButton(
                        if (model.testing) "正在测速…" else "手动测速",
                        Modifier.weight(1f), enabled = !locked,
                    ) { model.measureAll() }
                    GlassButton(
                        if (model.latencySort) "延迟排序 · 开" else "延迟排序",
                        Modifier.weight(1f), accent = model.latencySort, enabled = !locked,
                    ) { model.latencySort = !model.latencySort }
                }
            }
            if (model.testing) item { Text("正在逐个检查节点可用性与延迟。", color = Mist, fontSize = 12.sp) }
            model.testMessage?.let { item { Text(it, color = if (model.allLatestFailed(profile)) Mist else Ice, fontSize = 13.sp) } }
            model.message?.let { item { Text(it, color = Ice, fontSize = 13.sp) } }
            if (model.allLatestFailed(profile) && !model.testing) {
                item { GlassButton("重试测速", Modifier.fillMaxWidth(), enabled = !locked) { model.measureAll() } }
            }
            if (visible.isEmpty()) {
                item { Text(if (model.favoritesOnly) "暂无收藏节点，点星标收藏常用节点。" else "没有匹配的节点。", color = Mist, fontSize = 14.sp) }
            }
            regions.forEach { region ->
                val nodes = grouped[region].orEmpty().let { list ->
                    if (model.latencySort) list.sortedWith(
                        compareBy<VisibleNode> { model.latency(profile, it.node) ?: Long.MAX_VALUE }
                            .thenBy { it.node.name.lowercase(Locale.ROOT) },
                    ) else list
                }
                val expanded = collapsed[region] != true
                item(key = "region-$region") {
                    RegionHeader(region, nodes.size, expanded) { collapsed[region] = !expanded }
                }
                if (expanded) {
                    itemsIndexed(nodes, key = { _, entry -> "${entry.node.id}-${entry.index}" }) { _, entry ->
                        ServerNodeRow(
                            entry.node,
                            selected = entry.index == profile.selected,
                            enabled = !locked,
                            measured = model.wasMeasured(profile, entry.node),
                            latency = model.latency(profile, entry.node),
                            favorite = model.isFavorite(entry.node),
                            onFavorite = { model.toggleFavorite(entry.node) },
                        ) { model.save(entry.index) }
                    }
                }
            }
        }
    }
}

private data class VisibleNode(val index: Int, val node: Node)
private data class RegionName(val label: String, val names: List<String>, val codes: List<String>)

private val regions = listOf(
    RegionName("香港", listOf("香港", "hong kong", "🇭🇰"), listOf("HK")),
    RegionName("澳门", listOf("澳门", "澳門", "macau", "macao", "🇲🇴"), listOf("MO")),
    RegionName("台湾", listOf("台湾", "台灣", "taiwan", "🇹🇼"), listOf("TW")),
    RegionName("日本", listOf("日本", "japan", "🇯🇵"), listOf("JP")),
    RegionName("新加坡", listOf("新加坡", "singapore", "🇸🇬"), listOf("SG")),
    RegionName("美国", listOf("美国", "美國", "united states", "america", "🇺🇸"), listOf("US", "USA")),
    RegionName("英国", listOf("英国", "英國", "united kingdom", "britain", "🇬🇧"), listOf("UK", "GB")),
    RegionName("韩国", listOf("韩国", "韓國", "south korea", "🇰🇷"), listOf("KR")),
    RegionName("德国", listOf("德国", "德國", "germany", "🇩🇪"), listOf("DE")),
    RegionName("法国", listOf("法国", "法國", "france", "🇫🇷"), listOf("FR")),
    RegionName("加拿大", listOf("加拿大", "canada", "🇨🇦"), listOf("CA")),
    RegionName("澳大利亚", listOf("澳大利亚", "澳洲", "australia", "🇦🇺"), listOf("AU")),
    RegionName("泰国", listOf("泰国", "泰國", "thailand", "🇹🇭"), listOf("TH")),
    RegionName("越南", listOf("越南", "vietnam", "🇻🇳"), listOf("VN")),
    RegionName("马来西亚", listOf("马来西亚", "馬來西亞", "malaysia", "🇲🇾"), listOf("MY")),
    RegionName("印尼", listOf("印尼", "印度尼西亚", "indonesia", "🇮🇩"), listOf("ID")),
    RegionName("菲律宾", listOf("菲律宾", "菲律賓", "philippines", "🇵🇭"), listOf("PH")),
    RegionName("印度", listOf("印度", "india", "🇮🇳"), listOf("IN")),
    RegionName("荷兰", listOf("荷兰", "荷蘭", "netherlands", "🇳🇱"), listOf("NL")),
    RegionName("土耳其", listOf("土耳其", "turkey", "türkiye", "🇹🇷"), listOf("TR")),
    RegionName("阿联酋", listOf("阿联酋", "阿聯酋", "uae", "🇦🇪"), listOf("AE")),
    RegionName("瑞士", listOf("瑞士", "switzerland", "🇨🇭"), listOf("CH")),
    RegionName("瑞典", listOf("瑞典", "sweden", "🇸🇪"), listOf("SE")),
    RegionName("挪威", listOf("挪威", "norway", "🇳🇴"), listOf("NO")),
    RegionName("芬兰", listOf("芬兰", "芬蘭", "finland", "🇫🇮"), listOf("FI")),
    RegionName("巴西", listOf("巴西", "brazil", "🇧🇷"), listOf("BR")),
    RegionName("阿根廷", listOf("阿根廷", "argentina", "🇦🇷"), listOf("AR")),
    RegionName("俄罗斯", listOf("俄罗斯", "俄羅斯", "russia", "🇷🇺"), listOf("RU")),
)

private fun regionFor(name: String): String {
    val lower = name.lowercase(Locale.ROOT)
    return regions.firstOrNull { region ->
        region.names.any { lower.contains(it.lowercase(Locale.ROOT)) } || region.codes.any { code ->
            Regex("(^|[^A-Za-z])${Regex.escape(code)}([^A-Za-z]|$)", RegexOption.IGNORE_CASE).containsMatchIn(name)
        }
    }?.label ?: "其他地区"
}

@Composable
private fun ServerFilter(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    GlassBox(modifier, RoundedCornerShape(20.dp), tint = if (selected) .18f else .035f) {
        Box(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
            Text(text, color = if (selected) Snow else Mist, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun RegionHeader(region: String, count: Int, expanded: Boolean, onClick: () -> Unit) {
    GlassBox(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp), tint = .035f) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(region, color = Snow, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Spacer(Modifier.weight(1f))
            Text("$count", color = Mist, fontSize = 12.sp)
            Icon(Glyph.Chevron, null, Modifier.padding(start = 8.dp).size(16.dp).rotate(if (expanded) 90f else 0f), Mist)
        }
    }
}

@Composable
private fun ServerNodeRow(
    node: Node,
    selected: Boolean,
    enabled: Boolean,
    measured: Boolean,
    latency: Long?,
    favorite: Boolean,
    onFavorite: () -> Unit,
    onClick: () -> Unit,
) {
    GlassBox(Modifier.fillMaxWidth(), RoundedCornerShape(22.dp), if (selected) .20f else .035f) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).clickable(enabled = enabled, onClick = onClick)
                    .padding(start = 14.dp, top = 15.dp, bottom = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Glyph.Servers, null, Modifier.size(21.dp), Ice)
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(node.name, color = Snow, fontWeight = FontWeight.Medium, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(node.protocol.uppercase(Locale.ROOT), color = Mist, fontSize = 10.sp, lineHeight = 15.sp)
                }
                NodeLatency(measured, latency)
            }
            IconButton(onClick = onFavorite, enabled = enabled, modifier = Modifier.size(43.dp)) {
                Icon(Glyph.Star, if (favorite) "取消收藏" else "收藏", Modifier.size(19.dp), if (favorite) Ice else Mist)
            }
            if (selected) Icon(Glyph.Check, "已选中", Modifier.padding(end = 12.dp).size(19.dp), Ice)
        }
    }
}

@Composable
private fun NodeLatency(measured: Boolean, latency: Long?) {
    val label = when {
        !measured -> "—"
        latency == null -> "失败"
        else -> "$latency ms"
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = if (latency != null) Snow else Mist, fontSize = 10.sp, maxLines = 1)
        Spacer(Modifier.width(5.dp))
        SignalBars(measured, latency)
    }
}

@Composable
private fun SignalBars(measured: Boolean, latency: Long?) {
    val active = if (!measured || latency == null) 0 else when {
        latency < 80 -> 4
        latency < 150 -> 3
        latency < 250 -> 2
        else -> 1
    }
    Canvas(Modifier.size(19.dp, 14.dp)) {
        val barWidth = size.width / 7f
        val gap = size.width / 14f
        for (i in 0..3) {
            val barHeight = size.height * (.30f + i * .20f)
            drawRoundRect(
                color = if (i < active) Ice else Faint.copy(alpha = .5f),
                topLeft = Offset(i * (barWidth + gap), size.height - barHeight),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2),
            )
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
                    model.testing -> "节点测速完成后再导入订阅。"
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
