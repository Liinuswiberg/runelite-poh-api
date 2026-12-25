package com.pohapi;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.IntFunction;
import java.util.function.IntUnaryOperator;
import java.util.stream.Collectors;
import net.runelite.api.Client;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;

/**
 * Reads the destinations stored in the player's portal nexus. The game sends them at login, and when they change.
 */
final class PortalNexus
{
	/** Where the destinations are in the teleports data. */
	static final String DESTINATIONS_KEY = "portalNexusDestinations";

	/** Game table of nexus destinations: slot value to a struct with the name. */
	private static final int DESTINATIONS_ENUM = 1377;
	private static final int NAME_PARAM = 660;

	private static final int[] SLOTS = {
		VarbitID.POH_NEXUS_TELE_1, VarbitID.POH_NEXUS_TELE_2, VarbitID.POH_NEXUS_TELE_3, VarbitID.POH_NEXUS_TELE_4,
		VarbitID.POH_NEXUS_TELE_5, VarbitID.POH_NEXUS_TELE_6, VarbitID.POH_NEXUS_TELE_7, VarbitID.POH_NEXUS_TELE_8,
		VarbitID.POH_NEXUS_TELE_9, VarbitID.POH_NEXUS_TELE_10, VarbitID.POH_NEXUS_TELE_11, VarbitID.POH_NEXUS_TELE_12,
		VarbitID.POH_NEXUS_TELE_13, VarbitID.POH_NEXUS_TELE_14, VarbitID.POH_NEXUS_TELE_15, VarbitID.POH_NEXUS_TELE_16,
		VarbitID.POH_NEXUS_TELE_17, VarbitID.POH_NEXUS_TELE_18, VarbitID.POH_NEXUS_TELE_19, VarbitID.POH_NEXUS_TELE_20,
		VarbitID.POH_NEXUS_TELE_21, VarbitID.POH_NEXUS_TELE_22, VarbitID.POH_NEXUS_TELE_23, VarbitID.POH_NEXUS_TELE_24,
		VarbitID.POH_NEXUS_TELE_25, VarbitID.POH_NEXUS_TELE_26, VarbitID.POH_NEXUS_TELE_27, VarbitID.POH_NEXUS_TELE_28,
		VarbitID.POH_NEXUS_TELE_29, VarbitID.POH_NEXUS_TELE_30, VarbitID.POH_NEXUS_TELE_31, VarbitID.POH_NEXUS_TELE_32,
		VarbitID.POH_NEXUS_TELE_33, VarbitID.POH_NEXUS_TELE_34, VarbitID.POH_NEXUS_TELE_35, VarbitID.POH_NEXUS_TELE_36,
		VarbitID.POH_NEXUS_TELE_37, VarbitID.POH_NEXUS_TELE_38, VarbitID.POH_NEXUS_TELE_39, VarbitID.POH_NEXUS_TELE_40,
		VarbitID.POH_NEXUS_TELE_41, VarbitID.POH_NEXUS_TELE_42, VarbitID.POH_NEXUS_TELE_43, VarbitID.POH_NEXUS_TELE_44,
		VarbitID.POH_NEXUS_TELE_45
	};

	private PortalNexus()
	{
	}

	static boolean isSlot(int varbitId)
	{
		return Arrays.stream(SLOTS).anyMatch(slot -> slot == varbitId);
	}

	/**
	 * Returns the key that teleports there in the nexus menu, or null if it has none.
	 *
	 * @param value from {@link HousePortal#nexusValue(String)}
	 */
	static String key(IntUnaryOperator varbits, IntUnaryOperator varps, int value)
	{
		// An alternative is listed below its main destination, but only if the player has unlocked it
		int row = 1;
		for (int slot : SLOTS)
		{
			HousePortal portal = HousePortal.fromNexusValue(varbits.applyAsInt(slot));
			if (portal == null)
			{
				continue;
			}
			if (portal.getNexusValue() == value)
			{
				return MenuKeys.forRow(row);
			}
			row++;
			if (portal.hasAlternative() && isAlternativeUnlocked(portal, varbits, varps))
			{
				if (portal.getNexusValue() + HousePortal.ALTERNATIVE_OFFSET == value)
				{
					return MenuKeys.forRow(row);
				}
				row++;
			}
		}
		return null;
	}

	/** As in the game's client script 2664. */
	private static boolean isAlternativeUnlocked(HousePortal portal, IntUnaryOperator varbits, IntUnaryOperator varps)
	{
		switch (portal)
		{
			case VARROCK:
				return varbits.applyAsInt(VarbitID.VARROCK_MEDIUM_REWARD) == 1
					|| varbits.applyAsInt(VarbitID.VARROCK_HARD_REWARD) == 1
					|| varbits.applyAsInt(VarbitID.VARROCK_ELITE_REWARD) == 1;
			case CAMELOT:
				return varbits.applyAsInt(VarbitID.KANDARIN_HARD_REWARD) == 1
					|| varbits.applyAsInt(VarbitID.KANDARIN_ELITE_REWARD) == 1;
			case YANILLE:
				return varbits.applyAsInt(VarbitID.ARDOUGNE_HARD_REWARD) == 1
					|| varbits.applyAsInt(VarbitID.ARDOUGNE_ELITE_REWARD) == 1;
			case BOAT:
				return varps.applyAsInt(VarPlayerID.SAILING_INTRO_PRIMARY) >= 50;
			default:
				return false;
		}
	}

	/** Returns a destination as written in the nexus menu. */
	static String menuText(Client client, int value)
	{
		int struct = client.getEnum(DESTINATIONS_ENUM).getIntValue(value);
		return client.getStructComposition(struct).getStringValue(NAME_PARAM);
	}

	/** Returns the destinations listed in the rows of an open nexus menu, in the same order as {@link #destinations}. */
	static List<String> listed(Set<String> rows, IntFunction<String> menuText)
	{
		return Arrays.stream(HousePortal.values())
			.filter(portal -> rows.contains(menuText.apply(portal.getNexusValue()))
				|| portal.hasAlternative()
				&& rows.contains(menuText.apply(portal.getNexusValue() + HousePortal.ALTERNATIVE_OFFSET)))
			.map(Enum::name)
			.collect(Collectors.toList());
	}

	static List<String> destinations(IntUnaryOperator varbits)
	{
		return Arrays.stream(SLOTS)
			.map(varbits)
			.mapToObj(HousePortal::fromNexusValue)
			.filter(Objects::nonNull)
			.sorted()
			.distinct()
			.map(Enum::name)
			.collect(Collectors.toList());
	}
}
