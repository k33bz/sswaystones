# Changelog

## 1.3.2+k33bz.16 — One waystone per village with Lithostitched 2

- **One waystone per village holds again with Lithostitched 2.x.** Lithostitched 2 moved the class this mod wraps its shrine in. The lookup failed, the server logged "its element limit could not be used", and shrines were added with no limit: one Towns and Towers village held eight. The class is now found next to the one Lithostitched's own API returns, which works for 1.x and 2.x.
- Only newly generated villages change.
- Checked on Minecraft 26.4.1 with Lithostitched 2.0.9, Terralith 3.0.0 and Towns and Towers 1.13.13: 68 villages of 34 types placed on the same seed held up to 13 waystones each before, and none (29) or one (39) after.

## 1.3.2+k33bz.15 — Waystones in the wild

Waystones now generate outside villages, in new chunks. The same structures are on every Minecraft line.

- **Twelve kinds of landmark, sixteen structures**: wayside shrines in five local styles, stone circles, wizard towers of three to five storeys with loot (and ruined ones), lighthouses on beaches, a mud-brick landing on stilts in mangrove swamps, a resin shrine in the pale garden, a red sandstone arch in the badlands, a prismarine shrine on a sea stack, a tuff cairn on peaks, an outpost in the Nether and an obelisk in the End. All twelve waystone styles are now used by worldgen; before, ten of them never generated.
- **A landmark's waystone belongs to the server.** It has no owner until a player uses it. It then becomes a server-owned waystone named after the place ("Eventide Tower"), with an icon for its kind: everyone can travel to it, only `sswaystones.create.server` can break or edit it, and it counts toward nobody's limit. An unfound one cannot be mined away either. Finding one needs no permission. Village shrines are unchanged: the first player to use one owns it. `public_landmarks: false` makes landmarks work the same way.
- **The structures are a built-in data pack, on by default**, also on a world made with an older version (the server logs "Found new data pack sswaystones:wild_waystones, loading it automatically"). `/datapack disable "sswaystones:wild_waystones"` and a restart turn them off.
- **The Nether outpost has a spire.** The Nether gives a structure no surface to stand on, so the outpost is placed at lava level, where 57 of 100 sampled spots were open. The spire reaches up through the caverns above with a door every eight blocks and a ladder down to the waystone; 93 of 100 spots were open somewhere along it.
- **Data packs can mark their own landmarks** with `landmark:"<name>"` on the waystone's block entity in a template.
- `/waystonesettings testuse` (admin): the same as right-clicking the waystone block the caller stands in or on, for the test harness.
- `scripts/build_structures.py` writes every template and worldgen file of the pack, checks each block state against a Minecraft block report, and `--check` fails when the committed pack is out of date. The pack holds only file kinds whose format is the same on all four Minecraft lines: Minecraft 26.4 changed the format of loot tables and of processor rules, and a pack with a file the game cannot parse stops the server from starting. So the tower chests use the vanilla stronghold library loot, and the cracked bricks are part of the templates.
- The server test covers the pack (42 checks, from 23): it is enabled by default and matches what the script writes, all 23 templates place with their waystone marked, and each of the 16 structures assembles from its pools with exactly one waystone.

Checked by hand on Minecraft 26.1.2 in a default world: all sixteen structures are found by `/locate`, generate with one waystone, and sit on the terrain (the sea stack three blocks clear of the water, the mangrove landing at the water line).

## 1.3.2+k33bz.14 — Placement, access settings, names, config, release pipeline

The rest of the fixes from the second review. The same fixes are on every Minecraft line.

- **A refused placement no longer leaves a waystone behind.** The block was placed first and registered second, so a placement refused for the permission or for `waystone_limit` still left a waystone block with no owner, and the next player to click it owned it. The placement is now refused before the block exists and the item stays in the stack.
- **A village shrine can be claimed at the waystone limit.** Using an unclaimed shrine went through the same rule as placing a waystone, so a player at the limit could not use a shrine at all until somebody else had clicked it. The first player to use a waystone nobody placed (a village shrine, or one set by command) now owns it whatever their count; it then counts toward their total like any other. The `sswaystones.create.place` permission is still needed.
- **`/sswaystones remove` removes the block for every style.** It only broke the default stone waystone. For the other eleven styles the record was deleted and the block stayed, ownerless.
- **Saving settings no longer changes who can use the waystone.** The dialog and the Bedrock form send the access mode with every save, so renaming a team waystone moved it to the editor's own team, and re-saving a global waystone cleared its team. A mode the waystone already has is now left alone. To move a waystone to the team you are on now, set it to Private and then to Team.
- **Team access can always be turned off.** The Team toggle was hidden from an owner who had left their team or lost `sswaystones.create.team`, which left their old team able to teleport in with no way to stop it. The toggle now stays while the waystone has a team, turning it off needs only the right to edit, and `team:false` works the same way in `/waystonesettings apply`. Turning it on reads the team at the click, not when the menu was drawn.
- **The Bedrock settings form checks rights when it is answered.** It used the permissions the player had when the form opened, so a mode could still be set after the permission was revoked, and a server-owned waystone could be demoted by a manager without `sswaystones.create.server`.
- **Names can no longer be blank, invisible or reordered.** Zero-width characters, the bidirectional overrides that reorder the text around a name, line separators and broken halves of emoji are removed, surrounding spaces are trimmed, and a name with nothing visible in it is refused and the old name stays.
- **Quotes in a name survive the dialog.** With `settings_ui` set to `dialog`, a name containing `'`, `"` or `\` gained a backslash on every save: "Matt's Base" became "Matt\\'s Base", then worse.
- **A configuration file with a mistake in it is left alone.** A typo in `sswaystones.json` put every setting back to its default (so no waystone limit) and the file was then overwritten with those defaults when the server stopped. The server now logs an error naming the file and does not write over it. Fix it and run `/sswaystones config reload`.
- **New waystones get real names on a fresh install.** With no configuration file yet, the name lists were never loaded and every waystone placed before the first restart was called MISSINGNOMISSINGNO. An unknown `random_name_language` now falls back to English, and a `null` or negative value in the file is replaced by the default.
- **The `remove_waystone_recipes` data pack exists again.** It was never offered by the game because its folder was missing from the jar. `/datapack enable "sswaystones:remove_waystone_recipes"` makes waystones and Portable Waystones uncraftable.
- **Waystones send far fewer packets.** Every waystone re-sent its floating icon to every player in range on every tick.

CI and release pipeline (no mod change):

- **The release workflow is three jobs.** The build, the real-server test and the publish step ran in one job with a write token, and the test downloads and runs a Minecraft server, the Fabric launcher and the newest fabric-api. Now the build job makes the jar, the server-test job runs it with a read-only token, and the publish job, which builds and runs nothing, takes the jar from the build job and checks its SHA-256 before creating the release.
- **The build workflow runs with a read-only token.** Only a separate `badges` job, which runs the two badge scripts and nothing else, may push.
- **Release notes are found when a changelog heading has a subtitle.** The four `k33bz.12` releases all said only "See CHANGELOG.md." A release whose version has no changelog section now fails before anything is published.
- **The server test checks more** (23 checks, from 14): all twelve shrine templates, not five, and that each has a waystone block where the template puts one; that waystones are wither-immune through the block tag; that the `remove_waystone_recipes` pack is offered; and a recipe, loot table or tag that fails to load now fails the run. The fabric-api download is checked against the SHA-512 Modrinth lists.
- **Gradle wrapper**: the distribution checksum is pinned and both workflows validate the wrapper jar.

## 1.3.2+k33bz.13 — Stale viewers, viewer cost, creative break, saving

Fixes from a second review of the fork. The same fixes are on every Minecraft line.

- **A viewer left open no longer works from anywhere.** The waystone menu stayed usable after you walked away from the waystone, so one click at a waystone was a teleport to keep for later, with no Portable Waystone. The menu and its settings screens now close when you leave the waystone or put the Portable Waystone away, a click is checked again when it arrives, and a Bedrock form answered away from the waystone is ignored. Managers (`sswaystones.manager`) are exempt, so `testopen` and remote `apply` still work.
- **Opening the viewer is cheap and rate limited.** Every open worked out the hash of every waystone on the server (a SHA-256 and 33 string formats each) and searched the player's whole discovered list once per waystone, and nothing limited how often a client could ask. A client spamming right-click could stall a server that had many waystones. Hashes are now worked out once, the discovered list is a set, and right-clicking a waystone or using a Portable Waystone opens the viewer at most once every 5 ticks per player.
- **Creative-mode players can no longer break server-owned waystones.** The protection only stopped the survival mining animation, which creative mode never asks for. Breaking a server-owned waystone now needs `sswaystones.create.server` in every game mode.
- **Edits are saved when they are made.** Waystone data was marked for saving whenever it was read, not when it changed. An edit made just after an autosave was lost if nothing touched a waystone again before the server stopped, and the file was rewritten at every autosave whether or not anything had changed. Changes now mark the data themselves.
- **A copy of the waystone file is kept.** Minecraft replaces a saved-data file it cannot read, for example after the server was killed in the middle of a save, with an empty one. Ownership is stored nowhere else, so every waystone became ownerless and went to whoever clicked it first. Each start that loads waystone data now copies the file to `waystones.dat.bak` beside it, and a start that loads nothing while that copy exists logs an error saying where the copy is.
- A scoreboard team with an empty name can no longer match waystones that have no team.

## 1.3.2+k33bz.12 — One waystone per village with Lithostitched; Terralith and Towns and Towers villages

- **One waystone per village now holds when Lithostitched is installed.** Lithostitched (a library Terralith and other worldgen mods need) replaces the game's village assembler with its own, so this mod's one-per-village rule never ran on such servers and a village could hold two or three shrines. The shrine is now registered through Lithostitched's own per-structure limit when that mod is present; without it the existing rule applies as before. A village still gets a shrine by chance, so the result is none or one.
- **Villages from Towns and Towers and Terralith can get a shrine.** Until now only the five vanilla village types did. The shrine is added to every Towns and Towers dead-end pool and to Terralith's fortified and desert villages, in the style closest to the village (desert, snowy, taiga, savanna or plains). These use dead-end copies of the shrine, so one never grows vanilla streets out of a modded village.
- Only newly generated villages change.
- Checked on Minecraft 26.1.2 with Lithostitched 1.7.13, Terralith 2.6.2 and Towns and Towers 1.13.11: of 43 naturally generated villages 26 held one shrine and 17 none, and placed Terralith and Towns and Towers villages generated with shrines. Unit tested (`VillagePoolsTest`).

First release of the `main` line on Minecraft 26.4 (these notes sat under "Unreleased" below k33bz.11):

- **Merged upstream 1.3.3 (26.4).** Permissions are now checked through Fabric's own permission API (upstream's `WaystonePermissions`) instead of the bundled `fabric-permissions-api`, which is no longer shipped in the jar. Node names are unchanged for LuckPerms (5.5.95 or newer on 26.4): `sswaystones:create/global` is read as `sswaystones.create.global`, and so on. Other permission mods need to support Fabric's permission API v1.
- **Owner heads resolve on the client** (from upstream): the head icon carries only the owner's UUID, so the server never contacts Mojang for skins. The fork's skin cache is removed. Bedrock forms use `headshot.skin` for avatars.
- **Minecraft 26.4.1.** `main` now targets 26.4.1 (loader 0.20.1, fabric-api 0.170.0+26.4.1, polymer 0.19.1+26.4.1, sgui 2.3.0+26.4, Loom 1.20, Gradle 9.9.4); 26.3 moved to its own `26.3` branch. 26.4 replaced the command API: raw Brigadier argument types and plain lambdas in `requires(...)` now fail when the command tree is built. Commands use Minecraft's `StringArgument`, and the permission checks go through `CommandPermissions.admin(node)` (Fabric's `PermissionPredicates.custom` around the same fabric-permissions-api check, so the permission nodes are unchanged). server-translations-api has no 26.4 build yet; 3.2.0+26.3 loads and works on 26.4.1. Server test: 14/14 on 26.4.1.

## 1.3.2+k33bz.11

- **Far fewer waystones in villages.** The village waystone piece was added to each village's street-end pool with weight 4, against four vanilla end caps at weight 1, so about half of all dead-end streets ended in a waystone and one village could hold many. The weight is now 1. Only newly generated villages change.

## 1.3.2+k33bz.10

Security fixes from a review of the fork. Same fixes on `main` (26.3), `26.2` and `26.1`.

- **Waystone head icons no longer stall the server.** Building an owner's head icon called Mojang's profile service (`SessionService.fetchProfile`) on the server thread: a blocking HTTP request per icon. Paging the viewer, or every tick with `physical_icon_display` on, could freeze the server for as long as Mojang took to answer, or longer when it was down. Skins are now fetched on a background thread and cached (refreshed hourly; a failed lookup is retried after five minutes). The first view shows a plain head and the skin appears the next time the icon is drawn.
- **`/waystonesettings apply` is no longer a free portable waystone.** It checked edit rights but then reopened the waystone viewer wherever the player stood, so anyone who knew one of their own waystone hashes could teleport from anywhere. It now only works within reach of the waystone (managers may still apply from afar), and it never opens the viewer remotely.
- **Teleports are re-checked when you click.** The viewer only checked combat and access when it opened. Now, at click time, a teleport is refused if you are in combat, if the waystone was removed, or if you lost access to it while the menu was open. Experience is charged last, so a refused teleport costs nothing.
- **Paranoid teleport never breaks or places blocks.** It used to break the block above the destination waystone *with drops* and fill air under it with cobblestone, ignoring claims, so anyone allowed to teleport could empty a chest stacked on someone else's waystone. Now a waystone with no safe spot beside it (solid ground, two clear blocks, no lava or fire) refuses the teleport when `paranoid_teleport` is on. With it off, you land on the waystone as before. `paranoid_teleport_unremovable_blocks` is no longer used.
- **Bedrock forms run on the server thread.** Floodgate delivers form responses off the server thread, and the forget and settings handlers changed player and waystone data there. All form handlers now hop to the server thread first, and the settings form re-checks edit rights when it is submitted.
- New messages: `error.sswaystones.no_access`, `no_safe_spot` and `too_far`, in all 13 languages.
- **Each line only loads on its own Minecraft version.** `fabric.mod.json` declared `"minecraft": ">=<version>"`, so the 26.1 jar claimed to run on 26.2 and 26.3 and would load there and crash. It now declares `~<version>` (26.1 jar: 26.1.x only, and so on).
- **Edit menus re-check rights on every click.** The Java name, icon and access-settings menus, and the admin "steal" button, checked permissions only when they opened. If an admin took the waystone over, or a permission was revoked, while the menu was open, the player could still change it.
- **Formatting codes are stripped from waystone names.** Bedrock forms and `/waystonesettings apply` let `§` codes and control characters through, so a name could fake colours, obfuscate itself or break across lines in everyone's viewer and on the hologram. Every name, including ones already saved, is now cleaned (`WaystoneNames`, unit tested).
- **Forgetting a waystone really forgets it.** Placing a waystone added it to the creator's discovered list twice (on creation and on the first right-click), and forgetting removed only one copy, so the waystone stayed usable. Duplicates are no longer added, every copy is removed, and saves with duplicates are cleaned when loaded.
- **Withers and the Ender Dragon can't break waystones.** All waystone blocks are in the vanilla `wither_immune` and `dragon_immune` block tags, through a new `sswaystones:waystones` tag. TNT already couldn't break them.
- **`/waystonesettings apply` no longer reveals where waystones are.** A waystone hash is the SHA-256 of its position, so anyone can compute one, and "not found" versus "no permission" told players whether a waystone stood at any coordinates they tried. Both now get the same answer.
- README: recommends setting `waystone_limit` on public servers (default stays `0`, unlimited) and describes the new paranoid teleport behaviour.

CI (no mod change):

- **Real-server CI test** (`scripts/server_test.py`, adapted from Sanctuary's): every push and PR boots a real
  Fabric server on the newest release of the branch's Minecraft line (the 26.1 line tests 26.1.2, what servers
  run) with the newest fabric-api, and checks through the console that sswaystones initializes and injects its
  village pieces, that `/sswaystones` and `/sswaystones list` answer, that all five village waystone templates
  load and place, that a waystone block placed by command ticks cleanly, that a plains village generates
  through the injected pools, and that no mixin or tick error reaches the log.
- **README badges per release line** (`main` 26.3, `26.2`, `26.1`): build, mod version, the Minecraft release
  tested, Fabric loader, fabric-api, Polymer and the server-test count. CI writes shields.io endpoint JSON to an
  orphan `badges` branch on pushes to a release line only (`scripts/publish_badges.py`,
  `scripts/commit_badges.sh`).
- **Release workflow** (`.github/workflows/release.yml`): pushing a tag `v<mod_version>+<minecraft_version>` on a release line checks the tag against that commit's `gradle.properties` and branch, builds, runs the real-server test, and publishes `sswaystones-<mod_version>+<minecraft_version>.jar` (with a `.sha256`) as a GitHub release, with notes taken from this changelog. The build names every line's jar the same, so the Minecraft suffix is what tells them apart. Only `main` releases are marked latest.

## 1.3.2+k33bz.9

- Translations for zh_cn, zh_tw, ru_ru, es_es, es_mx, pt_br, de_de, ja_jp, fr_fr, fr_ca, ko_kr and pl_pl. A unit test keeps them in step with en_us.
- Fork code is now maintained on `main` (26.3), `26.2` and `26.1`.

## 1.3.2+k33bz.8

- A server-owned waystone shows the icon an admin chose, and the globe only if none was chosen. Global waystones always show the globe.
- `/waystonesettings icon <hash> <item>` sets a waystone's icon from the console.

## 1.3.2+k33bz.7

- Only admins can edit a server-owned waystone. Its original owner could still rename it and hide its name.

## 1.3.2+k33bz.6

- Team waystones use their team's colour in the viewer list and on the hologram.

## 1.3.2+k33bz.5

- Waystone names in the viewer list are coloured by access: gray private, aqua team, green global, gold server.

## 1.3.2+k33bz.4

- A non-admin can no longer demote a server-owned waystone to private or global through the settings dialog or `/waystonesettings apply`.

## 1.3.2+k33bz.3

- The Change Icon button is crossed out while a globe marker overrides the icon.

## 1.3.2+k33bz.2

- Global and server-owned waystones show a globe head in place of the owner's icon. Config `access_mode_icons` turns this off.

## 1.3.2+k33bz.1

- Native settings dialog for Java players, enabled with `settings_ui: "dialog"`. Name, access and hide-name in one form.
- One Access selector (Private / Team / Global / Server-owned) in the dialog and the Bedrock form instead of three toggles.
- Hide Name toggle, from Hellscaped's upstream PR #51.
- Viewer: page arrows only when there is more than one page, left/right-click hints on entries.
- `/waystone remove` no longer crashes on a waystone in a removed dimension.
- Unit tests and a build pipeline per Minecraft version.
