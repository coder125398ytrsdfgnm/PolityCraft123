package dev.strata.service;

import dev.strata.sim.EpochConfig;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;

public final class StrataConfig {
    public final boolean enabled;
    public final int tileChunks;
    public final int epochSeconds;
    public final int epochsPerVisit;
    public final int radiusChunks;
    public final double strength;
    public final double hydraulicStrength;
    public final double meanderStrength;
    public final double coastalStrength;
    public final double riverThreshold;
    public final boolean hydraulic;
    public final boolean meander;
    public final boolean coastal;
    public final boolean slopeRelaxation;
    public final int maxSlopeMoves;
    public final boolean respectPlayerBlocks;
    public final List<String> worlds;
    public final boolean protectTerritory;
    public final boolean protectStructures;

    private StrataConfig(FileConfiguration c) {
        this.enabled = c.getBoolean("enabled", true);
        this.tileChunks = Math.max(1, Math.min(8, c.getInt("tile-chunks", 4)));
        this.epochSeconds = Math.max(5, c.getInt("epoch-seconds", 20));
        this.epochsPerVisit = Math.max(1, Math.min(200, c.getInt("epochs-per-visit", 5)));
        this.radiusChunks = Math.max(1, c.getInt("radius-chunks", 16));
        this.strength = Math.max(0.0, c.getDouble("erosion-strength", 1.0));
        this.hydraulicStrength = Math.max(0.0, c.getDouble("hydraulic-strength", 1.0));
        this.meanderStrength = Math.max(0.0, c.getDouble("meander-strength", 1.0));
        this.coastalStrength = Math.max(0.0, c.getDouble("coastal-strength", 1.0));
        this.riverThreshold = Math.max(2.0, c.getDouble("river-threshold", 30.0));
        this.hydraulic = c.getBoolean("hydraulic", true);
        this.meander = c.getBoolean("meander", true);
        this.coastal = c.getBoolean("coastal", true);
        this.slopeRelaxation = c.getBoolean("slope-relaxation", true);
        this.maxSlopeMoves = Math.max(0, c.getInt("max-slope-moves", 400));
        this.respectPlayerBlocks = c.getBoolean("respect-player-blocks", true);
        this.worlds = List.copyOf(c.getStringList("worlds"));
        this.protectTerritory = c.getBoolean("bridge.protect-territory", true);
        this.protectStructures = c.getBoolean("bridge.protect-structures", true);
    }

    public static StrataConfig from(FileConfiguration c) {
        return new StrataConfig(c);
    }

    public EpochConfig epochConfig() {
        return new EpochConfig(strength, hydraulicStrength, meanderStrength, coastalStrength,
                riverThreshold, hydraulic, meander, coastal, slopeRelaxation, maxSlopeMoves);
    }

    public int sides() {
        return (int) Math.ceil(radiusChunks / (double) tileChunks);
    }
}
