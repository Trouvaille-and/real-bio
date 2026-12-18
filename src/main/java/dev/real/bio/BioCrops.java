package dev.real.bio;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.real.bio.api.PlantType;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;

public final class BioCrops {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final double INITIAL_FERTILITY = 0.46;
    private static final double INITIAL_PH = 6.6;
    private static final double MAX_ORGANIC_MATTER = 25;
    private static final double FERTILITY_PER_KG = 0.23;
    private static final long STRESS_LIMIT = 3 * BioCropModel.DAY;
    private static final long MATURE_STRESS_LIMIT = BioCropModel.DAY;
    private static final Map<ResourceLocation, PlantType> REGISTERED = new ConcurrentHashMap<>();
    private static volatile Map<ResourceLocation, PlantType> dataProfiles = Map.of();
    private static final Codec<Long> POSITION = Codec.STRING.xmap(Long::parseLong, Object::toString);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
        DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, RealBio.ID);
    private static final Supplier<AttachmentType<Plot>> PLOTS = ATTACHMENTS.register("plots",
        () -> AttachmentType.builder(Plot::new).serialize(Plot.CODEC, Plot::hasEntries).build());

    private BioCrops() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent event) -> event.addListener(new PlantReload()));
        NeoForge.EVENT_BUS.addListener(BioCrops::harvest);
    }

    public static void registerPlant(PlantType type) {
        if (!type.isValid()) throw new IllegalArgumentException("Invalid plant profile for " + type.block());
        REGISTERED.put(type.block(), type);
    }

    public static double fertility(Level level, BlockPos pos) {
        BlockPos soilPos = soilPosition(level, pos);
        return isSoil(level.getBlockState(soilPos)) ? soil(level, soilPos).fertility : 0;
    }

    public static double soilMoisture(Level level, BlockPos pos) {
        BlockPos soilPos = soilPosition(level, pos);
        BlockState state = level.getBlockState(soilPos);
        return isSoil(state) ? moisture(level, soilPos, soil(level, soilPos)) : 0;
    }

    public static double growthRate(Level level, BlockPos pos) {
        BlockPos cropPos = isSoil(level.getBlockState(pos)) ? pos.above() : pos;
        PlantType type = plant(level.getBlockState(cropPos));
        if (type == null) return 0;
        BlockPos soilPos = cropPos.below();
        Soil ground = soil(level, soilPos);
        return rate(level, cropPos, type, BioEnvironment.sample(level, cropPos), ground,
            moisture(level, soilPos, ground));
    }

    public static void addOrganicMatter(ServerLevel level, BlockPos pos, double kg) {
        if (!Double.isFinite(kg) || kg <= 0 || !level.hasChunkAt(pos)) return;
        BlockPos soilPos = soilPosition(level, pos);
        if (!isSoil(level.getBlockState(soilPos))) return;
        LevelChunk chunk = level.getChunkAt(soilPos);
        Plot plot = chunk.getData(PLOTS);
        Soil soil = plot.soils.getOrDefault(soilPos.asLong(), Soil.DEFAULT);
        double fertility = Math.min(1, soil.fertility + kg * FERTILITY_PER_KG);
        double organics = Math.min(MAX_ORGANIC_MATTER, soil.organicMatter + kg);
        plot.soils.put(soilPos.asLong(), new Soil(fertility, organics, soil.pH, moisture(level, soilPos, soil)));
        chunk.setUnsaved(true);
    }

    public static void blockChanged(LevelChunk chunk, BlockPos pos, BlockState previous, BlockState state) {
        if (!(chunk.getLevel() instanceof ServerLevel level)) return;
        Plot plot = chunk.getExistingDataOrNull(PLOTS);
        long key = pos.asLong();
        if (isSoil(previous) && !isSoil(state) && plot != null && plot.soils.remove(key) != null) {
            chunk.setUnsaved(true);
        }
        if (plant(state) != null) {
            chunk.getData(PLOTS).growth.put(key, new Growth(level.getGameTime(), 0, 0));
            chunk.setUnsaved(true);
        } else if (previous.getBlock() instanceof CropBlock && plot != null && plot.growth.remove(key) != null) {
            chunk.setUnsaved(true);
        }
    }

    /** Returns true when the crop's random tick is handled by the profile. */
    public static boolean tick(ServerLevel level, BlockPos pos, BlockState state) {
        PlantType type = plant(state);
        if (type == null) return false;
        if (!level.isAreaLoaded(pos, 1)) return true;

        CropBlock crop = (CropBlock) state.getBlock();
        LevelChunk chunk = level.getChunkAt(pos);
        Plot plot = chunk.getData(PLOTS);
        long key = pos.asLong();
        long soilKey = pos.below().asLong();
        long now = level.getGameTime();
        Growth previous = plot.growth.getOrDefault(key, new Growth(now, 0, 0));
        long elapsed = Math.clamp(now - previous.updated, 0, 30 * BioCropModel.DAY);
        Soil soil = plot.soils.getOrDefault(soilKey, Soil.DEFAULT);
        double moisture = moisture(level, pos.below(), soil);
        BioEnvironment.Reading weather = BioEnvironment.sample(level, pos);
        double rate = rate(level, pos, type, weather, soil, moisture);
        long stress = rate > 0 ? 0 : Math.min(STRESS_LIMIT, elapsed + previous.stress);
        if (stress >= (crop.isMaxAge(state) ? MATURE_STRESS_LIMIT : STRESS_LIMIT)) {
            if (level.removeBlock(pos, false) && level.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS)) {
                Block.popResource(level, pos, new ItemStack(BuiltInRegistries.ITEM.get(type.seed())));
            }
            return true;
        }

        int age = crop.getAge(state);
        double degrees = previous.degrees;
        if (age < crop.getMaxAge()) {
            double aboveBase = Math.max(0, weather.kelvin() - type.minimumKelvin());
            degrees += BioCropModel.growingDegrees(aboveBase * rate, elapsed);
            double threshold = type.gddRequired() / crop.getMaxAge();
            int steps = rate > 0 ? Math.min(crop.getMaxAge() - age, (int) (degrees / threshold)) : 0;
            if (steps > 0 && CommonHooks.canCropGrow(level, pos, state, true)
                    && level.setBlock(pos, crop.getStateForAge(age + steps), Block.UPDATE_CLIENTS)) {
                CommonHooks.fireCropGrowPost(level, pos, state);
                degrees = Math.max(0, degrees - steps * threshold);
                soil = new Soil(Math.max(0, soil.fertility - 0.035 * steps),
                    Math.max(0, soil.organicMatter - 0.025 * steps), soil.pH, moisture);
            }
        }
        plot.soils.put(soilKey, new Soil(soil.fertility, soil.organicMatter, soil.pH, moisture));
        plot.growth.put(key, new Growth(now, Math.min(degrees, type.gddRequired()), stress));
        chunk.setUnsaved(true);
        return true;
    }

    public static boolean applyBonemeal(Level level, BlockPos pos, BlockState state) {
        if (plant(state) == null) return false;
        if (level instanceof ServerLevel server) addOrganicMatter(server, pos, 0.5);
        return true;
    }

    private static double rate(Level level, BlockPos pos, PlantType type, BioEnvironment.Reading weather,
                               Soil soil, double moisture) {
        double light = Math.clamp((level.getRawBrightness(pos, 0) - 8) / 7.0, 0, 1);
        boolean inSeason = type.seasons().contains(weather.season().toUpperCase(Locale.ROOT));
        return BioCropModel.rate(weather.kelvin(), type.minimumKelvin(), type.maximumKelvin(),
            light, moisture, type.waterNeed(), soil.fertility, type.fertilityNeed(), inSeason);
    }

    private static boolean isSoil(BlockState state) {
        return state.getBlock() instanceof FarmBlock || state.is(BlockTags.DIRT);
    }

    private static BlockPos soilPosition(Level level, BlockPos pos) {
        return level.getBlockState(pos).getBlock() instanceof CropBlock ? pos.below() : pos;
    }

    private static Soil soil(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return Soil.DEFAULT;
        Plot plot = level.getChunkAt(pos).getExistingDataOrNull(PLOTS);
        return plot == null ? Soil.DEFAULT : plot.soils.getOrDefault(pos.asLong(), Soil.DEFAULT);
    }

    private static double moisture(Level level, BlockPos pos, Soil soil) {
        BlockState state = level.getBlockState(pos);
        double irrigation = state.hasProperty(FarmBlock.MOISTURE) ? state.getValue(FarmBlock.MOISTURE) / 7.0 : 0;
        double ambient = BioEnvironment.sample(level, pos).humidity();
        double retention = Math.min(0.14, 0.02 * soil.organicMatter);
        double current = Math.min(1, irrigation * 0.86 + ambient * 0.25 + retention);
        return irrigation > 0 ? current : (current * 0.8 + soil.moisture * 0.2);
    }

    private static PlantType plant(BlockState state) {
        if (!(state.getBlock() instanceof CropBlock crop)) return null;
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(crop);
        PlantType type = REGISTERED.get(id);
        if (type == null) type = dataProfiles.get(id);
        return type != null && type.stages() == crop.getMaxAge() + 1 ? type : null;
    }

    private static void harvest(BlockDropsEvent event) {
        PlantType type = plant(event.getState());
        if (type == null || !((CropBlock) event.getState().getBlock()).isMaxAge(event.getState())) return;
        var yield = type.yield();
        var item = BuiltInRegistries.ITEM.get(yield.item());
        var matching = event.getDrops().stream().filter(drop -> drop.getItem().is(item)).toList();
        if (matching.isEmpty()) return;
        int count = event.getLevel().getRandom().nextIntBetweenInclusive(yield.minimum(), yield.maximum());
        var first = matching.getFirst();
        var harvest = first.getItem().copy();
        int bonus = Math.max(0, matching.stream().mapToInt(drop -> drop.getItem().getCount()).sum() - yield.maximum());
        harvest.setCount(Math.min(harvest.getMaxStackSize(), count + bonus));
        first.setItem(harvest);
        event.getDrops().removeAll(matching.subList(1, matching.size()));
    }

    private record Soil(double fertility, double organicMatter, double pH, double moisture) {
        private static final Soil DEFAULT = new Soil(INITIAL_FERTILITY, 0, INITIAL_PH, 0.1);
        private static final Codec<Soil> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.doubleRange(0, 1).fieldOf("fertility").forGetter(Soil::fertility),
            Codec.doubleRange(0, MAX_ORGANIC_MATTER).fieldOf("organic_matter").forGetter(Soil::organicMatter),
            Codec.doubleRange(0, 14).fieldOf("ph").forGetter(Soil::pH),
            Codec.doubleRange(0, 1).fieldOf("moisture").forGetter(Soil::moisture)
        ).apply(instance, Soil::new));
    }

    private record Growth(long updated, double degrees, long stress) {
        private static final Codec<Growth> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.fieldOf("updated").forGetter(Growth::updated),
            Codec.DOUBLE.fieldOf("gdd").forGetter(Growth::degrees),
            Codec.LONG.fieldOf("stress").forGetter(Growth::stress)
        ).apply(instance, Growth::new));
    }

    private static final class Plot {
        private static final Codec<Plot> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.unboundedMap(POSITION, Soil.CODEC).optionalFieldOf("soil", Map.of()).forGetter(plot -> plot.soils),
            Codec.unboundedMap(POSITION, Growth.CODEC).optionalFieldOf("growth", Map.of()).forGetter(plot -> plot.growth)
        ).apply(instance, Plot::new));
        private final Map<Long, Soil> soils;
        private final Map<Long, Growth> growth;

        private Plot() {
            this(Map.of(), Map.of());
        }

        private Plot(Map<Long, Soil> soils, Map<Long, Growth> growth) {
            this.soils = new HashMap<>(soils);
            this.growth = new HashMap<>(growth);
        }

        private boolean hasEntries() {
            return !soils.isEmpty() || !growth.isEmpty();
        }
    }

    private static final class PlantReload extends SimpleJsonResourceReloadListener {
        private PlantReload() {
            super(new Gson(), "plants");
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> entries, ResourceManager manager, ProfilerFiller profiler) {
            Map<ResourceLocation, PlantType> next = new HashMap<>();
            entries.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry ->
                PlantType.CODEC.parse(JsonOps.INSTANCE, entry.getValue())
                    .ifError(error -> LOGGER.error("Invalid plant profile {}: {}", entry.getKey(), error.message()))
                    .ifSuccess(type -> {
                        var crop = BuiltInRegistries.BLOCK.get(type.block());
                        if (!(crop instanceof CropBlock planted) || planted.getMaxAge() + 1 != type.stages()
                                || !BuiltInRegistries.ITEM.containsKey(type.seed())
                                || !BuiltInRegistries.ITEM.containsKey(type.yield().item())) {
                            LOGGER.error("Plant profile {} has an unknown crop or item, or a mismatched age count", entry.getKey());
                        } else {
                            next.put(type.block(), type);
                        }
                    }));
            dataProfiles = Map.copyOf(next);
        }
    }
}
