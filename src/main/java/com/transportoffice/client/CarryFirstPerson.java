package com.transportoffice.client;

import com.transportoffice.Carry;
import com.transportoffice.TransportOffice;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.BlockRenderManager;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Ящики перед глазами в виде от первого лица: тяжёлый — целый блок,
 * лёгкие — полублоки (до трёх, то есть 1,5 блока). Позиция привязана к камере.
 */
public final class CarryFirstPerson {
    private static final float DISTANCE = 1.2F;     // расстояние от глаз
    private static final float BASE_Y = -0.80F;     // низ кучи относительно уровня глаз

    public static void register() {
        WorldRenderEvents.AFTER_ENTITIES.register(ctx -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            ClientPlayerEntity p = mc.player;
            if (p == null || !mc.options.getPerspective().isFirstPerson() || !Carry.carrying(p)) return;
            MatrixStack m = ctx.matrixStack();
            VertexConsumerProvider vcp = ctx.consumers();
            Camera cam = ctx.camera();
            if (m == null || vcp == null || cam == null) return;

            BlockRenderManager brm = mc.getBlockRenderManager();
            Quaternionf rot = cam.getRotation();
            boolean heavy = Carry.visHeavy(p.getId());
            int n = heavy ? 1 : Math.min(Carry.visLight(p.getId()), 3);
            BlockState state = (heavy ? TransportOffice.HEAVY_CRATE_BLOCK : TransportOffice.CRATE_BLOCK).getDefaultState();
            float size = heavy ? 0.9F : 0.75F;      // ширина
            float height = heavy ? 0.9F : 0.34F;    // высота одного ящика (лёгкий — полублок)

            for (int i = 0; i < n; i++) {
                float centerY = BASE_Y + height / 2.0F + height * i;
                Vector3f off = new Vector3f(0.0F, centerY, -DISTANCE).rotate(rot);   // из системы камеры в мир
                m.push();
                m.translate(off.x(), off.y(), off.z());
                m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-cam.getYaw()));
                m.scale(size, height, size);
                m.translate(-0.5F, -0.5F, -0.5F);
                brm.renderBlockAsEntity(state, m, vcp, LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV);
                m.pop();
            }
        });
    }
}
