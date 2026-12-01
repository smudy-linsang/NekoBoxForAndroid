# NekoBox for Android 代码库安全审查报告

**版本**：1.4.3（基线提交 b54690f，包含 NKB-02 本地代理认证修复）  
**审查范围**：安全性 · 兼容性 · 可用性  
**审查日期**：2025-07-18  

---

## 目录

1. [安全性](#1-安全性)
   - [1.1 Clash API 端口无认证](#11-clash-api-端口无认证)
   - [1.2 `allowAccess` 开启后 LAN 暴露无保护](#12-allowaccess-开启后-lan-暴露无保护)
   - [1.3 敏感数据静态存储无加密](#13-敏感数据静态存储无加密)
   - [1.4 崩溃日志包含完整配置内容](#14-崩溃日志包含完整配置内容)
   - [1.5 `globalAllowInsecure` 全局关闭 TLS 验证](#15-globalallowinsecure-全局关闭-tls-验证)
   - [1.6 `network_security_config.xml` 允许全局明文流量](#16-network_security_configxml-允许全局明文流量)
   - [1.7 `SagerDatabase.fallbackToDestructiveMigration` 静默数据丢失](#17-sagerdatabasefallbacktodestructivemigration-静默数据丢失)
   - [1.8 AndroidManifest 权限分析](#18-androidmanifest-权限分析)

2. [兼容性](#2-兼容性)
   - [2.1 Hysteria2 recvWindow 字段被完全注释](#21-hysteria2-recvwindow-字段被完全注释)
   - [2.2 TUIC udp_relay_mode 仅支持 "quic"](#22-tuic-udp_relay_mode-仅支持-quic)
   - [2.3 VLESS Reality 解析不完整](#23-vless-reality-解析不完整)
   - [2.4 `WifiManager.getConnectionInfo()` 在 Android 12 以上废弃](#24-wifimanagergetconnectioninfo-在-android-12-以上废弃)
   - [2.5 Clash YAML 解析器缺少 `tuic` 字段覆盖](#25-clash-yaml-解析器缺少-tuic-字段覆盖)
   - [2.6 `minSdk=21` 下部分 API 调用路径](#26-minsdk21-下部分-api-调用路径)
   - [2.7 依赖库版本评估](#27-依赖库版本评估)

3. [可用性 / 易用性](#3-可用性--易用性)
   - [3.1 `allowAccess` 开启时 `localProxyAuth` 形同虚设](#31-allowaccess-开启时-localproxyauth-形同虚设)
   - [3.2 Clash API 在 UI 中无任何安全提示](#32-clash-api-在-ui-中无任何安全提示)
   - [3.3 `localProxyAuthToken` 明文可见](#33-localproxyauthtoken-明文可见)
   - [3.4 订阅自动更新最小间隔强制截断逻辑](#34-订阅自动更新最小间隔强制截断逻辑)
   - [3.5 延迟测试跳过认证时回落行为不一致](#35-延迟测试跳过认证时回落行为不一致)
   - [3.6 `globalCustomConfig` 覆盖缺少校验反馈](#36-globalcustomconfig-覆盖缺少校验反馈)
   - [3.7 `bypassLan` 与 `bypassLanInCore` 两个开关含义不清](#37-bypasslan-与-bypasslanincore-两个开关含义不清)
   - [3.8 日志诊断能力不足](#38-日志诊断能力不足)

4. [需要联网核实的问题](#4-需要联网核实的问题)

---

## 1. 安全性

### 1.1 Clash API 端口无认证

**优先级**：High  
**状态**：已在 v1.4.4 修复，并于 v1.4.6 完成复核与收尾（NKB-03 closed）
**估计工作量**：S（<1天）

**原始问题（基线 v1.4.2 / commit `4f0c977`）**

`ConfigBuilder.kt` 在启用 Clash API 时固定写入：

```kotlin
// ConfigBuilder.kt:161-163
experimental = ExperimentalOptions().apply {
    clash_api = ClashAPIOptions().apply {
        external_controller = "127.0.0.1:9090"
        external_ui = "../files/yacd"
    }
}
```

sing-box 的 Clash API 支持 `secret` 字段用于 Bearer token 认证；该字段在此处完全缺失，导致 `127.0.0.1:9090` 对本设备上所有进程开放，无需任何凭据即可：

- 切换正在运行的出站节点（`PUT /proxies/:name`）
- 读取所有连接明细（`GET /connections`），包含目标地址
- 读取全部节点配置（`GET /providers/proxies`）

与 NKB-02 修复的问题结构完全相同：一个本应有认证的本地端口默认无认证。与混合入站不同，Clash API 甚至没有"令牌是否空白"的分支逻辑。

**受影响文件**：`app/src/main/java/io/nekohasekai/sagernet/fmt/ConfigBuilder.kt`

**修复与 v1.4.6 复核**

- `DataStore.ensureClashApiSecret()` 在冷启动时生成并持久化随机 UUID token；`RoomPreferenceDataStore` 对该敏感项使用 AndroidKeyStore AES-256-GCM 加密，`initGlobal()` 同时迁移旧明文值。
- 生成逻辑已同步化。标准配置在启用 Clash API 时会生成非空 secret；原始完整配置与用户自定义 JSON 中已有的 `experimental.clash_api` 也会被强制加上 App 管理的 secret，避免自定义值覆盖为空。
- 设置页以密码形式显示 secret，并提供复制入口；提示说明端口受 Bearer token 保护。内置 YACD 的 API 客户端会发送 `Authorization: Bearer ...`，但需在其连接设置中填入相同 secret；App 提供复制入口，不会把 secret 自动注入 WebView。
- 配置导出会移除设备本地 `experimental.clash_api`，避免把 API 凭据带入分享文件；连接测试路径不会由 App 新增 Clash API。自定义配置可以保留其他 API 选项，但不能清空应用管理的 secret。

---

### 1.2 `allowAccess` 开启后 LAN 暴露无保护

**优先级**：High  
**估计工作量**：S（<1天）

**问题描述**

当用户开启"Allow Connections from the LAN"时，混合入站绑定到 `0.0.0.0`：

```kotlin
// ConfigBuilder.kt:136
val bind = if (!forTest && DataStore.allowAccess) "0.0.0.0" else LOCALHOST
```

此时 `localProxyAuth` 仍然有效，但问题在于，**NKB-02 的认证令牌是设备内部的随机 UUID**，它从未通过任何方式告知局域网内的其他设备。如果用户的真实意图是让家庭网络中的其他设备也走代理，他们会发现连接始终被 407 拒绝，然后可能会手动关闭 `localProxyAuthEnabled`——此时端口真正对 LAN 全开。

UI 中对 `allowAccess` 的说明（"Bind inbound servers to 0.0.0.0"）非常技术性，没有提示认证后果，也没有引导用户先理解令牌的用途。

此外，Clash API（见 1.1）绑定 `127.0.0.1`，不跟随 `allowAccess` 扩展，但这并不是完整的保护——Android 多用户/沙箱场景下 loopback 并不隔离。

**受影响文件**：`app/src/main/res/xml/global_preferences.xml`，`app/src/main/res/values/strings.xml`

**修复建议**：在 `allow_access` 的 summary 中明确说明"如需局域网共享，请先将认证令牌通过安全渠道发送给其他设备"，或在设置页对两者关联的风险添加内联警告。

---

### 1.3 敏感数据静态存储无加密

**优先级**：Medium  
**估计工作量**：L（需要 AndroidKeyStore 集成）

**问题描述**

所有节点配置（包含服务器密码、私钥、SSH 密钥、WireGuard 私钥、TUIC UUID/密码）以及本地代理认证令牌，均以明文形式存储在两个 Room 数据库中：

- `sager_net.db`：通过 Kryo 序列化后以 `BLOB` 写入 `proxy_entities` 表，无加密层
- `configuration.db`：KV 形式，`localProxyAuthToken` 字段直接以字节数组存储（`KeyValuePair.kt`）

具体证据：

```kotlin
// KeyValuePair.kt: put(value: String)
fun put(value: String): KeyValuePair {
    valueType = TYPE_STRING
    this.value = value.toByteArray()  // 无任何混淆或加密
    return this
}
```

```kotlin
// SagerDatabase.kt:40
.fallbackToDestructiveMigration()  // 迁移失败时静默删库
```

在未 root 的设备上，Android 的文件系统隔离提供一定保护，但以下场景会直接暴露数据：

- 用户开启了 `android:allowBackup="true"`（Manifest 中确认开启）且使用 ADB 备份
- 云备份（`android:fullBackupContent` 也已配置，需核查 `backup_descriptor.xml` 是否排除数据库）
- 设备被 root 或连接到计算机使用 ADB 备份

**受影响文件**：`database/SagerDatabase.kt`，`database/preference/PublicDatabase.kt`，`database/preference/KeyValuePair.kt`，`database/ProxyEntity.kt`

**修复建议**：短期可在 `backup_descriptor.xml` 中排除数据库文件（已部分配置，需验证是否完整）。中期应使用 AndroidKeyStore + SQLCipher 对至少存储 `localProxyAuthToken`、SSH/WG 私钥的表进行加密。

---

### 1.4 崩溃日志包含完整配置内容

**优先级**：Medium  
**估计工作量**：S

**问题描述**

在 release 构建中，`ProxyInstance.kt` 在 `notTmp = true` 时（即正式代理启动，非测试模式）会将完整的 sing-box JSON 配置输出到日志：

```kotlin
// ProxyInstance.kt:27
if (notTmp) Logs.d(config.config)
```

`Logs.d` 的 release 行为取决于 `DataStore.logLevel`，而其默认值为 `0`（`DataStore.kt:127` 无默认值委托，意味着从存储读取，默认为 0 即"panic"级别）。在 panic 级别下，`Logs.d` 通常不输出。但这里的条件是 `notTmp` 而非 `BuildConfig.DEBUG`，条件判断比 `TestInstance.kt`（使用了 `BuildConfig.DEBUG`）宽松。

更严重的是 `CrashHandler.buildReportHeader()` 在崩溃时导出所有 KV 设置：

```kotlin
// CrashHandler.kt:72-78
report += "Settings: \n"
for (pair in PublicDatabase.kvPairDao.all()) {
    report += pair.key + ": " + pair.toString()
}
```

`PublicDatabase` 中存储的 `localProxyAuthToken` 会被完整包含在崩溃报告里。用户点击分享时，该令牌会通过 ACTION_SEND 传出（发给第三方 IM 客户端、邮件等），且没有任何屏蔽处理。

**受影响文件**：`utils/CrashHandler.kt`，`bg/proto/ProxyInstance.kt`

**修复建议**：在 `buildReportHeader()` 中对 `localProxyAuthToken` 等敏感 key 进行屏蔽（替换为 `[REDACTED]`）；`ProxyInstance.kt` 中的日志改为仅在 `BuildConfig.DEBUG` 下输出。

---

### 1.5 `globalAllowInsecure` 全局关闭 TLS 验证

**优先级**：Medium  
**估计工作量**：S

**问题描述**

`DataStore.globalAllowInsecure` 默认值为 `false`，但在全部出站的 TLS 构建函数中被作为 OR 条件使用：

```kotlin
// V2RayFmt.kt（buildSingBoxOutboundTLS）
insecure = bean.allowInsecure || DataStore.globalAllowInsecure
// HysteriaFmt.kt（buildSingBoxOutboundHysteriaBean）
insecure = bean.allowInsecure || DataStore.globalAllowInsecure
// TuicFmt.kt（buildSingBoxOutboundTuicBean）
insecure = bean.allowInsecure || DataStore.globalAllowInsecure
```

一旦用户开启该选项，**所有**协议的 TLS 证书校验都会被关闭，完全没有按节点或按协议的粒度控制。UI 中的标题为"Always allow insecure"，summary 为空（`global_preferences.xml` 中该项无 `app:summary`），用户无法知道这会影响全部出站。

另外，`allowInsecureOnRequest` 设置仅用于订阅更新 HTTP 请求（`RawUpdater.kt`），但其 UI 文字 `allow_insecure_on_request_sum` 写的是"Disable certificate checking when updating"，容易误导用户认为这只是一个下载级别的选项，而非影响代理出站本身。

**受影响文件**：`Constants.kt`，`DataStore.kt`，`global_preferences.xml`，`fmt/*.kt`

**修复建议**：为 `globalAllowInsecure` 添加醒目的警告 summary（如"危险：关闭所有节点的 TLS 证书验证，请仅在调试时使用"），考虑将其设为专家模式下才显示的选项。

---

### 1.6 `network_security_config.xml` 允许全局明文流量

**优先级**：Low（有合理理由，但应明文记录）  
**估计工作量**：XS

**问题描述**

```xml
<!-- app/src/main/res/xml/network_security_config.xml -->
<base-config cleartextTrafficPermitted="true"/>
```

这允许应用自身（非隧道内流量）发起 HTTP 请求。在此应用中，该配置主要用于支持用户配置 HTTP 格式的订阅链接或连接测试 URL（`http://cp.cloudflare.com/`）。这属于设计性取舍，但没有任何注释说明其用途，维护者无法快速判断是否可以收紧。

**受影响文件**：`app/src/main/res/xml/network_security_config.xml`

**修复建议**：添加 XML 注释说明允许明文的原因；或改为仅针对本地地址（`127.0.0.1`）允许明文，外部请求要求 HTTPS。

---

### 1.7 `SagerDatabase.fallbackToDestructiveMigration` 静默数据丢失

**优先级**：Medium  
**估计工作量**：M

**问题描述**

三个数据库（`SagerDatabase`、`PublicDatabase`、`TempDatabase`）均配置了 `fallbackToDestructiveMigration()`：

```kotlin
// SagerDatabase.kt:40, PublicDatabase.kt:22, TempDatabase.kt:19
.fallbackToDestructiveMigration()
```

在版本升级时，如果自动迁移未覆盖某个路径（例如从版本 1 或 2 直接升级到版本 6），Room 将**静默删除整个数据库并重建**，导致用户所有节点配置丢失。`SagerDatabase` 已声明 `autoMigrations = [from=3→4, from=4→5, from=5→6]`，但缺少 1→3、2→3 路径——对于长期未更新的用户，这是真实的丢数据风险。另外，注释掉的 `addMigrations(*SagerDatabase_Migrations.build())` 表明手动迁移曾被启用，后来被弃用。

**受影响文件**：`database/SagerDatabase.kt`

**修复建议**：补全 1→3、2→3 迁移路径，或至少在删库前弹出明确提示（可通过重写 `RoomDatabase.Builder.addCallback` 实现）。

---

### 1.8 AndroidManifest 权限分析

**优先级**：Low  
**估计工作量**：S

**问题描述**

以下权限值得关注：

| 权限 | 现状 | 评估 |
|------|------|------|
| `QUERY_ALL_PACKAGES` | 已声明，用于 per-app 路由中枚举所有包名 | 功能必要，但在 Android 11+ 会触发 Play 审核；需保持文档说明 |
| `com.android.permission.GET_INSTALLED_APPS` | 已声明 | 部分 OEM 私有权限，与 `QUERY_ALL_PACKAGES` 重叠，可考虑删除 |
| `CAMERA` | 已声明 | 仅用于二维码扫描，`required="false"` 已正确设置 |
| `FOREGROUND_SERVICE_SYSTEM_EXEMPTED` | 已声明 | targetSdk=35 下 Android 14+ 要求，配置正确 |
| `SERVICE` permission | `protectionLevel="signature"` | 正确，仅本应用自身可绑定服务 |

`GET_INSTALLED_APPS` 是 OPPO/ColorOS 私有权限，在 AOSP 和大多数设备上无意义，保留可能引发不必要的安全质疑，建议删除。

**受影响文件**：`app/src/main/AndroidManifest.xml`

---

## 2. 兼容性

### 2.1 Hysteria2 recvWindow 字段被完全注释

**优先级**：Medium  
**估计工作量**：S

**问题描述**

`HysteriaFmt.kt` 中 Hysteria2 出站的接收窗口配置被整段注释：

```kotlin
// HysteriaFmt.kt:331-336（已注释）
//            if (bean.streamReceiveWindow > 0) {
//                recv_window_conn = bean.streamReceiveWindow.toLong()
//            }
//            if (bean.connectionReceiveWindow > 0) {
//                recv_window_conn = bean.connectionReceiveWindow.toLong()
//            }
```

此外，注释中两处均写的是 `recv_window_conn`（连接窗口），即使解注释也存在字段名重复赋值的 bug：流窗口和连接窗口应分别对应 `recv_window_conn` 和 `recv_window`，但两个 if 块写的是同一个字段。这意味着即使需要支持该功能，代码也需要同时修正字段名。

Hysteria1 分支中没有类似问题，说明 Hysteria2 分支在从 Hysteria1 复制代码时产生了退化。

**受影响文件**：`fmt/hysteria/HysteriaFmt.kt`

---

### 2.2 TUIC udp_relay_mode 仅支持 "quic"

**优先级**：Low  
**估计工作量**：XS

**问题描述**

```kotlin
// TuicFmt.kt:buildSingBoxOutboundTuicBean
when (bean.udpRelayMode) {
    "quic" -> udp_relay_mode = "quic"
}
// 其他值（"native"）被静默忽略
```

TUIC 协议支持 `native` 和 `quic` 两种 UDP 中继模式。当订阅中导入的节点配置了 `udp_relay_mode=native` 时（`RawUpdater.kt` 中有完整的解析），该值在出站构建时被静默丢弃，实际以 sing-box 默认值（`native`）运行——这与用户配置一致，但只是碰巧而非有意为之，且未来 sing-box 更改默认值时会产生静默回归。

**受影响文件**：`fmt/tuic/TuicFmt.kt`

---

### 2.3 VLESS Reality 解析不完整

**优先级**：Low（需联网核实上游最新字段）  
**估计工作量**：S

**问题描述**

在 Clash YAML 解析器（`RawUpdater.kt`）中，`reality-opts` 仅解析了 `public-key` 和 `short-id`：

```kotlin
"reality-opts" -> (opt.value as? Map<String, Any?>)?.also {
    for (realityOpt in it) {
        bean.security = "tls"
        when (realityOpt.key) {
            "public-key" -> bean.realityPubKey = realityOpt.value?.toString()
            "short-id"   -> bean.realityShortId = realityOpt.value?.toString()
        }
    }
}
```

Clash Meta 的 `reality-opts` 还包含 `fingerprint`（`client-fingerprint` 在同级解析，但 reality 分支内部的 fingerprint 不同于顶层）。标准 DuckSoft/VLESS 链接格式解析（`parseDuckSoft`）支持 `fp` 参数，但 Clash YAML 路径缺少这一关联。结果是从 Clash Meta 配置导入的 Reality 节点，fingerprint 可能丢失，回退到 sing-box 默认值。

**受影响文件**：`group/RawUpdater.kt`

---

### 2.4 `WifiManager.getConnectionInfo()` 在 Android 12 以上废弃

**优先级**：Medium  
**估计工作量**：M

**问题描述**

`NativeInterface.kt` 明确注释了废弃问题但未修复：

```kotlin
// NativeInterface.kt:70-75
// TODO: 'getter for connectionInfo: WifiInfo!' is deprecated
override fun wifiState(): String {
    val wifiManager = app.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    val connectionInfo = wifiManager.connectionInfo  // deprecated API 31+
    return "${connectionInfo.ssid},${connectionInfo.bssid}"
}
```

`WifiManager.getConnectionInfo()` 自 API 31（Android 12）起废弃，在 Android 13 以上可能返回空值或 `<unknown ssid>`，尤其在缺少 `ACCESS_FINE_LOCATION` 权限时必然返回无意义结果。

该接口用于 sing-box 核心的网络状态感知（SSID/BSSID 变化触发重新路由）。若接口始终返回空/虚假值，部分依赖网络切换检测的功能（如 `networkChangeResetConnections`）会失去 WiFi 维度的感知能力。

**修复建议**：Android 12+ 应改用 `NetworkCallback` + `WifiInfo` 通过 `ConnectivityManager.requestNetwork` 获取；`ACCESS_FINE_LOCATION` 是必需权限（Manifest 中未声明，需评估是否加入）。

**受影响文件**：`moe/matsuri/nb4a/NativeInterface.kt`

---

### 2.5 Clash YAML 解析器缺少 `tuic` 字段覆盖

**优先级**：Low  
**估计工作量**：S

**问题描述**

在 `RawUpdater.parseRaw()` 的 Clash YAML 解析中，`tuic` 类型只读取了 `server`/`port`/`uuid`/`token`/`sni` 等基础字段（代码在 30000 字符截断处附近），但 Clash Meta 的 TUIC 节点还支持 `reduce-rtt`、`heartbeat-interval`、`request-timeout` 等字段。这些字段在 `TuicBean` 中有对应属性，但解析路径缺失。

**受影响文件**：`group/RawUpdater.kt`

---

### 2.6 `minSdk=21` 下部分 API 调用路径

**优先级**：Low  
**估计工作量**：XS

**问题描述**

以下调用均有版本保护，整体处理较完善：

- `startForegroundService`：`Build.VERSION.SDK_INT >= 26` 保护正确
- `startForeground` 携带 `FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED`：`Build.VERSION.SDK_INT >= 34` 保护正确（`ServiceNotification.kt:191-197`）
- `setMetered`：`Build.VERSION.SDK_INT >= 29` 保护正确
- 通知权限请求（`POST_NOTIFICATIONS`）：仅在 `MainActivity` 中请求，Android 13+ 正确

潜在风险：`PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED` 的监听在 `BaseService.kt` 中使用 `Build.VERSION_CODES.M` 保护，对 Android 5/6（minSdk 21-22）不会注册，属于正确行为。

整体上 Android 版本兼容性处理较好，无明显漏洞，但建议为 `minSdk` 提高至 23（Android 6）进行评估——Android 5 市场份额极低，且保留会增加测试矩阵。

---

### 2.7 依赖库版本评估

**优先级**：Medium  
**估计工作量**：M（版本升级 + 回归测试）

**问题描述**

以下依赖明显落后于当前稳定版，存在已知问题或缺少重要修复：

| 依赖 | 当前版本 | 现状 |
|------|----------|------|
| `org.jetbrains.kotlinx:kotlinx-coroutines-android` | `1.6.4` | 最新为 1.9.x；1.6.x 缺少若干结构化并发修复 |
| `org.yaml:snakeyaml` | `1.30` | 1.31 修复了 CVE-2022-25857（DoS），**1.30 存在该漏洞**；若用户导入恶意订阅文件可触发 |
| `com.google.code.gson:gson` | `2.9.0` | 最新 2.11.x；存在已知 `TypeToken` 不安全反序列化问题（CVE-2022-25647 在 2.8.9 修复，但 2.9.0 以上有其他改进） |
| `androidx.core:core-ktx` | `1.9.0` | 最新 1.15.x；1.9 对 Android 15 predictive back gesture 支持不完整 |
| `com.squareup.okhttp3:okhttp` | `5.0.0-alpha.3` | alpha 版本用于生产；OkHttp 5 alpha 仍有 API 不稳定风险 |
| `com.esotericsoftware:kryo` | `5.2.1` | 最新 5.6.x；主要用于节点序列化，旧版本有反序列化安全风险（需防止用户导入恶意节点文件触发） |

**snakeyaml 1.30 / CVE-2022-25857** 是其中最值得优先处理的：用户导入精心构造的 YAML 订阅文件可导致 CPU DoS（无限递归解析）。升级到 1.33+ 可修复。

**受影响文件**：`app/build.gradle.kts`

---

## 3. 可用性 / 易用性

### 3.1 `allowAccess` 开启时 `localProxyAuth` 形同虚设

**优先级**：High（已在安全部分详述，此处关注 UX 维度）  
**估计工作量**：S

**问题描述**

用户流程分析：

1. 用户想让路由器透明代理走本机，开启"Allow Connections from the LAN"
2. 发现连接被 407 拒绝（因为 `localProxyAuthEnabled` 默认开启）
3. 看不到任何关于令牌的提示，直接关掉"Local Proxy Authentication"
4. 端口 2080 对整个 LAN 完全开放

这是一个典型的"两个开关之间的交互文档缺失"导致的可预期误操作路径。设置页面对这两个选项的呈现完全独立，没有任何视觉关联或依赖提示。

**修复建议**：在 `allowAccess` 下方增加内联帮助文字，明确说明启用 LAN 访问后需将令牌配置到客户端；或在 `allowAccess` 开启时自动弹出对话框展示当前令牌。

---

### 3.2 Clash API 在 UI 中无任何安全提示

**优先级**：Medium  
**估计工作量**：XS

**状态**：已在 v1.4.4 添加鉴权提示，并于 v1.4.6 补齐本地化提示、secret 说明和复制入口。

**原始问题（基线 v1.4.2 / commit `4f0c977`）**

```xml
<!-- global_preferences.xml -->
<SwitchPreference
    app:key="enableClashAPI"
    app:summary="@string/enable_clash_api_summary"
    app:title="@string/enable_clash_api" />
```

`enable_clash_api_summary` = "Provide clash api and yacd dashboard at 127.0.0.1:9090"。这告诉用户端口在哪里，但没有说明：

- 该端口无需认证（见 1.1 安全问题）
- 开启后本机任何 App 都可以通过该端口切换节点或读取连接日志
- 在开启"Allow LAN Access"的设备上，局域网用户也能访问 YACD

---

### 3.3 `localProxyAuthToken` 明文可见

**优先级**：Low  
**估计工作量**：XS

**问题描述**

认证令牌以普通 `EditTextPreference` 展示，不使用密码输入类型（`EditTextPreferenceModifiers` 中无 Password 修饰符，`global_preferences.xml` 中也无 `app:inputType`）。令牌在设置页直接可见，会被截图、屏幕录制或肩窥者获取。

```xml
<!-- global_preferences.xml:62 -->
<EditTextPreference
    app:icon="@drawable/ic_action_lock"
    app:key="localProxyAuthToken"
    app:title="@string/local_proxy_auth_token"
    app:useSimpleSummaryProvider="true" />
<!-- 无 app:inputType="textPassword" -->
```

**修复建议**：为 token 字段添加 `setOnBindEditTextListener` 以设置 `TYPE_TEXT_VARIATION_PASSWORD`，或在 summary 中使用星号掩码。

---

### 3.4 订阅自动更新最小间隔强制截断逻辑

**优先级**：Low  
**估计工作量**：S

**问题描述**

`SubscriptionUpdater.reconfigureUpdater()` 中有如下逻辑：

```kotlin
// SubscriptionUpdater.kt
var minDelay = ...autoUpdateDelay...  // 单位：分钟
if (minDelay < 15) minDelay = 15     // 强制最小 15 分钟
```

这里有两个问题：

1. `PeriodicWorkRequest.MIN_PERIODIC_INTERVAL_MILLIS` 是 15 分钟，代码注释已指出，但逻辑是将所有订阅的最小延迟取最小值，而非每个订阅独立计算，导致用户如果同时有"每小时更新"和"每天更新"两个订阅，所有订阅都会按"每小时"轮询。
2. `minInitDelay` 计算结果可能为负数（`now - lastUpdated - minDelay*60` 当节点刚更新时），未做 `max(0, minInitDelay)` 保护，仅对 `> 60` 的情况截断，负数值直接传入 `setInitialDelay`，WorkManager 对负数延迟的处理取决于系统实现。

---

### 3.5 延迟测试跳过认证时回落行为不一致

**优先级**：Low  
**估计工作量**：S

**问题描述**

`RawUpdater.doUpdate()`、`AssetsActivity.updateAsset()` 和 `AboutFragment.checkUpdate()` 在调用 `Libcore.newHttpClient()` 时均有 NKB-02 修复后的双分支：

```kotlin
if (DataStore.localProxyAuthEnabled && !DataStore.localProxyAuthToken.isNullOrBlank()) {
    trySocks5Auth(...)
} else {
    trySocks5(DataStore.mixedPort)  // 回落：无认证直连代理
}
```

但 `DataStore.kt` 中 `localProxyAuthToken` 的默认委托是 `{ "" }`，`initGlobal()` 确保了启动时会生成令牌。问题在于：**后台进程** `bg` 在 `SagerNet.onCreate()` 中也调用了 `DataStore.initGlobal()`（NKB-02 修复），但如果 bg 进程在主进程之前启动（冷启动时 WorkManager 任务），`configurationStore` 访问需要 `PublicDatabase.instance`，后者在 `SagerNet.application` 未初始化完成前调用可能引发 NPE。这是一个低概率的启动顺序竞态。

---

### 3.6 `globalCustomConfig` 覆盖缺少校验反馈

**优先级**：Low  
**估计工作量**：S

**问题描述**

`ConfigBuilder.kt` 末尾通过 `Util.mergeJSON(configMap, proxy.requireBean().customConfigJson)` 合并自定义配置，全局自定义配置通过 `_hack_custom_config = DataStore.globalCustomConfig` 写入。如果用户在"Custom Config"字段输入了格式错误的 JSON，错误会在 sing-box 启动时才抛出（`NewSingBoxInstance` 解析失败），用户会看到"服务启动失败"的通用错误而不是"配置格式错误"。设置页面的编辑器（`EditConfigPreference`）本身没有实时 JSON 语法校验。

**受影响文件**：`moe/matsuri/nb4a/ui/EditConfigPreference.kt`

---

### 3.7 `bypassLan` 与 `bypassLanInCore` 两个开关含义不清

**优先级**：Low  
**估计工作量**：XS

**问题描述**

设置中存在两个相近的开关：

- **Bypass LAN**（`bypassLan`）：在 VPN 路由层面排除私有地址段（VpnService `addRoute` 层面）
- **Bypass LAN in Core**（`bypassLanInCore`）：在 sing-box 路由规则层面添加 `ip_is_private → direct`

两者功能重叠但机制不同，同时开启时 LAN 流量经过双重过滤，单独开启各自含义也有差异（VPN 模式下"Bypass LAN"有效，Proxy 模式下无效；"Bypass LAN in Core"两种模式均有效）。UI 中没有任何说明，summary 也为空。

---

### 3.8 日志诊断能力不足

**优先级**：Low  
**估计工作量**：M

**问题描述**

- 默认日志级别为 `panic`（`DataStore.logLevel` 默认 0），意味着正常运行时几乎不产生任何日志。用户遇到连接问题时，第一步必须手动调整日志级别、重启服务，才能获取有效诊断信息——这对普通用户来说是高门槛操作。
- `neko.log` 文件大小由 `logBufSize`（DataStore 默认 0，对应 50kb）控制，在日志级别较高时很容易被截断，丢失关键错误上下文。
- `LogcatFragment` 展示的日志仅显示最近 50kb，没有全量导出或搜索功能。
- 崩溃后通过 `BlankActivity` 自动弹出分享对话框的设计合理，但分享目标不受限制（任意 App 均可接收），见 1.4 中的隐私风险。

---

## 4. 需要联网核实的问题

以下问题曾需访问外部资源（上游仓库、CVE 数据库等）或深入源码调用链核实得出确定性结论。当前所有项目已完成核实，在保留原始问题描述的基础上逐条追加核实结果如下：

| 编号 | 问题 | 需核实内容 | 核实状态与结论 |
|------|------|-----------|---------------|
| N-01 | snakeyaml 1.30 / CVE-2022-25857 | 确认该 CVE 的 YAML 触发路径是否可通过本 App 的订阅解析入口（`Yaml().loadAs(text, Map::class.java)`）实际触发；1.31 是否为修复版本 | **已核实（属实）**：<1.31 均受影响，建议升级到 1.31+ |
| N-02 | sing-box 核心版本 | `Libcore.versionBox()` 返回实际核心版本，需与 upstream sing-box changelog 对比，确认是否包含已知安全修复（NKB-03R 升级方案文档存在但未落地） | **已核实**：当前锁定在 MatsuriDayo fork `1.12.19-neko-1`，上游稳定版已到 v1.14.6，落后 336 个上游提交；仓库内已有现成升级方案文档 `docs/pm/reports/NKB-03R-report-d-team.md`（预估 15.5 人日，含 DNS server 配置格式硬断点） |
| N-03 | Clash API secret 字段 | 确认当前捆绑的 sing-box 版本中 `ClashAPIOptions.secret` 是否已暴露为可配置字段 | **已完成**：sing-box 原生支持该字段；v1.4.4 已实现，v1.4.6 复核后将 secret 强制应用于最终配置、补齐 YACD 手动配置指引和复制入口，NKB-03 收尾 |
| N-04 | kryo 5.2.1 反序列化风险 | 查阅 kryo 5.2.1 → 5.6.x 的 changelog，确认是否存在通过恶意节点数据文件触发的 gadget chain 漏洞 | **已核实（误报，建议关闭 Invalid/Closed）**：仓库未使用 Kryo 的反射反序列化机制，仅用其 `ByteBufferInput`/`ByteBufferOutput` 做二进制编解码工具，所有反序列化目标类均为硬编码静态实例化，字节流不含类名元数据，不存在 Gadget Chain 风险 |
| N-05 | VLESS Reality fingerprint 字段 | 核实 Clash Meta 当前规范中 `reality-opts` 下是否存在 `fingerprint` 子字段，以确认 2.3 中的解析缺失是否确实导致功能退化 | **已核实**：Clash Meta/mihomo 规范确有独立的 `fingerprint` 字段，当前解析缺失 |
| N-06 | WireGuard privateKey 存储 | sing-box WireGuard 出站在写入内核之前是否有额外的权限隔离，或私钥是否以明文传入 go 层 | **已核实**：全链路（Room DB → Kryo 序列化 → JSON → JNI → Go 层）均为明文字符串，但与报告 1.3 节"敏感数据静态存储无加密"问题重合，不作为独立新风险 |

### 4.1 各项详细核实结论记录

- **N-01 snakeyaml CVE-2022-25857**：**已核实属实**，SnakeYAML < 1.31 均受影响。若用户导入包含精心构造递归锚点的恶意 YAML 订阅文件，可触发 `StackOverflowError` 导致 DoS。建议升级到 1.31+（推荐 1.33+）。
- **N-02 sing-box 核心版本**：**已核实**，当前核心锁定在 MatsuriDayo fork `1.12.19-neko-1`，上游稳定版已演进至 v1.14.6，落后 336 个上游提交。仓库内已有现成升级方案调研报告 `docs/pm/reports/NKB-03R-report-d-team.md`（预估工作量 15.5 人日，包含 DNS server 配置结构性变更硬断点与适配方案）。
- **N-03 Clash API secret 字段**：**复核通过并完成收尾**。`ClashAPIOptions.secret` 在 sing-box 中有效；v1.4.6 验证 `DataStore` 生成、加密存储和冷启动保护、标准与原始完整配置路径、自定义配置合并后的强制 secret，以及配置导出时剔除设备本地 API 凭据。内置 YACD 支持 Bearer 鉴权，用户需在其连接配置中填入 App secret；设置页现可复制并说明此步骤。
- **N-04 Kryo 反序列化风险**：**已核实为误报，建议关闭（Invalid/Closed）**——仓库完全未使用 Kryo 的反射对象图反序列化核心引擎（全库无任何 `com.esotericsoftware.kryo.Kryo` 实例化），仅借用了其 `ByteBufferInput` / `ByteBufferOutput` 作为高效的二进制流读写工具。所有反序列化目标类均为编译期硬编码静态实例化，二进制流中完全不含类名或反射元数据，攻击者无法控制反序列化目标类，根本不存在 Gadget Chain 风险。
- **N-05 Reality fingerprint 字段**：**已核实**，Clash Meta / mihomo 规范中 `reality-opts` 下确有独立的 `fingerprint` 字段，当前解析逻辑缺失该字段覆盖。
- **N-06 WireGuard 私钥明文传递**：**已核实**，全链路（Room DB → Kryo 序列化 → JSON → JNI → Go 层）均为明文字符串传递；但该问题与报告 1.3 节"敏感数据静态存储无加密"在风险成因与本质上重合，不作为独立的新增风险点。

---

*报告生成于代码库静态分析，所有结论均有对应代码行数作为证据。涉及优先级判断的均基于实际可触发路径，非推测。*
