package dev.gridwatch.client;

import dev.gridwatch.GridWatch;
import dev.gridwatch.registry.ModRegistry;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

@EventBusSubscriber(modid = GridWatch.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {
    private ClientSetup() {
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ModRegistry.DISPLAY_BE.get(), DisplayRenderer::new);
    }

    @SubscribeEvent
    public static void layers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, ResourceLocation.fromNamespaceAndPath(GridWatch.MODID, "analyzer"), AnalyzerHud::render);
    }

    @EventBusSubscriber(modid = GridWatch.MODID, value = Dist.CLIENT)
    public static final class GameEvents {
        private GameEvents() {
        }

        @SubscribeEvent
        public static void tick(ClientTickEvent.Post event) {
            XrayView.clientTick();
            AnalyzerHud.clientTick();
        }

        /** In the X-ray view sneak + use opens the block screen of the targeted block, also behind walls. */
        @SubscribeEvent
        public static void interact(net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered event) {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (!event.isUseItem() || mc.player == null || mc.screen != null || !mc.player.isShiftKeyDown() || !AnalyzerHud.holding(mc)) return;
            net.minecraft.core.BlockPos target = XrayView.screenTarget();
            if (target == null) return;
            event.setCanceled(true);
            event.setSwingHand(false);
            mc.setScreen(new BlockScreen(target, null, null));
        }

        @SubscribeEvent
        public static void renderLevel(net.neoforged.neoforge.client.event.RenderLevelStageEvent event) {
            BypassHighlighter.render(event);
            XrayView.render(event);
        }

        @SubscribeEvent
        public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
            ClientData.clear();
        }
    }
}
