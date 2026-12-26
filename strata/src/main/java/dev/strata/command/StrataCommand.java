package dev.strata.command;

import dev.strata.StrataPlugin;
import dev.strata.service.EpochWorker;
import dev.strata.service.ProtectedRegions;
import dev.strata.service.StrataConfig;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class StrataCommand implements CommandExecutor, TabCompleter {
    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final List<String> KEYS = List.of(
            "enabled", "tile-chunks", "epoch-seconds", "epochs-per-visit", "radius-chunks",
            "erosion-strength", "hydraulic", "meander", "coastal", "slope-relaxation",
            "hydraulic-strength", "meander-strength", "coastal-strength", "river-threshold",
            "max-slope-moves", "respect-player-blocks", "undo-journal"
    );
    private static final List<String> SUBS = List.of(
            "status", "epoch", "inspect", "pause", "resume", "reload", "set",
            "protect", "unprotect", "protected", "bridge", "undo", "journal", "help"
    );

    private final StrataPlugin plugin;

    public StrataCommand(StrataPlugin plugin) {
        this.plugin = plugin;
    }

    private void send(CommandSender to, String mini) {
        plugin.getLogger().info("[strata] " + plain(MM.deserialize(mini)));
    }

    private static String plain(net.kyori.adventure.text.Component c) {
        return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(c);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("strata.admin")) {
            send(sender, "<red>You need <white>strata.admin</white> to do that.");
            return true;
        }
        String sub = args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "status" -> status(sender);
            case "pause" -> {
                plugin.worker().setPaused(true);
                send(sender, "<#8fd3a8>Strata <gray>— clock paused.");
            }
            case "resume" -> {
                plugin.worker().setPaused(false);
                send(sender, "<#8fd3a8>Strata <gray>— clock resumed.");
            }
            case "reload" -> {
                plugin.reloadAll();
                send(sender, "<#8fd3a8>Strata <gray>— config reloaded.");
            }
            case "epoch", "here" -> epoch(sender, args);
            case "inspect" -> inspect(sender, args);
            case "set" -> set(sender, args);
            case "protect" -> protect(sender, args);
            case "unprotect" -> unprotect(sender);
            case "protected" -> listProtected(sender);
            case "bridge" -> send(sender, "<#8fd3a8>Strata bridge <gray>— " + plugin.bridgeStatus());
            case "undo" -> undo(sender, args);
            case "journal" -> journal(sender);
            case "help" -> help(sender);
            default -> {
                send(sender, "<red>Unknown subcommand. <gray>Try <white>/strata help</white>.");
                help(sender);
            }
        }
        return true;
    }

    private void status(CommandSender sender) {
        StrataConfig c = plugin.strataConfig();
        boolean paused = plugin.worker().paused();
        List<String> worlds = new ArrayList<>();
        for (World w : plugin.worker().worlds()) worlds.add(w.getName());

        send(sender, "");
        send(sender, "<gradient:#e8c46a:#8fd3a8><bold>STRATA</bold></gradient>  <dark_gray>·</dark_gray>  <gray>geological clock</gray>");
        send(sender, (paused ? "<red>● paused" : "<green>● running")
                + (c.enabled ? "" : " <dark_gray>(disabled in config)</dark_gray>")
                + "  <dark_gray>·</dark_gray>  <gray>worlds</gray> <white>" + (worlds.isEmpty() ? "<red>none" : String.join(", ", worlds)) + "</white>");
        send(sender, "<gray>tile</gray> <white>" + c.tileChunks + "×" + c.tileChunks + " chunks</white>"
                + " <dark_gray>·</dark_gray> <gray>every</gray> <white>" + c.epochSeconds + "s</white>"
                + " <dark_gray>·</dark_gray> <white>" + c.epochsPerVisit + " epochs</white><gray>/visit</gray>"
                + " <dark_gray>·</dark_gray> <gray>radius</gray> <white>" + c.radiusChunks + " chunks</white>");
        send(sender, "<gray>strength</gray> <white>" + fmt(c.strength) + "</white>"
                + " <dark_gray>|</dark_gray> <gray>hydraulic</gray> <white>" + fmt(c.hydraulicStrength) + "</white>"
                + " <dark_gray>|</dark_gray> <gray>meander</gray> <white>" + fmt(c.meanderStrength) + "</white>"
                + " <dark_gray>|</dark_gray> <gray>coastal</gray> <white>" + fmt(c.coastalStrength) + "</white>");
        send(sender, "<gray>epochs run</gray> <white>" + plugin.epochsRun() + "</white>"
                + " <dark_gray>·</dark_gray> <gray>blocks changed</gray> <white>" + plugin.changes() + "</white>"
                + " <dark_gray>·</dark_gray> <gray>protected</gray> <white>" + plugin.authored().size() + "</white>"
                + " <gray>columns</gray> <white>" + plugin.protectedRegions().size() + "</white> <gray>regions</gray>");
        List<World> worldList = plugin.worker().worlds();
        World clockWorld = sender instanceof Player p ? p.getWorld() : (worldList.isEmpty() ? null : worldList.get(0));
        if (clockWorld != null) {
            EpochWorker.ClockView v = plugin.worker().view(clockWorld);
            String last = v.lastFinishedAt() == 0 ? "<dark_gray>none yet</dark_gray>"
                    : "<white>" + v.lastWrites() + "</white> <gray>writes,</gray> <white>" + v.lastMs() + " ms</white>";
            send(sender, "<gray>sweep</gray> <white>" + v.sweeps() + "</white>"
                    + " <dark_gray>·</dark_gray> <gray>next tile</gray> <white>" + (v.cursor() + 1) + "/" + v.total() + "</white>"
                    + " <gray>at chunk</gray> <white>" + v.nextCx() + ", " + v.nextCz() + "</white>"
                    + " <dark_gray>·</dark_gray> " + (v.busy() ? "<aqua>running a tile now</aqua>"
                    : "<gray>in</gray> <white>" + v.waitSeconds() + "s</white>")
                    + " <dark_gray>·</dark_gray> <gray>last tile</gray> " + last);
        }
        plugin.getLogger().info("[strata] commands: pause | resume | epoch | reload | protect | inspect | bridge | undo | journal");
    }

    private void help(CommandSender sender) {
        send(sender, "");
        send(sender, "<gradient:#e8c46a:#8fd3a8><bold>STRATA</bold></gradient> <gray>commands</gray>");
        send(sender, "<gold>/strata status</gold> <gray>— the admin panel</gray>");
        send(sender, "<gold>/strata epoch [n]</gold> <gray>— run n epochs now on your tile (default: epochs-per-visit)</gray>");
        send(sender, "<gold>/strata inspect</gold> <gray>— surface, water and protection at your feet</gray>");
        send(sender, "<gold>/strata set &lt;key&gt; &lt;value&gt;</gold> <gray>— change any config key live</gray>");
        send(sender, "<gray>keys: <white>" + String.join("</white>, <white>", KEYS) + "</white>");
        send(sender, "<gold>/strata protect [radius]</gold> <gray>— keep a chunk square untouched (default 2)</gray>");
        send(sender, "<gold>/strata unprotect</gold> <gray>— clear protected regions in your world</gray>");
        send(sender, "<gold>/strata protected</gold> <gray>— list protected regions</gray>");
        send(sender, "<gold>/strata bridge</gold> <gray>— settlement-claim bridge status (territory / structures / farmland)</gray>");
        send(sender, "<gold>/strata undo [chunks|all]</gold> <gray>— put the original terrain back (your tile, a chunk square, or the whole world)</gray>");
        send(sender, "<gold>/strata journal</gold> <gray>— how many tiles and columns can be undone</gray>");
        send(sender, "<gold>/strata pause</gold> <gray>· <gold>/strata resume</gold> <gray>· <gold>/strata reload</gold>");
    }

    private void epoch(CommandSender sender, String[] args) {
        int n = plugin.strataConfig().epochsPerVisit;
        if (args.length > 1) {
            try {
                n = Math.max(1, Math.min(500, Integer.parseInt(args[1])));
            } catch (NumberFormatException e) {
                send(sender, "<red>Not a number: <white>" + args[1] + "</white>");
                return;
            }
        }
        World world;
        int chunkX;
        int chunkZ;
        if (sender instanceof Player p) {
            Location l = p.getLocation();
            world = l.getWorld();
            chunkX = l.getBlockX() >> 4;
            chunkZ = l.getBlockZ() >> 4;
        } else {
            world = plugin.worker().worlds().isEmpty() ? Bukkit.getWorlds().get(0) : plugin.worker().worlds().get(0);
            Location spawn = world.getSpawnLocation();
            chunkX = spawn.getBlockX() >> 4;
            chunkZ = spawn.getBlockZ() >> 4;
        }
        int tile = plugin.strataConfig().tileChunks;
        EpochWorker.Tile at = EpochWorker.tileAt(world, chunkX, chunkZ, tile);
        int tileCx = at.cx();
        int tileCz = at.cz();
        if (plugin.protectedRegions().intersects(world, tileCx, tileCz, tile)) {
            send(sender, "<#8fd3a8>Strata <gray>— tile <white>" + tileCx + ", " + tileCz
                    + "</white> is inside a protected region; nothing changed.");
            return;
        }
        long t0 = System.currentTimeMillis();
        EpochWorker.Stats s = plugin.worker().processNow(world, tileCx, tileCz, n);
        plugin.record(s);
        send(sender, "<#8fd3a8>Strata <gray>— ran <white>" + n + "</white> epoch(s) over tile <white>" + tileCx + ", " + tileCz
                + "</white> in <white>" + world.getName() + "</white>: <white>" + s.changed()
                + "</white> block writes in <white>" + (System.currentTimeMillis() - t0) + " ms</white>.");
    }

    private void inspect(CommandSender sender, String[] args) {
        World w;
        int x;
        int z;
        if (args.length >= 3) {
            try {
                x = Integer.parseInt(args[1]);
                z = Integer.parseInt(args[2]);
            } catch (NumberFormatException e) {
                send(sender, "<red>Usage: <white>/strata inspect [x z]</white>");
                return;
            }
            if (sender instanceof Player p) {
                w = p.getWorld();
            } else {
                w = plugin.worker().worlds().isEmpty() ? Bukkit.getWorlds().get(0) : plugin.worker().worlds().get(0);
            }
        } else if (sender instanceof Player p) {
            Location l = p.getLocation();
            w = l.getWorld();
            x = l.getBlockX();
            z = l.getBlockZ();
        } else {
            send(sender, "<red>Run this as a player, or give coordinates: <white>/strata inspect &lt;x&gt; &lt;z&gt;</white>");
            return;
        }
        int topY = Integer.MIN_VALUE;
        Material mat = Material.AIR;
        for (int y = w.getMaxHeight() - 1; y >= w.getMinHeight(); y--) {
            Block b = w.getBlockAt(x, y, z);
            if (b.getType().isAir() || b.getType() == Material.WATER) continue;
            if (b.getType().isSolid()) {
                topY = y;
                mat = b.getType();
                break;
            }
        }
        boolean authored = plugin.authored().touched(w.getName(), x, z);
        StrataConfig cfg = plugin.strataConfig();
        String claim = plugin.claims().protectionReason(w.getName(), x, z, cfg.protectTerritory, cfg.protectStructures);
        String status;
        if (authored) {
            status = "<yellow>player column (frozen)</yellow>";
        } else if (claim != null) {
            status = "<yellow>claim: " + claim + " (frozen)</yellow>";
        } else {
            status = "<gray>natural</gray>";
        }
        send(sender, "<#8fd3a8>Strata <gray>— column <white>" + x + ", " + z + "</white> top <white>"
                + mat.name().toLowerCase(Locale.ROOT).replace('_', ' ') + "</white> at y=<white>" + topY + "</white>"
                + " <dark_gray>·</dark_gray> sea <white>" + w.getSeaLevel() + "</white>"
                + " <dark_gray>·</dark_gray> " + status);
    }

    private void set(CommandSender sender, String[] args) {
        if (args.length < 3) {
            send(sender, "<red>Usage: <white>/strata set &lt;key&gt; &lt;value&gt;</white>");
            send(sender, "<gray>Keys: <white>" + String.join("</white>, <white>", KEYS) + "</white>");
            return;
        }
        String key = args[1].toLowerCase(Locale.ROOT);
        if (!KEYS.contains(key)) {
            send(sender, "<red>Unknown key <white>" + key + "</white>. Try <white>/strata help</white>.");
            return;
        }
        String raw = args[2].toLowerCase(Locale.ROOT);
        Object value;
        if (raw.equals("true") || raw.equals("false")) {
            value = Boolean.parseBoolean(raw);
        } else {
            try {
                value = raw.contains(".") ? (Object) Double.parseDouble(raw) : (Object) Integer.parseInt(raw);
            } catch (NumberFormatException e) {
                send(sender, "<red>Not a value: <white>" + args[2] + "</white>");
                return;
            }
        }
        plugin.getConfig().set(key, value);
        plugin.saveConfig();
        plugin.reloadAll();
        send(sender, "<#8fd3a8>Strata <gray>— <white>" + key + "</white> = <white>" + value + "</white>.");
    }

    private void protect(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) {
            send(sender, "<red>Run this as a player.");
            return;
        }
        int radius = 2;
        if (args.length > 1) {
            try {
                radius = Math.max(0, Math.min(64, Integer.parseInt(args[1])));
            } catch (NumberFormatException e) {
                send(sender, "<red>Not a number: <white>" + args[1] + "</white>");
                return;
            }
        }
        Location l = p.getLocation();
        int cx = l.getBlockX() >> 4;
        int cz = l.getBlockZ() >> 4;
        plugin.protectedRegions().add(l.getWorld().getName(), cx, cz, radius);
        send(sender, "<#8fd3a8>Strata <gray>— protected <white>" + (2 * radius + 1) + "×" + (2 * radius + 1)
                + "</white> chunks around <white>" + cx + ", " + cz + "</white> in <white>" + l.getWorld().getName() + "</white>.");
    }

    private void unprotect(CommandSender sender) {
        if (!(sender instanceof Player p)) {
            send(sender, "<red>Run this as a player.");
            return;
        }
        int n = plugin.protectedRegions().clear(p.getWorld().getName());
        send(sender, "<#8fd3a8>Strata <gray>— cleared <white>" + n + "</white> protected region(s) in <white>"
                + p.getWorld().getName() + "</white>.");
    }

    private void listProtected(CommandSender sender) {
        List<ProtectedRegions.Region> all = plugin.protectedRegions().all();
        if (all.isEmpty()) {
            send(sender, "<gray>No protected regions.");
            return;
        }
        send(sender, "<gradient:#e8c46a:#8fd3a8><bold>PROTECTED</bold></gradient> <gray>· " + all.size() + " region(s)</gray>");
        for (ProtectedRegions.Region r : all) {
            send(sender, "<gray>·</gray> <white>" + r.world() + "</white> <gray>chunk</gray> <white>" + r.cx() + ", " + r.cz()
                    + "</white> <gray>±</gray> <white>" + r.radius() + "</white> <gray>chunks</gray>");
        }
    }

    private World whereWorld(CommandSender sender) {
        if (sender instanceof Player p) return p.getWorld();
        return plugin.worker().worlds().isEmpty() ? Bukkit.getWorlds().get(0) : plugin.worker().worlds().get(0);
    }

    private static int[] whereChunk(CommandSender sender, World world) {
        if (sender instanceof Player p) {
            return new int[]{p.getLocation().getBlockX() >> 4, p.getLocation().getBlockZ() >> 4};
        }
        Location spawn = world.getSpawnLocation();
        return new int[]{spawn.getBlockX() >> 4, spawn.getBlockZ() >> 4};
    }

    private void journal(CommandSender sender) {
        World world = whereWorld(sender);
        List<int[]> tiles = plugin.journal().tiles(world.getName());
        int cols = plugin.journal().columns(world.getName());
        send(sender, "<#8fd3a8>Strata journal <gray>— <white>" + tiles.size() + "</white> tile(s), <white>" + cols
                + "</white> column(s) in <white>" + world.getName()
                + "</white> can be restored with <white>/strata undo</white>.");
    }

    private void undo(CommandSender sender, String[] args) {
        World world = whereWorld(sender);
        int[] at = whereChunk(sender, world);
        int tile = plugin.strataConfig().tileChunks;
        if (args.length > 1 && args[1].equalsIgnoreCase("all")) {
            List<int[]> tiles = plugin.journal().tiles(world.getName());
            if (tiles.isEmpty()) {
                send(sender, "<gray>No journaled tiles in " + world.getName() + ".");
                return;
            }
            int done = 0;
            int blocks = 0;
            for (int[] t : tiles) {
                int r = plugin.journal().restore(world, t[0], t[1], tile, plugin);
                if (r >= 0) {
                    done++;
                    blocks += r;
                }
            }
            send(sender, "<#8fd3a8>Strata <gray>— restored <white>" + done + "</white> tile(s), <white>" + blocks
                    + "</white> blocks in <white>" + world.getName() + "</white>.");
            return;
        }
        int radius = 0;
        if (args.length > 1) {
            try {
                radius = Math.max(0, Math.min(1024, Integer.parseInt(args[1])));
            } catch (NumberFormatException e) {
                send(sender, "<red>Not a number: <white>" + args[1] + "</white>");
                return;
            }
        }
        EpochWorker.Tile lo = EpochWorker.tileAt(world, at[0] - radius, at[1] - radius, tile);
        EpochWorker.Tile hi = EpochWorker.tileAt(world, at[0] + radius, at[1] + radius, tile);
        int done = 0;
        int blocks = 0;
        for (int tx = lo.cx(); tx <= hi.cx(); tx += tile) {
            for (int tz = lo.cz(); tz <= hi.cz(); tz += tile) {
                int r = plugin.journal().restore(world, tx, tz, tile, plugin);
                if (r >= 0) {
                    done++;
                    blocks += r;
                }
            }
        }
        if (done == 0) {
            send(sender, "<gray>No journal for the tile here — nothing to undo.");
            return;
        }
        send(sender, "<#8fd3a8>Strata <gray>— restored <white>" + done + "</white> tile(s), <white>" + blocks
                + "</white> blocks in <white>" + world.getName() + "</white>.");
    }

    private static String fmt(double d) {
        if (Math.abs(d - Math.rint(d)) < 1e-9) return Long.toString(Math.round(d));
        return String.format(Locale.ROOT, "%.2f", d);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> out = new ArrayList<>();
            for (String s : SUBS) if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
            return out;
        }
        if (args.length == 2) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("set")) {
                List<String> out = new ArrayList<>();
                for (String k : KEYS) if (k.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(k);
                return out;
            }
            if (sub.equals("epoch")) return List.of("5", "20", "60");
            if (sub.equals("protect")) return List.of("2", "5", "10");
            if (sub.equals("undo")) return List.of("all", "1", "3", "5");
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("set")) {
            String k = args[1].toLowerCase(Locale.ROOT);
            if (List.of("hydraulic", "meander", "coastal", "slope-relaxation", "enabled", "respect-player-blocks", "undo-journal").contains(k)) {
                return List.of("true", "false");
            }
        }
        return List.of();
    }
}
