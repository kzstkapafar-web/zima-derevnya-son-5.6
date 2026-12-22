package ru.yule.deer;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/** Правый клик по земле: из подарка появляется уже прирученный олень. */
public class DeerGiftItem extends Item {
    public DeerGiftItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null) return InteractionResult.PASS;
        if (!level.isClientSide) {
            BlockPos pos = context.getClickedPos().relative(context.getClickedFace());
            YuleReindeer deer = YuleDeer.REINDEER.get().create(level);
            if (deer == null) return InteractionResult.FAIL;
            deer.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, player.getYRot() + 180.0F, 0.0F);
            if (!level.noCollision(deer)) {
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.yuledeer.no_space"), true);
                return InteractionResult.FAIL;
            }
            deer.tame(player);
            level.addFreshEntity(deer);
            level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 2.0F, 1.0F);
            context.getItemInHand().consume(1, player);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
