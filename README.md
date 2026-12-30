![AnimatedPhysics-Reborn: a player balancing on a rising drawbridge](docs/banner.png)

# AnimatedPhysics-Reborn
Adds physics to the blocks created by pim16aap2's AnimatedArchitecture

**Download:** [AnimatedPhysics-Reborn on Hangar](https://hangar.papermc.io/MRSalguod/AnimatedPhysics-Reborn)

![Pigs ride a rising drawbridge, then slide down to land](docs/drawbridge-demo.gif)

This is an unofficial fork of [bonn2/AnimatedPhysics](https://github.com/bonn2/AnimatedPhysics), for Paper 1.20.1 to 26.4.1.

- Version of this fork: **1.2.0**
- Based on: **AnimatedPhysics 0.1.1**, plus the original's later build updates up to commit [`7ae213e`](https://github.com/bonn2/AnimatedPhysics/commit/7ae213ee2df40125e4fb684e140375df13d491f9)

This fork has its own version numbers, separate from the original's. Up to version 1.0.0 it was also named AnimatedPhysics.

The code this fork adds was written with AI (Perplexity), directed and tested by MRSalguod. The original plugin is by bonn2.

## Requirements
- [Paper](https://papermc.io/downloads/paper) 1.20.1 to 26.4.1
- Java 21 or newer (Paper 26.1 and newer need Java 25)
- [AnimatedArchitecture](https://modrinth.com/plugin/animatedarchitecture) 0.7.2

## Updating from AnimatedPhysics
Remove the old AnimatedPhysics jar before you add this one, because only one of the two can run. Settings from version 1.0.0 move to `plugins/AnimatedPhysics-Reborn` on the first start.

## Changes in this fork
- One jar for Paper 1.20.1 to 26.4.1
- Barrier collision mode, now the default, which carries players on moving structures
- Mobs, dropped items and vehicles are carried too (barrier mode only)
- Players, mobs and items slide to the hinge side when a rising drawbridge gets steep (barrier mode only)
- A collision button (barrier, shulker or none) in the top right of each structure's AnimatedArchitecture menu
- Invisible shulkers left behind by a server crash in shulker mode are removed
- A config file with `collision-mode`, `debug-logging`, `bstats` and `update-checker`
- Usage statistics go to this fork's own bStats page instead of the original's, and can be turned off in the config. The first install says so once.
- New versions of this fork are announced once in the console and once to each operator in chat. Set `update-checker: false` in the config to turn this off. The original's update check is gone.

## Known limitations
- Minecraft 1.20 and older are not supported, because AnimatedArchitecture 0.7.2 does not load there.
- Barrier mode moves in one-block steps, so riding a steep drawbridge can still feel rough.
- The menu button relies on the layout of AnimatedArchitecture's menu, so an update to that plugin could remove it.

## Building
Run `./gradlew build` with Java 25. The jar is written to `build/libs`.

## Usage statistics
The plugin sends anonymous usage statistics to [bStats](https://bstats.org/plugin/bukkit/AnimatedPhysics-Reborn/36306), such as the number of servers and players. This is on by default. To turn it off, set `bstats: false` in `plugins/AnimatedPhysics-Reborn/config.yml` and restart the server.

![bStats chart of servers and players](https://bstats.org/signatures/bukkit/AnimatedPhysics-Reborn.svg)
