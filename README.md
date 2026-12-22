# Eyelib Slot Sync Fix, PatPat Compatibility & TACZ Thermal Compatibility

English | [简体中文](README.zh-CN.md)

![logo](resources/logo.png)

Fixes the eyelib slot-tracking crash, PatPat head-pat on modeled mobs, and TACZ thermal scope recognition of modeled mobs.

## PatPat head-pat — before / after

| Without the patch | With the patch |
|---|---|
| ![before](screenshots/before_no-patch.gif) | ![after](screenshots/after_patched.gif) |

## TACZ thermal imaging — before / after (added in 26.12.22)

The thermal scope section below was added in version **26.12.22**; modeled mobs were not highlighted in the thermal scope before that release.

| Without the patch | With the patch |
|---|---|
| ![thermal before](screenshots/thermal_before_26.12.22.gif) | ![thermal after](screenshots/thermal_after_26.12.22.gif) |

## Install

- Minecraft **1.21.1** on **NeoForge**.
- Grab the jar from the [Releases page](releases) and drop it into the `mods/` folder.
- eyelib, dokimobs, PatPat and TACZ are optional; the patch sits idle if any is missing.

## Build

This repo holds the sources and resources only. Ready-to-use jars are attached to the [Releases](releases) page. To compile it yourself you'll need a NeoForge 1.21.1 dev environment; this patch does not ship a Gradle project here.

## License

MIT.

## Credits

- eyelib / dokimobs: TT432
- PatPat: LopyMine
- TACZ (Timeless & Classics Guns: Zero): Serene Wave Studio / Timeless Squad
