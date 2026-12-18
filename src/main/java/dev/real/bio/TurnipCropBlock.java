package dev.real.bio;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.CropBlock;

final class TurnipCropBlock extends CropBlock {
    private static final MapCodec<TurnipCropBlock> CODEC = simpleCodec(TurnipCropBlock::new);

    TurnipCropBlock(Properties properties) {
        super(properties);
    }

    @Override
    public MapCodec<? extends CropBlock> codec() {
        return CODEC;
    }

    @Override
    protected ItemLike getBaseSeedId() {
        return RealBio.TURNIP_SEEDS.get();
    }
}
