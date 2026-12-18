package dev.real.bio;

import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;

final class BioItems {
    private BioItems() {}

    static final class Humus extends Item {
        Humus(Properties properties) { super(properties); }

        @Override public InteractionResult useOn(UseOnContext context) {
            var level = context.getLevel();
            var clicked = context.getClickedPos();
            var pos = level.getBlockState(clicked).getBlock() instanceof net.minecraft.world.level.block.CropBlock ? clicked.below() : clicked;
            if (!level.getBlockState(pos).is(BlockTags.DIRT) && !level.getBlockState(pos).is(Blocks.FARMLAND)) return InteractionResult.PASS;
            if (level instanceof ServerLevel server && context.getPlayer()!=null) {
                BioCrops.addOrganicMatter(server,pos,2.5);
                if (!context.getPlayer().getAbilities().instabuild) context.getItemInHand().shrink(1);
                context.getPlayer().displayClientMessage(Component.translatable("real_bio.organic_humus"),true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    static final class FieldGuide extends Item {
        FieldGuide(Properties properties) { super(properties); }

        @Override public InteractionResult useOn(UseOnContext context) {
            if (context.getLevel() instanceof ServerLevel level && context.getPlayer()!=null) {
                var pos = context.getClickedPos();
                context.getPlayer().displayClientMessage(Component.translatable("real_bio.inspect",
                        number(BioCrops.fertility(level,pos)),number(BioCrops.soilMoisture(level,pos)),
                        number(FoodStorage.activity(level,pos)),number(BioCrops.growthRate(level,pos))),true);
            }
            return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
        }

        private static String number(double value) { return String.format(Locale.ROOT,"%.2f",value); }
    }
}
