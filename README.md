# AnimatedPhysics
Adds physics to the blocks created by pim16aap2's AnimatedArchetecture

This is an unofficial fork of [bonn2/AnimatedPhysics](https://github.com/bonn2/AnimatedPhysics), ported to Paper 26.4.1 and Java 25.

- Version of this fork: **1.0.0**
- Based on: **AnimatedPhysics 0.1.1**, plus the original's later build updates up to commit [`7ae213e`](https://github.com/bonn2/AnimatedPhysics/commit/7ae213ee2df40125e4fb684e140375df13d491f9)

This fork has its own version numbers, separate from the original's.

## Requirements
- [Paper](https://papermc.io/downloads/paper) 26.4.1
- Java 25
- [AnimatedArchitecture](https://modrinth.com/plugin/animatedarchitecture) 0.7.2

## Changes in this fork
- Barrier collision mode, now the default, which carries players on moving structures
- Mobs, dropped items and vehicles are carried too (barrier mode only)
- Players, mobs and items slide to the hinge side when a rising drawbridge gets steep (barrier mode only)
- A collision button (barrier, shulker or none) in the top right of each structure's AnimatedArchitecture menu
- A config file with `collision-mode` and `debug-logging`

## Known limitations
- Barrier mode moves in one-block steps, so riding a steep drawbridge can still feel rough.
- The menu button relies on the layout of AnimatedArchitecture's menu, so an update to that plugin could remove it.
- The update checker only reports new versions of the original project, not of this fork.

## Building
Run `./gradlew build` with Java 25. The jar is written to `build/libs`.

## Usage Statistics via bStats
![bstats](https://bstats.org/signatures/bukkit/AnimatedPhysics.svg)

[View full stats](https://bstats.org/plugin/bukkit/AnimatedPhysics/18565)
