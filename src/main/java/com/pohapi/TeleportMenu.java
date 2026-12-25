package com.pohapi;

import java.util.HashSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.util.Text;

/**
 * The game's menus for choosing a teleport.
 */
@RequiredArgsConstructor
enum TeleportMenu
{
	NEXUS(new int[][]{
		{InterfaceID.TelenexusTeleport.TEXT1, InterfaceID.TelenexusTeleport.SCROLLING1},
		{InterfaceID.TelenexusTeleport.EXTRAS, InterfaceID.TelenexusTeleport.SCROLLING1}
	}),
	JEWELLERY_BOX(new int[][]{
		{InterfaceID.PohJewelleryBox.DUELING, InterfaceID.PohJewelleryBox.DUELING},
		{InterfaceID.PohJewelleryBox.GAMING, InterfaceID.PohJewelleryBox.GAMING},
		{InterfaceID.PohJewelleryBox.COMBAT, InterfaceID.PohJewelleryBox.COMBAT},
		{InterfaceID.PohJewelleryBox.SKILLS, InterfaceID.PohJewelleryBox.SKILLS},
		{InterfaceID.PohJewelleryBox.WEALTH, InterfaceID.PohJewelleryBox.WEALTH},
		{InterfaceID.PohJewelleryBox.GLORY, InterfaceID.PohJewelleryBox.GLORY}
	}),
	/** Used by spirit trees and mounted items. The second one is for the game's setting for modern menus. */
	LIST(new int[][]{
		{InterfaceID.Menu.LJ_LAYER1, InterfaceID.Menu.LJ_LAYER1},
		{InterfaceID.MenuNew.TEXT, InterfaceID.MenuNew.CONTENT_SCROLL}
	}),
	/** The travel log. Its rows are named after their code. */
	FAIRY_RING(new int[][]{
		{InterfaceID.FairyringsLog.FAVES, InterfaceID.FairyringsLog.CONTENTS},
		{InterfaceID.FairyringsLog.CONTENTS, InterfaceID.FairyringsLog.CONTENTS}
	});

	/** Pairs of the component that has the rows, and the one that cuts off what is scrolled out of view. */
	private final int[][] lists;

	static boolean isMenu(int groupId)
	{
		return groupId == InterfaceID.TELENEXUS_TELEPORT || groupId == InterfaceID.POH_JEWELLERY_BOX
			|| groupId == InterfaceID.MENU || groupId == InterfaceID.MENU_NEW || groupId == InterfaceID.FAIRYRINGS_LOG;
	}

	/** Returns the row and the component that cuts it off, or null if the menu is closed or does not have it. */
	Widget[] findRow(Client client, String text)
	{
		for (int[] list : lists)
		{
			Widget rows = client.getWidget(list[0]);
			Widget[] children = rows == null ? null : this == FAIRY_RING ? rows.getStaticChildren() : rows.getDynamicChildren();
			if (children == null)
			{
				continue;
			}
			for (Widget child : children)
			{
				if (child != null && text.equals(this == FAIRY_RING ? code(child.getName()) : withoutKey(child.getText()))
					&& !child.isHidden())
				{
					return new Widget[]{child, client.getWidget(list[1])};
				}
			}
		}
		return null;
	}

	/** Returns the text of every row without its key, or nothing if the menu is closed. */
	Set<String> rowTexts(Client client)
	{
		Set<String> texts = new HashSet<>();
		for (int[] list : lists)
		{
			Widget rows = client.getWidget(list[0]);
			Widget[] children = rows == null ? null : rows.getDynamicChildren();
			if (children == null)
			{
				continue;
			}
			for (Widget child : children)
			{
				String text = child == null ? null : withoutKey(child.getText());
				if (text != null)
				{
					texts.add(text);
				}
			}
		}
		return texts;
	}

	/** The game writes codes as "A I Q". */
	static String code(String name)
	{
		return name == null ? null : Text.removeTags(name).replace(" ", "");
	}

	static String withoutKey(String text)
	{
		return text == null ? null : Text.removeTags(text).replaceFirst("^[^:]*:\\s*", "");
	}
}
