package com.justaluckyblock;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** El lucky block: al romperlo un jugador (supervivencia o creativo) se lanza una sorpresa en el siguiente tick. */
public final class LuckyBlock extends Block {
    public LuckyBlock(Properties p) { super(p); }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (level instanceof ServerLevel sl && player instanceof ServerPlayer sp && !sp.isSpectator()) {
            LuckyGame.onLuckyBroken(sp, pos);
            LuckyEvents.later(1, () -> LuckyEvents.open(sl, pos.immutable(), sp));
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
}
