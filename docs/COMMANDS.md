# /polity command reference — PolityCraft V1.0.0

Base command: `/polity`. Dispatch: `PolityCommand.java:184` (`onCommand`).
Subcommand names are matched case-insensitively.

## Permissions

| Permission | Default | Grants |
|---|---|---|
| `politycraft.use` | everyone | `/polity` player subcommands |
| `politycraft.admin` | op | `/polity admin ...` (`PolityCommand.java:1378`) |

## Player subcommands

Dispatch switch at `PolityCommand.java:202`. No arguments or an unknown subcommand prints the usage line at `PolityCommand.java:194` / `PolityCommand.java:255`.

| Subcommand | Arguments | What it does | Handler |
|---|---|---|---|
| `info` | `none` | Status of the town at your position: tier, government, state (ORDER/PROTESTING/RIOT/FALLEN), chunks, active ticket, crest, leadership, treasury. | `PolityCommand.java:297` (info) |
| `gov / government` | `none` | Government of the town at your position: office holders, term remaining, approval, factions, decrees. `government` is an alias of `gov`. | `PolityCommand.java:454` (govInfo) |
| `politics` | `none` | Protest, strike, riot, anarchy and decree state of the town at your position. | `PolityCommand.java:551` (politicsInfo) |
| `economy` | `none` | Treasury, taxes, upkeep, stock, supply contracts, trade balance. | `PolityCommand.java:651` (economyInfo) |
| `history` | `none` | Recent chronicle events of the town at your position. | `PolityCommand.java:710` (historyInfo) |
| `chronicle` | `[town]` | Chronicle book for the town at your position or the named town. | `PolityCommand.java:689` (chronicleBook) |
| `trade` | `none` | Trade routes, couriers, surplus/deficit per resource. | `PolityCommand.java:732` (tradeInfo) |
| `diplomacy` | `none` | Relations with neighbouring towns: trust, treaties, war state. | `PolityCommand.java:760` (diplomacyInfo) |
| `war` | `none` | War state for the town at your position: combatants, score, cooldowns. | `PolityCommand.java:817` (warInfo) |
| `donate` | `<food|wood|stone|iron|emeralds> <amount>` | Deposits resources from your inventory into the town stock. | `PolityCommand.java:861` (donate) |
| `buy` | `<food|wood|stone|iron> [emeralds]` | Buys a resource from the local market with emeralds. | `PolityCommand.java:934` (buy) |
| `hire` | `<guard (12em) | builder (8em) | feast (6em)>` | Pays emeralds to the town for a civic service. | `PolityCommand.java:1002` (hire) |
| `repay` | `none` | Pays reparations for active charges against you in the local town. | `PolityCommand.java:1112` (repay) |
| `bail` | `<player>` | Pays bail for another online jailed player in the town that holds them. | `PolityCommand.java:1194` (bail) |
| `parley` | `none` | Offers a peace parley to the town at war you stand in. | `PolityCommand.java:1230` (parley) |
| `appease` | `none` | Pays 2 emeralds to settle an active strike or protest in the local town. | `PolityCommand.java:272` (appease) |

`/polity` typed from console or a command block prints `Player-only command. Use /polity admin.` (`PolityCommand.java:267`).

## Admin subcommands

Require `politycraft.admin` (`PolityCommand.java:1378`). Dispatch switch at `PolityCommand.java:1394`. Without a second argument, `/polity admin` prints the help block starting at `PolityCommand.java:1382`.

`<id>` is a polity id or name prefix. `polityId` in `blueprint` must be the numeric id.

| Subcommand | Arguments | What it does | Handler |
|---|---|---|---|
| `list` | `none` | Lists every polity with population, housing cap, active jobs, war state, status. | `PolityCommand.java:1512` |
| `inspect` | `<id>` | Full dump for one polity: chunks, treasury, leadership, simulation counters, pending jobs. | `PolityCommand.java:1562` |
| `villagers` | `<id>` | Lists residents of a polity with role, home, job, traits. | `PolityCommand.java:1775` |
| `history` | `<id>` | Chronicle events recorded for a polity. | `PolityCommand.java:1816` |
| `treasury` | `<id> <amount>` | Sets a polity treasury to `<amount>` (0 or greater). | `PolityCommand.java:1857` |
| `stores` | `<id> <food|wood|stone|iron> <amount>` | Sets one stockpile of a polity to `<amount>`. | `PolityCommand.java:1917` |
| `migrate` | `<id>` | Spawns one migrant in that polity. | `PolityCommand.java:1880` |
| `expand` | `<id>` | Forces the next territory expansion candidate. | `PolityCommand.java:1989` |
| `government` | `<id> <COUNCIL|MERCHANT_GUILD|WARLORD|THEOCRACY|REPUBLIC|FEUDAL_BARONY|MONARCHY|ANARCHO_COMMUNE>` | Sets the government type. | `PolityCommand.java:1944` |
| `election` | `<id>` | Runs an election immediately. | `PolityCommand.java:1969` |
| `protest` | `<id>` | Starts a protest. | `PolityCommand.java:1831` |
| `riot` | `<id>` | Starts a riot. | `PolityCommand.java:1844` |
| `save` | `<id>` | Restores order in a polity (clears protest/riot/anarchy). | `PolityCommand.java:1889` |
| `rename` | `<id> <name>` | Renames a polity. | `PolityCommand.java:1898` |
| `war` | `<attacker> <defender>` | Declares war from attacker on defender. | `PolityCommand.java:2001` |
| `peace` | `<a> <b>` | Ends the war between two polities. | `PolityCommand.java:2016` |
| `ticket` | `none` | Rebalances chunk tickets and prints active polities and ticketed chunk count. | `PolityCommand.java:1446` |
| `standard` | `<id>` | Places the standard at the polity center. | `PolityCommand.java:2027` |
| `wanted` | `list | clear <player>` | Lists wanted entries, or clears one player's charges. | `PolityCommand.java:2042` |
| `rescan` | `none` | Rescans loaded bell sites for new polities. | `PolityCommand.java:1456` |
| `saveall` | `none` | Saves every village to `villages-backup.yml` and world PDC. | `PolityCommand.java:1460` |
| `recover` | `none` | Restores missing villages from persistent backups. | `PolityCommand.java:1468` |
| `state` | `<aqueduct|industry|jail_pits|mill|politics|purse|road_dirt_tiles|trade_road_pairs>` | Prints the persisted runtime state namespace. | `PolityCommand.java:2094` |
| `bridge` | `[publish]` | Shows Strata bridge status, or republishes settlement claims. | `PolityCommand.java:1497` |
| `blueprint` | `<blueprint> <polityId> <x> <y> <z> [north|east|south|west]` | Queues one blueprint at the given coordinates. | `PolityCommand.java:2120` |
| `debug` | `<name-or-uuid>` | Dumps a villager's simulation state. | `PolityCommand.java:2206` |

## plugin.yml

`src/main/resources/plugin.yml:8-12` declares the base command `polity` with the player usage line (including `government` and `admin`). Tab completion: `PolityCommand.java:2282`.
