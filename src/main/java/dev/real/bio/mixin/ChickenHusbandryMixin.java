package dev.real.bio.mixin;

import dev.real.bio.BioAnimals;
import net.minecraft.world.entity.animal.Chicken;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Chicken.class)
abstract class ChickenHusbandryMixin {
    @Redirect(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/animal/Chicken;isChickenJockey()Z"))
    private boolean realBio$skipEggTimer(Chicken chicken) {
        return chicken.isChickenJockey() || !BioAnimals.mayLayEgg(chicken);
    }
}
