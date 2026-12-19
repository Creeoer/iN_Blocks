# iN_Blocks 2.0

Preview a WorldEdit structure from a build chest. This migration stage only sends a preview to the player. It does not consume the chest or change the world.

## Server setup

Use Java 25. Install iN_Blocks and the Bukkit edition of WorldEdit in `plugins/`, then restart the server.

| Server | WorldEdit | Status |
| --- | --- | --- |
| **Spigot 26.3** | [7.4.6](https://modrinth.com/plugin/worldedit/version/YFnqiUlL) | Primary target and minimum declared API version. |
| [Spigot 26.4.1](https://www.spigotmc.org/threads/spigot-bungeecord-26-4-26-4-1.727464/) | [7.4.7 beta 1](https://modrinth.com/plugin/worldedit/version/zKJ4fmA9) | Forward compatibility target. WorldEdit lists 26.4. Spigot says 26.4.1 supersedes 26.4. |

These are build and automated test targets. Test your actual plugin combination on a staging server before opening it to players. Bukkit's standard main-thread scheduler is required.

## First preview

1. Select an asymmetric structure with WorldEdit and run `//copy`. Include only the desired blocks. Leave out the ground if the structure will sit on top of existing terrain.
2. Look at its entrance from outside, then run `/in create cabin`. Your view direction at creation is the reference. WorldEdit clipboard rotations and flips are applied on save.
3. Run `/in give YourName cabin`. Look in the direction the building should extend and place the chest on a clear, level site. The bottom layer is at chest height. The near edge of the bounding box starts one block ahead of the chest. Even widths put the extra column on your right.
4. Use `/in rotate` to turn the preview clockwise by 90 degrees around the chest. Use `/in cancel` to clear it.

Build chests are tied to the source layout. Reissue earlier unversioned items and items for changed builds with /in give.

## Permissions

| Command or action | Permission |
| --- | --- |
| `/in create <name>` | `in.create` |
| `/in give <player> <name> [1-64]` | `in.give` |
| `/in list` | `in.list` |
| `/in delete <name>` | `in.remove` |
| `/in reload` | `in.reload` |
| Place a name listed in `Options.permissions` | `in.<name>` |

These permissions default to operators.

## Upgrading from 1.6

Back up the world and plugin data. Finish or cancel old builds first. Keep `schematics/` and `schematics.yml`. Old `.schematic` files use WorldEdit's legacy reader and recorded 1.6 directions are corrected by 180 degrees. Unindexed files default to north. New files use Sponge v3 `.schem`. Names allow 1–64 letters, digits, hyphens and underscores. Duplicate stems, including names differing only in case, block loading and deletion until you rename the files. Integrations using iNPlaceEvent can read sizeX, sizeY, sizeZ and getBlockRequirements() on the source schematic. Recompile users of getRegion() for WorldEdit 7 Clipboard in place of CuboidClipboard. Preview each import before use.

## Build and test

Install a JDK 25 discoverable by Gradle. Run `.\gradlew.bat clean build` on Windows or `./gradlew clean build` on Linux and macOS. Output is `build/libs/iN_Blocks-2.0.0.jar`. The Gradle 9.9.4 wrapper verifies the distribution checksum. Spigot and the WorldEdit 7.4.6 API are compile-only.

The default build compiles once against Spigot 26.3, then runs the same tests against 26.3 (`test`) and 26.4.1 (`compatibilityTest`). Both tasks use the WorldEdit 7.4.6 API. To check a later Spigot API without changing the release target, run `.\gradlew.bat compatibilityTest "-PnewerMinecraft=26.4.1"` with the desired version.
