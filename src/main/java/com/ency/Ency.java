package com.ency;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;

/** Энциклопедия: общая часть (предмет-книга). Само меню находится в src/client. */
public class Ency implements ModInitializer {
	public static final String MOD_ID = "ency";

	public static final ResourceKey<Item> BOOK_KEY = ResourceKey.create(Registries.ITEM, id("book"));
	public static final Item BOOK = new EncyItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON).setId(BOOK_KEY));

	@Override
	public void onInitialize() {
		Registry.register(BuiltInRegistries.ITEM, BOOK_KEY, BOOK);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(content -> content.accept(BOOK));
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
