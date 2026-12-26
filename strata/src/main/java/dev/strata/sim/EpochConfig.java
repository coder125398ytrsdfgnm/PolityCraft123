package dev.strata.sim;

public record EpochConfig(
        double strength,
        double hydraulicStrength,
        double meanderStrength,
        double coastalStrength,
        double riverThreshold,
        boolean hydraulic,
        boolean meander,
        boolean coastal,
        boolean slopeRelaxation,
        int maxSlopeMoves
) {
}
