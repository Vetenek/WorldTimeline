package dev.worldtimeline.network;

import dev.worldtimeline.WorldTimelineMod;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

public final class TimelinePackets {
    private static boolean registered;

    private TimelinePackets() {
    }

    public static synchronized void registerPayloads() {
        if (registered) {
            return;
        }
        registered = true;
        PayloadTypeRegistry.playC2S().register(RequestSyncC2SPayload.ID, RequestSyncC2SPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(ActionC2SPayload.ID, ActionC2SPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(SyncStateS2CPayload.ID, SyncStateS2CPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(RestorePreviewS2CPayload.ID, RestorePreviewS2CPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(ActionFeedbackS2CPayload.ID, ActionFeedbackS2CPayload.CODEC);
    }

    public enum ActionType {
        SAVE_NOW,
        STOP_TRACKING,
        SET_AREA_ENTIRE,
        SET_AREA_RADIUS,
        SET_AREA_CUBOID,
        SET_SELECTION_POS1,
        SET_SELECTION_POS2,
        CONFIRM_SELECTION,
        CLEAR_SELECTION,
        CHUNKS_ADD_HERE,
        CHUNKS_REMOVE_HERE,
        CHUNKS_RESET,
        AUTO_ENABLE,
        AUTO_DISABLE,
        AUTO_PAUSE,
        AUTO_RESUME,
        SET_INTERVAL,
        SET_TRIGGERS,
        SET_RETENTION,
        CLEANUP_PREVIEW,
        CLEANUP_RUN,
        CLEANUP_FORCE,
        RESTORE_PREVIEW,
        RESTORE_CONFIRM,
        RESTORE_CANCEL,
        EXPORT_SNAPSHOT,
        EXPORT_ALL,
        IMPORT_ARCHIVE
    }

    public record RequestSyncC2SPayload() implements CustomPayload {
        public static final Id<RequestSyncC2SPayload> ID = new Id<>(Identifier.of(WorldTimelineMod.MOD_ID, "request_sync"));
        public static final PacketCodec<RegistryByteBuf, RequestSyncC2SPayload> CODEC =
                PacketCodec.unit(new RequestSyncC2SPayload());

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record ActionC2SPayload(
            ActionType action,
            String textArg,
            String secondaryTextArg,
            long longArg1,
            long longArg2,
            int intArg1,
            int intArg2,
            int intArg3,
            int intArg4,
            int intArg5,
            int intArg6,
            boolean boolArg1,
            boolean boolArg2) implements CustomPayload {

        public static final Id<ActionC2SPayload> ID = new Id<>(Identifier.of(WorldTimelineMod.MOD_ID, "action"));
        public static final PacketCodec<RegistryByteBuf, ActionC2SPayload> CODEC = PacketCodec.of(
                (value, buf) -> {
                    buf.writeEnumConstant(value.action);
                    buf.writeString(value.textArg, 512);
                    buf.writeString(value.secondaryTextArg, 128);
                    buf.writeLong(value.longArg1);
                    buf.writeLong(value.longArg2);
                    buf.writeInt(value.intArg1);
                    buf.writeInt(value.intArg2);
                    buf.writeInt(value.intArg3);
                    buf.writeInt(value.intArg4);
                    buf.writeInt(value.intArg5);
                    buf.writeInt(value.intArg6);
                    buf.writeBoolean(value.boolArg1);
                    buf.writeBoolean(value.boolArg2);
                },
                buf -> new ActionC2SPayload(
                        buf.readEnumConstant(ActionType.class),
                        buf.readString(512),
                        buf.readString(128),
                        buf.readLong(),
                        buf.readLong(),
                        buf.readInt(),
                        buf.readInt(),
                        buf.readInt(),
                        buf.readInt(),
                        buf.readInt(),
                        buf.readInt(),
                        buf.readBoolean(),
                        buf.readBoolean()));

        public static ActionC2SPayload simple(ActionType action) {
            return new ActionC2SPayload(action, "", "", 0L, 0L, 0, 0, 0, 0, 0, 0, false, false);
        }

        public static ActionC2SPayload withText(ActionType action, String text) {
            return new ActionC2SPayload(action, text == null ? "" : text, "", 0L, 0L, 0, 0, 0, 0, 0, 0, false, false);
        }

        public static ActionC2SPayload withTwoTexts(ActionType action, String text1, String text2) {
            return new ActionC2SPayload(action, text1 == null ? "" : text1, text2 == null ? "" : text2,
                    0L, 0L, 0, 0, 0, 0, 0, 0, false, false);
        }

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record SyncStateS2CPayload(TimelineDtos.TimelineStateDto state) implements CustomPayload {
        public static final Id<SyncStateS2CPayload> ID = new Id<>(Identifier.of(WorldTimelineMod.MOD_ID, "sync_state"));
        public static final PacketCodec<RegistryByteBuf, SyncStateS2CPayload> CODEC = PacketCodec.of(
                (value, buf) -> TimelineDtos.TimelineStateDto.write(buf, value.state),
                buf -> new SyncStateS2CPayload(TimelineDtos.TimelineStateDto.read(buf)));

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record RestorePreviewS2CPayload(TimelineDtos.RestorePreviewDto preview) implements CustomPayload {
        public static final Id<RestorePreviewS2CPayload> ID = new Id<>(Identifier.of(WorldTimelineMod.MOD_ID, "restore_preview"));
        public static final PacketCodec<RegistryByteBuf, RestorePreviewS2CPayload> CODEC = PacketCodec.of(
                (value, buf) -> TimelineDtos.RestorePreviewDto.write(buf, value.preview),
                buf -> new RestorePreviewS2CPayload(TimelineDtos.RestorePreviewDto.read(buf)));

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record ActionFeedbackS2CPayload(boolean success, String message, boolean clearPreview) implements CustomPayload {
        public static final Id<ActionFeedbackS2CPayload> ID = new Id<>(Identifier.of(WorldTimelineMod.MOD_ID, "action_feedback"));
        public static final PacketCodec<RegistryByteBuf, ActionFeedbackS2CPayload> CODEC = PacketCodec.of(
                (value, buf) -> {
                    buf.writeBoolean(value.success);
                    buf.writeString(value.message, 512);
                    buf.writeBoolean(value.clearPreview);
                },
                buf -> new ActionFeedbackS2CPayload(buf.readBoolean(), buf.readString(512), buf.readBoolean()));

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }
}
