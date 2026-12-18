package dev.real.bio.api;

import dev.real.bio.BioAnimals;
import dev.real.bio.BioCrops;
import dev.real.bio.BioEnvironment;
import dev.real.bio.FoodStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public final class BioApi {
    private BioApi() {}
    public static double fertility(Level level,BlockPos pos) { return BioCrops.fertility(level,pos); }
    public static double soilMoisture(Level level,BlockPos pos) { return BioCrops.soilMoisture(level,pos); }
    public static double growthRate(Level level,BlockPos pos) { return BioCrops.growthRate(level,pos); }
    public static void addOrganicMatter(ServerLevel level,BlockPos pos,double kg) { BioCrops.addOrganicMatter(level,pos,kg); }
    public static void registerPlant(PlantType type) { BioCrops.registerPlant(type); }
    public static void registerAnimal(AnimalType type) { BioAnimals.registerAnimal(type); }
    public static double microbialActivity(Level level,BlockPos pos) { return FoodStorage.activity(level,pos); }
    public static boolean isSpoiled(ItemStack stack) { return FoodStorage.isSpoiled(stack); }
    public static double spoilage(ItemStack stack) { return FoodStorage.spoilage(stack); }

    @FunctionalInterface
    public interface EnvironmentProvider { BioEnvironment.Reading sample(Level level,BlockPos pos); }
    public static void registerEnvironment(String id,int priority,EnvironmentProvider provider) {
        BioEnvironment.register(id,priority,provider);
    }
}
