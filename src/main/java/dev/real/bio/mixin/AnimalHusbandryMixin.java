package dev.real.bio.mixin;

import dev.real.bio.BioAnimals;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.animal.Animal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Animal.class)
abstract class AnimalHusbandryMixin {
    @Inject(method = "finalizeSpawnChildFromBreeding", at = @At("TAIL"))
    private void realBio$markBreedingMeal(ServerLevel level, Animal partner, AgeableMob child, CallbackInfo callback) {
        BioAnimals.recordSuccessfulBreeding((Animal) (Object) this);
        BioAnimals.recordSuccessfulBreeding(partner);
    }
}
