# iN_Blocks 2.0.1 for Paper and Spigot

Turn a WorldEdit clipboard into a build chest. Place the chest, preview the structure, then supply materials while it builds from the bottom up.

## Server setup

Use the same iN_Blocks JAR on Paper and Spigot. Install it and the Bukkit edition of WorldEdit in `plugins/`, then restart the server. Choose the WorldEdit build that matches your server and Java version.

| Minecraft on Paper or Spigot | Java | WorldEdit |
| --- | --- | --- |
| **26.3** (recommended), 26.2, 26.1.2 | 25 | [7.4.6](https://modrinth.com/plugin/worldedit/version/YFnqiUlL) |
| 1.21.4–1.21.11 | 21 | [7.4.2](https://modrinth.com/plugin/worldedit/version/p8T2aZ8U) |
| 26.4.x (experimental) | 25 | [7.4.7 beta 1](https://modrinth.com/plugin/worldedit/version/zKJ4fmA9) |

Use [26.1.2](https://www.spigotmc.org/threads/spigot-bungeecord-26-1-26-1-1-26-1-2.718646/) if you're on the 26.1 line. Test your plugin combination on a staging server before opening it to players. Bukkit's standard main-thread scheduler is required. A schematic saved on a newer server can contain blocks or data that an older server cannot load.

## First build

1. Select a structure with WorldEdit. Include only the desired blocks. Leave out the ground if the structure will sit on top of existing terrain.
2. Look at its entrance from outside, then run `/in create cabin`. Your view direction at creation is the reference. An existing WorldEdit clipboard takes priority, including `//copy`, `//rotate` and `//flip`. With an empty clipboard, the current selection is saved directly. Use `/in create cabin selection` to ignore a stale clipboard, or `/in create cabin clipboard` to require a copy. Direct selection requires `worldedit.clipboard.copy` and loaded chunks.
3. Run `/in give YourName cabin`. Look in the direction the building should extend and place the chest on a clear, level site. The bottom layer is at chest height. The near edge of the bounding box starts one block ahead of the chest. Even widths put the extra column on your right.
4. Use `/in rotate` to turn the preview clockwise by 90 degrees around the chest. Keep the item in the same hand and use `/in yes` or `/in cancel`. During preview the chat replies `yes`, `rotate`, `no` and `cancel` work too. Changing worlds, disconnecting or timing out clears the preview.
5. With `Options.survival-mode` enabled, put plain materials into the build chest. The item lore lists totals. The build pauses for missing supplies, obstacles, lost permissions or unloaded chunks. Set survival mode to false to build without supplies.

The plugin places block data, including orientation, into air only. It skips schematic air, never clears terrain and does not paste inventories, block entity NBT, entities or biomes. Keep schematics small and trusted. The default bounding volume limit is 32,768 blocks. Blocks without an obtainable placement item may require survival mode off. Costs are per block, with adjustments for stacked blocks such as candles, pickles and double slabs. Beds and two-block plants or doors require both halves and are placed together for one item. Review unusual blocks and fluids before selling schematics.

Each player can have one build. Leaving pauses construction. Rejoining the same world resumes it. Progress is saved on quit, clean shutdown and every five seconds while changing. Keep the original schematic and world available on restart. A missing or changed plan suspends only the affected player’s job. Restore its original schematic and restart to resume. Failed saves are retried every five seconds even after the last job ends. Expiry is measured from confirmation. Break your own active build chest to undo construction and reclaim one schematic chest, the supplies already spent and anything left in the chest. Overflow drops at your feet. This returns the purchased item, so your Vault balance stays unchanged. The plugin refuses rollback if the source plan changed, a placed block changed, a container holds items, a claim prevents access or a chunk is unloaded. For a partial build you want to keep, use `/in cancel` instead. That stops construction without a refund and leaves the blocks and unused supplies in place.

Build chests are tied to the source layout. Reissue earlier unversioned items and items for changed builds with /in give.

## Importing schematics and correcting direction

Drop trusted `.schem` or legacy `.schematic` files into `plugins/iN_Blocks/schematics/` and run `/in list`. No reload or separate import command is needed. Use unique names with 1 to 64 letters (A-Z, a-z), digits, underscores or hyphens. Use the exact file name without its extension in commands.

New imports default to north. Stand outside the original build facing its entrance and run `/in setdirection cabin`, or specify the direction you were looking, e.g. `/in setdirection cabin south`. This changes future placements. Previously issued 2.0 chests still work. Confirmed builds keep their orientation through restarts and refunds.

If you only have the file, stand in a clear space and use `/in preview cabin`. Use `/in rotate` until the entrance faces you, then save the displayed orientation with `/in setdirection cabin`. An explicit direction always takes priority. Use `/in cancel` or let the preview expire to discard it. This preview is visible only to you. It cannot start a build, even if you hold a chest. Placing a real chest still gives players their normal preview without requiring `in.preview`.

Use `/in info cabin` for the filename, width, height, depth, non-air block count, saved direction and survival costs. Use `/in info cabin 2` for the next ten materials. `/in list` also shows ten entries per page. Press Tab for commands and arguments. Per-schematic permissions apply to the list, preview, info and direction commands as well as placement.

## Permissions and shops

| Command or action | Permission |
| --- | --- |
| `/in create <name> [clipboard/selection]` | `in.create` |
| `/in setdirection <name> [north/south/east/west]` | `in.setdirection` |
| `/in give <player> <name> [1-64]` | `in.give` |
| `/in preview <name>` | `in.preview` |
| `/in info <name> [page]` | `in.info` |
| `/in list [page]` | `in.list` |
| `/in delete <name>` | `in.remove` |
| `/in reload` | `in.reload` |
| Create or buy from a sign | `in.sign.define` or `in.sign.use` |
| Place a name listed in `Options.permissions` | `in.<name>` |

These permissions default to operators. Only trusted staff should have create, give, remove or sign definition permissions. For shops, install Vault and an economy provider, leave `Options.economy-enabled` enabled (the 1.6 default), and put `[iN_Blocks]`, a nonnegative integer price and the schematic name on the first three lines of the front of a sign. Only the front is clickable for purchases. Buyers must have permission to place the schematic. Disabling the economy leaves sign edits and clicks alone.

Keep permission-restricted schematic names distinct from command permissions. For example, naming a restricted schematic `preview` would reuse `in.preview`.

## Messages and colors

Edit `plugins/iN_Blocks/lang.yml` to customize chat, command help, build chest names, material lore and direction names. Use standard `&` colors and formatting. The chat prefix is empty by default. For example, to add a prefix and change the preview prompt, edit the corresponding entries in the file.

```yaml
prefix: '&8[&biN_Blocks&8] '
messages:
  preview: '&aFacing %d. Type yes, rotate or cancel within %n seconds.'
```

Set a chat message to `''` to silence it. Missing keys use the bundled defaults. Run `/in reload` to apply changes. This closes active previews. New labels apply to newly issued chests. The shop sign header stays in `config.yml` under `Options.sign-name`.

The first upgrade backs up the old language file to `lang.yml.bak` before filling in missing messages and adding the original colors to plain text. Custom translations and explicit colors are preserved. If a reload fails, the previous messages stay active.

## Claims and protection

The chest respects the original Bukkit placement event. The plugin checks the chest and every rotated target before preview and confirmation, and checks again during construction. It enforces world borders, loaded chunks, build height and spawn protection. Operators still go through plugin checks. A detected adapter failure stops building until fixed and reloaded.

`Options.check-radius` defaults to `5`. Leave five blocks between the nearest part of the structure and land where the player cannot build. A protected block five positions away leaves only four intervening blocks, so placement fails. Six positions away passes. Set the value to 0 for direct placement checks only. Values outside 0–32 block placement to avoid excessive work on the server thread. Apply changes with `/in reload`.

The buffer extends in both horizontal axes, including diagonal corners, at each placed block's height. It follows the rotated non-air blocks. The supply chest gets its own direct check. Ordinary blocks in the buffer are fine, but the buffer must be inside the world border, in loaded chunks and permitted by the protection providers. Construction pauses if the next block loses clearance.

- Direct hooks cover [FactionsUUID 4](https://github.com/FactionsU/UID), [SaberFactions](https://github.com/SaberLLC/Saber-Factions), Towny, Lands, RedProtect and PreciousStones. The Factions name also supports the older FactionsUUID adapter and MassiveCore boards. For MassiveCore, wilderness and the player's own faction are allowed, with safe zones and war zones excluded.
- [ProtectionLib](https://github.com/oraxen/protectionlib) supplies individual adapters for WorldGuard, GriefPrevention, PlotSquared, BentoBox, Residence, HuskClaims, HuskTowns, CrashClaim and NoBuildPlus. Plot roads are checked separately. Forks or API changes can make an adapter incompatible.
- iN_Blocks detects supported protection plugins automatically at startup and on `/in reload`. Servers without a claims plugin can build with the standard world and spawn checks. If a protection plugin is absent at startup, its claims cannot be checked.
- Other plugins can register `creeoer.plugins.in_blocks.main.BuildProtection` through Bukkit's ServicesManager. All registered providers must allow each block. A plugin that only listens for normal block placements will see the initial chest, with no guarantee of coverage beyond it. The cancellable `iNPlaceEvent` is also available for whole-build policies.

```java
getServer().getServicesManager().register(BuildProtection.class,
    (player, location, material) -> myClaims.canPlace(player, location, material),
    this, ServicePriority.Normal);
```

## Upgrading from 1.6

Back up the world and plugin data. Finish or cancel old builds first. Keep `schematics/` and `schematics.yml`. Old `.schematic` files use WorldEdit's legacy reader and recorded 1.6 directions are corrected by 180 degrees. Unindexed files default to north. New files use Sponge v3 `.schem`. Names allow 1–64 letters, digits, hyphens and underscores. Duplicate stems, including names differing only in case, block loading and deletion until you rename the files. Integrations using iNPlaceEvent can read sizeX, sizeY, sizeZ and getBlockRequirements() on the source schematic. Recompile users of getRegion() for WorldEdit 7 Clipboard in place of CuboidClipboard. Preview each import before use.

Reissue old build items with `/in give`. Names and lore alone no longer authorize builds. Old `currentBuilds.yml` records omit rotation, so they are left untouched. New jobs use `builds.yml` and player UUIDs. Review existing settings against `src/main/resources/config.yml`. Existing `Options.check-radius` values now apply symmetrically around the building.

## Build and test

Install a JDK 25 discoverable by Gradle. Run `.\gradlew.bat clean build` on Windows or `./gradlew clean build` on Linux and macOS. Output is `build/libs/iN_Blocks-2.0.1.jar`. The Gradle 9.9.4 wrapper verifies the distribution checksum. Spigot, WorldEdit and VaultAPI are compile-only. The JAR bundles ProtectionLib 1.8.1.

Gradle compiles Java 21 bytecode against Spigot 1.21.8 and WorldEdit 7.4.2. The minimum Bukkit API is 1.21.4. That version uses `PinkPetals` for survival costs. Later versions use `FlowerBed` and `LeafLitter`.

Run `test` for a quick check on 1.21.8. The full build runs the same tests against Spigot APIs from 1.21.4 through 1.21.11 and 26.1 through 26.4.1, using the WorldEdit 7.4.6 API for 26.x. To check a later Spigot API without changing the release target, run `.\gradlew.bat compatibilityTest "-PnewerMinecraft=26.4.1"` with the desired version.

Tests cover yaw boundaries, all 16 direction pairs, block-state rotation calls, cost rules, input validation, separate player previews, cancellation, item switching, protection denials and restart progress. The server objects are mocked. For an in-game check, use a rectangular hut with an offset door and stairs, try all four headings, compare the final build to the preview and repeat across a claim boundary as a non-owner. Verify a denied far corner consumes nothing and that revoking access mid-build stops the next write.
