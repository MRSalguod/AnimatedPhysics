# AnimatedPhysics
Adds physics to the blocks created by pim16aap2's AnimatedArchetecture

This is an unofficial fork of [bonn2/AnimatedPhysics](https://github.com/bonn2/AnimatedPhysics), ported to Paper 26.4.1 and Java 25.

## Requirements
- [Paper](https://papermc.io/downloads/paper) 26.4.1
- Java 25
- [AnimatedArchitecture](https://modrinth.com/plugin/animatedarchitecture) 0.7.2

## Changes in this fork
- Barrier collision mode, now the default, which carries players on moving structures
- Mobs, dropped items and vehicles are carried too, and slide to the hinge side when a drawbridge rises (barrier mode only)
- A collision button (barrier, shulker or none) in the top right of each structure's AnimatedArchitecture menu
- A config file with `collision-mode` and `debug-logging`

## Known limitations
- Barrier mode moves in one-block steps, so riding a steep drawbridge can still feel rough.
- The menu button relies on the layout of AnimatedArchitecture's menu, so an update to that plugin could remove it.
- The update checker still follows the original project's releases.

## Building
Run `./gradlew build` with Java 25. The jar is written to `build/libs`.

## Usage Statistics via bStats
![bstats](https://bstats.org/signatures/bukkit/AnimatedPhysics.svg)

[View full stats](https://bstats.org/plugin/bukkit/AnimatedPhysics/18565)
