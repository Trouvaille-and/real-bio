package dev.real.bio;

final class BioCropModel {
    static final long DAY = 24_000;
    private static final double GDD_PER_GAME_DAY = 10;

    private BioCropModel() {}

    static double rate(double degrees, double minimum, double maximum, double light,
                       double moisture, double waterNeed, double fertility, double fertilityNeed,
                       boolean inSeason) {
        if (!inSeason || degrees <= minimum || degrees >= maximum
                || moisture < waterNeed * 0.25 || fertility < fertilityNeed * 0.35) return 0;
        double optimum = minimum + (maximum - minimum) * 0.8;
        double temperature = degrees <= optimum ? 1 : (maximum - degrees) / (maximum - optimum);
        double water = Math.min(1, moisture / waterNeed);
        double nutrients = Math.min(1.7, fertility / fertilityNeed);
        return temperature * light * water * nutrients;
    }

    static double growingDegrees(double degreesAboveMinimum, long ticks) {
        return degreesAboveMinimum * ticks * (GDD_PER_GAME_DAY / DAY);
    }
}
