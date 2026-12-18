package dev.real.bio;

final class OrganicModel {
    static final double LEAF_LITTER_LIMIT = 30*24000.0;
    static final double MOLD_LIMIT = 2*24000.0;
    static final double FERMENT_LIMIT = 12000;

    private OrganicModel() {}

    static double activity(double kelvin,double humidity) {
        return Math.clamp(1+(kelvin-293.15)/18,0,1.6)*Math.clamp(humidity/0.45,0,1.4);
    }

    static double mold(double kelvin,double humidity) {
        return humidity < 0.68 ? 0 : activity(kelvin,humidity)*Math.min(1,(humidity-0.68)/0.15);
    }
}
