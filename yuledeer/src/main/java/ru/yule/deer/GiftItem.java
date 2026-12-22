package ru.yule.deer;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/** Подарок: правый клик открывает его и даёт случайную награду. */
public class GiftItem extends Item {
    public GiftItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack gift = player.getItemInHand(hand);
        if (!level.isClientSide) {
            int roll = level.random.nextInt(100);
            ItemStack reward;
            if (roll < 35) reward = new ItemStack(Items.COOKIE, 4 + level.random.nextInt(5));
            else if (roll < 55) reward = new ItemStack(Items.IRON_INGOT, 2 + level.random.nextInt(4));
            else if (roll < 70) reward = new ItemStack(Items.GOLD_INGOT, 2 + level.random.nextInt(3));
            else if (roll < 82) reward = new ItemStack(Items.FIREWORK_ROCKET, 8);
            else if (roll < 92) reward = new ItemStack(Items.EMERALD, 2 + level.random.nextInt(3));
            else if (roll < 98) reward = new ItemStack(Items.DIAMOND, 1 + level.random.nextInt(2));
            else reward = new ItemStack(Items.ENCHANTED_GOLDEN_APPLE);
            if (level.random.nextInt(8) == 0) reward = new ItemStack(YuleDeer.DEER_GIFT.get());
            if (!player.getInventory().add(reward)) player.drop(reward, false);
            level.playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6F, 1.4F);
            gift.consume(1, player);
        }
        return InteractionResultHolder.sidedSuccess(gift, level.isClientSide);
    }
}
