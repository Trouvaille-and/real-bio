package dev.real.bio.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.ResourceLocation;

/** Husbandry parameters for a Minecraft animal entity type. Temperatures are in kelvin. */
public record AnimalType(
        ResourceLocation entityType,
        int fedTicks,
        int hydratedTicks,
        int breedingAgeLimitDays,
        double minimumBreedingKelvin,
        double maximumBreedingKelvin) {
    public static final Codec<AnimalType> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("entity_type").forGetter(AnimalType::entityType),
            Codec.intRange(1, Integer.MAX_VALUE).fieldOf("fed_ticks").forGetter(AnimalType::fedTicks),
            Codec.intRange(1, Integer.MAX_VALUE).fieldOf("hydrated_ticks").forGetter(AnimalType::hydratedTicks),
            Codec.intRange(1, Integer.MAX_VALUE).fieldOf("breeding_age_limit_days").forGetter(AnimalType::breedingAgeLimitDays),
            Codec.doubleRange(0.0, 1000.0).fieldOf("minimum_breeding_kelvin").forGetter(AnimalType::minimumBreedingKelvin),
            Codec.doubleRange(0.0, 1000.0).fieldOf("maximum_breeding_kelvin").forGetter(AnimalType::maximumBreedingKelvin)
    ).apply(instance, AnimalType::new));

    public AnimalType {
        if (entityType == null || fedTicks <= 0 || hydratedTicks <= 0 || breedingAgeLimitDays <= 0
                || !Double.isFinite(minimumBreedingKelvin) || !Double.isFinite(maximumBreedingKelvin)
                || minimumBreedingKelvin < 0.0 || maximumBreedingKelvin > 1000.0
                || minimumBreedingKelvin > maximumBreedingKelvin) {
            throw new IllegalArgumentException("Invalid animal husbandry parameters for " + entityType);
        }
    }
}
