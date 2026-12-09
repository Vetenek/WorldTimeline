package dev.worldtimeline.client;

import dev.worldtimeline.client.gui.TimelineDashboardScreen;
import dev.worldtimeline.client.render.WorldTimelineRenderer;
import dev.worldtimeline.client.state.ClientTimelineState;
import dev.worldtimeline.network.TimelinePackets;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

public final class WorldTimelineClientMod implements ClientModInitializer {
    private static KeyBinding openMenuKey;
    private static KeyBinding quickSaveKey;
    private static KeyBinding pos1Key;
    private static KeyBinding pos2Key;
    private static KeyBinding toggleOverlayKey;

    @Override
    public void onInitializeClient() {
        TimelinePackets.registerPayloads();

        openMenuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.worldtimeline.open_menu",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_H,
                "key.categories.worldtimeline"));
        quickSaveKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.worldtimeline.quick_save",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_UNKNOWN,
                "key.categories.worldtimeline"));
        pos1Key = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.worldtimeline.pos1",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_UNKNOWN,
                "key.categories.worldtimeline"));
        pos2Key = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.worldtimeline.pos2",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_UNKNOWN,
                "key.categories.worldtimeline"));
        toggleOverlayKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.worldtimeline.toggle_overlay",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_UNKNOWN,
                "key.categories.worldtimeline"));

        ClientPlayNetworking.registerGlobalReceiver(TimelinePackets.SyncStateS2CPayload.ID,
                (payload, context) -> context.client().execute(() -> {
                    ClientTimelineState.get().updateState(payload.state());
                    if (context.client().currentScreen instanceof TimelineDashboardScreen screen) {
                        screen.onStateUpdated();
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(TimelinePackets.RestorePreviewS2CPayload.ID,
                (payload, context) -> context.client().execute(() -> {
                    ClientTimelineState.get().setActivePreview(payload.preview());
                    if (payload.preview().noOp()) {
                        ClientTimelineState.get().showBanner(true, "World already matches snapshot #" + payload.preview().targetSequence() + ".");
                    } else {
                        ClientTimelineState.get().showBanner(true, "Restore preview ready (" + payload.preview().plannedOps() + " ops). Inspect 3D overlay or confirm.");
                    }
                    if (context.client().currentScreen instanceof TimelineDashboardScreen screen) {
                        screen.onStateUpdated();
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(TimelinePackets.ActionFeedbackS2CPayload.ID,
                (payload, context) -> context.client().execute(() -> {
                    if (payload.clearPreview()) {
                        ClientTimelineState.get().clearActivePreview();
                    }
                    ClientTimelineState.get().showBanner(payload.success(), payload.message());
                    if (context.client().player != null && context.client().currentScreen == null) {
                        context.client().player.sendMessage(Text.literal("[WorldTimeline] " + payload.message()), true);
                    }
                    if (context.client().currentScreen instanceof TimelineDashboardScreen screen) {
                        screen.onStateUpdated();
                    }
                }));

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ClientTimelineState.get().reset());

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null) {
                return;
            }
            while (openMenuKey.wasPressed()) {
                client.setScreen(new TimelineDashboardScreen());
            }
            while (quickSaveKey.wasPressed()) {
                ClientPlayNetworking.send(TimelinePackets.ActionC2SPayload.withText(
                        TimelinePackets.ActionType.SAVE_NOW, "Quick checkpoint"));
            }
            while (pos1Key.wasPressed()) {
                ClientPlayNetworking.send(TimelinePackets.ActionC2SPayload.simple(
                        TimelinePackets.ActionType.SET_SELECTION_POS1));
            }
            while (pos2Key.wasPressed()) {
                ClientPlayNetworking.send(TimelinePackets.ActionC2SPayload.simple(
                        TimelinePackets.ActionType.SET_SELECTION_POS2));
            }
            while (toggleOverlayKey.wasPressed()) {
                ClientTimelineState.get().toggleOverlay();
                boolean vis = ClientTimelineState.get().isOverlayVisible();
                client.player.sendMessage(Text.literal("[WorldTimeline] 3D Overlay: " + (vis ? "ON" : "OFF")), true);
            }
        });

        WorldRenderEvents.AFTER_TRANSLUCENT.register(WorldTimelineRenderer::renderWorldOverlay);
        HudRenderCallback.EVENT.register(WorldTimelineRenderer::renderHud);
    }
}
