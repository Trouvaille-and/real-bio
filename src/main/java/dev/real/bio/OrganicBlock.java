package dev.real.bio;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class OrganicBlock extends BaseEntityBlock {
    enum Kind { COMPOST,PANTRY,LITTER }
    private static final VoxelShape PILE = box(1,0,1,15,3,15);
    private final Kind kind;

    OrganicBlock(Kind kind,Properties properties) { super(properties); this.kind=kind; }
    @Override protected MapCodec<OrganicBlock> codec() { return simpleCodec(properties -> new OrganicBlock(kind,properties)); }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new Storage(pos,state); }
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) {
        return kind==Kind.LITTER ? PILE : super.getShape(state,level,pos,context);
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type,RealBio.STORAGE.get(),Storage::tick);
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,Player player,
            InteractionHand hand,BlockHitResult hit) {
        if (kind==Kind.PANTRY && !FoodStorage.perishable(stack) || kind==Kind.LITTER) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        boolean sugar = stack.is(Items.SUGAR);
        if (kind==Kind.COMPOST && !sugar && !compostable(stack)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof Storage storage) {
            if (!storage.stack.isEmpty()) {
                tell(player,kind==Kind.PANTRY ? "pantry_busy" : "compost_busy");
            } else if (!sugar || kind==Kind.PANTRY || storage.addBottle(player)) {
                storage.stack = stack.split(1);
                storage.progress = 0;
                storage.setChanged();
                tell(player,kind==Kind.PANTRY ? "stored" : sugar ? "fermentation" : "compost_loaded");
            } else tell(player,"fermentation_water");
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    private static boolean compostable(ItemStack stack) {
        return stack.is(RealBio.LITTER.get().asItem()) || stack.is(ItemTags.LEAVES) || FoodStorage.perishable(stack)
                || stack.is(RealBio.MOLDY.get());
    }

    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof Storage storage) {
            if (kind==Kind.LITTER) {
                status(player,storage.progress/OrganicModel.LEAF_LITTER_LIMIT);
            } else if (storage.stack.isEmpty()) tell(player,kind==Kind.PANTRY ? "pantry_empty" : "empty");
            else if (kind==Kind.PANTRY && player.isShiftKeyDown() || storage.finished) storage.give(player);
            else status(player,kind==Kind.PANTRY ? FoodStorage.spoilage(storage.stack) : storage.progress/storage.limit());
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override protected void onRemove(BlockState state,Level level,BlockPos pos,BlockState next,boolean moving) {
        if (!level.isClientSide && !next.is(state.getBlock()) && level.getBlockEntity(pos) instanceof Storage storage) {
            if (!storage.stack.isEmpty()) Block.popResource(level,pos,storage.stack);
            if (!storage.extra.isEmpty()) Block.popResource(level,pos,storage.extra);
            storage.clear();
        }
        super.onRemove(state,level,pos,next,moving);
    }

    private static void status(Player player,double progress) {
        player.displayClientMessage(Component.translatable("real_bio.progress",Math.round(100*progress)),true);
    }

    private static void tell(Player player,String key) { player.displayClientMessage(Component.translatable("real_bio."+key),true); }

    static final class Storage extends BlockEntity {
        private double progress;
        private boolean finished;
        private ItemStack stack = ItemStack.EMPTY;
        private ItemStack extra = ItemStack.EMPTY;

        Storage(BlockPos pos,BlockState state) { super(RealBio.STORAGE.get(),pos,state); }

        double limit() { return extra.isEmpty() ? OrganicModel.LEAF_LITTER_LIMIT : OrganicModel.FERMENT_LIMIT; }

        boolean addBottle(Player player) {
            for (ItemStack item : player.getInventory().items) {
                if (!item.is(Items.POTION) || !item.getOrDefault(DataComponents.POTION_CONTENTS,PotionContents.EMPTY).is(Potions.WATER)) continue;
                extra = item.split(1);
                return true;
            }
            return false;
        }

        void give(Player player) {
            ItemStack parcel = stack, bonus = extra;
            clear();
            player.getInventory().placeItemBackInInventory(parcel);
            if (!bonus.isEmpty()) player.getInventory().placeItemBackInInventory(bonus);
        }

        void clear() {
            stack = ItemStack.EMPTY;
            extra = ItemStack.EMPTY;
            progress = 0;
            finished = false;
            setChanged();
        }

        static void tick(Level world,BlockPos pos,BlockState state,Storage storage) {
            if (!(world instanceof ServerLevel level) || level.getGameTime()%200!=0) return;
            var kind = ((OrganicBlock)state.getBlock()).kind;
            if (kind!=Kind.LITTER && (storage.stack.isEmpty() || storage.finished)) return;
            var conditions = BioEnvironment.sample(level,pos);
            if (kind==Kind.PANTRY) {
                var previous = storage.stack;
                storage.stack = FoodStorage.update(previous,OrganicModel.mold(conditions.kelvin(),conditions.humidity()),200);
                if (storage.stack!=previous) storage.setChanged();
                return;
            }
            double rate = OrganicModel.activity(conditions.kelvin(),conditions.humidity());
            if (!storage.extra.isEmpty()) rate = OrganicModel.activity(conditions.kelvin(),0.45);
            if (rate<=0) return;
            storage.progress += rate*200;
            if (storage.progress>=storage.limit()) {
                if (kind==Kind.LITTER) {
                    level.setBlockAndUpdate(pos,Blocks.DIRT.defaultBlockState());
                    BioCrops.addOrganicMatter(level,pos,3);
                    return;
                }
                boolean fermented = !storage.extra.isEmpty();
                storage.stack = new ItemStack(fermented ? RealBio.FERMENTED.get() : RealBio.HUMUS.get());
                if (fermented) storage.extra = new ItemStack(Items.GLASS_BOTTLE);
                storage.finished = true;
            }
            storage.setChanged();
        }

        @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider registries) {
            super.saveAdditional(tag,registries);
            tag.putInt("data_version",1);
            tag.putDouble("progress",progress);
            tag.putBoolean("finished",finished);
            if (!stack.isEmpty()) tag.put("stack",stack.save(registries));
            if (!extra.isEmpty()) tag.put("extra",extra.save(registries));
        }

        @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider registries) {
            super.loadAdditional(tag,registries);
            if (tag.getInt("data_version")>1) throw new IllegalStateException("Unsupported organic storage data version");
            progress = tag.getDouble("progress");
            finished = tag.getBoolean("finished");
            stack = ItemStack.parseOptional(registries,tag.getCompound("stack"));
            extra = ItemStack.parseOptional(registries,tag.getCompound("extra"));
        }
    }
}
