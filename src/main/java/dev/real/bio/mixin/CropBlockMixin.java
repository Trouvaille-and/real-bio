package dev.real.bio.mixin;

import dev.real.bio.BioCrops;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(CropBlock.class)
abstract class CropBlockMixin {
    @Inject(method = "isRandomlyTicking", at = @At("HEAD"), cancellable = true)
    private void realBio$allowMatureCropTicks(BlockState state, CallbackInfoReturnable<Boolean> result) {
        // Block states cache this predicate before server datapacks load.
        result.setReturnValue(true);
    }

    @Inject(method = "randomTick", at = @At("HEAD"), cancellable = true)
    private void realBio$growingDegreeDays(BlockState state, ServerLevel level, BlockPos pos,
                                          RandomSource random, CallbackInfo callback) {
        if (BioCrops.tick(level, pos, state)) callback.cancel();
    }

    @Inject(method = "growCrops", at = @At("HEAD"), cancellable = true)
    private void realBio$fertilizeWithBonemeal(Level level, BlockPos pos, BlockState state, CallbackInfo callback) {
        if (BioCrops.applyBonemeal(level, pos, state)) callback.cancel();
    }
}
