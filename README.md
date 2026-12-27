# Yet Another SkyBlock Mod (YASM)

Client-side Fabric mod for **Minecraft 26.2** (Java 25) that adds strictly visual, line-of-sight highlights and HUD alerts for the Hypixel SkyBlock **T5 Sven Packmaster (Packmaster Soul)** slayer boss fight.

## Features
- **T5 Sven Boss Highlight:** Line-of-sight glow outline, optional fullbright model tint, and depth-tested vertical beacon beam.
- **Possessed Alpha Chief Detection:**
  - **Phase 1:** Detects which Alpha Chief the boss floats onto.
  - **Phase 2:** Detects behavioral tells for **Explosive** (teleport), **Warrior** (sustained high speed), **Ranger** (jump away when approached), and **Howling** (nearby orange terracotta).
  - Suppresses glow on the 3 non-possessed chiefs so the target stands out immediately.
- **HUD Warning & Editor:** Configurable top warning banner and compact badge with a drag-and-drop position editor.
- **Hypixel Safe:** Uses mob behaviour instead, making it less reliable but more "compliant", Strictly render-side and read-only. Never modifies hitboxes, reach, packets, or inputs, and never highlights occluded or invisible entities.

## Commands
- `/yasm` — Open the configuration screen.
- `/yasm test [explosive|warrior|ranger|howling|clear]` — Preview the chief warning HUD.
- `/yasm reset` — Clear the current possessed chief lock.
- `/yasm debug` — Dump nearby tracked wolves to chat and the debug log (`logs/yasm/`).

## Building
Requires Java 25+:
```bash
./gradlew build
```

## License
CC0-1.0
