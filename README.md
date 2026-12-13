# Roselogues

A client-server Minecraft Forge 1.20.1 mod that brings characters to life with contextual dialogue, typewriter text rendering, custom HEX colors, 2D multiplayer subtitles, clean note-block voice audio, character personalities, and multi-turn ally conversations.

## Features in 1.3.0
* **Zero-Allocation Performance**: Cached configuration values and pooled render coordinates for 130+ FPS stability.
* **Character Personalities**: Choose between `DEFAULT`, `OPTIMIST`, `CYNIC`, `CAUTIOUS`, and `RECKLESS` profiles that dynamically shape solo lines, event replies, and every turn of multiplayer banter with live in-game synchronization.
* **Coherent Multi-Turn Ally Banter & Solo Idle**: Topic-locked 4-turn back-and-forth conversations between nearby allies without topic repeats or overlapping speech queues, plus quiet solo thoughts when exploring alone.
* **Smart Speech Queue & Clean Audio**: Non-overlapping dialogue queue with priority interrupts for critical emergencies (`low_hp`, `totem_used`, `ally_death`), distortion-free UI-routed note-block voices, and instant audio/subtitle mute on death.
* **Custom ID Reactions**: Configure custom dialogue lines for specific mined ores, killed mobs, or attackers (`modid:id | Phrase`).
* **Smart Mod Integrations**: Integration configs automatically hide when optional mods (`Cold Sweat`, `Thirst Was Reclaimed`, `Scuba Gear`, `Hand Over Your Items`, `Vial of Revival`, `TextAnimator`) are not installed.
* **Underwater & Scuba Gear**: Characters cannot speak underwater unless wearing a `scuba_gear:scuba_helmet`, unlocking dedicated diving lines.
* **Configured GUI Enhancements**: Clean categorized tabs (`General`, `Voice`, `Subtitles`), smooth sliders for enum settings, inline HEX color swatch button (`■`), and live Voice Preview button (`▶ Voice`).
* **Optional RoseGold Lore Pack**: Built-in modpack lore lines disabled by default in client config.

## License
MIT License - Created by 1accpermonth.
