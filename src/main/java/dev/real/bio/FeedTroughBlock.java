package dev.real.bio;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class FeedTroughBlock extends Block {
    public static final int CAPACITY = 7;
    public static final IntegerProperty LEVEL = IntegerProperty.create("level", 0, CAPACITY);
    private static final MapCodec<FeedTroughBlock> CODEC = simpleCodec(FeedTroughBlock::new);
    private static final TagKey<Item> FEED = TagKey.create(
            Registries.ITEM, ResourceLocation.fromNamespaceAndPath("real_bio", "trough_feed"));
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 6, 16);

    public FeedTroughBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LEVEL, 0));
    }

    @Override
    protected MapCodec<FeedTroughBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LEVEL);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(FEED)) {
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }
        int servings = state.getValue(LEVEL);
        if (!level.isClientSide) {
            if (servings < CAPACITY && level.setBlock(pos, state.setValue(LEVEL, servings + 1), UPDATE_ALL)) {
                stack.consume(1, player);
                servings++;
                level.playSound(null, pos, SoundEvents.COMPOSTER_FILL_SUCCESS, SoundSource.BLOCKS, 0.8F, 1.0F);
            }
            showServings(player, servings);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty() || player.getOffhandItem().is(FEED)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            showServings(player, state.getValue(LEVEL));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    static boolean hasFeed(BlockState state) {
        return state.getBlock() instanceof FeedTroughBlock && state.getValue(LEVEL) > 0;
    }

    static boolean takeServing(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return hasFeed(state) && level.setBlock(pos, state.setValue(LEVEL, state.getValue(LEVEL) - 1), UPDATE_ALL);
    }

    private static void showServings(Player player, int servings) {
        player.displayClientMessage(Component.translatable("message.real_bio.trough_level", servings, CAPACITY), true);
    }
}
