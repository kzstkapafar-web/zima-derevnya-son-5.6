package ru.yule.deer;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(YuleDeer.ID)
public class YuleDeer {
    public static final String ID = "yuledeer";

    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);

    public static final DeferredHolder<EntityType<?>, EntityType<YuleReindeer>> REINDEER = ENTITIES.register("yule_reindeer",
            () -> EntityType.Builder.of(YuleReindeer::new, MobCategory.CREATURE)
                    .sized(1.2F, 1.7F)
                    .eyeHeight(1.9F)
                    .passengerAttachments(1.6F)
                    .clientTrackingRange(10)
                    .build("yule_reindeer"));

    public static final DeferredItem<Item> GIFT = ITEMS.register("yule_gift",
            () -> new GiftItem(new Item.Properties().stacksTo(16)));
    public static final DeferredItem<Item> DEER_GIFT = ITEMS.register("yule_deer_gift",
            () -> new DeerGiftItem(new Item.Properties().stacksTo(16)));
    public static final DeferredItem<Item> SPAWN_EGG = ITEMS.register("yule_reindeer_spawn_egg",
            () -> new DeferredSpawnEggItem(REINDEER, 0x805637, 0xB22026, new Item.Properties()));

    public YuleDeer(IEventBus bus) {
        ENTITIES.register(bus);
        ITEMS.register(bus);
        bus.addListener(this::attributes);
        bus.addListener(this::spawns);
        bus.addListener(this::tabs);
    }

    private void attributes(EntityAttributeCreationEvent event) {
        event.put(REINDEER.get(), YuleReindeer.createAttributes().build());
    }

    private void spawns(RegisterSpawnPlacementsEvent event) {
        event.register(REINDEER.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Animal::checkAnimalSpawnRules, RegisterSpawnPlacementsEvent.Operation.REPLACE);
    }

    private void tabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS) {
            event.accept(SPAWN_EGG.get());
            event.accept(GIFT.get());
            event.accept(DEER_GIFT.get());
        }
    }
}
