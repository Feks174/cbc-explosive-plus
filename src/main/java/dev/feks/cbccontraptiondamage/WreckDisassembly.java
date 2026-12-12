package dev.feks.cbccontraptiondamage;

import com.mojang.logging.LogUtils;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.equipment.wrench.WrenchItem;
import com.simibubi.create.content.contraptions.Contraption;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Wrench-disassembly of wrecked Create contraptions (derailed train cars,
 * shot-up assemblies). After explosions remove blocks inside a contraption
 * (or a train derails), Create's own wrench can no longer deal with the
 * wreck: for carriages relocation fails silently, for other contraption
 * types the wrench does nothing at all.
 *
 * The client mixin sends {@link WreckDisassemblePayload}; here we validate
 * and disassemble: first Create's own disassemble() (the full, correct
 * routine - storages, bogeys, passengers, sound), and if that fails
 * (entity still alive) a forced fallback that places every remaining
 * block of the contraption into the world as ordinary blocks.
 */
public final class WreckDisassembly {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final double MAX_REACH_SQR = 16.0 * 16.0;

    private WreckDisassembly() {
    }

    /** Stalled (derailed/stopped) or damaged (contains air from explosions). */
    public static boolean isEligible(AbstractContraptionEntity entity) {
        if (entity == null || !entity.isAlive() || entity.isRemoved()) {
            return false;
        }
        if (entity.isStalled()) {
            return true;
        }
        Contraption contraption = entity.getContraption();
        if (contraption == null) {
            return false;
        }
        for (StructureBlockInfo info : contraption.getBlocks().values()) {
            if (info != null && info.state().isAir()) {
                return true;
            }
        }
        return false;
    }

    public static void handle(WreckDisassemblePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player) || !(player.level() instanceof ServerLevel level)) {
                return;
            }
            if (!player.mayBuild()) {
                return;
            }
            if (!(player.getMainHandItem().getItem() instanceof WrenchItem)
                    && !(player.getOffhandItem().getItem() instanceof WrenchItem)) {
                return;
            }
            Entity raw = level.getEntity(payload.entityId());
            if (!(raw instanceof AbstractContraptionEntity entity) || !WreckDisassembly.isEligible(entity)) {
                return;
            }
            if (player.distanceToSqr(entity) > MAX_REACH_SQR) {
                return;
            }

            boolean viaCreate = false;
            try {
                entity.disassemble();
                viaCreate = !entity.isAlive();
            } catch (Throwable t) {
                LOGGER.warn("[CBC Contraption Damage] Create disassemble failed on wreck {}: {}",
                        entity.getId(), t.toString());
            }
            if (!viaCreate && entity.isAlive()) {
                forceDisassemble(level, entity);
            }
            player.displayClientMessage(
                    Component.translatable("message.cbccontraptiondamage.wreck_disassembled"), true);
        });
    }

    /**
     * Fallback: places every remaining non-air block of the contraption into
     * the world as ordinary blocks (inventories are NOT preserved by Create's
     * fallback-free path, so containers just become empty). The minecart
     * under cart contraptions is removed and dropped as an item.
     */
    private static void forceDisassemble(ServerLevel level, AbstractContraptionEntity entity) {
        Contraption contraption = entity.getContraption();
        Vec3 origin = entity.position();
        int placed = 0;
        List<ItemStack> drops = new ArrayList<>();

        if (contraption != null) {
            for (Map.Entry<BlockPos, StructureBlockInfo> entry : contraption.getBlocks().entrySet()) {
                StructureBlockInfo info = entry.getValue();
                if (info == null) {
                    continue;
                }
                BlockState state = info.state();
                if (state.isAir()) {
                    continue;
                }
                Vec3 worldVec = entity.toGlobalVector(Vec3.atCenterOf(entry.getKey()), 1.0f);
                BlockPos worldPos = BlockPos.containing(worldVec.x, worldVec.y, worldVec.z);
                if (!level.isLoaded(worldPos)) {
                    drops.add(new ItemStack(state.getBlock()));
                    continue;
                }
                BlockState existing = level.getBlockState(worldPos);
                if (!existing.isAir() && !existing.canBeReplaced()) {
                    drops.add(new ItemStack(state.getBlock()));
                    continue;
                }
                level.setBlock(worldPos, state, 3);
                placed++;
            }
        }

        Entity vehicle = entity.getVehicle();
        if (vehicle instanceof AbstractMinecart) {
            drops.add(new ItemStack(Items.MINECART));
            vehicle.discard();
        }

        for (ItemStack drop : drops) {
            level.addFreshEntity(new ItemEntity(level, origin.x, origin.y + 0.5, origin.z, drop));
        }
        entity.ejectPassengers();
        entity.discard();
        level.playSound(null, origin.x, origin.y, origin.z,
                SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 1.0f, 0.8f);
        LOGGER.info("[CBC Contraption Damage] wreck disassembled with wrench: placed {} blocks, dropped {} items",
                placed, drops.size());
    }
}
