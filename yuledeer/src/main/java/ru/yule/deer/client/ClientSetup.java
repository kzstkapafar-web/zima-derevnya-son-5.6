package ru.yule.deer.client;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import ru.yule.deer.YuleDeer;
import ru.yule.deer.YuleReindeer;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

@EventBusSubscriber(modid = YuleDeer.ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class ClientSetup {
    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(YuleDeer.REINDEER.get(), context -> {
            GeoEntityRenderer<YuleReindeer> renderer = new GeoEntityRenderer<>(context,
                    new DefaultedEntityGeoModel<YuleReindeer>(
                            ResourceLocation.fromNamespaceAndPath(YuleDeer.ID, "yule_reindeer")));
            renderer.addRenderLayer(new AutoGlowingGeoLayer<>(renderer));
            return renderer;
        });
    }
}
