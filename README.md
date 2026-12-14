# Roselogues

A client-server Minecraft Forge 1.20.1 mod that brings characters to life with contextual dialogue, typewriter text rendering, custom HEX colors, spatial 3D note-block voice audio, character personalities, and multi-turn ally conversations.

## Features in 1.3.1
* **Zero-Allocation Performance**: Cached configuration values, O(1) active dialogue filtering, and pooled render coordinates for high FPS/TPS stability.
* **Character Personalities**: Choose between `DEFAULT`, `OPTIMIST`, `CYNIC`, `CAUTIOUS`, and `RECKLESS` profiles that dynamically shape solo lines, event replies, and every turn of multiplayer banter with live in-game synchronization.
* **Coherent Multi-Turn Ally Banter & Solo Idle**: Topic-locked multi-turn conversations between nearby allies without topic repeats or overlapping speech queues, plus quiet solo thoughts when exploring alone.
* **Per-Speaker Speech Queues & 3D Audio**: Independent per-player queues with priority interrupts for critical emergencies (`low_hp`, `totem_used`, `ally_death`), 3D spatial note-block voices for nearby players, and instant audio/subtitle mute on death.
* **Custom ID Reactions**: Configure custom dialogue lines for specific mined ores, killed mobs, or attackers (`modid:id | Phrase`), or clear a category list to disable its default lines.
* **Mod Integrations**: Native server-side event and API support for `Cold Sweat`, `Thirst Was Reclaimed`, `Scuba Gear`, `Hand Over Your Items`, and `Vial of Revival`.
* **Underwater & Scuba Gear**: Characters cannot speak underwater by default unless wearing a `scuba_gear:scuba_helmet` (configurable via `allowUnderwaterSpeechWithoutScuba`).
* **Configured GUI Enhancements**: Smooth sliders for enum and numeric settings, inline HEX color swatch button, and live Voice Preview button.
* **Optional RoseGold Lore Pack**: Built-in modpack lore lines disabled by default in common config (`enable_rosegold_lore`).

## License
MIT License - Created by 1accpermonth.