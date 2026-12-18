package dev.real.bio.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;

/** A crop profile for a block derived from Minecraft's CropBlock. Temperatures are in kelvin. */
public record PlantType(
        ResourceLocation block, int stages, double gddRequired, double minimumKelvin,
        double maximumKelvin, double waterNeed, double fertilityNeed, List<String> seasons,
        ResourceLocation seed, Yield yield) {
    public static final Codec<PlantType> CODEC = RecordCodecBuilder.<PlantType>create(instance -> instance.group(
        ResourceLocation.CODEC.fieldOf("block").forGetter(PlantType::block),
        Codec.intRange(2, 32).fieldOf("stages").forGetter(PlantType::stages),
        Codec.doubleRange(1, 100_000).fieldOf("gdd_required").forGetter(PlantType::gddRequired),
        Codec.doubleRange(200, 400).fieldOf("temp_min_k").forGetter(PlantType::minimumKelvin),
        Codec.doubleRange(200, 400).fieldOf("temp_max_k").forGetter(PlantType::maximumKelvin),
        Codec.doubleRange(0.01, 1).fieldOf("water_need").forGetter(PlantType::waterNeed),
        Codec.doubleRange(0.01, 1).fieldOf("fertility_need").forGetter(PlantType::fertilityNeed),
        Codec.STRING.listOf().fieldOf("season").forGetter(PlantType::seasons),
        ResourceLocation.CODEC.fieldOf("seed").forGetter(PlantType::seed),
        Yield.CODEC.fieldOf("yield").forGetter(PlantType::yield)
    ).apply(instance, PlantType::new)).validate(type -> type.isValid()
        ? DataResult.success(type) : DataResult.error(() -> "Invalid plant profile for " + type.block));

    public PlantType {
        Objects.requireNonNull(block);
        Objects.requireNonNull(seed);
        Objects.requireNonNull(yield);
        seasons = seasons.stream().map(season -> season.toUpperCase(Locale.ROOT)).distinct().toList();
    }

    public boolean isValid() {
        return stages >= 2 && stages <= 32 && gddRequired >= 1 && gddRequired <= 100_000
            && minimumKelvin >= 200 && maximumKelvin <= 400 && maximumKelvin > minimumKelvin
            && waterNeed >= 0.01 && waterNeed <= 1 && fertilityNeed >= 0.01 && fertilityNeed <= 1
            && !seasons.isEmpty() && seasons.stream().allMatch(List.of("SPRING", "SUMMER", "AUTUMN", "WINTER")::contains)
            && yield.minimum >= 1 && yield.maximum >= yield.minimum && yield.maximum <= 64;
    }

    public record Yield(ResourceLocation item, int minimum, int maximum) {
        private static final Codec<Yield> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("item").forGetter(Yield::item),
            Codec.intRange(1, 64).fieldOf("min").forGetter(Yield::minimum),
            Codec.intRange(1, 64).fieldOf("max").forGetter(Yield::maximum)
        ).apply(instance, Yield::new));

        public Yield {
            Objects.requireNonNull(item);
        }
    }
}
