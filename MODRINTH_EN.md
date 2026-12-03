# PlayerControl++

PlayerControl++ is a client-side Fabric mod that adds movement and input recording tools for technical Minecraft players. Each feature has its own controls and keybinds, and automation is off by default.

The default keybind to open the in-game settings is **`P` + `C`**. You can also open them from the mod list in Mod Menu.

## Requirements

| Component | Requirement |
| --- | --- |
| Minecraft | `1.21`–`1.21.1`, `1.21.4`, `1.21.6`–`1.21.8`, `1.21.10`, `1.21.11`, `26.1`–`26.1.2`, `26.2`, `26.3` |
| Fabric Loader | 0.19.3 or later |
| Fabric API | Required |
| MaLiLib | Required |
| Java | Java 25 recommended for 1.21.x. Minecraft 26.x requires Java 25 or later |

### Optional Mods

| Mod | What it provides |
| --- | --- |
| [Litematica](https://modrinth.com/mod/litematica) | Schematics, area selections, and render layer controls |
| [Chest Tracker](https://modrinth.com/mod/chest-tracker-port) | Records the contents of containers |
| [Mod Menu](https://modrinth.com/mod/modmenu) | Opens the settings from the mod list |

## Features

### Standalone Features

| Feature | What it does |
| --- | --- |
| **Auto Forward** | Press a hotkey to keep moving forward, as if you were holding W |
| **Quick Turn** | Turn with one keypress. The angle is configurable and defaults to 180° |
| **Route Playback** | Record a start point, waypoints, and an end point, then follow the route with a hotkey. Run it once, repeat it for a set number of round trips, or loop it indefinitely. You can enable sprinting, and the mod tries jumping if you get stuck |
| **Input Recording and Playback** | Record movement, camera controls, and mouse buttons at tick-level precision. Choose which kinds of input to record and replay |

### Features with Optional Mods

| Feature | Required mods | What it does |
| --- | --- | --- |
| **Auto-Cache Nearby Containers** | Chest Tracker | Opens eligible containers within reach so Chest Tracker can record their contents |
| **Cache Containers in a Schematic Selection** | Litematica, Chest Tracker | Select an area with Litematica, then walk near its containers to cache their contents |
| **Auto Water Fill** | Litematica | Waterlogs blocks that should contain water according to your schematic. Keep water buckets in your inventory |
| **Schematic Render Layer Sync** | Litematica | Shifts the schematic's displayed layer up or down according to your settings after each leg of a route |

Open the in-game settings for usage details and all available options.

## License

Alonediamond develops PlayerControl++. The core project is licensed under the MIT License.

## Feedback and Support

Report bugs or suggest features on GitHub. You can also send me a private message on Bilibili. [GitHub](https://github.com/Alonediamond/playercontrolpp) · [Bilibili](https://space.bilibili.com/478620684)

I used AI to implement much of the mod. I provide technical support and will respond promptly to feedback.
