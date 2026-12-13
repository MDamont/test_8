package com.transportoffice.mixin;

import com.transportoffice.Carry;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Руки как у зомби: ровно вперёд, не зависят от камеры; под тяжестью лёгких ящиков слегка опускаются. */
@Mixin(PlayerEntityModel.class)
public abstract class PlayerModelMixin {
    @Inject(method = "setAngles(Lnet/minecraft/entity/LivingEntity;FFFFF)V", at = @At("TAIL"), require = 0)
    private void transportOffice$arms(LivingEntity entity, float f, float g, float h, float i, float j, CallbackInfo ci) {
        if (!(entity instanceof AbstractClientPlayerEntity pl) || !Carry.carrying(pl)) return;
        int light = Carry.visLight(pl.getId());
        float drop = Carry.visHeavy(pl.getId()) ? 0.0F : (light >= 3 ? 0.25F : (light == 2 ? 0.1F : 0.0F));
        float pitch = -1.5707964F + drop;
        PlayerEntityModel<?> m = (PlayerEntityModel<?>) (Object) this;
        m.rightArm.pitch = pitch;
        m.leftArm.pitch = pitch;
        m.rightArm.yaw = 0.0F;
        m.leftArm.yaw = 0.0F;
        m.rightArm.roll = 0.0F;
        m.leftArm.roll = 0.0F;
        m.leftSleeve.copyTransform(m.leftArm);
        m.rightSleeve.copyTransform(m.rightArm);
    }
}
