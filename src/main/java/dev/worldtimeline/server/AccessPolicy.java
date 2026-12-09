package dev.worldtimeline.server;

import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;

public final class AccessPolicy {
    private AccessPolicy() {
    }

    public static boolean canManage(ServerCommandSource source) {
        if (source.hasPermissionLevel(2)) {
            return true;
        }
        ServerPlayerEntity player = source.getPlayer();
        return player != null && source.getServer().isHost(player.getGameProfile());
    }
}
