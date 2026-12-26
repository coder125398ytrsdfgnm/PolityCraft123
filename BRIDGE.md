# PolityCraft ↔ Strata bridge

Both plugins run together on one Paper 26.3 server:

- **Unified server directory:** `~/.capy/work/paper-unified` (copied from `paper-fresh`, same world and saves)
- **Plugins in `plugins/`:** `politycraft-1.0.0.jar`, `strata-0.1.0.jar`
- **Start:** `cd ~/.capy/work/paper-unified && D:/bin/java.exe -Xmx2G -jar paper.jar --nogui`
- **Ports:** game `127.0.0.1:25565`, RCON `127.0.0.1:25575` (password `politytest`)

The two jars stay independent (no compile dependency, no shared classes): every call crosses
plugin class loaders through reflection, and Strata also fires a normal Bukkit event.

## Contract

### PolityCraft → Strata: settlement claims

PolityCraft publishes its claims to Strata every 200 ticks (`bridge.publish-interval-ticks`) and
on startup through `StrataPlugin#publishClaims(String source, String payload)`. The payload is
line-oriented text:

```
T <world> <chunkX> <chunkZ> <polityId> <label>                   claimed settlement territory
S <world> <minX> <minZ> <maxX> <maxZ> <polityId> <label>          built structure footprint (padded 1 block)
F <world> <minX> <minZ> <maxX> <maxZ> <polityId> <label>          farmland footprint (padded 1 block)
```

Strata parses the snapshot into `dev.strata.bridge.SettlementClaims` and freezes matching
columns in `Grid.frozen`, the same mechanism used for player-placed columns. Every erosion
process (hydraulic, meander, coastal, slope relaxation) skips frozen columns as sources and
targets. Columns frozen by claims are counted in the tile log as `protectedColumns=`.

- `bridge.protect-territory` (Strata config, default `true`) — freeze every column in claimed chunks (`T`).
- `bridge.protect-structures` (Strata config, default `true`) — freeze every column inside `S`/`F` boxes.

`/strata inspect [x z]` reports the column's protection as `player column (frozen)` or `claim: territory|structure|farmland (frozen)`.

Claim boxes are indexed per chunk when a snapshot is published, so a per-column protection
query only tests the boxes that can contain it. Every column in a tile is queried on read,
so this keeps the bridge cost flat as the number of settlements and footprints grows.

Authored (player) columns are stored in `plugins/Strata/authored.txt`: each newly recorded column
is appended to the file the moment it happens (block placement, piston-moved blocks, emptied
buckets), and the file is compacted atomically on shutdown, so a crash cannot lose a player build's
protection.

### Strata → PolityCraft: terrain changes

When a tile pass changes blocks (or skipped protected columns), Strata fires on the main thread:

- **Bukkit event:** `dev.strata.bridge.TerrainChangedEvent` (in Strata's jar; listen with a normal
  `@EventHandler` if you compile against Strata).
- **Cross-loader callback:** `StrataPlugin#addTerrainListener(String id, TerrainListener listener)`.
  PolityCraft registers a reflection proxy under the id `PolityCraft`.

The payload `TerrainChangeBatch` carries `world`, `tileChunkX`, `tileChunkZ`, `epochs`,
`changedBlocks`, `protectedClaimColumns`, and a list of `TerrainChange(x, z, oldTop, newTop,
oldWater, newWater, oldSurface, newSurface, blocks)`.

PolityCraft's `StrataBridge` handles each batch:

1. Logs `[Bridge] Strata left N protected settlement columns untouched in tile X,Z`.
2. For every changed column in a polity-owned chunk, writes an `EROSION_STRUCK` event to
   `event_log` (shown in `/polity admin history <id>` as "Erosion Struck"). One event per polity
   per tile.
3. If a removed block in that column range is a registered structure block whose block is no
   longer present, queues it for repair with `ConstructionService.queueRepair` and logs
   `EROSION_REPAIR_QUEUED` (this is the safety net for when protection is turned off).

### Config keys

`plugins/PolityCraft/config.yml`:

```yaml
bridge:
  enabled: true
  publish-interval-ticks: 200
  erosion-repair-cooldown-seconds: 20
```

`plugins/Strata/config.yml`:

```yaml
bridge:
  protect-territory: true
  protect-structures: true
```

### Commands

All `/strata` subcommands need permission `strata.admin`.

- `/strata` / `/strata status` — clock status panel: running/paused, worlds, tile size, cadence, strengths, counters, and clickable buttons (StrataCommand.java:95-131).
- `/strata bridge` — bridge status: registered listeners, terrain-change batches, claimed chunks / structures / farmland, and the per-source claim summary (StrataPlugin.java:119-131).
- `/strata inspect [x z]` — top solid block of the column you stand on (or the given column; from console give coordinates), plus its protection state: `player column (frozen)` for an authored column, `claim: territory|structure|farmland (frozen)` for a published claim, otherwise `natural`.
- `/strata epoch [n]` — run `n` epochs (default `epochs-per-visit`, clamped 1..500) on the tile you stand in; from console it runs the tile at the first configured world's spawn (StrataCommand.java:147-181).
- `/strata set <key> <value>` — change a config key live; `/strata protect [radius]`, `/strata unprotect`, `/strata protected`; `/strata pause`, `/strata resume`, `/strata reload`, `/strata help` (StrataCommand.java:65-86).
- `/polity admin bridge [publish]` — bridge status, or force a claim republish (PolityCommand.java:1498-1509).

### Verification recipe used

```bash
# claims published by PolityCraft are visible in the bridge status
rcon.py strata bridge
# run epochs on the tile at spawn (console); Strata logs protectedColumns for the tile
rcon.py strata epoch 5
# reaction: set bridge.protect-territory: false in Strata config, reload, rerun;
# EROSION_STRUCK appears in event_log and /polity admin history 1
rcon.py strata reload
rcon.py strata epoch 3
```
