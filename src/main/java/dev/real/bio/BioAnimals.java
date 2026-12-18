package dev.real.bio;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import dev.real.bio.api.AnimalType;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.ai.goal.MoveToBlockGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.entity.living.BabyEntitySpawnEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import org.slf4j.Logger;

public final class BioAnimals {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int CHECK_INTERVAL = 200;
    private static final int TICKS_PER_DAY = 24_000;
    private static final String MEAL = "real_bio:last_meal";
    private static final String DRINK = "real_bio:last_drink";
    private static final String AGE = "real_bio:active_age";
    private static final String BREEDING_MEAL = "real_bio:last_breeding_meal";
    private static final String FROM_TROUGH = "real_bio:meal_from_trough";
    private static final Map<ResourceLocation, AnimalType> REGISTERED = new ConcurrentHashMap<>();
    private static volatile Map<ResourceLocation, AnimalType> profiles = Map.of();

    private BioAnimals() {}

    static void register(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent event) -> event.addListener(new ProfileReload()));
        NeoForge.EVENT_BUS.addListener(BioAnimals::tickAnimal);
        NeoForge.EVENT_BUS.addListener(BioAnimals::handFeed);
        NeoForge.EVENT_BUS.addListener(BioAnimals::checkBreeding);
    }

    public static void registerAnimal(AnimalType profile) {
        Objects.requireNonNull(profile, "profile");
        REGISTERED.put(profile.entityType(), profile);
    }

    public static boolean mayLayEgg(Chicken chicken) {
        AnimalType profile = typeOf(chicken);
        return profile == null || isFed(chicken, profile);
    }

    private static AnimalType typeOf(Animal animal) {
        ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(animal.getType());
        AnimalType registered = REGISTERED.get(key);
        return registered != null ? registered : profiles.get(key);
    }

    private static void tickAnimal(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Animal animal) || animal.level().isClientSide
                || Math.floorMod(animal.level().getGameTime() + animal.getId(), CHECK_INTERVAL) != 0) {
            return;
        }
        AnimalType profile = typeOf(animal);
        if (profile == null) {
            return;
        }
        CompoundTag data = animal.getPersistentData();
        if (!data.contains(DRINK) || animal.isInWater()) {
            data.putLong(DRINK, animal.level().getGameTime());
        }
        data.putLong(AGE, data.getLong(AGE) + CHECK_INTERVAL);
        var goals = animal.goalSelector;
        if (goals.getAvailableGoals().stream().noneMatch(goal -> goal.getGoal() instanceof ForageGoal)) {
            goals.addGoal(4, new ForageGoal(animal, true));
            goals.addGoal(4, new ForageGoal(animal, false));
        }
        if (animal.isInLove() && !canBreed(animal, profile)) {
            animal.resetLove();
        }
        if (data.getBoolean(FROM_TROUGH) && !animal.isInLove() && canBreed(animal, profile)) {
            tryTroughMate(animal, profile);
        }
    }

    private static void tryTroughMate(Animal animal, AnimalType profile) {
        for (Animal mate : animal.level().getEntitiesOfClass(Animal.class, animal.getBoundingBox().inflate(8.0),
                other -> other != animal && other.getType() == animal.getType() && other.isAlive())) {
            if (canBreed(mate, profile)) {
                animal.setInLove(null);
                if (!mate.isInLove()) {
                    mate.setInLove(null);
                }
                return;
            }
        }
    }

    private static void handFeed(PlayerInteractEvent.EntityInteract event) {
        if (event.getLevel().isClientSide || !(event.getTarget() instanceof Animal animal)
                || animal.isBaby() || !animal.isAlive() || !animal.isFood(event.getItemStack())) {
            return;
        }
        AnimalType profile = typeOf(animal);
        if (profile == null) {
            return;
        }
        if (!isFed(animal, profile) || (!animal.isInLove() && canBreedWhenFed(animal, profile))) {
            rememberMeal(animal, false);
            event.getItemStack().consume(1, event.getEntity());
        }
        if (canBreed(animal, profile) && animal.canFallInLove()) {
            animal.setInLove(event.getEntity());
        } else {
            String message = isThirsty(animal, profile) ? "message.real_bio.animal_thirsty" : "message.real_bio.animal_fed";
            event.getEntity().displayClientMessage(Component.translatable(message), true);
        }
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }

    private static void checkBreeding(BabyEntitySpawnEvent event) {
        if (!(event.getParentA() instanceof Animal first) || !(event.getParentB() instanceof Animal second)) {
            return;
        }
        AnimalType firstProfile = typeOf(first);
        AnimalType secondProfile = typeOf(second);
        if ((firstProfile != null && !canBreed(first, firstProfile))
                || (secondProfile != null && !canBreed(second, secondProfile))) {
            event.setCanceled(true);
        }
    }

    private static boolean canBreed(Animal animal, AnimalType profile) {
        CompoundTag data = animal.getPersistentData();
        return isFed(animal, profile)
                && (!data.contains(BREEDING_MEAL) || data.getLong(BREEDING_MEAL) != data.getLong(MEAL))
                && canBreedWhenFed(animal, profile);
    }

    private static boolean canBreedWhenFed(Animal animal, AnimalType profile) {
        if (animal.getAge() != 0 || isThirsty(animal, profile)
                || animal.getPersistentData().getLong(AGE) >= (long) profile.breedingAgeLimitDays() * TICKS_PER_DAY) {
            return false;
        }
        double kelvin = BioEnvironment.sample(animal.level(), animal.blockPosition()).kelvin();
        return kelvin >= profile.minimumBreedingKelvin() && kelvin <= profile.maximumBreedingKelvin();
    }

    public static void recordSuccessfulBreeding(Animal animal) {
        if (typeOf(animal) != null) {
            CompoundTag data = animal.getPersistentData();
            data.putLong(BREEDING_MEAL, data.getLong(MEAL));
        }
    }

    private static void rememberMeal(Animal animal, boolean trough) {
        CompoundTag data = animal.getPersistentData();
        data.putLong(MEAL, animal.level().getGameTime());
        data.putBoolean(FROM_TROUGH, trough);
    }

    private static boolean isFed(Animal animal, AnimalType profile) {
        CompoundTag data = animal.getPersistentData();
        return data.contains(MEAL) && animal.level().getGameTime() - data.getLong(MEAL) < profile.fedTicks();
    }

    private static boolean isThirsty(Animal animal, AnimalType profile) {
        CompoundTag data = animal.getPersistentData();
        return data.contains(DRINK) && animal.level().getGameTime() - data.getLong(DRINK) >= profile.hydratedTicks();
    }

    private static final class ProfileReload extends SimpleJsonResourceReloadListener {
        private ProfileReload() {
            super(new Gson(), "real_bio/animals");
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> prepared, ResourceManager resources, ProfilerFiller profiler) {
            var next = new HashMap<ResourceLocation, AnimalType>();
            prepared.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
                try {
                    AnimalType.CODEC.parse(JsonOps.INSTANCE, entry.getValue()).resultOrPartial(
                            error -> LOGGER.warn("Invalid animal profile {}: {}", entry.getKey(), error)
                    ).ifPresent(type -> {
                        if (next.put(type.entityType(), type) != null) {
                            LOGGER.warn("Multiple animal profiles for {}; using {}", type.entityType(), entry.getKey());
                        }
                    });
                } catch (IllegalArgumentException error) {
                    LOGGER.warn("Invalid animal profile {}: {}", entry.getKey(), error.getMessage());
                }
            });
            profiles = Map.copyOf(next);
        }
    }

    private static final class ForageGoal extends MoveToBlockGoal {
        private final Animal animal;
        private final boolean water;

        private ForageGoal(Animal animal, boolean water) {
            super(animal, 1.0, 9, 2);
            this.animal = animal;
            this.water = water;
        }

        @Override
        public boolean canUse() {
            return needsTarget() && super.canUse();
        }

        @Override
        public boolean canContinueToUse() {
            return tryTicks < CHECK_INTERVAL && needsTarget() && super.canContinueToUse();
        }

        @Override
        public double acceptedDistance() {
            return 1.85;
        }

        @Override
        protected boolean isValidTarget(LevelReader level, BlockPos pos) {
            if (!level.hasChunkAt(pos)) {
                return false;
            }
            return water ? level.getFluidState(pos).is(FluidTags.WATER)
                    && level.getFluidState(pos).isSource() && level.getBlockState(pos.above()).isAir()
                    : FeedTroughBlock.hasFeed(level.getBlockState(pos));
        }

        @Override
        public void tick() {
            super.tick();
            if (!isReachedTarget()) {
                return;
            }
            Vec3 target = Vec3.atLowerCornerWithOffset(blockPos, 0.5, water ? 0.87 : 0.4, 0.5);
            var hit = animal.level().clip(new ClipContext(animal.getEyePosition(), target,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, animal));
            if (hit.getType() != HitResult.Type.MISS && !hit.getBlockPos().equals(blockPos)) {
                tryTicks = CHECK_INTERVAL;
                return;
            }
            if (water) {
                animal.getPersistentData().putLong(DRINK, animal.level().getGameTime());
            } else if (FeedTroughBlock.takeServing(animal.level(), blockPos)) {
                rememberMeal(animal, true);
            }
        }

        @Override
        public void stop() {
            animal.getNavigation().stop();
        }

        private boolean needsTarget() {
            AnimalType profile = typeOf(animal);
            return profile != null && (water ? isThirsty(animal, profile) : !isFed(animal, profile));
        }
    }
}
