# PolityCraft V1.0.0

An autonomous village-polity simulation plugin for Paper 26.3. Villagers found settlements, build their own buildings, hold elections, trade, commit and punish crimes, and wage war against neighbouring polities — without needing a player to run them.

## Requirements

- **Paper 26.3** server (compiled against `paper-api` `26.3.build.245-stable`)
- **JDK 25** to build the plugin
- **Maven** 3.10+

## Build

```bash
mvn clean package
```

The build produces `target/politycraft-1.0.0.jar`. This jar is shaded, so the bundled SQLite JDBC driver is included; no extra libraries need to be installed on the server.

> On this machine the default `java` on `PATH` is Java 8. Set `JAVA_HOME` to the JDK 25 installation (for example `D:\bin`) before running Maven.

## Install

1. Copy `target/politycraft-1.0.0.jar` into the server's `plugins/` folder.
2. Start (or restart) the server.
3. Configuration and the SQLite database are created automatically under `plugins/PolityCraft/`.

## Features

- **Settlement growth** — bell-based polity discovery, chunk claims, chunk tickets, and tier progression: Settlement, Hamlet, Village, Town, City, Kingdom.
- **Construction** — tiered blueprints for housing, civic halls, libraries, workshops, farms, walls, gates, watchtowers, etc., with site scoring, land clearing, and upgrades. Building is funded from real stock: materials come from harvesting or trade with an existing neighbour, never from nothing.
- **Roads** — dirt paths laid between buildings; a clean path with no building overlap and no steep elevation change is modernized to stone once the town is developed enough and pays for it from its treasury.
- **Politics** — eight government types, elections, factions, approval, protest, strikes, riots, coups, anarchy, decrees, and ruler traits.
- **Economy & trade** — taxes, upkeep, treasury, supply contracts, linked storage containers, market stalls, trade routes, couriers, and trade roads.
- **Crime & justice** — witnesses, wanted levels, militia response, jails, forced labour, curfews, reparations, and escaped convicts.
- **Diplomacy & war** — trust, war declarations, gate/breach scoring, bell captures, annexation, and peace cooldowns.
- **Day/night routine** — villagers work by day and sleep at night in claimed beds.
- **Strata bridge** — publishes territory and footprints to the Strata geology plugin and repairs erosion damage (see [BRIDGE.md](BRIDGE.md)).

## Commands & Permissions

Base command: `/polity` (defined in `plugin.yml`).

### Player subcommands

Require `politycraft.use` (default: everyone).

| Command | What it does |
|---|---|
| `/polity info` | Town overview: tier, status, ruler, civic stats, stores, treasury, population, housing, growth, archive, contract, market, industry, standing. |
| `/polity gov [town]` | Government of the town you stand in, or the government directory when outside a town. Accepts a town name to query a specific town. |
| `/polity chronicle [town]` | Opens the written town chronicle book. |
| `/polity history` | Recent 20 chronicle events for the town you stand in. |
| `/polity politics` | Council blocs, decrees, active strike, protest or riot state, chain of command, recent elections. |
| `/polity economy` | Treasury, tax and upkeep, contract, market prices, housing. |
| `/polity trade` | Active trade routes for the town. |
| `/polity diplomacy` | Relations, trust, treaties. |
| `/polity war` | Active wars for the town. |
| `/polity donate <food|wood|stone|iron|emeralds> <amount>` | Donate 1–128 items to the town stores (or treasury for emeralds). |
| `/polity buy <food|wood|stone|iron> [emeralds]` | Buy town stock with emeralds (1–32). |
| `/polity hire <guard|builder|feast>` | Pay emeralds for a hired guard golem (12), a builder rush (8), or a town feast (6). |
| `/polity repay` | Pay reparations to clear your wanted status in the town. |
| `/polity bail <player>` | Pay the bail of a jailed player held in this town. |
| `/polity parley` | Pay the parley fee to end a war the town is fighting (after the minimum war time). |
| `/polity appease` | Pay 2 emeralds to appease an active strike or protest in this town. |

### Admin subcommands

Require `politycraft.admin` (default: OP).

```text
/polity admin <subcommand>
```

| Subcommand | Arguments | What it does |
|---|---|---|
| `list` | — | List all polities with tier, population, chunks, approval, stability, treasury, builds, status. |
| `inspect` | `<id>` | Full town report: location, population, ruler, civic health, economy and stock, architecture, active builds, roles, routines, diplomacy and trade. |
| `villagers` | `<id>` | Loaded residents with role, task, trait, grudge, position. |
| `history` | `<id>` | Last 16 chronicle events. |
| `treasury` | `<id> <amount>` | Set the town treasury. |
| `stores` | `<id> <food|wood|stone|iron> <amount>` | Set a town store. |
| `migrate` | `<id>` | Force one migrant to arrive. |
| `expand` | `<id>` | Expand the border by one candidate chunk. |
| `government` | `<id> <COUNCIL|MERCHANT_GUILD|WARLORD|THEOCRACY|REPUBLIC|FEUDAL_BARONY|MONARCHY|ANARCHO_COMMUNE>` | Change the town government. |
| `election` | `<id>` | Force an election. |
| `protest` | `<id>` | Start a protest. |
| `riot` | `<id>` | Start a riot. |
| `save` | `<id>` | Restore order to a fallen town. |
| `rename` | `<id> <name>` | Rename a town (3–32 safe characters). |
| `war` | `<attacker> <defender>` | Declare war. |
| `peace` | `<a> <b>` | End a war. |
| `wanted` | `list` / `clear <player>` | List wanted players, or clear a player's wanted entries. |
| `ticket` | — | Rebalance chunk tickets and report counts. |
| `rescan` | — | Rescan loaded village bell sites. |
| `saveall` | — | Back up all villages to `villages-backup.yml` and world PDC. |
| `recover` | — | Restore missing village records from backups. |
| `state` | `<aqueduct|industry|jail_labor|jail_pits|mill|politics|purse|road_dirt_tiles|trade_road_pairs>` | Dump a runtime-state namespace. |
| `standard` | `<id>` | Place the town standard at the town centre. |
| `blueprint` | `<blueprintKey> <polityId> <x> <y> <z> [north|east|south|west]` | Place a blueprint directly. |
| `debug` | `<name-or-uuid>` | Dump a resident's routine state. |
| `bridge` | `[publish]` | Show the Strata bridge status or republish territory claims. |

`<id>` accepts a numeric id, `#id`, or a town name (use underscores for spaces in names). Tab completion covers subcommands, ids, town names, resources, government types, and blueprint facings.

Full argument reference with handler locations: [docs/COMMANDS.md](docs/COMMANDS.md).

| Permission | Default | Purpose |
|---|---|---|
| `politycraft.use` | Everyone | Use `/polity` player commands |
| `politycraft.admin` | OP | Administration subcommands |

## Configuration

`src/main/resources/config.yml` is copied to `plugins/PolityCraft/config.yml` on first start and holds all balance knobs:

| Section | Controls |
|---|---|
| `territory` | Founding enabled, starting/max claim radius, buffer blocks, founding gaps |
| `chunk-tickets` | Which claimed chunks stay loaded |
| `simulation` | Tick cadences for construction, routines, tactical, economy, civic cycles, audits; stuck-escape limits |
| `visuals` | Villager prop presentation |
| `economy` | Stock cap, yields, guard costs, repair cooldown, market and industry switches |
| `building` | Site clearance, slope limits, builder radius, upgrades, aqueduct settings |
| `expansion` | Concurrent jobs, blocks per tick, tier population thresholds, demotion grace, job stall |
| `migration` | Housing caps, arrivals, breeding, couples, child growth |
| `politics` | Terms, protest, strike, coups, riots, anarchy, celebrations, parley cost, noticeboard refresh |
| `trade` | Distance, surplus/deficit thresholds, batch size, dispatch cooldown, escorts |
| `crime` | Witness/hearing ranges, wanted duration, response/pursuit radii, jails, curfews, labour, NPC crime, alarm gate locks, reparations, militia and horse guards |
| `war` | Declaration costs, war duration, breach/bell/kill scoring, annexation, peace cooldowns |
| `villages` | Restore-from-backup switch |
| `bridge` | Strata bridge publishing and erosion repair settings |

## Project Layout

```text
pom.xml
src/main/java/dev/politycraft/
├── PolityCraftPlugin.java    Plugin entry point and service wiring
├── bridge/                   Strata bridge
├── command/                  /polity command and admin subcommands
├── data/                     SQLite persistence (PolityStore, WantedTable)
├── listener/                 Bukkit event listeners
├── model/                    Immutable data records and enums
└── service/                  Simulation engine (construction, expansion, politics, economy, crime, war, etc.)
src/main/resources/
├── plugin.yml
└── config.yml
src/test/java/dev/politycraft/  JUnit tests
```

Release notes for this version: [docs/RELEASE-V1.0.0.md](docs/RELEASE-V1.0.0.md).

## Notes

- Persistence is a local SQLite database (`polities.db` in the plugin data folder) using WAL mode.
- Guards and villagers never teleport for a task; they move through normal pathfinding.
- Building materials trace to real harvesting or to trade with an existing neighbour; no resource is created without a source.
- Roads start as dirt paths; stone modernization requires a developed town, clean path, and treasury payment.

## Strata bridge

PolityCraft can run alongside the Strata geology plugin on the same Paper server. It publishes
settlement territory, structure footprints and farmland footprints so Strata leaves them out of
erosion, and listens for `TerrainChangedEvent` to record `EROSION_STRUCK` chronicle events and
queue repairs for any damaged structure blocks.

See [BRIDGE.md](BRIDGE.md) for the wire format, API, config keys and the unified server path.
