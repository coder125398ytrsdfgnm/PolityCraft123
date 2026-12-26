package dev.strata;

import dev.strata.bridge.SettlementClaims;
import dev.strata.bridge.TerrainChangeBatch;
import dev.strata.bridge.TerrainChangedEvent;
import dev.strata.bridge.TerrainListener;
import dev.strata.command.StrataCommand;
import dev.strata.journal.JournalStore;
import dev.strata.listener.AuthoredListener;
import dev.strata.service.AuthoredStore;
import dev.strata.service.ClockState;
import dev.strata.service.EpochWorker;
import dev.strata.service.ProtectedRegions;
import dev.strata.service.StrataConfig;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

public final class StrataPlugin extends JavaPlugin {
    private StrataConfig config;
    private AuthoredStore authored;
    private ProtectedRegions protectedRegions;
    private JournalStore journal;
    private EpochWorker worker;
    private SettlementClaims claims;
    private ClockState clock;
    private final Map<String, TerrainListener> terrainListeners = new ConcurrentHashMap<>();
    private final AtomicLong changeBatches = new AtomicLong();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        config = StrataConfig.from(getConfig());
        authored = new AuthoredStore(new File(getDataFolder(), "authored.txt"));
        claims = new SettlementClaims();
        protectedRegions = new ProtectedRegions(new File(getDataFolder(), "protected.txt"));
        journal = new JournalStore(new File(getDataFolder(), "journal"), getLogger());
        clock = new ClockState(new File(getDataFolder(), "clock.txt"));
        worker = new EpochWorker(this);
        getServer().getPluginManager().registerEvents(new AuthoredListener(this), this);
        StrataCommand cmd = new StrataCommand(this);
        PluginCommand pc = getCommand("strata");
        if (pc != null) {
            pc.setExecutor(cmd);
            pc.setTabCompleter(cmd);
        }
        worker.start();
        getLogger().info("Strata geological clock running: tile=" + config.tileChunks + " chunks, every "
                + config.epochSeconds + "s, radius=" + config.radiusChunks + " chunks, bridge="
                + (config.protectTerritory || config.protectStructures));
        getLogger().info("Strata bridge API ready: TerrainChangedEvent + TerrainListener; publishClaims(source, payload)");
    }

    @Override
    public void onDisable() {
        if (authored != null) authored.save();
        if (clock != null) clock.save();
    }

    public StrataConfig strataConfig() {
        return config;
    }

    public void reloadAll() {
        reloadConfig();
        config = StrataConfig.from(getConfig());
    }

    public AuthoredStore authored() {
        return authored;
    }

    public ProtectedRegions protectedRegions() {
        return protectedRegions;
    }

    public EpochWorker worker() {
        return worker;
    }

    public JournalStore journal() {
        return journal;
    }

    public boolean journalEnabled() {
        return getConfig().getBoolean("undo-journal", true);
    }

    public SettlementClaims claims() {
        return claims;
    }

    /** Replaces the settlement claims published by one plugin (see SettlementClaims for the format). */
    public void publishClaims(String source, String payload) {
        claims.publish(source, payload);
        getLogger().info("Strata bridge: claims from " + source + " -> " + claims.sourceSummary().get(source));
    }

    public void addTerrainListener(String id, TerrainListener listener) {
        if (id != null && listener != null) {
            terrainListeners.put(id, listener);
            getLogger().info("Strata bridge: terrain listener registered: " + id);
        }
    }

    public void removeTerrainListener(String id) {
        if (id != null && terrainListeners.remove(id) != null) {
            claims.clear(id);
            getLogger().info("Strata bridge: terrain listener removed: " + id);
        }
    }

    /** Fires the Bukkit event and the registered cross-loader listeners for one tile pass. */
    public void fireTerrainChanged(TerrainChangeBatch batch) {
        if (batch == null || (batch.columns().isEmpty() && batch.protectedClaimColumns() == 0)) {
            return;
        }
        changeBatches.incrementAndGet();
        getServer().getPluginManager().callEvent(new TerrainChangedEvent(batch));
        for (Map.Entry<String, TerrainListener> e : terrainListeners.entrySet()) {
            try {
                e.getValue().onTerrainChanged(batch);
            } catch (Throwable t) {
                getLogger().warning("Strata bridge: listener " + e.getKey() + " failed: " + t);
            }
        }
    }

    public String bridgeStatus() {
        StringBuilder sb = new StringBuilder();
        String listenerList = terrainListeners.keySet().isEmpty() ? "none" : String.join(",", terrainListeners.keySet());
        sb.append("listeners=[").append(listenerList).append("] batches=").append(changeBatches.get());
        sb.append(" claims=").append(claims.territoryChunks()).append(" chunks/")
                .append(claims.structureCount()).append(" structures/")
                .append(claims.farmlandCount()).append(" farmland");
        for (Map.Entry<String, String> e : claims.sourceSummary().entrySet()) {
            sb.append(" [").append(e.getKey()).append(": ").append(e.getValue()).append("]");
        }
        return sb.toString();
    }

    public void record(EpochWorker.Stats s) {
        clock.record(s.epochs(), s.changed());
        clock.save();
    }

    public ClockState clock() {
        return clock;
    }

    public long epochsRun() {
        return clock.epochsRun();
    }

    public long changes() {
        return clock.blocksChanged();
    }
}
