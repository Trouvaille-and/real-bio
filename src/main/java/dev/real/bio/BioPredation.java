package dev.real.bio;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.Animal;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

final class BioPredation extends SimpleJsonResourceReloadListener {
    private static volatile Map<ResourceLocation,List<ResourceLocation>> relations = Map.of();

    private BioPredation() { super(new Gson(),"predators"); }

    static void register() {
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent event) -> event.addListener(new BioPredation()));
        NeoForge.EVENT_BUS.addListener(BioPredation::joined);
    }

    @Override protected void apply(Map<ResourceLocation,JsonElement> files,ResourceManager resources,ProfilerFiller profiler) {
        var next = new HashMap<ResourceLocation,List<ResourceLocation>>();
        files.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry ->
                ResourceLocation.CODEC.listOf().parse(JsonOps.INSTANCE,entry.getValue()).result().ifPresent(list ->
                        next.put(entry.getKey(),List.copyOf(list))));
        relations = Map.copyOf(next);
    }

    private static void joined(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide || !(event.getEntity() instanceof Mob hunter)) return;
        ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(hunter.getType());
        if (!relations.containsKey(key) || hunter.targetSelector.getAvailableGoals().stream().anyMatch(g -> g.getGoal() instanceof Hunt)) return;
        hunter.targetSelector.addGoal(6,new Hunt(hunter,key));
    }

    private static final class Hunt extends NearestAttackableTargetGoal<Animal> {
        Hunt(Mob hunter,ResourceLocation key) {
            super(hunter,Animal.class,true, prey -> permitted(hunter,key,prey));
        }
    }

    private static boolean permitted(Mob hunter,ResourceLocation key,LivingEntity prey) {
        if (hunter instanceof TamableAnimal tamed && tamed.isTame()) return false;
        return relations.getOrDefault(key,List.of()).contains(BuiltInRegistries.ENTITY_TYPE.getKey(prey.getType()));
    }
}
