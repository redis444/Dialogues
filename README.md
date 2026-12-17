# Roselogues

A client-server Minecraft mod (Forge 1.20.1 / NeoForge 1.21.1) that brings characters to life with contextual dialogue, typewriter text rendering, custom HEX colors, spatial 3D note-block & custom `.ogg` voice audio, interactive **Thoughts?** inspection, character personalities, and multi-turn ally conversations.

## Features in 1.5.0
* **Custom Voice Sounds (`.ogg`)**: Drop any short `.ogg` file (up to 128 KB / 1.0s) into `config/roselogues/sounds/` via the **Custom Sounds** button in the Voice settings, select it in **Voice Type**, and share your voice seamlessly in multiplayer RAM without disk writes or exploits.
* **Dramatic Ellipsis Pacing (`...`)**: Typewriter text and voice blips automatically slow down by **2.5x** on ellipses (`...`) for natural Undertale/Deltarune-style dramatic pauses.
* **New Mechanic — "Thoughts?"**: Out of combat and when no one is speaking, look at any entity in the world (`[RMB]` / `[Shift+RMB]`) or hover over an item in your inventory (`[Middle Click]`, rebindable) to voice your character's thoughts. Shows a barrier indicator when unavailable.
* **Tickless & Zero-Allocation Performance**: 100% tickless server architecture using async schedulers with singleplayer pause awareness, cached configuration values, O(1) active dialogue filtering, and pooled render coordinates for high FPS/TPS stability.
* **Exploration, Gear & Crafting Triggers**: Characters react to entering new biomes (with anti-spam history across the last 4 visited biomes), equipping armor/gear (plus sequential ally compliments after the speaker finishes), crafting items, and using an anvil.
* **Character Personalities**: Choose between `DEFAULT`, `OPTIMIST`, `CYNIC`, `CAUTIOUS`, and `RECKLESS` profiles that dynamically shape solo lines, event replies, and every turn of multiplayer banter with live in-game synchronization.
* **Custom ID Reactions**: Configure custom dialogue lines for specific biomes, equipped gear, crafted/repaired items, mined ores, killed mobs, attackers, or **Thoughts?** targets (`modid:id|Phrase`) with hover tooltips in the config GUI.
* **Mod Integrations**: Native server-side event and API support for `Cold Sweat`, `Thirst Was Reclaimed`, `Scuba Gear`, `Hand Over Your Items`, and `Vial of Revival`.

## License
MIT License - Created by 1accpermonth.