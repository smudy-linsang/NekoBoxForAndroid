# NekoBox for Android

[![API](https://img.shields.io/badge/API-21%2B-brightgreen.svg?style=flat)](https://android-arsenal.com/api?level=21)
[![Releases](https://img.shields.io/github/v/release/MatsuriDayo/NekoBoxForAndroid)](https://github.com/MatsuriDayo/NekoBoxForAndroid/releases)
[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-orange.svg)](https://www.gnu.org/licenses/gpl-3.0)

sing-box / universal proxy toolchain for Android.

一款使用 sing-box 的 Android 通用代理软件.

## 关于此 Fork

本仓库是基于上游 [MatsuriDayo/NekoBoxForAndroid](https://github.com/MatsuriDayo/NekoBoxForAndroid) v1.4.2（基线 commit `4f0c977`）的衍生版本。感谢 MatsuriDayo 和 NekoBox、sing-box 上游社区的原创开发与持续维护。本项目保留上游 GPL-3.0 许可及原有版权信息。

### 本 Fork 的改进

- **v1.4.3**：修复本地 SOCKS5/HTTP mixed inbound（默认端口 2080）默认无鉴权的问题，默认启用随机 token 鉴权；相关上游 issue：[MatsuriDayo/NekoBoxForAndroid#1197](https://github.com/MatsuriDayo/NekoBoxForAndroid/issues/1197)、[MatsuriDayo/NekoBoxForAndroid#1152](https://github.com/MatsuriDayo/NekoBoxForAndroid/issues/1152)、[MatsuriDayo/NekoBoxForAndroid#1155](https://github.com/MatsuriDayo/NekoBoxForAndroid/issues/1155)。
- **v1.4.4**：完成覆盖安全性、兼容性和可用性的 23 项代码审查修复，包括为 Clash API（端口 9090）增加 secret 鉴权、改进 `allowAccess` 与本地代理鉴权的提示和保护、使用 AndroidKeyStore 与 AES-256-GCM 加密存储敏感数据、对崩溃日志中的敏感信息打码、修复数据库迁移以避免静默丢失数据，以及升级依赖以修复 SnakeYAML CVE-2022-25857 等问题。
- **v1.4.5**：修复 Gson 从 2.9 升级到 2.11 后触发的序列化器无限递归（`StackOverflowError`），该问题会阻断所有协议节点连接；新增连接失败时自动保存并导出经过脱敏的日志，无需事先启用 trace 日志。
- **v1.4.6**：完成 NKB-03 Clash API 鉴权复核，确保自定义配置不能清空 secret，并避免在配置导出中泄露设备本地 API secret；补充 YACD 密钥配置提示与复制入口。

### NKB-03 收尾状态

- **NKB-03 — Clash API 鉴权**：已在 v1.4.6 完成复核与收尾。应用始终为 Clash API 配置 Bearer secret，包括自定义配置；内置 YACD 需在连接设置中填写同一密钥，可从设置页复制。

## 下载 / Downloads

[![GitHub All Releases](https://img.shields.io/github/downloads/Matsuridayo/NekoBoxForAndroid/total?label=downloads-total&logo=github&style=flat-square)](https://github.com/Matsuridayo/NekoBoxForAndroid/releases)

[GitHub Releases 下载](https://github.com/Matsuridayo/NekoBoxForAndroid/releases)

**Google Play 版本自 2024 年 5 月起已被第三方控制，为非开源版本，请不要下载。**

**The Google Play version has been controlled by a third party since May 2024 and is a non-open
source version. Please do not download it.**

## 更新日志 & Telegram 发布频道 / Changelog & Telegram Channel

https://t.me/Matsuridayo

## 项目主页 & 文档 / Homepage & Documents

https://matsuridayo.github.io

## 支持的代理协议 / Supported Proxy Protocols

* SOCKS (4/4a/5)
* HTTP(S)
* SSH
* Shadowsocks
* VMess
* Trojan
* VLESS
* AnyTLS
* ShadowTLS
* TUIC
* Hysteria 1/2
* WireGuard
* Trojan-Go (trojan-go-plugin)
* NaïveProxy (naive-plugin)
* Mieru (mieru-plugin)

请到[这里](https://matsuridayo.github.io/nb4a-plugin/)下载插件以获得完整的代理支持.

Please visit [here](https://matsuridayo.github.io/nb4a-plugin/) to download plugins for full proxy
supports.

## 支持的订阅格式 / Supported Subscription Format

* 一些广泛使用的格式 (如 Shadowsocks, ClashMeta 和 v2rayN)
* sing-box 出站

仅支持解析出站，即节点。分流规则等信息会被忽略。

* Some widely used formats (like Shadowsocks, ClashMeta and v2rayN)
* sing-box outbound

Only resolving outbound, i.e. nodes, is supported. Information such as diversion rules are ignored.

## 捐助 / Donate

<details>

如果这个项目对您有帮助, 可以通过捐赠的方式帮助我们维持这个项目.

捐赠满等额 50 USD 可以在「[捐赠榜](https://mtrdnt.pages.dev/donation_list)」显示头像, 如果您未被添加到这里,
欢迎联系我们补充.

Donations of 50 USD or more can display your avatar on
the [Donation List](https://mtrdnt.pages.dev/donation_list). If you are not added here, please
contact us to add it.

USDT TRC20

`TRhnA7SXE5Sap5gSG3ijxRmdYFiD4KRhPs`

XMR

`49bwESYQjoRL3xmvTcjZKHEKaiGywjLYVQJMUv79bXonGiyDCs8AzE3KiGW2ytTybBCpWJUvov8SjZZEGg66a4e59GXa6k5`

</details>

## Credits

Core:

- [SagerNet/sing-box](https://github.com/SagerNet/sing-box)

Android GUI:

- [shadowsocks/shadowsocks-android](https://github.com/shadowsocks/shadowsocks-android)
- [SagerNet/SagerNet](https://github.com/SagerNet/SagerNet)

Web Dashboard:

- [Yacd-meta](https://github.com/MetaCubeX/Yacd-meta)
