package com.pohapi;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;
import net.runelite.api.gameval.ObjectID;
import net.runelite.api.gameval.VarbitID;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class PortalNexusTest
{
	@Test
	public void readsDestinations()
	{
		Map<Integer, Integer> varbits = new HashMap<>();
		varbits.put(VarbitID.POH_NEXUS_TELE_1, 25);
		varbits.put(VarbitID.POH_NEXUS_TELE_2, 6);
		varbits.put(VarbitID.POH_NEXUS_TELE_45, 41);
		varbits.put(VarbitID.POH_NEXUS_TELE_3, 999);
		assertEquals(Arrays.asList("YANILLE", "FENKENSTRAINS_CASTLE", "BOAT"),
			PortalNexus.destinations(id -> varbits.getOrDefault(id, 0)));
		assertEquals(Collections.emptyList(), PortalNexus.destinations(id -> 0));
	}

	@Test
	public void readsDestinationsFromMenuRows()
	{
		Map<Integer, String> names = Map.of(1, "Varrock", 1 + 150, "Grand Exchange", 6, "Watchtower",
			6 + 150, "Yanille", 29, "Barrows");
		IntFunction<String> menuText = value -> names.getOrDefault(value, "Other " + value);
		// The second destination of a teleport counts as the first, and rows that are not destinations are skipped
		assertEquals(Arrays.asList("VARROCK", "YANILLE", "BARROWS"),
			PortalNexus.listed(Set.of("Barrows", "Grand Exchange", "Watchtower", "Yanille", "Close"), menuText));
		assertEquals(Collections.emptyList(), PortalNexus.listed(Collections.emptySet(), menuText));
	}

	@Test
	public void everyDestinationHasItsOwnValue()
	{
		for (int value = 1; value <= HousePortal.values().length; value++)
		{
			assertTrue("value " + value, HousePortal.fromNexusValue(value) != null);
		}
	}

	@Test
	public void recognisesSlots()
	{
		assertTrue(PortalNexus.isSlot(VarbitID.POH_NEXUS_TELE_1));
		assertTrue(PortalNexus.isSlot(VarbitID.POH_NEXUS_TELE_45));
		assertFalse(PortalNexus.isSlot(VarbitID.POH_NEXUS_TELE_1_TEMP));
	}

	@Test
	public void tellsHousesApart()
	{
		HouseScanner scanner = new HouseScanner();
		assertFalse(scanner.isInOtherHouse());

		scanner.houseKeyChanged(1);
		scanner.sceneLoading(1);
		scanner.sceneLoaded(false);
		scanner.objectAdded(ObjectID.POH_EXIT_PORTAL, 1);
		assertFalse(scanner.isInOtherHouse());

		scanner.sceneLoading(9);
		scanner.sceneLoaded(false);
		scanner.objectAdded(ObjectID.POH_EXIT_PORTAL, 9);
		assertTrue(scanner.isInOtherHouse());

		scanner.sceneLoading(20);
		scanner.sceneLoaded(false);
		assertFalse(scanner.isInOtherHouse());
	}
}
