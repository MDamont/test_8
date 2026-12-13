package com.transportoffice.client;

import com.transportoffice.Carry;
import com.transportoffice.TransportOffice;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.BlockRenderManager;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;

/** Рисует перед игроком тяжёлый ящик (целый блок) или кучу лёгких (до трёх полублоков = 1,5 блока). */
public class CarryFeature extends FeatureRenderer<AbstractClientPlayerEntity, PlayerEntityModel<AbstractClientPlayerEntity>> {

    public CarryFeature(FeatureRendererContext<AbstractClientPlayerEntity, PlayerEntityModel<AbstractClientPlayerEntity>> context) {
        super(context);
    }

    @Override
    public void render(MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light,
                       AbstractClientPlayerEntity player, float limbAngle, float limbDistance, float tickDelta,
                       float animationProgress, float headYaw, float headPitch) {
        BlockRenderManager brm = MinecraftClient.getInstance().getBlockRenderManager();
        if (Carry.visHeavy(player.getId())) {
            matrices.push();
            matrices.translate(0.0F, 0.72F, -0.62F);
            matrices.scale(-0.9F, -0.9F, 0.9F);
            matrices.translate(-0.5F, -0.5F, -0.5F);
            brm.renderBlockAsEntity(TransportOffice.HEAVY_CRATE_BLOCK.getDefaultState(), matrices, vertexConsumers, light, OverlayTexture.DEFAULT_UV);
            matrices.pop();
            return;
        }
        int n = Math.min(Carry.visLight(player.getId()), 3);
        for (int i = 0; i < n; i++) {
            matrices.push();
            matrices.translate(0.0F, 0.81F - 0.34F * i, -0.58F);
            matrices.scale(-0.75F, -0.34F, 0.75F);
            matrices.translate(-0.5F, -0.5F, -0.5F);
            brm.renderBlockAsEntity(TransportOffice.CRATE_BLOCK.getDefaultState(), matrices, vertexConsumers, light, OverlayTexture.DEFAULT_UV);
            matrices.pop();
        }
    }
}
