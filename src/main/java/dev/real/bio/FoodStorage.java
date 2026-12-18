package dev.real.bio;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.Container;

public final class FoodStorage {
    private static final WeakHashMap<ServerLevel,Integer> NEXT = new WeakHashMap<>();
    private static final int BUDGET = 128;

    private FoodStorage() {}

    public static boolean isSpoiled(ItemStack stack) { return stack.is(RealBio.MOLDY.get()); }
    public static double spoilage(ItemStack stack) {
        return isSpoiled(stack) ? 1 : stack.getOrDefault(RealBio.AGE.get(),0.0)/OrganicModel.MOLD_LIMIT;
    }

    public static double activity(Level level,BlockPos pos) {
        var sample = BioEnvironment.sample(level,pos);
        return OrganicModel.activity(sample.kelvin(),sample.humidity());
    }

    static boolean perishable(ItemStack stack) { return !stack.isEmpty() && stack.has(DataComponents.FOOD) && !isSpoiled(stack); }

    static ItemStack update(ItemStack stack,double risk,int ticks) {
        if (!perishable(stack) || risk <= 0) return stack;
        double progress = stack.getOrDefault(RealBio.AGE.get(),0.0)+risk*ticks;
        if (progress >= OrganicModel.MOLD_LIMIT) return new ItemStack(RealBio.MOLDY.get(),stack.getCount());
        // Keep equal-aged stacks mergeable and avoid changing the passed stack before its container commits the update.
        ItemStack updated = stack.copy();
        updated.set(RealBio.AGE.get(),progress);
        return updated;
    }

    static void tick(ServerLevel level) {
        if (level.players().isEmpty()) return;
        var chunks = new HashSet<Long>();
        var containers = new ArrayList<BlockEntity>();
        for (var player : level.players()) {
            ChunkPos center = player.chunkPosition();
            for (int x=center.x-2;x<=center.x+2;x++) for (int z=center.z-2;z<=center.z+2;z++) {
                if (!chunks.add(ChunkPos.asLong(x,z))) continue;
                var chunk = level.getChunkSource().getChunkNow(x,z);
                if (chunk == null) continue;
                for (BlockEntity entity : chunk.getBlockEntities().values()) {
                    if (!entity.isRemoved() && (entity instanceof ChestBlockEntity || entity instanceof BarrelBlockEntity)) containers.add(entity);
                }
            }
        }
        if (containers.isEmpty()) return;
        containers.sort(java.util.Comparator.comparing(BlockEntity::getBlockPos));
        int start = Math.floorMod(NEXT.getOrDefault(level,0),containers.size());
        int work = Math.min(BUDGET,containers.size());
        for (int i=0;i<work;i++) {
            BlockEntity entity = containers.get((start+i)%containers.size());
            var climate = BioEnvironment.sample(level,entity.getBlockPos());
            double rate = OrganicModel.mold(climate.kelvin(),climate.humidity());
            if (rate <= 0) continue;
            Container container = (Container)entity;
            for (int slot=0;slot<container.getContainerSize();slot++) {
                ItemStack previous = container.getItem(slot);
                ItemStack next = update(previous,rate,200);
                if (next != previous) container.setItem(slot,next);
            }
        }
        NEXT.put(level,(start+work)%containers.size());
    }
}
