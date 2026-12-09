package dev.worldtimeline;

import dev.worldtimeline.network.TimelineNetworkServer;
import dev.worldtimeline.server.TimelineCommands;
import dev.worldtimeline.server.TimelineService;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

public final class WorldTimelineMod implements ModInitializer {
    public static final String MOD_ID = "worldtimeline";

    @Override
    public void onInitialize() {
        TimelineNetworkServer.register();
        ServerLifecycleEvents.SERVER_STARTING.register(TimelineService::install);
        ServerLifecycleEvents.SERVER_STARTED.register(server -> TimelineService.current().ifPresent(TimelineService::start));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> TimelineService.uninstall());
        ServerChunkEvents.CHUNK_LOAD.register((world, chunk) ->
                TimelineService.current().ifPresent(service -> service.onChunkLoad(world, chunk)));
        ServerChunkEvents.CHUNK_UNLOAD.register((world, chunk) ->
                TimelineService.current().ifPresent(service -> service.onChunkUnload(world, chunk)));
        ServerTickEvents.END_SERVER_TICK.register(server -> TimelineService.current().ifPresent(TimelineService::onTick));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                TimelineNetworkServer.sendStateTo(handler.player));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                TimelineService.current().ifPresent(TimelineService::onDisconnect));
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                TimelineCommands.register(dispatcher));
    }
}
