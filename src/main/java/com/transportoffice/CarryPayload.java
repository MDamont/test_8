package com.transportoffice;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;

/** Что несёт игрок: тяжёлый ящик (0/1) и число лёгких (0..3). Нужно для отрисовки и поз рук. */
public record CarryPayload(int entityId, int heavy, int light) implements CustomPayload {
    public static final CustomPayload.Id<CarryPayload> ID = new CustomPayload.Id<>(TransportOffice.id("carry"));
    public static final PacketCodec<RegistryByteBuf, CarryPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.VAR_INT, CarryPayload::entityId,
            PacketCodecs.VAR_INT, CarryPayload::heavy,
            PacketCodecs.VAR_INT, CarryPayload::light,
            CarryPayload::new);

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
