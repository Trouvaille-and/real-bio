package dev.real.bio;

import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

final class BioFruit {
    private static final long REGROWTH_TICKS = 7*24000L;
    private static final int MAX_TREE_RECORDS = 512;
    private static final DeferredRegister<AttachmentType<?>> TYPES = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES,RealBio.ID);
    private static final Codec<Map<String,Long>> COOLDOWNS = Codec.unboundedMap(Codec.STRING,Codec.LONG);
    private static final java.util.function.Supplier<AttachmentType<Map<String,Long>>> HARVESTS = TYPES.register("fruit_harvests",() ->
            AttachmentType.<Map<String,Long>>builder(() -> new HashMap<>())
                    .serialize(COOLDOWNS.xmap(HashMap::new,map -> map),map -> !map.isEmpty()).build());

    private BioFruit() {}

    static void register(IEventBus bus) {
        TYPES.register(bus);
        NeoForge.EVENT_BUS.addListener(BioFruit::pick);
    }

    private static void pick(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand()!=InteractionHand.MAIN_HAND || !event.getItemStack().isEmpty()
                || event.getEntity().isSecondaryUseActive()) return;
        var level = event.getLevel();
        var pos = event.getPos();
        var leaves = level.getBlockState(pos);
        if ((!leaves.is(Blocks.OAK_LEAVES) && !leaves.is(Blocks.DARK_OAK_LEAVES))
                || leaves.getValue(LeavesBlock.PERSISTENT) || leaves.getValue(LeavesBlock.DISTANCE)>5) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
        if (!(level instanceof ServerLevel server)) return;
        String season = BioEnvironment.sample(level,pos).season();
        if (!season.equalsIgnoreCase("SUMMER") && !season.equalsIgnoreCase("AUTUMN")) {
            tell(event,"fruit_season");
            return;
        }
        BlockPos tree = trunk(server,pos);
        if (tree == null) {
            tell(event,"fruit_unripe");
            return;
        }
        var chunk = server.getChunkAt(tree);
        var harvests = chunk.getData(HARVESTS.get());
        long now = server.getGameTime();
        String key = Long.toString(tree.asLong());
        if (harvests.getOrDefault(key,0L)>now) {
            tell(event,"fruit_unripe");
            return;
        }
        harvests.values().removeIf(tick -> tick<=now);
        if (harvests.size()>=MAX_TREE_RECORDS) {
            tell(event,"fruit_unripe");
            return;
        }
        harvests.put(key,now+REGROWTH_TICKS);
        chunk.setUnsaved(true);
        event.getEntity().getInventory().placeItemBackInInventory(new ItemStack(Items.APPLE));
        tell(event,"fruit_picked");
    }

    private static BlockPos trunk(ServerLevel level,BlockPos leaves) {
        for (BlockPos pos : BlockPos.withinManhattan(leaves,4,4,4)) {
            if (!level.hasChunkAt(pos) || !level.getBlockState(pos).is(BlockTags.LOGS)) continue;
            BlockPos bottom = pos.immutable();
            while (bottom.getY()>level.getMinBuildHeight() && level.getBlockState(bottom.below()).is(BlockTags.LOGS)) {
                bottom = bottom.below();
            }
            return bottom;
        }
        return null;
    }

    private static void tell(PlayerInteractEvent.RightClickBlock event,String key) {
        event.getEntity().displayClientMessage(Component.translatable(RealBio.ID+"."+key),true);
    }
}
