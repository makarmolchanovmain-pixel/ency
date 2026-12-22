package com.ency;

import java.util.function.Consumer;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/** Книга «Энциклопедия». ПКМ открывает меню (только на стороне клиента). */
public class EncyItem extends Item {
	/**
	 * Это общий код, он не видит клиентские классы. Клиентская часть при запуске
	 * подставляет сюда действие «открыть меню».
	 */
	public static Runnable clientOpener = () -> { };

	public EncyItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (level.isClientSide()) {
			clientOpener.run();
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
								Consumer<Component> builder, TooltipFlag flag) {
		builder.accept(Component.translatable("item.ency.book.tooltip").withStyle(ChatFormatting.GRAY));
	}
}
