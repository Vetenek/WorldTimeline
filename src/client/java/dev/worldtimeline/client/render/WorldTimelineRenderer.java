package dev.worldtimeline.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.worldtimeline.client.state.ClientTimelineState;
import dev.worldtimeline.core.area.AreaMode;
import dev.worldtimeline.core.restore.DiffKind;
import dev.worldtimeline.network.TimelineDtos;
import dev.worldtimeline.server.TimelineService;
import java.util.Optional;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

public final class WorldTimelineRenderer {
    private WorldTimelineRenderer() {
    }

    public static void renderWorldOverlay(WorldRenderContext context) {
        ClientTimelineState stateHolder = ClientTimelineState.get();
        if (!stateHolder.isOverlayVisible()) {
            return;
        }
        Optional<TimelineDtos.TimelineStateDto> stateOpt = stateHolder.state();
        Optional<TimelineDtos.RestorePreviewDto> previewOpt = stateHolder.activePreview();
        if (stateOpt.isEmpty() && previewOpt.isEmpty()) {
            return;
        }

        Vec3d cameraPos = context.camera().getPos();
        MatrixStack matrices = context.matrixStack();
        if (matrices == null) {
            return;
        }

        matrices.push();
        matrices.translate(-cameraPos.x, -cameraPos.y, -cameraPos.z);

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);

        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.begin(VertexFormat.DrawMode.DEBUG_LINES, VertexFormats.POSITION_COLOR);
        boolean hasLines = false;

        if (stateOpt.isPresent()) {
            TimelineDtos.TimelineStateDto st = stateOpt.get();
            TimelineDtos.SelectionDto sel = st.selection();
            if (sel.hasPos1()) {
                Box b1 = new Box(sel.x1(), sel.y1(), sel.z1(), sel.x1() + 1.0, sel.y1() + 1.0, sel.z1() + 1.0).expand(0.01);
                WorldRenderer.drawBox(matrices, buffer, b1, 0.25f, 0.85f, 1.0f, 0.95f);
                hasLines = true;
            }
            if (sel.hasPos2()) {
                Box b2 = new Box(sel.x2(), sel.y2(), sel.z2(), sel.x2() + 1.0, sel.y2() + 1.0, sel.z2() + 1.0).expand(0.01);
                WorldRenderer.drawBox(matrices, buffer, b2, 1.0f, 0.55f, 0.2f, 0.95f);
                hasLines = true;
            }
            if (sel.hasPos1() && sel.hasPos2()) {
                Box selBox = new Box(
                        Math.min(sel.x1(), sel.x2()),
                        Math.min(sel.y1(), sel.y2()),
                        Math.min(sel.z1(), sel.z2()),
                        Math.max(sel.x1(), sel.x2()) + 1.0,
                        Math.max(sel.y1(), sel.y2()) + 1.0,
                        Math.max(sel.z1(), sel.z2()) + 1.0).expand(0.015);
                WorldRenderer.drawBox(matrices, buffer, selBox, 0.35f, 0.95f, 0.65f, 0.9f);
                hasLines = true;
            }
            if (st.trackingActive() && st.area().mode() == AreaMode.CUSTOM_SELECTION) {
                TimelineDtos.AreaDto a = st.area();
                Box activeCuboid = new Box(a.minX(), a.minY(), a.minZ(), a.maxX() + 1.0, a.maxY() + 1.0, a.maxZ() + 1.0).expand(0.005);
                WorldRenderer.drawBox(matrices, buffer, activeCuboid, 0.2f, 0.65f, 1.0f, 0.55f);
                hasLines = true;
            }
        }

        if (previewOpt.isPresent() && !previewOpt.get().noOp()) {
            for (TimelineDtos.GhostBlockDto ghost : previewOpt.get().ghostBlocks()) {
                if (cameraPos.squaredDistanceTo(ghost.x() + 0.5, ghost.y() + 0.5, ghost.z() + 0.5) > 160.0 * 160.0) {
                    continue;
                }
                float r;
                float g;
                float b;
                if (ghost.kind() == DiffKind.ADDED) {
                    r = 0.20f;
                    g = 0.92f;
                    b = 0.42f;
                } else if (ghost.kind() == DiffKind.REMOVED) {
                    r = 0.95f;
                    g = 0.25f;
                    b = 0.25f;
                } else {
                    r = 1.00f;
                    g = 0.78f;
                    b = 0.18f;
                }
                Box box = new Box(ghost.x(), ghost.y(), ghost.z(), ghost.x() + 1.0, ghost.y() + 1.0, ghost.z() + 1.0).expand(0.008);
                WorldRenderer.drawBox(matrices, buffer, box, r, g, b, 0.88f);
                hasLines = true;
            }
        }

        if (hasLines) {
            BuiltBuffer built = buffer.endNullable();
            if (built != null) {
                BufferRenderer.drawWithGlobalProgram(built);
            }
        }

        // Translucent fill for ghost blocks
        if (previewOpt.isPresent() && !previewOpt.get().noOp() && !previewOpt.get().ghostBlocks().isEmpty()) {
            BufferBuilder quadBuffer = tessellator.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
            Matrix4f matrix = matrices.peek().getPositionMatrix();
            boolean hasQuads = false;
            for (TimelineDtos.GhostBlockDto ghost : previewOpt.get().ghostBlocks()) {
                if (cameraPos.squaredDistanceTo(ghost.x() + 0.5, ghost.y() + 0.5, ghost.z() + 0.5) > 96.0 * 96.0) {
                    continue;
                }
                float r;
                float g;
                float b;
                if (ghost.kind() == DiffKind.ADDED) {
                    r = 0.20f;
                    g = 0.92f;
                    b = 0.42f;
                } else if (ghost.kind() == DiffKind.REMOVED) {
                    r = 0.95f;
                    g = 0.25f;
                    b = 0.25f;
                } else {
                    r = 1.00f;
                    g = 0.78f;
                    b = 0.18f;
                }
                emitTranslucentBox(matrix, quadBuffer,
                        ghost.x() + 0.02f, ghost.y() + 0.02f, ghost.z() + 0.02f,
                        ghost.x() + 0.98f, ghost.y() + 0.98f, ghost.z() + 0.98f,
                        r, g, b, 0.18f);
                hasQuads = true;
            }
            if (hasQuads) {
                BuiltBuffer builtQuads = quadBuffer.endNullable();
                if (builtQuads != null) {
                    BufferRenderer.drawWithGlobalProgram(builtQuads);
                }
            }
        }

        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        matrices.pop();
    }

    private static void emitTranslucentBox(
            Matrix4f m, BufferBuilder b,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float r, float g, float bl, float a) {
        // Bottom
        b.vertex(m, x1, y1, z1).color(r, g, bl, a);
        b.vertex(m, x2, y1, z1).color(r, g, bl, a);
        b.vertex(m, x2, y1, z2).color(r, g, bl, a);
        b.vertex(m, x1, y1, z2).color(r, g, bl, a);
        // Top
        b.vertex(m, x1, y2, z2).color(r, g, bl, a);
        b.vertex(m, x2, y2, z2).color(r, g, bl, a);
        b.vertex(m, x2, y2, z1).color(r, g, bl, a);
        b.vertex(m, x1, y2, z1).color(r, g, bl, a);
        // North
        b.vertex(m, x1, y1, z1).color(r, g, bl, a);
        b.vertex(m, x1, y2, z1).color(r, g, bl, a);
        b.vertex(m, x2, y2, z1).color(r, g, bl, a);
        b.vertex(m, x2, y1, z1).color(r, g, bl, a);
        // South
        b.vertex(m, x2, y1, z2).color(r, g, bl, a);
        b.vertex(m, x2, y2, z2).color(r, g, bl, a);
        b.vertex(m, x1, y2, z2).color(r, g, bl, a);
        b.vertex(m, x1, y1, z2).color(r, g, bl, a);
        // West
        b.vertex(m, x1, y1, z2).color(r, g, bl, a);
        b.vertex(m, x1, y2, z2).color(r, g, bl, a);
        b.vertex(m, x1, y2, z1).color(r, g, bl, a);
        b.vertex(m, x1, y1, z1).color(r, g, bl, a);
        // East
        b.vertex(m, x2, y1, z1).color(r, g, bl, a);
        b.vertex(m, x2, y2, z1).color(r, g, bl, a);
        b.vertex(m, x2, y2, z2).color(r, g, bl, a);
        b.vertex(m, x2, y1, z2).color(r, g, bl, a);
    }

    public static void renderHud(DrawContext context, RenderTickCounter tickCounter) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.options.hudHidden || client.currentScreen != null) {
            return;
        }
        ClientTimelineState stateHolder = ClientTimelineState.get();
        Optional<TimelineDtos.TimelineStateDto> stateOpt = stateHolder.state();
        Optional<TimelineDtos.RestorePreviewDto> previewOpt = stateHolder.activePreview();
        if (stateOpt.isEmpty() && previewOpt.isEmpty()) {
            return;
        }
        TextRenderer textRenderer = client.textRenderer;
        int x = 8;
        int y = 8;

        if (stateOpt.isPresent() && stateOpt.get().trackingActive()) {
            TimelineDtos.TimelineStateDto st = stateOpt.get();
            String statusLine = "WT • " + st.area().summary()
                    + (st.capturing()
                    ? " • Capturing " + st.captureDone() + "/" + st.captureTotal()
                    : " • Pending: " + st.pendingChanges() + " blk");
            int width = textRenderer.getWidth(statusLine) + 10;
            context.fill(x - 3, y - 2, x + width, y + 11, 0x90101622);
            context.fill(x - 3, y - 2, x - 1, y + 11, 0xFF38BDF8);
            context.drawTextWithShadow(textRenderer, statusLine, x + 2, y + 1, 0xFFE2E8F0);
            y += 15;
        }

        if (previewOpt.isPresent() && !previewOpt.get().noOp()) {
            TimelineDtos.RestorePreviewDto p = previewOpt.get();
            String previewLine = "3D Restore Preview #" + p.targetSequence()
                    + " (+" + p.added() + " / -" + p.removed() + " / ~" + p.modified() + ") [H to Confirm]";
            int width = textRenderer.getWidth(previewLine) + 10;
            context.fill(x - 3, y - 2, x + width, y + 11, 0xA81E1B10);
            context.fill(x - 3, y - 2, x - 1, y + 11, 0xFFFBBF24);
            context.drawTextWithShadow(textRenderer, previewLine, x + 2, y + 1, 0xFFFEF3C7);
        }
    }
}
