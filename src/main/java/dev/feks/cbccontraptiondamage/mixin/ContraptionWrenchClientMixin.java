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
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Create handles right-clicks on contraptions entirely client-side and never
 * tells the server about a wrench click (relocation of stalled carriages
 * fails silently, other contraption types get nothing). We hook the tail of
 * Create's special-interaction handling: when the wrench did nothing and the
 * target is a wrecked/stalled contraption, ask the server to disassemble it.
 *
 * In Create 6 the click is first routed through
 * AbstractContraptionEntity.handlePlayerInteraction, which intercepts clicks
 * on any interactable block (chests, vaults, ... - storage interaction) and
 * any actor position; in that case handleSpecialInteractions (and our hook)
 * is never reached. With a wrench on an eligible wreck we bypass that
 * interception so the click falls through to the disassembly path.
 */
@Mixin(value = ContraptionHandlerClient.class, remap = false)
public class ContraptionWrenchClientMixin {

    @Redirect(method = "rightClickingOnContraptionsGetsHandledLocally",
            at = @At(value = "INVOKE",
                    target = "Lcom/simibubi/create/content/contraptions/AbstractContraptionEntity;handlePlayerInteraction(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;Lnet/minecraft/world/interaction/InteractionHand;)Z"),
            remap = false, require = 0)
    private static boolean ccd$bypassStorageForWrench(AbstractContraptionEntity entity, Player player,
                                                      BlockPos localPos, Direction side, InteractionHand hand) {
        boolean original = entity.handlePlayerInteraction(player, localPos, side, hand);
        if (!original) {
            return false;
        }
        // Create would handle the click (open storage / run an actor) - but with
        // a wrench on a wrecked or stalled contraption the player means to take
        // it apart, so hand the click over to the special-interaction path.
        if (player != null && player.getItemInHand(hand).getItem() instanceof WrenchItem
                && WreckDisassembly.isEligible(entity)) {
            return false;
        }
        return true;
    }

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
