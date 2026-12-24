# CC Machines

Gives ComputerCraft real control over machines from mods that have little or no computer support of their own. Turn them on and off, change sides and settings, pick recipes, dial teleporters, start rituals, read reactors.

It is a server-side add-on: players don't need to install it.

## What it controls

| Mod | Peripheral type | Examples |
|---|---|---|
| Ender IO | `enderio_machine` | on/off, sides, ranges, alloy smelter mode, capacitor banks, conduits, travel anchors |
| Modern Industrialization | `mi_machine` | on/off for every machine, slot and recipe locks, multiblock shapes, nuclear reactor readings |
| Mob Grinding Utils | `mgu_machine` | spawners, fans, saws, hoppers, taps, working areas |
| Ars Nouveau | `ars_nouveau` | rituals, turrets, source, helpers, storage lectern, item detectors |
| RFTools | `rftools_machine` | teleporter dialing, crafters, builders, shields, power cells, storage scanner |
| XNet | `xnet` | channels, connectors, filters, logic |
| Powah | `powah_machine` | on/off, sides, reactor data, orb recipes, ender channels |
| Supplementaries | `supplementaries` | blackboards, signs, doormats, faucets, pulleys |

Machines from Extended Industrialization and Industrialization Overdrive work like the Modern Industrialization ones.

## Requirements

| | |
|---|---|
| Minecraft | 1.21.1 |
| NeoForge | 21.1 or newer 21.1.x |
| CC: Tweaked | 1.113 or newer |
| Where | **server only** (also works in single player) |

All the mods in the table are optional. Controls for a mod load only when that mod is installed.

## Using it

Put a computer or a wired modem against a machine:

```lua
local m = peripheral.find("mi_machine")
print(textutils.serialise(m.getStatus()))
m.setEnabled(false)
```

`getStatus()` works on nearly every block, and most machines have `isEnabled()` and `setEnabled(on)`. A wrong argument raises an error that names the allowed values.

- [docs/API.md](docs/API.md) lists every function, mod by mod.
- [examples/machines.lua](examples/machines.lua) lists everything on your network that can be controlled. `machines <name>` shows one block's functions and status.
- [cc-control-apps](https://github.com/LakelandCleckner/cc-control-apps) has complete control programs built on this add-on.

## Good to know

- RFTools has no real off switch, so "off" picks a redstone mode. A signal change can turn the machine on again.
- Ars Nouveau blocks, and the fans, saws and spawners of Mob Grinding Utils, go back to their redstone state when the redstone changes. Check and set them again now and then.
- Don't use a script as the only protection for a reactor. It stops when its computer or chunk unloads.

## Building

You need Java 21 and an internet connection.

```
./gradlew build
```

On Windows use `gradlew.bat build`. The jar ends up in `build/libs/cc_machines-1.1.0.jar`.

Mob Grinding Utils isn't on Modrinth. Download its NeoForge 1.21.1 jar from CurseForge and put it in the `libs` folder first. The other mods are downloaded for you and only used to compile against.

## Status

Every control was tested on a small NeoForge server with the real mods: 183 control checks, plus every reading function on 329 blocks. It has seen less testing in large packs with players around.

## Credits

Made by [LakelandCleckner](https://github.com/LakelandCleckner).

This add-on stands on the work of:

- [CC: Tweaked](https://modrinth.com/mod/cc-tweaked) by SquidDev and contributors, based on ComputerCraft by dan200
- [Ender IO](https://modrinth.com/mod/enderio) by Team Ender IO
- [Modern Industrialization](https://modrinth.com/mod/modern-industrialization) by Azercoco and Technici4n
- [Extended Industrialization](https://modrinth.com/mod/extended-industrialization) by Swedz
- [Industrialization Overdrive](https://modrinth.com/mod/industrialization-overdrive) by WhitePhantom
- [Mob Grinding Utils](https://www.curseforge.com/minecraft/mc-mods/mob-grinding-utils) by vadis365
- [Ars Nouveau](https://modrinth.com/mod/ars-nouveau) by baileyholl
- [RFTools](https://modrinth.com/mod/rftools-base), [XNet](https://modrinth.com/mod/xnet) and [McJtyLib](https://modrinth.com/mod/mcjtylib) by McJty
- [Powah!](https://modrinth.com/mod/powah) by owmii, now maintained by Technici4n
- [Supplementaries](https://modrinth.com/mod/supplementaries) by MehVahdJukaar and Plantkillable
- [NeoForge](https://neoforged.net) by the NeoForged team

All of them belong to their authors. None of their code or files is included here, and this project is not affiliated with or endorsed by them.

## License

[MIT](LICENSE)
