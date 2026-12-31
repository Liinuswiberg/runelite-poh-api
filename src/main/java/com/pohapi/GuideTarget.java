package com.pohapi;

import java.util.Map;
import java.util.function.IntPredicate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;

/**
 * What another plugin asked to be shown: something in the house, and optionally one of its teleports.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class GuideTarget
{
	/** Any jewellery box, as other plugins may not care which one it is. */
	static final String JEWELLERY_BOX = "JEWELLERY_BOX";

	@Getter
	private final String name;
	@Getter
	private final String destination;
	private final IntPredicate objects;
	/** Set if a portal nexus can be used as well. */
	private final HousePortal portal;
	/** Where the destination is chosen, or null. */
	@Getter
	private final TeleportMenu menu;
	/** The key for the destination, or null if there is none or it depends on the player. */
	private final String key;
	/** The destination as written in the menu, or null if there is none or it depends on the player. */
	private final String menuText;

	static boolean isKnown(String name)
	{
		return JEWELLERY_BOX.equals(name) || HouseTargets.objects(name) != null;
	}

	/** Returns null if the target does not have that destination. */
	static GuideTarget of(String name, String destination)
	{
		HousePortal portal = HousePortal.fromName(name);
		if (portal != null)
		{
			return portal.nexusValue(destination) < 0 ? null
				: new GuideTarget(name, destination, HouseTargets.objects(name), portal, TeleportMenu.NEXUS, null, null);
		}
		if (destination == null)
		{
			return new GuideTarget(name, null, JEWELLERY_BOX.equals(name) ? id -> isLargeEnough(HouseFurniture.fromObjectId(id), null)
				: HouseTargets.objects(name), null, null, null, null);
		}
		if (HouseTransport.SPIRIT_TREE.name().equals(name))
		{
			SpiritTreeDestination tree = SpiritTreeDestination.fromName(destination);
			return tree == null ? null : new GuideTarget(name, destination, HouseTargets.objects(name), null,
				TeleportMenu.LIST, tree.getKey(), tree.getMenuText());
		}
		if (HouseTransport.FAIRY_RING.name().equals(name))
		{
			// Any code that can be dialled, so that new fairy rings work as well
			return !destination.matches("[A-D][I-L][P-S]") ? null : new GuideTarget(name, destination,
				HouseTargets.objects(name), null, TeleportMenu.FAIRY_RING, null, destination);
		}
		MountedDestination mounted = MountedDestination.of(HouseFurniture.fromName(name), destination);
		if (mounted != null)
		{
			return new GuideTarget(name, destination, HouseTargets.objects(name), null,
				mounted.getKey() == null ? null : TeleportMenu.LIST, mounted.getKey(), mounted.getMenuText());
		}

		boolean anyBox = JEWELLERY_BOX.equals(name);
		JewelleryDestination jewellery = JewelleryDestination.fromName(destination);
		if (jewellery == null || !anyBox && !isLargeEnough(HouseFurniture.fromName(name), jewellery))
		{
			return null;
		}
		return new GuideTarget(name, destination,
			anyBox ? id -> isLargeEnough(HouseFurniture.fromObjectId(id), jewellery) : HouseTargets.objects(name),
			null, TeleportMenu.JEWELLERY_BOX, jewellery.getKey(), jewellery.getMenuText());
	}

	private static boolean isLargeEnough(HouseFurniture box, JewelleryDestination destination)
	{
		return box != null && box.getType() == HouseFurniture.Type.JEWELLERY_BOX
			&& (destination == null || box.compareTo(destination.getSmallestBox()) >= 0);
	}

	boolean isObject(int objectId)
	{
		return objects.test(objectId);
	}

	/** Returns false if the saved data rules it out. Only meaningful once the house has been scanned. */
	boolean mayBeBuilt(HouseData house)
	{
		if (!JEWELLERY_BOX.equals(name))
		{
			return HouseTargets.mayBeBuilt(name, house);
		}
		Map<String, Object> teleports = house.getCategories().get(HouseCategory.TELEPORTS.getKey());
		return isLargeEnough(HouseFurniture.fromName(teleports.get(HouseFurniture.Type.JEWELLERY_BOX.getKey())),
			JewelleryDestination.fromName(destination));
	}

	/** Returns the destination as written in the menu, or null if there is none. */
	String menuText(Client client)
	{
		return portal == null ? menuText : PortalNexus.menuText(client, portal.nexusValue(destination));
	}

	/**
	 * Returns the text to show above the object, or null.
	 *
	 * @param ownHouse false leaves out nexus keys, because the slots they are worked out from are those of the player's
	 * own nexus
	 * @param givenKey the key to show instead, empty for none, or null for the one known here
	 */
	String label(Client client, int objectId, boolean ownHouse, String givenKey)
	{
		boolean nexus = portal != null && HouseTargets.isNexus(objectId);
		if (destination == null && !nexus)
		{
			return null;
		}
		if (MountedDestination.isLeftClick(objectId, destination))
		{
			return menuText;
		}
		String shownKey = !nexus ? key : !ownHouse ? null
			: PortalNexus.key(client::getVarbitValue, client::getVarpValue, portal.nexusValue(destination));
		// Only what has a menu key takes another one
		if (givenKey != null && (nexus || key != null))
		{
			shownKey = givenKey.isEmpty() ? null : givenKey;
		}
		String option = option(objectId);
		return (option == null ? "" : option + " > ") + (shownKey == null ? "" : shownKey + ": ") + menuText(client);
	}

	/** Returns the right-click option that opens the menu, or null if a left click does. */
	private String option(int objectId)
	{
		if (HouseTargets.isTreeAndRing(objectId))
		{
			return menu == TeleportMenu.FAIRY_RING ? "Ring-configure" : "Tree";
		}
		HouseFurniture furniture = HouseFurniture.fromObjectId(objectId);
		return furniture == HouseFurniture.DIGSITE_PENDANT || furniture == HouseFurniture.XERICS_TALISMAN
			? "Teleport menu" : null;
	}
}
