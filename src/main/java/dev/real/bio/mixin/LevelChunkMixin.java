package dev.real.bio.mixin;

import dev.real.bio.BioCrops;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
abstract class LevelChunkMixin {
    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void realBio$updateSoilAndCropRecords(BlockPos pos, BlockState state, boolean moved,
                                                   CallbackInfoReturnable<BlockState> result) {
        BlockState previous = result.getReturnValue();
        if (previous != null && previous.getBlock() != state.getBlock()) {
            BioCrops.blockChanged((LevelChunk) (Object) this, pos, previous, state);
        }
    }
}
