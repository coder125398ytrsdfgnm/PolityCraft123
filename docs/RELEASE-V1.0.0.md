# PolityCraft V1.0.0 — Release Notes

V1.0.0 is the first finished release of PolityCraft. The earlier 2.3 label was a work-in-progress
build number. V1.0.0 completes the six gameplay fixes on the creator's P0 slate and the systems,
content, test and documentation work behind them.

## Version stamp

| Place | Value |
|---|---|
| `pom.xml` (`<version>`) | `1.0.0` |
| `src/main/resources/plugin.yml` (`version`) | `'1.0.0'` |
| Plugin start log | `PolityCraft 1.0.0 enabled: polities=… activeTickets=…` |
| Built artifact | `target/politycraft-1.0.0.jar` (shaded, includes SQLite JDBC) |

Paper API target: `26.3.build.245-stable`. Java toolchain: JDK 25. Database: SQLite
`plugins/PolityCraft/polities.db` (WAL mode).

## What V1.0.0 changes

### P0 — gameplay fixes

| Item | Change |
|---|---|
| P0-1 Resources out of nowhere | Every material in a town store traces to real harvesting or trade with an existing neighbour. On an empty superflat with no trees, no quarry and no neighbours, no wood or stone goods are created and wood/stone builds cannot be funded. |
| P0-2 Night | Villagers claim beds and sleep at night instead of standing and jumping in place. |
| P0-3 Roads | The plugin no longer lays stone roads up front. New roads are dirt paths; a path is modernized to stone only when it does not cut buildings, has no steep elevation change, and the town is developed enough and pays the coin cost from its treasury. |
| P0-5 Priorities | Housing (beds) outranks markets, farm plots, civic buildings and all other builds in the planner. |
| P0-6 Wall altitude | Wall height follows the local terrain: walls no longer climb far above or sink far below the ground they enclose. |
| P0-7 Site selection and connectivity | Mountain stairs are planned only on real mountain terrain; gate-houses only where a real wall gate exists; paths are planned to terminate at a real destination. |

### Systems, content, tests and documentation

- **Systems (W8):** persistence, save/load, commands and config audited; no error-level log noise.
- **Content (W7):** additional buildings, behaviours and events wired into the simulation loop;
  town endings documented and tested.
- **QA (W9):** JUnit suite under `src/test/java/dev/politycraft/` plus in-game verification
  evidence for each P0 item.
- **Polish (W10):** command messages rewritten in plain data form (no narrative or flavour text),
  /polity help and tab completion matched to implemented subcommands, README and release notes
  rewritten for V1.0.0.

## Command surface

`/polity` provides 16 player subcommands and 26 admin subcommands. The full argument table is in
[README.md](../README.md#commands--permissions). Usage:

- Player: `info`, `gov`, `chronicle`, `history`, `politics`, `economy`, `trade`, `diplomacy`,
  `war`, `donate`, `buy`, `hire`, `repay`, `bail`, `parley`, `appease`.
- Admin (`politycraft.admin`): `list`, `inspect`, `villagers`, `history`, `treasury`, `stores`,
  `migrate`, `expand`, `government`, `election`, `protest`, `riot`, `save`, `rename`, `war`,
  `peace`, `wanted`, `ticket`, `rescan`, `saveall`, `recover`, `state`, `standard`, `blueprint`,
  `debug`, `bridge`.

## Release checklist

| Step | Acceptance check | Status |
|---|---|---|
| Version stamp | `pom.xml`, `plugin.yml` and start banner all read `1.0.0`; jar is `politycraft-1.0.0.jar` | done |
| Build | `bash /d/capy/gic/misc-state/build.sh` prints `GOOD <bytes> <classes> ...politycraft-1.0.0.jar` | done — GOOD 15340418 bytes, 88 classes, `politycraft-1.0.0.jar` (14:44Z) |
| Jar contents | Built jar contains `plugin.yml` with `version: '1.0.0'` and the shaded SQLite driver | done — in-jar `plugin.yml` version `1.0.0` |
| Server load | Jar copied to the server's `plugins/`, server starts, log shows `PolityCraft 1.0.0 enabled` with no error lines | done — gallery loaded `politycraft-1.0.0.jar` (md5 dd109794…), log `[16:25:05] PolityCraft 1.0.0 enabled: polities=6 activeTickets=150`; `/polity admin`, `/polity admin state`, `/polity admin bridge` verified via RCON |
| JUnit suite | `mvn test` green | pending final build |
| P0 evidence | Each P0 item has a passing test or a reproducible in-game proof recorded in the QA and inspection records | pending inspection |
| Polish scan | No `TODO`/`FIXME`/`XXX`/`HACK` in `src/main/java`; no narrative strings in command messages, config or signs | done — 0 TODO hits, 0 `System.out`/`printStackTrace`, 0 lore/narrative lines; 17 exclamation-tone messages logged in `handoffs/gic3/findings/W10-5-narrative-scan.md` |
| Docs | README carries no stale 2.3 references and documents every implemented subcommand; BRIDGE.md and HANDOFF.md carry V1.0.0 jar names | done |
| Board sign-off | 4/5 Board approval of the final plugin | pending |

Items marked pending are completed by the owning worker team and verified by the inspection team
before the Board signs off. This file is updated as the final steps land.
