package dev.feks.cbccontraptiondamage;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client -> server request: the player wrenched a wrecked/stalled contraption
 * (Create handles contraption clicks client-side and never informs the server
 * when relocation fails), asking it to disassemble the wreck into blocks.
 */
public record WreckDisassemblePayload(int entityId) implements CustomPacketPayload {

    public static final Type<WreckDisassemblePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CbcContraptionDamage.MOD_ID, "wreck_disassemble"));

    public static final StreamCodec<RegistryFriendlyByteBuf, WreckDisassemblePayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, WreckDisassemblePayload::entityId, WreckDisassemblePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
