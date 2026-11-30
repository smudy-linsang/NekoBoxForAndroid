# NKB-03R：sing-box 核心升级 1.12.19-neko-1 → 上游 v1.14.6 方案（设计团队）

- 任务单：NKB-03R（只出方案，不动代码）
- 仓库：`smudy-linsang/NekoBoxForAndroid`，main，基线 HEAD `4f0c977`（上游 1.4.2，536 文件）
- 执行：DSMan（D-team lead）
- 日期：2026-11-30
- 结论：**可行，但不能只改 pin**。核心升级本身是机械工作；主要工程量在 `libcore` 对 1.14 API 的适配，以及 App 配置生成器从 1.12 旧 schema 迁到 1.14 新 schema（DNS 旧格式在 1.14 已被硬移除）。

## 0. 摘要（先看这四条）

1. **新 pin 不存在现成的**：MatsuriDayo/sing-box 的 `1.14.x` 分支头是 `1.14.0-neko-1`（`0bd0381`），落后上游 v1.14.6 **336 个提交**，不能直接用。建议以 v1.14.6 为底，重放 6 个 neko 补丁，自建 `1.14.6-neko-1` 并 pin 其 SHA（实测 6 个补丁里只有 2 个冲突，且都是小冲突）。
2. **Go 不是 1.25，是 1.26**：v1.14.6 的 `go.mod` 写的是 `go 1.26.0`；CI 现在的 `go-version: ^1.25` 必须改。
3. **`gomobile` 要换**：MatsuriDayo/gomobile `master2`（2025-08-30，`go 1.24.0`）在 Go 1.26 下风险高；上游已自带 `github.com/sagernet/gomobile v0.1.12`，建议直接切过去。
4. **App 侧有硬断点**：`ConfigBuilder.kt` 仍生成 1.12 旧 DNS 格式（`address: "..."`）、旧 inbound `sniff/domain_strategy`、TUN `inet4_address/inet6_address`、`independent_cache`。其中 **旧 DNS 格式在 1.14.6 源码里已明确报错**（`legacyDNSServerRemovedMessage`），必须改，不是可选项。

## 1. 现状基线（HEAD 4f0c977）

| 项 | 当前值 | 位置 |
|---|---|---|
| 版本 | `1.4.2`，`pre-1.4.2-20260202-1`，versionCode 46 | `nb4a.properties` |
| sing-box pin | `aed32ee3066cdbc7d471e3e0415c5134088962df`（1.12.19-neko-1，fork `1.12.x` 头） | `buildScript/lib/core/get_source_env.sh` |
| libneko pin | `1c47a3af71990a7b2192e03292b4d246c308ef0b`（2024-07-02） | 同上 |
| Go | `go 1.23.1` / `toolchain go1.23.6` | `libcore/go.mod` |
| 关键依赖 | sing-tun `v0.7.10`、sing `v0.7.18`、quic-go `v0.52.0-sing-box-mod.3`、gvisor `2025-03-25`、utls `v1.8.4`、smux `1.5.50-sing-box-mod.1` | `libcore/go.mod` |
| gomobile | 克隆 MatsuriDayo/gomobile `master2`（2025-08-30，`go 1.24.0`），装 `gomobile-matsuri`/`gobind-matsuri` | `libcore/init.sh` |
| Android | minSdk 21 / targetSdk 35 / compileSdk 35 / buildTools 35.0.1；AGP 8.8.1、Kotlin 2.0.21、Gradle 8.10.2 | `buildSrc/.../Helpers.kt`、`buildSrc/build.gradle.kts` |
| NDK | `25.0.8775105`，clang `-android21` | `buildScript/init/env_ndk.sh`、`env.sh` |
| snakeyaml | `1.30`（有 CVE） | `app/build.gradle.kts` |
| libcore 用到的 libneko 包 | `protect_server`、`speedtest`、`neko_common`、`neko_log`（+ `syscallw` 传递依赖） | `box.go`、`nb4a.go`、`platform_box.go` |

## 2. 上游 v1.14.6 的事实（已核对源码/发布说明）

- tag：`v1.14.6` = `a713aee3058f97f3facc98e85244a3e73c82dca1`（2026-11-28）。
- `go.mod`：`go 1.26.0`。
- 依赖（与本次相关的）：

| 依赖 | v1.14.6 | 当前 |
|---|---|---|
| sing-tun | `v0.9.7-0.20261126024553-adc31e26d330` | `v0.7.10` |
| sing | `v0.9.7-0.20261127131305-db09250ecaed` | `v0.7.18` |
| quic-go | `v0.61.0-sing-box-mod.15` | `v0.52.0-sing-box-mod.3` |
| gVisor | `v0.0.0-20260727.0-sing-box-mod.1` | `2025-03-25` |
| uTLS | `v1.9.0-alpha.1`（metacubex） | `v1.8.4` |
| smux | `v1.5.50-sing-box-mod.1` | 同 |
| gomobile | `github.com/sagernet/gomobile v0.1.12` | MatsuriDayo fork |

- 1.13.0 起明确：**Drop support for go1.23**、**Drop support for Android 5.0**（即 minSdk 21 不可用）。
- 1.14.0 起明确：**Drop support for go1.24**、quic-go → v0.61.0、gVisor → 20260727.0、uTLS → v1.8.7（v1.14.6 已到 1.9.0-alpha.1）。
- 已移除（会对本项目产生实际影响的）：
  - **旧 DNS server 格式**：1.14.0 移除，源码里 `legacyDNSServerRemovedMessage` 直接报错；旧 fakeip 选项同样移除。
  - 旧 inbound 字段（`sniff`/`sniff_override_destination`/`sniff_timeout`/`domain_strategy`）：1.13.0 标记移除；1.14.6 结构体里仍保留（`schema:"omit"`），但文档口径是已移除，必须按新 schema 改。
  - 旧 special outbound（`block`/`dns`）：`block` 仍注册（`C.TypeBlock`），可继续用；`dns` outbound 的替代是 `hijack-dns` 规则动作。
  - 1.14.0 新弃用（1.16.0 才移除，可缓）：`download_detour`（改 `http_client`）、隐式默认 HTTP client、TLS 内联 ACME、DNS rule `strategy`、`rule_set_ip_cidr_accept_empty`、`independent_cache`、`store_rdrc`、DNS 旧地址过滤字段。

## 3. 关键决策

### 3.1 新 pin：自建 `1.14.6-neko-1`（推荐）

现成选项都不行：
- fork `1.14.x` 头 `0bd0381`（`1.14.0-neko-1`）与 v1.14.6 的 merge-base 是 `0b89958`，相差 **336 个上游提交**；
- fork 无 1.14.6 之后的 tag/branch；
- 直接用上游 v1.14.6 会丢掉 6 个 neko 补丁（见下）。

做法（预计 0.5 人日）：
1. 以 `v1.14.6`（`a713aee`）为底建分支 `1.14.6-neko`。
2. 依序 cherry-pick 6 个 neko 提交：
   - `ebd2d8b` fix needCacheFile
   - `7f68cf3` add boxapi
   - `e53ae10` outbound/vless: disable flow when mux is enable
   - `8af900d` nekoutils: add selector callback
   - `245a2c8` nekoutils: add geoip geosite
   - `7c7e1aa` dialer: add DoNotSelectInterface
3. 实测冲突只有 2 处，均为小冲突：
   - `8af900d` → `test/go.mod`、`test/go.sum`（测试模块依赖，取上游为主、补 neko 依赖即可）
   - `7c7e1aa` → `common/dialer/default.go`（字段合并）
4. 把 `constant/version.go` 改为 `1.14.6-neko-1`，打 tag，pin 生成的 commit SHA。
5. 仓库位置建议：`smudy-linsang/sing-box` 的 `1.14.6-neko` 分支（与 App 仓库同账号，便于 CI 拉取），不要依赖 MatsuriDayo 的时间表。

备选：
- **B（等上游）**：等 MatsuriDayo 出 `1.14.6-neko-*`，当前看不到，不排期。
- **C（去 neko 补丁）**：直接用 v1.14.6，把 `boxapi` 换成上游 `experimental/v2rayapi`、`nekoutils` 的 geosite/selector 回调改用上游接口。改动更大（`box.go`、`geoip.go`、`geosite.go`、`nb4a.go`），建议作为 1.14 稳定后的后续清理，不放进本次升级。

### 3.2 Go：1.26（不是 1.25）

- `libcore/go.mod`：`go 1.26.0`，去掉 `toolchain go1.23.6`（或写 `toolchain go1.26.x`）。
- CI：`.github/workflows/preview.yml`、`release.yml` 的 `go-version: ^1.25` → `^1.26` 或固定 `1.26.x`（建议固定小版本，避免 CI 漂移）。
- 本机/构建脚本同步到 1.26.x。
- 注意 v1.14.x 分支后续提交已到 Go 1.26.11 / 1.27.4 的讨论，pin 到 v1.14.6 时以 `go 1.26.0` 为下限即可。

### 3.3 gomobile：切 `sagernet/gomobile`

- 弃 `MatsuriDayo/gomobile master2`（2025-08-30，`go 1.24.0`；Go 1.23 的 `go/types` alias 兼容注释还在，1.26 下 bind 生成器风险高）。
- 改 `libcore/init.sh`：`go install github.com/sagernet/gomobile/cmd/gomobile@v0.1.12`、`.../cmd/gobind@v0.1.12`（或 v0.1.13），重命名为 `gomobile-matsuri`/`gobind-matsuri` 以保持 `build.sh` 不变，或直接改 `build.sh` 用新名字。
- 上游 v1.14.6 `go.mod` 本身依赖 `sagernet/gomobile v0.1.12`，等于已被上游验证。
- 验证点：`gomobile bind -androidapi 24` 四 ABI 全过。

### 3.4 libneko：保留 pin（失败再 vendor）

- 该 pin 的 `go.mod` 只有 `go 1.19`、零第三方依赖；用到的 4 个包 + `syscallw` 合计约 6 个文件，纯标准库。
- 保留 `1c47a3a` 风险低；若 Go 1.26 编译报错，把 `protect_server`、`speedtest`、`neko_common`、`neko_log`、`syscallw` 收进 `libcore/third_party/libneko`（预计 0.5 人日），同时去掉 replace。

### 3.5 libcore API 迁移（1.12 → 1.14）

已确认的断点：
- `common/conntrack` 包在 1.14.6 **已不存在**；1.14 改为 `common/trafficcontrol` 管理器，`Box.Close()` 内部处理。`libcore/box.go:63` 的 `conntrack.Close()` 应删除（或改走 `Box.Close()`），预计 0.5 小时。
- `experimental/libbox/platform` 子包**已不存在**，改为 `experimental/libbox` 包内的 `platform.go`。`libcore/platform_box.go` 的 `platform.Interface`/`platform.Notification` 要改成 `libbox.PlatformInterface`/`libbox.Notification`，并补 1.14 新增接口方法（`StartNeighborMonitor`、`RegisterMyInterface`、`OpenShellSession` 等；若不实现，需要提供 stub 返回未支持）。
- DNS 传输层：`dns/transport/*` 包仍在，但 1.12 的 DNS 重构在 1.14 收尾；`dns_box.go`/`dns_android.go` 需要按新 `dns.Transport` 接口核对（预计 1–2 人日）。
- `sing-tun` 0.7.10 → 0.9.7：TUN 平台接口有变更，`platform_box.go` 的 `OpenTun`/`StartDefaultInterfaceMonitor` 需核对（1 人日）。
- `boxapi` 保留（neko 补丁）；上游 1.14.6 已有 `experimental/v2rayapi`，可作为后续替换项，不阻塞本次。
- `nekoutils`（neko 补丁）：`geoip.go`/`geosite.go`/`nb4a.go` 的回调接口按补丁重放后核对即可，预计 0.5 人日。

### 3.6 App 配置生成器迁移（硬断点，最大工作量）

`ConfigBuilder.kt` 生成的配置需要按 1.14 schema 改：

| 现状（行号） | 1.14 状态 | 迁移 |
|---|---|---|
| `dns.servers[].address`（645–717） | **已移除**，会直接报错 | 改新格式：`{type: "local"/"udp"/"tls"/"https"/"fakeip", tag, server, server_port}`；`rcode://success` 改 `predefined` 或 `reject` 动作；`fakeip` 改新 fakeip 配置 |
| `dns.independent_cache = true`（180） | 1.14 弃用（1.16 移除） | 改新缓存选项 `cache_capacity` / `optimistic` 等，或先保留并观察告警 |
| inbound `sniff`/`sniff_override_destination`（210–211、233–234） | 1.13 起移除 | 改为 `route.rules` 的 `action: "sniff"`（`sniffer` 列表 + `timeout`），`override_destination` 由路由选项处理 |
| inbound `domain_strategy`（209、232） | 1.13 起移除 | 改为出站/拨号字段 `domain_strategy`（`option/outbound.go` 仍有），或 DNS `strategy` |
| TUN `inet4_address`/`inet6_address`（214–223） | 1.14 仍保留但 `schema:"omit"`（弃用） | 合并为 `address: ["172.19.0.1/30", "fdfe:dcba:9876::1/126"]` |
| direct inbound `override_address`/`override_port`（436–437） | 1.14 仍保留（`schema:"omit"`，弃用） | 可先保留；建议后续改 `route-options` 动作的 `override_address/override_port` |
| `block` outbound（TAG_BLOCK） | 仍注册可用 | 不改 |
| `dns` outbound（690 附近） | 1.13 起移除 | 改 `action: "hijack-dns"` 规则 |
| `external_ui_download_detour` | 1.14 弃用（1.16 移除） | 改 `http_client`（可缓） |

另外：
- `SingBoxOptions.java` 需要补新 schema 的类（DNS server 对象、rule action），删/停用旧字段（243–257）。
- `RawUpdater.kt:774` 仍按 `ty == "dns" || ty == "block"` 识别旧 outbound；导入旧配置时要能转换为新规则动作，或明确报错提示。

### 3.7 Android 构建链

- **minSdk 21 → 24**（1.13 已放弃 Android 5.0，1.14 不可用）。
- **targetSdk / compileSdk 35 → 36**；buildTools 36.x。
- AGP 8.8.1 → **8.9+**（compileSdk 36 要求），Gradle 8.10.2 → **8.11+**；Kotlin 2.0.21 可保留（如需 AGP 新要求再升 2.1.x）。
- NDK：`25.0.8775105` 偏旧，建议 **r27+**（Go 1.26 的 Android 构建链要求需在 NKB-01 环境实测确认）；`env.sh` 的 clang 前缀 `-android21` → `-android24`。
- Go 构建 tag 去掉 `with_conntrack`（1.14 已无该 tag；留着只是无效 tag，无副作用，但建议清理）。
- `gomobile bind -androidapi 21` → `-androidapi 24`。

### 3.8 snakeyaml 1.30 → 2.x

- 只有 `RawUpdater.kt` 用：`Yaml().apply { addTypeDescription(TypeDescription(...)) }.loadAs(text, Map::class.java)`。
- 2.x 下 `Yaml()` 默认构造仍可用，但建议显式 `Yaml(SafeConstructor(LoaderOptions()))` 并保留 `TypeDescription`；`loadAs` 不变。
- 风险：2.x 对重复 key/别名处理更严，Clash 订阅里少量不规范 YAML 可能开始报错；导入路径要加兜底提示。
- 该版本修复 CVE，建议与本次一起做（0.5 人日）。

## 4. 改动文件清单

| # | 文件 | 改动 | 类型 |
|---|---|---|---|
| 1 | `buildScript/lib/core/get_source_env.sh` | `COMMIT_SING_BOX` 改为新 pin（自建 `1.14.6-neko-1` SHA）；`COMMIT_LIBNEKO` 不变 | 配置 |
| 2 | `libcore/go.mod` / `go.sum` | `go 1.26.0`；新依赖矩阵；`toolchain` 更新 | 依赖 |
| 3 | `libcore/init.sh` | gomobile/gobind 换 `sagernet/gomobile v0.1.12`；`androidapi 24` | 构建 |
| 4 | `libcore/build.sh` | `-androidapi 24`；去掉 `with_conntrack` | 构建 |
| 5 | `libcore/box.go` | 删 `conntrack.Close()`；按 1.14 `Box` API 适配 | 代码 |
| 6 | `libcore/platform_box.go` | `platform.*` → `libbox.*`；补 1.14 新增接口 | 代码 |
| 7 | `libcore/dns_box.go`、`dns_android.go` | DNS transport 新接口 | 代码 |
| 8 | `libcore/geoip.go`、`geosite.go`、`nb4a.go` | 按重放后的 `nekoutils` 接口核对 | 代码 |
| 9 | `buildScript/init/env.sh`、`env_ndk.sh` | clang `-android24`；NDK r27+ | 构建 |
| 10 | `buildSrc/src/main/kotlin/Helpers.kt` | minSdk 24、targetSdk/compileSdk 36、buildTools | 构建 |
| 11 | `buildSrc/build.gradle.kts`、`gradle/wrapper/gradle-wrapper.properties` | AGP 8.9+、Gradle 8.11+ | 构建 |
| 12 | `app/build.gradle.kts` | `snakeyaml` 1.30 → 2.x | 依赖 |
| 13 | `app/.../fmt/ConfigBuilder.kt` | DNS 新格式、sniff 动作、domain_strategy、TUN address、independent_cache、dns outbound | 代码（主要） |
| 14 | `app/.../fmt/SingBoxOptions.java` | 新 schema 类/字段，停用旧字段 | 代码 |
| 15 | `app/.../group/RawUpdater.kt` | snakeyaml 2.x API；旧 outbound 识别/转换 | 代码 |
| 16 | `.github/workflows/preview.yml`、`release.yml` | `go-version: ^1.26`；NDK/API 24 | CI |
| 17 | `nb4a.properties` | 版本号/versionCode 递增（实施阶段） | 发布 |

> 本次方案未改仓库任何文件；`git status` 保持干净。

## 5. 风险点

| 风险 | 概率 | 影响 | 缓解 |
|---|---|---|---|
| DNS 旧格式迁移遗漏，运行时直接报错 | 高 | App 无法启动核心 | 先改 DNS，再做全量配置 golden test；用真实订阅回归 |
| 自建 neko pin 的补丁语义漂移（1.14 上游改动撞车） | 中 | 行为差异（selector 回调、geoip/geosite） | 重放后逐补丁 review + 现网配置回归；2 处冲突人工确认 |
| gomobile + Go 1.26 + NDK 组合 | 中 | bind 失败，构建红 | 先跑 NKB-01 最小样例；备选回退 sagernet/gomobile v0.1.13 或固定 Go 1.26.x 小版本 |
| libbox 平台接口新增方法多，Android 实现不全 | 中 | 编译不过/TUN 启动失败 | 先做 stub（返回未支持），再逐项实现 |
| targetSdk 36 行为变更（权限、前台服务、边到边） | 中 | 上架/运行异常 | 单独回归清单，必要时分两次发布（先 35 后 36） |
| minSdk 24 丢 Android 5 用户 | 低 | 用户流失 | 发布说明标注；上游已不支持，无替代 |
| 旧配置/订阅导入失败 | 中 | 用户投诉 | RawUpdater 增加迁移转换与明确报错文案 |
| libneko pin 老旧 | 低 | 编译失败 | 失败即 vendor 到 libcore（0.5 人日） |

## 6. 工作量估计

| 阶段 | 内容 | 人日 |
|---|---|---|
| M1 | 自建 1.14.6-neko pin（重放 6 补丁、2 处冲突、打 tag） | 1 |
| M2 | 工具链：Go 1.26、gomobile、NDK/API24、CI | 1.5 |
| M3 | libcore 编译打通：conntrack、libbox platform、DNS、sing-tun | 4 |
| M4 | App 配置 schema 迁移（DNS/路由/TUN/outbound）+ golden test | 5 |
| M5 | Android SDK 36 / AGP/Gradle / snakeyaml 2.x | 1.5 |
| M6 | 回归：四 ABI、启动、DNS、分流、链式代理、订阅导入、TUN | 2.5 |
| 合计 |  | **15.5 人日**（乐观 12，悲观 19） |

关键路径：M1 → M2 → M3 → M4 → M6；M5 可与 M3/M4 并行。建议按 3 周单人排期，M3/M4 之间设一次“core 能起、App 能连”的里程碑。

## 7. 验收标准（实施阶段，NKB-01 绿后）

1. NKB-01 构建任务绿：四 ABI 的 `libcore.aar` 产出成功，`gomobile bind` 无警告级错误。
2. App 冷启动，TUN + 代理连通；DNS 分流（直连/远程/fakeip）按配置生效。
3. 订阅导入（Clash YAML、分享链接）不回归；旧配置给出明确迁移提示而不是崩溃。
4. 链式代理、selector/urltest、geoip/geosite 自定义资源可用。
5. `minSdk 24` 设备（API 24/26/30/34/36 各一台模拟器）冒烟通过。
6. 版本号 `1.4.3`（建议），发布说明标注 Android 5 不再支持。

## 8. 成本披露

- 搜索（web_search）：0 次。
- 抓取（web_fetch）：3 次（v1.14.6 `go.mod`、deprecated 页面、`docs/deprecated.md`）。
- GitHub API 读取：5 次（v1.13.0/v1.14.0/v1.14.6 release notes、仓库树、contents 探测）。
- 本地 git 取证：fork/上游 tag、libneko、gomobile 仓库只读克隆与 cherry-pick 试跑（未推送、未改任何仓库）。
