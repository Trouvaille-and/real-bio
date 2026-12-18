package dev.real.bio;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import dev.real.bio.api.BioApi;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;

public final class BioEnvironment {
    public record Reading(double kelvin,double humidity,String season) {}
    private record Source(String id,int priority,BioApi.EnvironmentProvider provider) {}
    private static volatile List<Source> sources = List.of();
    private static final String[] SEASONS = {"SPRING","SUMMER","AUTUMN","WINTER"};

    private BioEnvironment() {}

    public static synchronized void register(String id,int priority,BioApi.EnvironmentProvider provider) {
        Objects.requireNonNull(id);
        Objects.requireNonNull(provider);
        var next = new ArrayList<>(sources);
        next.removeIf(source -> source.id.equals(id));
        next.add(new Source(id,priority,provider));
        next.sort(Comparator.comparingInt(Source::priority).reversed().thenComparing(Source::id));
        sources = List.copyOf(next);
    }

    public static Reading sample(Level level,BlockPos pos) {
        for (var source : sources) {
            var reading = source.provider.sample(level,pos);
            if (reading != null && Double.isFinite(reading.kelvin()) && Double.isFinite(reading.humidity()) && reading.season()!=null) {
                return new Reading(Math.clamp(reading.kelvin(),200,400),Math.clamp(reading.humidity(),0,1),reading.season());
            }
        }
        var biome = level.getBiome(pos);
        double temperature = Math.clamp(273.15+biome.value().getBaseTemperature()*25,220,340);
        double humidity = biome.is(BiomeTags.IS_JUNGLE) || biome.is(Biomes.SWAMP) || biome.is(Biomes.MANGROVE_SWAMP) ? 0.83 : 0.45;
        if (level.isRainingAt(pos.above())) humidity = Math.max(humidity,0.88);
        long season = Math.floorDiv(level.getDayTime(),24000L*30);
        return new Reading(temperature,humidity,SEASONS[Math.floorMod(season,SEASONS.length)]);
    }
}
