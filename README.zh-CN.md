# Eyelib 槽位同步修复、PatPat 兼容与 TACZ 热成像兼容

[English](README.md) | 简体中文

![logo](resources/logo.png)

修复 eyelib 槽位同步导致的崩溃，让 PatPat 摸头手能落到娘化模型上，并让 TACZ 热成像瞄具识别娘化模型实体。

## PatPat 摸头 — 安装前后对比

| 未安装补丁 | 安装补丁后 |
|---|---|
| ![before](screenshots/before_no-patch.gif) | ![after](screenshots/after_patched.gif) |

## TACZ 热成像 — 安装前后对比（26.12.22 版本新增）

下方热成像对比为 **26.12.22** 版本才加入；在此之前，瞄具无法在热成像中高亮娘化模型。

| 未安装补丁 | 安装补丁后 |
|---|---|
| ![thermal before](screenshots/thermal_before_26.12.22.gif) | ![thermal after](screenshots/thermal_after_26.12.22.gif) |

## 安装

- Minecraft **1.21.1**，加载器 **NeoForge**。
- 从 [Releases 页面](releases)下载 jar，放入 `mods/` 文件夹即可。
- eyelib、dokimobs、PatPat、TACZ 均为可选对接；缺少时任一兼容层自动空转。

## 自行构建

本仓库仅提供源码与资源；可直接使用的 jar 挂在 [Releases](releases) 页面。自行编译需要 NeoForge 1.21.1 开发环境，仓库内不附带 Gradle 工程。

## 协议

MIT。

## 致谢

- eyelib / dokimobs：TT432
- PatPat：LopyMine
- TACZ (Timeless & Classics Guns: Zero)：Serene Wave Studio / Timeless Squad
