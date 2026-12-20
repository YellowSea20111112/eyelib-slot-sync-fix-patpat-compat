# Eyelib Slot Sync Fix & PatPat Compat

![logo](resources/logo.png)

A small standalone patch for **NeoForge 1.21.1**. It fixes two issues that show up when eyelib is installed, and makes the PatPat head-pat land on eyelib/dokimobs modeled mobs.

## What it does

### 1. Slot sync crash (StackOverflowError)

eyelib's track check compares stacks with `matches(...) && hasSameTrackId(...)`. `getTrackId` falls back to an identity `hashCode()` when an item has no `eyelib_track_id` tag, and the saved slots are `itemstack::copy` copies, so identical stacks never match. On a mod that writes a slot back inside `slotChanged` and broadcasts again, this loops through `broadcastChanges -> slotsChanged -> slotChanged` until the server tick overflows with a `StackOverflowError`.

The patch forces the track-id check to pass inside the slot-change window (back to vanilla `ItemStack.matches` semantics); outside that window eyelib's own track logic is left untouched.

### 2. PatPat head-pat on modeled mobs

PatPat queues its hand from a hook on the vanilla `EntityRenderer` path. eyelib/dokimobs modeled entities render through eyelib's own funnel and skip that vanilla hook, so you only hear the pat sound and no hand appears. The patch queues the hand from eyelib's render entry instead, reflecting the entity, pose stack, buffer source, light and partialTick, and reusing PatPat's public static API. Vanilla mobs still go through PatPat's own path and aren't drawn twice.

## Before / after

| Without the patch | With the patch |
|---|---|
| ![before](screenshots/before_no-patch.gif) | ![after](screenshots/after_patched.gif) |

## Install

- Minecraft **1.21.1** on **NeoForge**.
- Grab the jar from the [Releases page](releases) and drop it into the `mods/` folder.
- **eyelib**, **dokimobs** and **PatPat** are all optional. If any of them is missing, the patch just sits idle and does nothing.

## Build

This repo holds the sources and resources only. Ready-to-use jars are attached to the [Releases](releases) page. To compile it yourself you'll need a NeoForge 1.21.1 dev environment; this patch does not ship a Gradle project here.

## License

MIT.

## Credits

- Patch: **YellowSeaFlame**
- eyelib / dokimobs: TT432
- PatPat: LopyMine

This patch does not modify, repackage or copy the source of the other mods; it only hooks in at runtime.

---

中文：给 1.21.1 NeoForge 的两个小修复。一是修掉 eyelib 槽位追踪在部分模组里回写槽位后无限递归、崩服务端（StackOverflowError）的问题；二是让 PatPat 的摸头手能落到 eyelib/dokimobs 的娘化模型头上，原版生物仍走 PatPat 自身路径，不会重复画手。上面两段是前后对比：左边没打补丁、头上没手，右边装了补丁、手落下来。三个对接模组都是可选，缺了补丁就空转。jar 在 Releases 页下载，MIT 协议。
