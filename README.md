# Roselogues

A lightweight, event-driven Minecraft Forge 1.20.1 client-server mod that brings characters to life with contextual dialogue, typewriter text rendering, custom HEX colors, spatial 3D note-block voice audio, character personalities, and multi-turn ally conversations.

## Features
* **Zero-Tick & Zero-Allocation Performance**: Built on Forge events, real-time timestamps (`System.currentTimeMillis()`), and native Java 17 async scheduling (`CompletableFuture.delayedExecutor`) with cached configuration values, O(1) active dialogue filtering, and pooled render coordinates for maximum FPS/TPS stability.
* **Character Personalities**: Choose between `DEFAULT`, `OPTIMIST`, `CYNIC`, `CAUTIOUS`, and `RECKLESS` profiles that dynamically shape solo lines, event replies, and every turn of multiplayer banter with live in-game synchronization.
* **Coherent Multi-Turn Ally Banter & Solo Idle**: Topic-locked multi-turn conversations (`banter_step_2`–`4`) between nearby allies without topic repeats or overlapping speech queues, plus quiet solo thoughts when exploring alone.
* **Per-Speaker Speech Queues & 3D Audio**: Independent per-player queues with priority interrupts for critical emergencies (`low_hp`, `totem_used`, `ally_death`), 3D spatial note-block voices for nearby players, singleplayer pause protection, and instant audio/subtitle mute on death.
* **Custom ID Reactions**: Configure custom dialogue lines for specific mined ores, killed mobs, passive mob hits, or attackers (`modid:id | Phrase`), or clear a category list to disable its default lines.
* **Mod Integrations**: Native event and API support for `Cold Sweat`, `Thirst Was Reclaimed` (including instant hand-drinking reactions without false poison callouts), `Scuba Gear`, `Hand Over Your Items`, `Vial of Revival`, and `TextAnimator` (animated subtitle tags).
* **Underwater & Scuba Gear**: Characters cannot speak underwater by default unless wearing a `scuba_gear:scuba_helmet` (configurable via `allowUnderwaterSpeechWithoutScuba`).
* **Configured GUI Enhancements & Full Localization**: Smooth sliders for enum and numeric settings, inline HEX color swatch button, localized live Voice Preview button (`▶ Voice` / `▶ Голос`), and complete English (`en_us`) & Russian (`ru_ru`) translations across all categories and triggers.
* **Optional RoseGold Lore Pack**: Built-in modpack lore lines disabled by default in common config (`enable_rosegold_lore`).

## License
MIT License - Created by 1accpermonth.
