package net.foxglove.icraft.net;

import net.foxglove.icraft.engine.radio.RadioAddress;
import net.foxglove.icraft.iCraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Sent by the player who owns a dock to play a radio station there (B20). Only the station's name and address go
 * to the server; every player near the dock connects to the station themselves. The server checks everything
 * (see {@code DockBlockEntity.radio}, and {@link RadioAddress} for the rules).
 */
public record DockRadioPayload(BlockPos pos, String name, String url) implements CustomPacketPayload {
    public static final Type<DockRadioPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(iCraft.MOD_ID, "dock_radio"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DockRadioPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, DockRadioPayload::pos,
            ByteBufCodecs.stringUtf8(RadioAddress.MAX_NAME * 4), DockRadioPayload::name, // up to 4 bytes per character
            ByteBufCodecs.stringUtf8(RadioAddress.MAX_URL), DockRadioPayload::url,
            DockRadioPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
