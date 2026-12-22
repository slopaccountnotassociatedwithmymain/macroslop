package com.macroslop;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.macroslop.mixin.GuiGraphicsExtractorAccessor;
import com.macroslop.mixin.RenderPipelinesAccessor;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;

public final class RoundedRectRenderer {
    private static VertexFormat ROUNDED_FORMAT;
    private static RenderPipeline ROUNDED_PIPELINE;
    private static boolean initialized = false;

    private RoundedRectRenderer() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            ROUNDED_FORMAT = VertexFormat.builder(0)
                    .addAttribute("Position", GpuFormat.RGB32_FLOAT)
                    .addAttribute("Color", GpuFormat.RGBA8_UNORM)
                    .addAttribute("UV0", GpuFormat.RG32_FLOAT)
                    .addAttribute("UV1", GpuFormat.RG16_SINT)
                    .addAttribute("UV2", GpuFormat.RG16_SINT)
                    .addAttribute("LineWidth", GpuFormat.R32_FLOAT)
                    .build();

            Identifier shaderId = Identifier.fromNamespaceAndPath("macroslop", "core/rounded_rect");
            Identifier pipeId = Identifier.fromNamespaceAndPath("macroslop", "pipeline/rounded_rect");

            ROUNDED_PIPELINE = RenderPipelinesAccessor.macroslop$register(
                    RenderPipeline.builder(RenderPipelinesAccessor.macroslop$getGuiSnippet())
                            .withLocation(pipeId)
                            .withVertexShader(shaderId)
                            .withFragmentShader(shaderId)
                            .withVertexBinding(0, ROUNDED_FORMAT)
                            .withPrimitiveTopology(PrimitiveTopology.QUADS)
                            .build()
            );
        } catch (Throwable ignored) {
            ROUNDED_PIPELINE = null;
        }
    }

    public static boolean isAvailable() {
        if (!initialized) init();
        return ROUNDED_PIPELINE != null;
    }

    public static void fillRounded(GuiGraphicsExtractor g, float x, float y, float w, float h, float radius, int color) {
        fillRoundedCorners(g, x, y, w, h, radius, radius, radius, radius, color);
    }

    public static void fillRoundedCorners(GuiGraphicsExtractor g, float x, float y, float w, float h,
                                          float rTL, float rTR, float rBR, float rBL, int color) {
        if (w <= 0 || h <= 0 || ((color >>> 24) == 0)) return;
        if (!isAvailable()) {
            g.fill((int) x, (int) y, (int) (x + w), (int) (y + h), color);
            return;
        }
        submit(g, x, y, w, h, rTL, rTR, rBR, rBL, 0.0f, 0.0f, color);
    }

    public static void strokeRounded(GuiGraphicsExtractor g, float x, float y, float w, float h, float radius, float thickness, int color) {
        strokeRoundedCorners(g, x, y, w, h, radius, radius, radius, radius, thickness, color);
    }

    public static void strokeRoundedCorners(GuiGraphicsExtractor g, float x, float y, float w, float h,
                                            float rTL, float rTR, float rBR, float rBL, float thickness, int color) {
        if (w <= 0 || h <= 0 || thickness <= 0 || ((color >>> 24) == 0)) return;
        if (!isAvailable()) {
            g.outline((int) x, (int) y, (int) w, (int) h, color);
            return;
        }
        submit(g, x, y, w, h, rTL, rTR, rBR, rBL, -thickness, 0.0f, color);
    }

    public static void shadowRounded(GuiGraphicsExtractor g, float x, float y, float w, float h, float radius, float blur, int color) {
        if (w <= 0 || h <= 0 || blur <= 0 || ((color >>> 24) == 0)) return;
        if (!isAvailable()) return;
        submit(g, x, y, w, h, radius, radius, radius, radius, blur, blur, color);
    }

    public static void card(GuiGraphicsExtractor g, float x, float y, float w, float h, float radius, int fillColor, int borderColor) {
        fillRounded(g, x, y, w, h, radius, fillColor);
        if ((borderColor >>> 24) != 0) {
            strokeRounded(g, x, y, w, h, radius, 1.0f, borderColor);
        }
    }

    private static void submit(GuiGraphicsExtractor g, float x, float y, float w, float h,
                               float rTL, float rTR, float rBR, float rBL,
                               float modeParam, float pad, int color) {
        Matrix3x2f pose = new Matrix3x2f(g.pose());
        ScreenRectangle scissor = g.scissorStack.peek();
        GuiElementRenderState state = new RoundedRectState(pose, scissor, x, y, w, h, rTL, rTR, rBR, rBL, modeParam, pad, color);
        ((GuiGraphicsExtractorAccessor) g).macroslop$getGuiRenderState().addGuiElement(state);
    }

    private static final class RoundedRectState implements GuiElementRenderState {
        private final Matrix3x2f pose;
        private final ScreenRectangle scissor;
        private final float x, y, w, h;
        private final float rTL, rTR, rBR, rBL;
        private final float modeParam;
        private final float pad;
        private final int color;
        private final ScreenRectangle bounds;

        RoundedRectState(Matrix3x2f pose, ScreenRectangle scissor, float x, float y, float w, float h,
                         float rTL, float rTR, float rBR, float rBL,
                         float modeParam, float pad, int color) {
            this.pose = pose;
            this.scissor = scissor;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.rTL = rTL;
            this.rTR = rTR;
            this.rBR = rBR;
            this.rBL = rBL;
            this.modeParam = modeParam;
            this.pad = pad;
            this.color = color;

            float left = x - pad - 1;
            float top = y - pad - 1;
            float right = x + w + pad + 1;
            float bottom = y + h + pad + 1;
            org.joml.Vector2f pt = new org.joml.Vector2f();
            float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY;
            float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
            float[][] corners = {{left, top}, {right, top}, {left, bottom}, {right, bottom}};
            for (float[] c : corners) {
                pose.transformPosition(c[0], c[1], pt);
                if (pt.x < minX) minX = pt.x;
                if (pt.y < minY) minY = pt.y;
                if (pt.x > maxX) maxX = pt.x;
                if (pt.y > maxY) maxY = pt.y;
            }
            int bx = (int) Math.floor(minX);
            int by = (int) Math.floor(minY);
            int bw = (int) Math.ceil(maxX - bx);
            int bh = (int) Math.ceil(maxY - by);
            ScreenRectangle rect = new ScreenRectangle(bx, by, Math.max(1, bw), Math.max(1, bh));
            if (scissor != null) {
                ScreenRectangle clipped = rect.intersection(scissor);
                this.bounds = clipped != null ? clipped : rect;
            } else {
                this.bounds = rect;
            }
        }

        private static int packRadius(float r) {
            return Math.max(0, Math.min(255, Math.round(r * 2.0f)));
        }

        @Override
        public void buildVertices(VertexConsumer vc) {
            float halfW = w * 0.5f;
            float halfH = h * 0.5f;
            int hw8 = Math.max(1, Math.min(32767, Math.round(halfW * 8.0f)));
            int hh8 = Math.max(1, Math.min(32767, Math.round(halfH * 8.0f)));

            int a = packRadius(rTL) | (packRadius(rTR) << 8);
            int b = packRadius(rBR) | (packRadius(rBL) << 8);

            float qx0 = x - pad;
            float qy0 = y - pad;
            float qx1 = x + w + pad;
            float qy1 = y + h + pad;

            float lx0 = -halfW - pad;
            float ly0 = -halfH - pad;
            float lx1 = halfW + pad;
            float ly1 = halfH + pad;

            // Counter-clockwise quad (matching Minecraft GUI quad winding)
            vc.addVertexWith2DPose(pose, qx0, qy0).setColor(color).setUv(lx0, ly0).setUv1(hw8, hh8).setUv2(a, b).setLineWidth(modeParam);
            vc.addVertexWith2DPose(pose, qx0, qy1).setColor(color).setUv(lx0, ly1).setUv1(hw8, hh8).setUv2(a, b).setLineWidth(modeParam);
            vc.addVertexWith2DPose(pose, qx1, qy1).setColor(color).setUv(lx1, ly1).setUv1(hw8, hh8).setUv2(a, b).setLineWidth(modeParam);
            vc.addVertexWith2DPose(pose, qx1, qy0).setColor(color).setUv(lx1, ly0).setUv1(hw8, hh8).setUv2(a, b).setLineWidth(modeParam);
        }

        @Override
        public RenderPipeline pipeline() {
            return ROUNDED_PIPELINE;
        }

        @Override
        public TextureSetup textureSetup() {
            return TextureSetup.noTexture();
        }

        @Override
        public ScreenRectangle scissorArea() {
            return scissor;
        }

        @Override
        public ScreenRectangle bounds() {
            return bounds;
        }
    }
}
