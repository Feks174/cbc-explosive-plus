package dev.feks.cbccontraptiondamage.mixin;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.equipment.wrench.WrenchItem;
import com.simibubi.create.content.contraptions.ContraptionHandlerClient;
import dev.feks.cbccontraptiondamage.WreckDisassemblePayload;
import dev.feks.cbccontraptiondamage.WreckDisassembly;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Create handles right-clicks on contraptions entirely client-side and never
 * tells the server about a wrench click (relocation of stalled carriages
 * fails silently, other contraption types get nothing). We hook the tail of
 * Create's special-interaction handling: when the wrench did nothing and the
 * target is a wrecked/stalled contraption, ask the server to disassemble it.
 */
@Mixin(value = ContraptionHandlerClient.class, remap = false)
public class ContraptionWrenchClientMixin {

    @Inject(method = "handleSpecialInteractions", at = @At("RETURN"), remap = false, cancellable = true, require = 0)
    private static void ccd$wrenchWreckDisassemble(AbstractContraptionEntity entity, Player player, BlockPos localPos,
                                                   Direction side, InteractionHand hand,
                                                   CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() || entity == null || player == null) {
            return;
        }
        if (!entity.isAlive() || entity.isRemoved()) {
            return;
        }
        if (!(player.getItemInHand(hand).getItem() instanceof WrenchItem)) {
            return;
        }
        if (!WreckDisassembly.isEligible(entity)) {
            return;
        }
        PacketDistributor.sendToServer(new WreckDisassemblePayload(entity.getId()));
        player.displayClientMessage(
                Component.translatable("message.cbccontraptiondamage.wreck_disassembling"), true);
        cir.setReturnValue(true);
    }
}
