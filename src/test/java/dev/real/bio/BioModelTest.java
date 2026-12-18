package dev.real.bio;

public final class BioModelTest {
    public static void main(String[] args) {
        double temperate = OrganicModel.activity(293.15,0.45);
        check(temperate == 1,"reference litter transition takes 30 game days");
        check(OrganicModel.activity(273.15,0.45) == 0,"cold slows decomposition");
        check(OrganicModel.mold(293.15,0.45) == 0,"dry pantry does not advance spoilage");
        check(OrganicModel.mold(293.15,0.83) > 0,"humid pantry advances spoilage");
        check(OrganicModel.activity(293.15,0.1) < temperate,"dry litter decomposes more slowly");
        System.out.println("Organic model checks passed");
    }

    private static void check(boolean condition,String label) {
        if (!condition) throw new AssertionError(label);
    }
}
