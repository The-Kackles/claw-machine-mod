<p align="center"><img src="docs/logo.png" width="256" alt="Claw Machine logo"></p>

# Claw Machine

A playable 3D claw machine for Minecraft, inspired by Japanese arcade cabinets. Load it with prizes, then steer the claw, drop it, and try to grab a capsule. You can't see what's inside until you win it.

**Minecraft 1.21.1 · NeoForge 21.1.x · Java 21**

## Features

- **Claw Machine** (2×2×2) and **Mini Claw Machine** (2 wide × 2 high × 1 deep).
- Real capsule physics: capsules fall, collide, and pile on top of each other.
- Right-click to play. The camera locks to the front of the machine while you play.
- Shift-right-click to open the owner menu, add prizes, and pick a theme.
- **Admin** versions of both machines have an "infinite" toggle, so prizes never run out.
- 30 themes: pastel arcade palettes, plus Minecraft themes such as Overworld, Nether, The End, Deep Dark, Ocean, Cherry Grove, Creeper, Redstone, and more.

<p align="center"><img src="docs/themes.png" width="720" alt="Theme previews"></p>

## Crafting

| Machine | Recipe |
|---|---|
| Claw Machine | `GGG` / `GIG` / `WWW` |
| Mini Claw Machine | `GIG` / `WWW` |

G = any glass block, I = iron ingot, W = any wool. The admin machines are creative-only.

## Building

```sh
./gradlew build
```

The jar is written to `build/libs/`. Building needs JDK 21.

## License

MIT. See [LICENSE](LICENSE).
