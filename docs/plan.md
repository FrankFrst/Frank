# Frank — Android VPN 客户端方案

## 1. 目标

做一个名为 Frank 的 Android 原生 VPN 客户端：连接 Kitty Network 的订阅节点（Clash 订阅），支持一键连接、按地区选节点、测速和防泄漏。界面借鉴 Proton VPN 清晰的状态反馈与地图连接动效，但使用 Frank 自己的品牌、图形和配色。自用为主，用 GitHub Actions 云端构建 APK，直接安装到安卓手机。

## 2. 界面设计（效果图见 design/mockups/）

深色底搭配 Frank 的淡紫与青绿色强调色；首页用低对比度世界地图承载连接状态，中心节点光环负责展示连接过程，卡片提供节点与流量信息，底部保留四个标签页。参考 Proton VPN 的地图与脉冲式状态表达，不照搬其商标、素材或界面细节。

| 效果图 | 内容 |
| --- | --- |
| 01 首页 · 未连接 | 中央连接键、状态文案、快速连接卡片（推荐最快节点 + 延迟）、当前出口/协议卡片、订阅状态横幅 |
| 02 首页 · 已连接 | 世界地图与已保护节点脉冲、盾牌勾选状态、连接计时、当前节点卡片（国旗/节点名/出口 IP/时长/流量）、切换节点与断开按钮 |
| 03 服务器列表 | 搜索框、推荐/全部/收藏筛选、快速连接、按国家折叠分组（展开后显示节点、延迟、倍率、收藏星标） |
| 04 设置 | Kill Switch、自动连接、分应用代理、代理协议、DNS 防泄漏、路由模式、订阅自动更新、主题 |
| 05 订阅 | Kitty Network 订阅卡片（有效期、节点数、已用流量进度条）、更新订阅/全部测速、订阅链接（脱敏显示、编辑）、配置列表、导入新订阅 |
| 06 连接动画分镜 | 点按连接 → 地图节点脉冲并建立隧道 → 节点亮起并显示“已保护” |

页面流程：首次启动 → 粘贴 Kitty Network 后台的 Clash 订阅链接 → 拉取并解析节点 → 进入首页；之后日常只用首页一键连接，选节点去服务器页。

连接动效：点按后，连接键淡出，世界地图平滑显现；中心节点的三层光环依次扩散，弧线上的微光流向节点，文案按真实状态切换为“正在连接 / 正在建立加密隧道 / 已保护”。连接成功后光环收敛，节点出现盾牌勾并开始计时；失败则显示原因并允许重试，绝不在隧道尚未建立时提前显示已保护。动效以连接状态机为准，减少动态效果时仍保留明确的文字与图标反馈。

## 3. 技术选型

- 语言与 UI：Kotlin + Jetpack Compose（Material 3）+ Navigation + ViewModel / StateFlow
- 系统版本：最低 Android 8.0（API 26），目标 API 35
- VPN 通道：Android `VpnService` 建立 TUN 网卡，tun fd 交给代理核心，全部流量走核心转发
- 代理核心（关键决策，三选一）：
  1. **mihomo（Clash.Meta）— 推荐**：Go 编写，gomobile 打成 AAR 依赖；原生解析 Clash 订阅（proxies / proxy-groups / rules），支持 VMess、VLESS、Trojan、Shadowsocks、Hysteria2、TUIC；内置换算、延迟测速、TUN 入站。FlClash、ClashMetaForAndroid 都在用，和机场 Clash 订阅最贴合。
  2. sing-box（libbox）：SFA 项目的 Android 集成，协议最新（Hysteria2、TUIC、WireGuard），但 Clash YAML 订阅需要先转换。
  3. Xray-core（v2rayNG 同款）：VLESS/VMess/Trojan 稳，但规则分流与测速要自己补。
  - 结论：核心用一个 `VpnCore` 接口隔离，先接 mihomo，将来可换 sing-box。
- 订阅：用户在 Kitty Network 后台复制 Clash 订阅链接，App 内粘贴导入；定时自动更新（默认 12 小时）；节点按名称解析国家/地区（国旗 + 中英文映射表，如 香港/HK、日本/JP、新加坡/SG）。
- 存储：DataStore + Android Keystore 加密保存订阅链接；本地不记录上网日志。

## 4. 架构

```
app/              Compose 界面、ViewModel、导航（首页 / 服务器 / 订阅 / 设置）
vpn/              VpnService、连接状态机、前台通知、快捷设置磁贴、核心封装
subscription/     订阅拉取与解析（Clash YAML / v2ray 链接）、节点模型、地区识别、测速
data/             设置、加密存储、订阅缓存
core/             Go 源码：mihomo 编译成 AAR（CI 中构建）
```

- 状态机：未连接 → 连接中 → 已连接 → 断开中；处理系统 `onRevoke`（其他 VPN 抢占）、网络切换（Wi-Fi ↔ 蜂窝）、自动重连。
- 连接流程：选节点 → 生成 mihomo 配置（单节点出站 + TUN + DNS）→ 启动核心 → VpnService 建 TUN 并把 fd 交给核心 → 状态回传 UI/通知。
- 延迟测速：调用 mihomo 的延迟接口，对每个节点做 HTTP 探测，结果按颜色分级显示（绿 <80ms、黄 <150ms、灰）。
- 数据流：订阅 YAML → Profile → 节点列表与分组 → 界面；用户选择 → 生成配置 → 核心。

## 5. 功能分期

- **M1 界面骨架**：Compose 导航、深色主题、首页/服务器/订阅/设置四个页面静态版（按效果图还原）
- **M2 订阅**：导入链接、拉取解析、国家分组、搜索筛选、延迟测速、收藏
- **M3 连接**：VpnService + mihomo 核心、连接/断开/切换节点、与真实连接状态同步的地图脉冲动效、前台通知、快捷磁贴、断线重连
- **M4 增强**：Kill Switch（Always-on VPN + 自实现阻断）、分应用代理、不可信 Wi-Fi 自动连接、出口 IP 与流量统计
- **M5 发布**：应用图标与启动页、签名 release APK、GitHub Actions 自动构建与产物上传

## 6. 安全与合规

- 不收集、不上传任何用户数据；订阅链接只保存在本机，可选加密备份。
- 订阅只走 HTTPS 拉取。
- 这是第三方客户端，不是 Kitty Network 官方应用；如公开分发需遵守其条款并注明来源。
- 若上架 Google Play：填写 VPN 政策声明、使用 `VpnService`、提供隐私政策；仅自用则直接安装 APK 即可。

## 7. 构建方式

本机没有命令行，用 GitHub Actions 云端构建：

1. Job A：Go + Android NDK，用 gomobile 编译 mihomo AAR（带缓存，首次较慢）
2. Job B：JDK 17 + Android SDK，Gradle 构建 debug / release APK，上传 artifact
3. 在 Actions 运行页下载 APK 安装到手机

## 8. 风险与注意事项

- Kitty Network 的订阅格式需以真实链接为准（常见为 Clash YAML，也有 base64 通用订阅）；解析器要按真实数据验证。
- 低价机场节点波动大：做好测速、自动重连、失败回退最快节点。
- mihomo AAR 首次编译耗时长，CI 要缓存 Go 模块与 NDK。
- 各家安卓 ROM 后台限制不同：引导用户允许后台运行、关闭电池优化。
- 需要你的订阅链接（或格式样例）才能验证真实节点与协议。

## 9. 待你确认

1. 能否提供 Kitty Network 订阅链接或格式样例，用于验证解析与协议？
2. 只自用 APK，还是也要上架应用商店？
3. 界面以中文为主是否合适？
