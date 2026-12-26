# PolityCraft 1.0.0 — Handoff

An autonomous village-polity simulation plugin for Paper 26.3. Villagers found settlements from vanilla village bells, build their own towns, hold elections, trade, arrest each other, go to war and climb from Settlement to Kingdom — without a player needing to run them.

- **Project:** `D:\ads\Old World\Villager Plugin`
- **Output:** `target/politycraft-1.0.0.jar` (shaded, includes SQLite JDBC)
- **Java:** Paper API `26.3.build.245-stable`; JDK 25 at `D:\bin`
- **Persistence:** SQLite at `plugins/PolityCraft/polities.db` (WAL mode)

## Build & deploy

`D:\bin` is a flat JDK (no `bin\` subfolder), so `JAVA_HOME` alone is not accepted by Maven:

```bash
mvn -DskipTests -Dmaven.compiler.fork=true -Dmaven.compiler.executable=D:/bin/javac.exe clean package
```

Deploy = copy the jar to the server's `plugins/` and restart. The showcase server (`paper-fresh`) must always be restarted from its own folder:

```bash
cp target/politycraft-1.0.0.jar ~/.capy/work/paper-fresh/plugins/politycraft-1.0.0.jar
cd ~/.capy/work/paper-fresh && D:/bin/java.exe -Xmx2G -jar paper.jar --nogui   # launch detached
```

**Gotcha:** if a previous Paper process hung in "MoonriseCommon Awaiting termination…" (it can after `stop`), force-kill java first: `powershell "Get-Process java | Stop-Process -Force"`. A second server started while one is stuck will not log properly and RCON can connect to the wrong process.

## Live test environments

| What | Where |
|---|---|
| **Showcase server** (fresh world, 3 towns) | `~/.capy/work/paper-fresh`, port 25565, RCON 25575 / `politytest` |
| Old realm (Tarn/Kestrel, stopped, save intact) | `~/.capy/work/paper-realm` |
| Mock server (old smoke world) | `~/.capy/work/paper-smoke` |
| Test Minecraft client | `cd ~/.capy/work/mcclient && node launch.js` (joins as `Uanico`, quickPlay 127.0.0.1:25565) |

`mcclient` helpers: `rcon.py "<cmd>"`, `f2.ps1` (F2 screenshot → `%APPDATA%/.minecraft/screenshots`), `shot.ps1` (desktop grab), `ctl.ps1 "K:1B:120|M:200:0|S:400"`, `snap.sh <name> x y z yaw pitch` (tp + F2 + copies `shots_<name>.png`).

### Showcase server state (as left)
- **Wortley** (#1) — Village, centre 184 / 88 (founding centre was fixed to the bed cluster, not the bell chunk).
- **Birkdale** (#2) — Village, centre 792 / −392.
- **Paddock** (#20) — Village, centre ~216 / −424 (user-made village, detected).
- Time is **frozen at day**: `gamerule advance_time false` (in 26.3 the daylight-cycle gamerule was renamed — `doDaylightCycle` is rejected) + `time set day`. Without this, construction pauses at night because `ConstructionService.tick` only advances jobs when `tod < 13000 || tod >= 23000`.
- Config of the showcase server (`plugins/PolityCraft/config.yml`): `territory.founding-enabled: true` (bell-only founding restored), `villages.restore-missing-enabled: false` (world-PDC backup was restoring ghost towns — leave off).
- `gallery`: 61 blueprints pasted on a stone platform at x 5000..5230, z 3000..3180, y 140. **All bell blocks were removed from the gallery** (chapel, clock-tower, town-square, cathedral cells) — do not re-paste blueprints without clearing bells or the gallery founds ghost polities ("Greystone"/"Sorrel"). When cleaning ghosts: delete rows in every table with `polity_id` / pair ids, remove `villages-backup.yml`, and kill villagers near the gallery.

## Blueprint auditing tooling (`~/.capy/work/audit`)

- `sync_audit.py` — copies `src/main/java/service/BlueprintPlanner.java` into the audit copy with name-based `Tag`/`isSolid` patches (headless harness lacks Paper `Registry`), compiles, copies classes into `classes/dev/politycraft/service/`. **Run after every blueprint change**, then `BlueprintDump`.
- `BlueprintDump.java` — dumps all 136 plan variants to `blueprints.json`. Run: `java -cp "classes;$(cat cp.txt);D:/ads/Old World/Villager Plugin/target/classes" BlueprintDump`.
- `iso4.py` — **the multi-angle reviewer**: renders any blueprint from 4 rotations (integrated or 70°-ish axonometric, real palette) into `iso4/<name>_1.png` (2×2 quads) and `quad_sheet_*.jpg`. Usage: `python iso4.py 'council-hall#1' …`.
- `blueprint_viewer.html` — interactive three.js viewer (orbit, blueprint dropdown, real palette); regenerate via `python make_viewer.py`.
- `render_voxels.py` — old matplotlib mini-voxels (crude, used only for quick diagnostics).
- `world_render.py` / `render.py` — reads real region files (`paper-fresh/world/.../region`) and draws isometric renders of built structures (`worldrenders/`). Good for inspecting what was actually built (can filter leaves by wrapping `render.get_block`).
- **Detached-block check:** connected-components over the dump catches floating blocks (ends up in `blueprints.json` after sync+dump). Current state: only `paved-road` has detached decorative bits.
- `PlanAudit.java` / `BlueprintDump.java` in audit use mock Bukkit proxies (no Biome).

## Architecture map

```
src/main/java/dev/politycraft/
├── PolityCraftPlugin.java        wiring + scheduler
├── command/PolityCommand.java    /polity player + admin commands
├── data/PolityStore.java         SQLite schema + persistence
├── listener/                     Bukkit listeners (CrimeListener, ConstructionListener, …)
├── model/                        records/enums (Polity, SettlementState, Relation, Treaty, OffenseType, …)
└── service/
    ├── BlueprintPlanner.java     all building plans (~5k lines, largest design surface)
    ├── ConstructionService.java  plan jobs, site checks, placing, repairs, flood repair, farm hydration (+aqueduct water budget)
    ├── ExpansionService.java     site scoring, building demand, placement, expansion, walls
    ├── VillagerBehaviorService   per-villager state machine, movement, guards, golems, builder routine
    ├── NpcCrimeDirector.java     NEW — motive-driven NPC crime, organized rings, arson
    ├── MarketService.java         NEW — price index, wages, rations, luxury spending
    ├── IndustryService.java       NEW — iron → tools / arms
    ├── JailService.java          jails, pit jails, bail, labour, orphan-pit sweep
    ├── PoliticsService.java      elections, decrees, protests, strikes, riots, council blocs
    ├── EconomyService.java       tax/upkeep/treasury, contracts, player stalls, caravan payments
    ├── TradeRouteService.java    trade routes
    ├── CourierService.java       caravans, escorts, pack animals
    ├── WarfareService.java       war, breach/plunder, bell capture, annexation, weariness
    ├── MigrationService.java     housing, migration, marriages, births
    ├── VillageSimulation.java    civic cycle (founding, civic centre, treaties, flood repair, milestones)
    ├── VanillaVillageScanner.java
    ├── SignBoardService.java, ChronicleService.java, AvatarService.java,
    ├── TradeRoadService.java, RoleService/RoleAllocator, ChunkTicketManager,
    └── StorageService.java, VillageSaveService.java, …
```

Scheduler cadences (`config.yml` `simulation.*`): construction 10 ticks, routines 8, tactical 16, economy 200, civic cycle 400, audit 1200.

## Systems — current behaviour (what changed this session)

- **Founding:** any loaded chunk with a Bell founds a polity (bell-only again; no villager requirement). `territory.founding-enabled` toggle exists (default true). Founding **centre** = centroid of village beds around the bell (`VillageSimulation.civicCenterChunk`) so towns don't centre on bells sitting in ravines/caves. `villages.restore-missing-enabled` (default true) re-creates "missing" villages from world-PDC backup — disabled on showcase.
- **Crime (NpcCrimeDirector):** deterministic motive scoring per citizen — hunger (food ≤ 10), grudge (≥ 5 + unrest/approval/violent context), grievance (unrest/taxes/approval/homeless → vandalism, arson for HOTHEAD/RECKLESS at unrest ≥ 45), opportunity robbery (unwatched rich stores). Suspects walk to the target (smoke trail), then commit the act (stock withdraw, broken blocks, fire blocks, victim damage). Grudge drops by 4 after an assault. Crime rings (leader + up to 2, non-lawful adults, pop ≥ 10, unrest ≥ 20 or approval < 65) run protection rackets (EXTORTION) or storehouse heists (ORGANIZED_CRIME + CONSPIRACY). Arson: up to 3 fire blocks on a completed wooden building. **All player-facing chat announcements are disabled** (`announce()` is a no-op) — events still go to the event log (`NPC_CRIME` etc.) and guards still respond. New OffenseTypes: CONSPIRACY, EXTORTION, ORGANIZED_CRIME.
- **Markets (MarketService):** per-resource price index from stock vs tier target (`priceIndex`, 0.45–2.4); each civic cycle every adult earns 1 coin wage (from treasury), pays 1 coin for a ration back to the treasury (unpaid → grudge + `MARKET_HUNGER`), spends 2 coins if balance > 8. Player stall buy/sell batches scaled by price index, signs show scaled batches; caravans: receiver pays source (`IMPORT_PAYMENT`) at the receiver's local price. `/polity economy` prints market prices + mood + industry line. Purses in-memory.
- **Industry (IndustryService):** smithy/blacksmith-yard convert 1 iron → tools (cap, consumed by active build jobs) / arms (cap; militia +0.1 dmg per arm, max +1.5, consumed during war).
- **Aqueducts:** flowing aqueduct irrigates dry farms within radius 18 (`building.aqueduct-radius`); each watering drains a water budget (span × factor 2); refills only when natural water is beside the aqueduct; dry logs `AQUEDUCT_DRY`; `hydrateDryFarms` no longer waters without a flowing aqueduct. Water budget is in-memory (resets full on restart).
- **Roads:** completed trade road between two polities = +0.10 caravan speed (`TradeRoadService.hasCompletedRoad` → `TradeRouteService.hasRoadBetween` → `CourierService.caravanSpeed`).
- **Diplomacy:** trust drifts 1 toward 0 every 8 min unless an active trade pact/alliance; `/polity diplomacy` shows trust bands (hostile … allied).
- **Council blocs (was factions):** Civic / Merchant / Warden weights displayed in `/polity politics` + "Dominant bloc" policy line; `BLOC_SHIFT` event when dominance changes. (Still the same three stat sliders underneath.)
- **War:** declaring costs 20 coins (`war.declaration-cost-coins`); a successful breach plunders up to 4 food/wood/stone (`WAR_PLUNDER`); losing side takes weariness every 45 s (−1 approval/stability, +1 unrest). Existing: breach hits, bell capture strikes, war score, annexation, tribute, exhaustion truce.
- **Walls:** terrain-following again (`planWallEdge` per-column `surfaceY`, `prevBy≤` min for pillar base) — the "uniform height" experiment was reverted by the user because walls disappeared behind grass. Bounds from bounding box of all **claimed chunks**, recomputed whenever claims grow (`computeSettlementWallBounds` updates `lockedWallBounds` only when it expands). Gate now gets proper `facing=` data.
- **Walls queue caveat:** `buildDemandCandidates` only runs when active jobs < `expansion.max-concurrent-jobs` (3), and active jobs are currently piling up (see builder issue) so new wall edges are queued only once the backlog clears.
- **Builders:** selection = nearest active job (repairs first, then by distance to site), skips jobs whose next block chunk isn't loaded, skips jobs while sleeping. `ConstructionService.tick` is day-only and advances jobs only while a builder is within `building.builder-work-radius` of `builderWorkTarget`.
- **Pit guards:** "Guarding Pit" hold-station removed from `runMilitia` (no loitering at prison pits).
- **Market/economy stock targets:** tier-scaled treasury purchases (food `min(64, res/2 + tier*6)`, wood `28 + tier*16`, stone 100 from tier 5 / while homeless).
- Existing mechanics unchanged (still true): treaties auto-form by trust, golem guard route/waypoints, jail pits + orphan sweep, scaffold rescue, foundations 48/64 deep, flood reclaim, dry farm hydration, milestones (seeded from event_log), tier progression metrics.

## Blueprint changes this session (BlueprintPlanner)

Helpers added: `addSteppedSpire` (solid layers), `addPediment`, `addBattlementRing`, `addLanternCupola`, `addPorchColumns`, `buildHipRoof` (solid stepped hip).

- **jail-house** — rebuilt solid: deepslate-brick walls, polished quoins, real oak door, narrow 1×2 iron-bar slits per side wall, 2 back windows, 1×1 front windows; flat battlemented roof; interior cell partitions (iron bars), beds, cauldrons, lectern, armory, chained lanterns, signs. It reads as a fortified lock-up.
- **council-hall** — peripteral temple: 9×9 stepped stylobate, 16 columns around a 5×5 cella, entablature ring, gabled roof over both, pediments + gold emblems both ends.
- **courthouse** — round domed rotunda: closed circular wall via radius mask (`13 ≤ dx²+dz² ≤ 25`), glass windows, cornice, stepped dome (radius 4→3→2→cap), gold finial + banner; interior lectern, bench slabs, chest, bed, lanterns; door step + two lantern posts. No columns.
- **gatehouse** — rebuilt as proper arch with twin battlemented towers, banners on merlons.
- **guard-post** — 3×3 stone tower + 3×3 crenellated parapet (old 5×5 overhanging gallery removed).
- **clock-tower** — interior furnished (floors y+4/y+7, barrels, chest, crafting table, note block, lectern, bookshelf, lanterns), belfry floor, bell hung from an iron chain; clock faces use `TARGET` (the old `Material.CLOCK` was an *item* and broke placing).
- **stable-post** — rebuilt: solid plank rear + side walls on stone-brick plinth, log corners, hip roof + banner, two fenced stalls with hay **on the floor inside**, trough, barrels, hanging lantern, front hitching rail.
- **fence gates** — every fence-gate task now carries `facing=` (training-yard, apiary-garden, blacksmith-yard, farm-plot, perimeter wall gate — the latter picks axis from wall run).
- **Roof variety:** hip roofs now on trade-hall, bakery, apothecary, stable-post, fisher-hut, longhouse, leader-house/villa/estate, grand-library, builders-hq, warehouse, two cottage designs, courthouse(no—rotunda), council-hall temple, etc. Longhouse has a ridge smoke vent. Leader houses lost their gable beams (they floated with hips).
- **Other rebuilds:** house (jettied two-storey), townhouse (crow-stepped gable + awning), manor (hip + cupola + turrets), tavern-inn (dormers + chimney), warehouse (barn + hoist), lumberyard (shed), mine-shaft (headframe), mason-yard (crane), smithy (open forge canopy), fisher-hut (stilt deck), training-yard (targets), archive-hall (battlemented vault + stack tower), guild-hall (hipped + tower), library (tower + conical spire), chapel (spire), cathedral (twin pinnacles, rose window, buttresses), palace-keep (turret caps + crown), grand-library (hip + cupola + portico), senate-chamber (flat roof + dome + portico), treasury-hall (battlement + gold dome + pediment), trade-hall (hip + bunting), bathhouse (flat + dome + steam chimneys), barracks (battlements + turrets).
- **Detached-block audit** done (see above); only `paved-road` decor remains.
- **Blueprint audit pass (all 68 blueprints, BlueprintPlanner):**
  - beds moved out of walls / off the outside (house, courthouse, jail-house, leader-estate, manor roof raised +1 so the upper storey is habitable; townhouse lantern no longer overwrites the door upper half).
  - floating fixes: council-hall/courthouse/gatehouse/blacksmith-yard hanging lanterns hung from real ceilings, senate-chamber/treasury-hall pediments removed, apothecary/grand-library/leader-villa cupolas seated on roof plateaus, house flower pots on the rim, bells now carry `attachment=ceiling|floor` (chapel bell raised under its roof), bathhouse pool filled with water, paved-road lamp posts have foundations.
  - columned-facade builds rebuilt without glued-on columns: senate-chamber (battlemented hall + glass drum dome), treasury-hall (battlemented keep + gold dome), grand-library (hip + tall cupola), magistrate-office (hip-roofed civic house), library (steps + lantern posts instead of porch columns), manor porch = two posts + small gable.
  - farm-plot rebuilt (clean fenced irrigated 5×5 field, gate facing south, corner lamp posts, tools in corners); training-yard rebuilt (corner banner posts, target fence line, training dummies); granary-mill rebuilt (barn + 3×3 mill tower); grand-plaza colonnades mirrored on both sides; war-hq got a roof turret.
  - all wall signs now post-processed by `fixWallSigns` so every sign has a solid block behind it (previously wall signs sat inside wall cells and broke in-game).
  - audit tooling: `BlueprintDump2.java` dumps `blueprints_full.json` with blockData for all 4 facings; checks for bed headroom/parts, lantern/door/gate/sign support, bells, detached components — all clean.
- **User complaints still open at handoff:** "there are still bad blueprints" — user was about to enumerate. Likely suspects from the last 4-angle review that haven't been re-examined since: `senate-chamber` / `treasury-hall` / `grand-library` / `magistrate-office` still use bolted-on columned fronts on flat/hip roofs (the user hates "Roman column facade on a normal roof"); `grand-plaza`, `town-square`, `memorial-obelisk`, `apiary-garden`, `viewing-platform`, `windmill`, `herbal-conservatory`, `farm-plot`, `blacksmith-yard`, `smithy`, `granary-mill` are small/simple; some roofs still the standard gable (house/tavern/chapel/cathedral/granary/palace/town-hall/smithy). Use `iso4.py` + read the 4-angle quads before touching a blueprint.

## Known issues / open threads

1. **Builders stall in MOVE_TO_WORK** — `polity admin villagers <id>` shows builders "MOVE_TO_WORK(To X)" stuck at fixed positions for minutes; `polity admin debug <name-or-uuid>` (name lookup was added) returns e.g. `MOVE_TO_WORK | detail=To Cottage | target=null | badTargets=1`. Jobs sit at 0%. Suspects: `driveMove` bad-target backoff / pathfinder refusals (door, fence, terrain), not job selection (that was fixed). Until fixed, towns stop building once a job sticks — biggest gameplay bug outstanding.
2. **Wall/queue starvation** — demand (incl. walls) only evaluated when `activeJobs < maxJobs`; stuck jobs block new wall edges.
3. `ConstructionService.place` and tick now skip non-block materials (stale CLOCK plans).
4. **Crime rings/in-memory** — ring state resets on restart; no jailbreak action.
5. **Night stops building** — construction tick is day-only; showcase sets `advance_time false` + day.
6. **Pit jails**: stall/behaviour still flagged by user earlier ("guards in the prison hole" — fixed by removing guard station, re-check in-game).
7. **Towns' centres** were fixed for new foundations; existing towns keep old centres unless re-founded.
8. **`Republic`/`Government` etc / faction usage** — politics largely unchanged; council blocs are just stats.

## Known quirks / gotchas

- `gamerule doDaylightCycle` is invalid in MC 26.3 — use `gamerule advance_time false`.
- RCON `stop` may leave a Paper process stuck ("MoonriseCommon Awaiting termination"); kill java if needed before restarting.
- Audit headless harness: `Tag.*` / `m.isSolid()` trigger Paper `Registry` static init → `sync_audit.py` patches them; always run `sync_audit.py` before `BlueprintDump`.
- `Material.CLOCK` is not a block — never use for blueprint blocks.
- Per-player messages for NPC crime are disabled by design now (`NpcCrimeDirector.announce` no-op). `NPC_CRIME` events still in event_log.
- In-memory only: purses, industry tools/arms, aqueduct water budgets, crime ring state, highestMilestoneLogged (seeded from DB once).
- `paper-fresh/plugins/PolityCraft/config.yml` has `founding-enabled: true`, `restore-missing-enabled: false`. If ghosts ever reappear, scan the **whole** gallery area for `bell` blocks (a previous scan skipped odd z!) — bells found at (5026,148,3029) and (5130,144,3129) were the culprits, plus (5000,151,3030), (5052,150,3026).
- Deleting ghost polities: delete from every table with polity_id (and pair id columns: first/second/source/target/attacker/defender), delete `villages-backup.yml`, kill villagers near the ghost centre, then restart.
- Test screenshots/videos in `~/.capy/work/mcclient` (`*.png`, `*.mp4`), F2 screenshots in `%APPDATA%/.minecraft/screenshots`.
- Client relaunch: `cd ~/.capy/work/mcclient && node launch.js` (detached; wait ~35 s before RCON `list`).

## Quick recipes

```bash
# build
mvn -DskipTests -Dmaven.compiler.fork=true -Dmaven.compiler.executable=D:/bin/javac.exe clean package

# restart showcase server
cd ~/.capy/work/mcclient && python rcon.py stop ; sleep 8
cp "/d/ads/Old World/Villager Plugin/target/politycraft-1.0.0.jar" ~/.capy/work/paper-fresh/plugins/politycraft-1.0.0.jar
cd ~/.capy/work/paper-fresh && (D:/bin/java.exe -Xmx2G -jar paper.jar --nogui > /dev/null 2>&1 &)
sleep 28; cd ~/.capy/work/mcclient && python rcon.py "time set day"; node launch.js

# inspect / debug
python rcon.py polity admin list
python rcon.py polity admin inspect 1
python rcon.py polity admin villagers 1
python rcon.py polity admin debug Alden        # UUID or name substring
python rcon.py polity admin blueprint council-hall 1 5000 141 3000 south

# audit a blueprint from 4 angles
cd ~/.capy/work/audit && python sync_audit.py && D:/bin/java.exe -cp "classes;$(cat cp.txt);D:/ads/Old World/Villager Plugin/target/classes" BlueprintDump
python iso4.py 'council-hall#1'
# detached-block check: python (connected components on blueprints.json)
```

## Suggested next work

1. Fix the builder `MOVE_TO_WORK` stall (top priority — see Known issues #1) and therefore the job backlog blocking expansion/walls.
2. Check the remaining "facade-on-a-box" civic builds (senate-chamber, treasury-hall, grand-library, magistrate-office) — the user rejects glued-on columned fronts; rework into coherent forms (rotunda, domed hall, hipped hall without columns) and inspect from 4 angles in-game.
3. Review the small/plain blueprints the user may flag next: grand-plaza, town-square, memorial-obelisk, apiary-garden, viewing-platform, windmill, herbal-conservatory, farm-plot, blacksmith-yard, smithy, granary-mill, notice-kiosk, market-stall.
4. Verify walls expand around the full claim once the build queue drains (claim-bbox bounds logic is in place).
5. Verify marketplace/wages, caravan payments and aqueduct dry-out live once a town runs several cycles.
6. Optional crime follow-ups: persist crime rings, add a jailbreak action using `JailService.breakOutVillagersNear`.
7. Old orphan-pit/terrain damage bulk repair; full City → Kingdom climb verification.
