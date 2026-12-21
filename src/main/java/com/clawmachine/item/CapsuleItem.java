package com.clawmachine.item;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;

import java.util.List;

/** A prize capsule won from a claw machine. What's inside stays a mystery until you open it. */
public class CapsuleItem extends Item {
    public CapsuleItem(Properties props) {
        super(props);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack capsule = player.getItemInHand(hand);
        ItemContainerContents contents = capsule.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
        if (!level.isClientSide) {
            for (ItemStack s : contents.nonEmptyItemsCopy()) {
                player.displayClientMessage(Component.translatable("message.clawmachine.opened", s.getCount(), s.getHoverName())
                        .withStyle(ChatFormatting.GOLD), true);
                player.getInventory().placeItemBackInInventory(s);
            }
            level.playSound(null, player.blockPosition(), SoundEvents.CHICKEN_EGG, SoundSource.PLAYERS, 1.0F, 1.4F);
            level.playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.4F, 1.8F);
        }
        capsule.consume(1, player);
        return InteractionResultHolder.sidedSuccess(capsule, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.clawmachine.capsule.mystery").withStyle(ChatFormatting.LIGHT_PURPLE));
        tooltip.add(Component.translatable("item.clawmachine.capsule.hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
