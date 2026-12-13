# Roselogues

A client-server Minecraft Forge 1.20.1 mod that brings your character to life with contextual reactions, typewriter subtitles, custom HEX colors, spatial 3D note-block voices, distinct personalities, and multi-turn ally conversations.

## Features
* **65 Contextual Triggers**: Dynamic reactions to combat, low health, totems, raids, weather, dimensions, rare ores, loot chests, fishing, taming, hunger, darkness, and more — each individually toggleable with custom cooldowns and probabilities.
* **Character Personalities**: Choose between `DEFAULT`, `OPTIMIST`, `CYNIC`, `CAUTIOUS`, and `RECKLESS` profiles that shape solo thoughts, event replies, and multi-turn ally banter with live server synchronization.
* **Multi-Turn Ally Banter & Solo Thoughts**: Topic-locked 2–4 turn conversations between nearby allies without topic repeats or overlapping speech queues, plus quiet idle thoughts when exploring alone.
* **Per-Speaker Queues & 3D Spatial Audio**: Independent per-player message queues with priority interrupts for emergencies (`low_hp`, `totem_used`, `ally_death`), 3D positional note-block voices for nearby players, and instant audio/subtitle mute on death.
* **Full Singleplayer, LAN & Multiplayer Support**: Works out of the box in solo worlds, Open-to-LAN sessions, and dedicated servers with independent client toggles.
* **Custom ID Reactions & Editable Phrase Pools**: Define custom lines for specific mined blocks, killed mobs, or attackers (`namespace:id | Phrase`), edit any built-in category in English or Russian, or clear a category list to disable its default lines.
* **Optional Mod Integrations**: Native server-side compatibility for **Cold Sweat** (body temperature transitions), **Thirst Was Reclaimed** (dehydration, drinks, and hand-drinking), **Scuba Gear** (underwater speech rules & diving lines), **Hand Over Your Items** (item-gifting reactions), and **Vial of Revival** (revive & miss reactions).
* **Underwater Speech Control**: Characters cannot speak underwater by default unless wearing a `scuba_gear:scuba_helmet` (configurable via `allowUnderwaterSpeechWithoutScuba`).
* **Configured GUI Enhancements**: Smooth sliders for enum and numeric options, inline HEX color picker swatch, and live Voice Preview button (`▶ Voice`).
* **Zero-Allocation Render Pipeline**: Cached configuration values, O(1) active dialogue checks, full Unicode/emoji support, and pooled render coordinates for high FPS and TPS stability.
* **Optional RoseGold Lore Pack**: Built-in modpack lore lines disabled by default (`enable_rosegold_lore`).

## Installation & Configuration
1. Install **Minecraft 1.20.1** with **Minecraft Forge 47.4+**.
2. Drop `roselogues-1.3.1.jar` into your `mods` folder (required on both client and server).
3. Customize settings in `config/roselogues-common.toml` and `config/roselogues-client.toml` (or in-game via **Configured**).

## License
MIT License — Created by **1accpermonth**.
