package dev.real.bio;

import com.mojang.serialization.Codec;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.server.level.ServerLevel;

@Mod(RealBio.ID)
public final class RealBio {
    public static final String ID = "real_bio";
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    private static final DeferredRegister<DataComponentType<?>> COMPONENTS = DeferredRegister.create(Registries.DATA_COMPONENT_TYPE,ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE,ID);

    static final Supplier<OrganicBlock> COMPOST = machine("compost_bin",OrganicBlock.Kind.COMPOST);
    static final Supplier<OrganicBlock> PANTRY = machine("pantry",OrganicBlock.Kind.PANTRY);
    static final Supplier<OrganicBlock> LITTER = machine("leaf_litter",OrganicBlock.Kind.LITTER);
    public static final Supplier<Block> TROUGH = BLOCKS.register("feed_trough",() -> new FeedTroughBlock(BlockBehaviour.Properties.of().strength(1.5f).noOcclusion()));
    static final Supplier<Block> TURNIPS = BLOCKS.register("turnips",() ->
            new TurnipCropBlock(BlockBehaviour.Properties.of().strength(0).noCollission().randomTicks().noOcclusion()));
    static final Supplier<Item> TURNIP_SEEDS = ITEMS.registerItem("turnip_seeds",props ->
            new net.minecraft.world.item.ItemNameBlockItem(TURNIPS.get(),props));
    static final Supplier<Item> TURNIP = ITEMS.registerItem("turnip",props ->
            new Item(props.food(new net.minecraft.world.food.FoodProperties.Builder().nutrition(3).saturationModifier(0.35f).build())));
    static final Supplier<Item> HUMUS = ITEMS.registerItem("humus",BioItems.Humus::new);
    static final Supplier<Item> MOLDY = ITEMS.registerSimpleItem("moldy_food");
    static final Supplier<Item> FERMENTED = ITEMS.registerSimpleItem("fermented_extract");
    static final Supplier<DataComponentType<Double>> AGE = COMPONENTS.register("food_spoilage",() ->
            DataComponentType.<Double>builder().persistent(Codec.doubleRange(0,OrganicModel.MOLD_LIMIT)).build());

    static final Supplier<BlockEntityType<OrganicBlock.Storage>> STORAGE = ENTITIES.register("organic_storage",() ->
            BlockEntityType.Builder.of(OrganicBlock.Storage::new,COMPOST.get(),PANTRY.get(),LITTER.get()).build(null));

    public RealBio(IEventBus bus) {
        ITEMS.registerSimpleBlockItem("feed_trough",TROUGH);
        ITEMS.registerItem("field_guide", props -> new BioItems.FieldGuide(props.stacksTo(1)));
        BLOCKS.register(bus);
        ITEMS.register(bus);
        COMPONENTS.register(bus);
        ENTITIES.register(bus);
        BioCrops.register(bus);
        BioAnimals.register(bus);
        BioFruit.register(bus);
        BioPredation.register();
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) ITEMS.getEntries().forEach(item -> event.accept(item.get()));
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.LootTableLoadEvent event) -> {
            if (event.getName().equals(net.minecraft.resources.ResourceLocation.withDefaultNamespace("blocks/short_grass"))) {
                event.getTable().addPool(net.minecraft.world.level.storage.loot.LootPool.lootPool()
                        .name("real_bio_turnip_seed")
                        .add(net.minecraft.world.level.storage.loot.entries.LootItem.lootTableItem(TURNIP_SEEDS.get()))
                        .when(net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition.randomChance(0.10f))
                        .build());
            }
        });
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post event) -> {
            if (event.getLevel() instanceof ServerLevel level && level.getGameTime()%200==0) FoodStorage.tick(level);
        });
    }

    private static Supplier<OrganicBlock> machine(String name,OrganicBlock.Kind kind) {
        var block = BLOCKS.register(name,() -> new OrganicBlock(kind,BlockBehaviour.Properties.of().strength(1.2f)
                .noOcclusion().pushReaction(PushReaction.BLOCK)));
        ITEMS.registerSimpleBlockItem(name,block);
        return block;
    }
}
