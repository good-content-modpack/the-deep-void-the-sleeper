package com.goodcontent.thesleeper;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.GameMasterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.ForgeEventFactory;

/** A single top-down 3x3 cut. No chunk tickets, block-entity NBT copying or manual inventory drops. */
final class Excavation {
    enum Result { WORKING, CLEAR, BLOCKED }
    private static final GameProfile PROFILE = new GameProfile(UUID.fromString("47db61cb-8f25-484a-844c-8a121744a15d"), "[Sleeper]");
    private final ServerLevel level;
    private final BlockPos center;
    private final int floor;
    private int y, cell;
    private boolean initialized;
    private FakePlayer digger;
    int removed;

    Excavation(ServerLevel level, BlockPos center) {
        this.level = level;
        this.center = center;
        floor = center.getY()+2;
        y = floor;
    }
    boolean centeredOn(BlockPos pos) { return center.equals(pos); }
    int height() { return y; }
    private boolean ready() {
        // Also require neighbours for block updates and permission hooks, including at chunk edges.
        for (int dx : new int[]{-3,3}) for (int dz : new int[]{-3,3}) {
            var pos = center.offset(dx,0,dz);
            if (!level.getWorldBorder().isWithinBounds(pos) || !level.hasChunkAt(pos)) return false;
        }
        return level.isPositionEntityTicking(center);
    }
    Result tick(boolean strike) {
        if (!ready()) return Result.BLOCKED;
        if (!initialized) {
            for (int dx=-1; dx<=1; dx++) for (int dz=-1; dz<=1; dz++) {
                int top = level.getHeight(Heightmap.Types.WORLD_SURFACE,center.getX()+dx,center.getZ()+dz)-1;
                y = Math.max(y,top);
            }
            initialized = true;
        }
        if (!strike) return Result.WORKING;
        int budget = HuntRules.DIG_BUDGET;
        for (int scans=0; scans<96 && y>=floor && budget>0; scans++) {
            var pos = new BlockPos(center.getX()+cell%3-1, y, center.getZ()+cell/3-1);
            if (++cell == 9) { cell=0; y--; }
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) continue;
            if (!breakOne(pos,state)) return Result.BLOCKED;
            removed++; budget--;
        }
        return y<floor ? Result.CLEAR : Result.WORKING;
    }
    private boolean breakOne(BlockPos pos, BlockState state) {
        if (!level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)
                || !level.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS)
                || state.getDestroySpeed(level,pos)<0 || state.getBlock() instanceof GameMasterBlock
                || state.is(BlockTags.PORTALS) || state.is(BlockTags.WITHER_IMMUNE)) return false;
        if (digger == null) digger = new FakePlayer(level,PROFILE);
        digger.setPos(pos.getX()+.5,pos.getY()+1,pos.getZ()+.5);
        var tool = state.is(BlockTags.MINEABLE_WITH_AXE) ? Items.NETHERITE_AXE :
            state.is(BlockTags.MINEABLE_WITH_SHOVEL) ? Items.NETHERITE_SHOVEL : Items.NETHERITE_PICKAXE;
        digger.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(tool));
        if (!ForgeEventFactory.getMobGriefingEvent(level,digger) || !state.canEntityDestroy(level,pos,digger)
                || !state.canHarvestBlock(level,pos,digger)
                || !ForgeEventFactory.onEntityDestroyBlock(digger,pos,state)) return false;
        // PlayerGameMode posts the cancellable Forge BreakEvent before invoking normal removal and loot.
        // Don't let a mod that swaps the block or vetoes removal turn this into a second break.
        return digger.gameMode.destroyBlock(pos) && level.getBlockState(pos).getCollisionShape(level,pos).isEmpty();
    }
}
