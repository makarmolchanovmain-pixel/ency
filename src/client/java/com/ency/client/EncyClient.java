package com.ency.client;

import com.ency.Ency;
import com.ency.EncyItem;
import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;

/** Клиентская часть: клавиша J, команда /ency и открытие меню книгой. */
public class EncyClient implements ClientModInitializer {
	public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Ency.id("main"));

	/** Клавиша открытия меню (по умолчанию K, меняется в настройках управления). */
	public static final KeyMapping OPEN = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.ency.open", InputConstants.Type.KEYBOARD, InputConstants.KEY_J, CATEGORY));

	/** Команда /ency выполняется из чата, поэтому меню открываем на следующем тике. */
	private static boolean pendingOpen = false;

	@Override
	public void onInitializeClient() {
		EncyItem.clientOpener = EncyClient::open;

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (OPEN.consumeClick()) {
				if (client.gui.screen() == null && client.player != null) {
					open();
				}
			}
			if (pendingOpen && client.gui.screen() == null && client.player != null) {
				pendingOpen = false;
				open();
			}
		});

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) ->
				dispatcher.register(ClientCommands.literal("ency").executes(context -> {
					pendingOpen = true;
					return 1;
				})));
	}

	public static void open() {
		Minecraft.getInstance().gui.setScreen(new EncyScreen());
	}
}
