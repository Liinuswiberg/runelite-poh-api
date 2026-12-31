package com.pohapi;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import net.runelite.api.gameval.ObjectID;
import org.junit.Test;

public class HouseScannerTest
{
	private final HouseScanner scanner = new HouseScanner();
	/** The game sends another one each time that the player's own house loads. */
	private int key = 16032640;

	private void load(int tick, boolean own, int... objects)
	{
		if (own)
		{
			scanner.houseKeyChanged(++key, tick);
		}
		scanner.sceneLoading(tick);
		scanner.objectAdded(ObjectID.POH_EXIT_PORTAL, tick);
		for (int id : objects)
		{
			scanner.objectAdded(id, tick);
		}
		scanner.sceneLoaded(false);
	}

	/** Another plugin applies its settings, for which the same scene is loaded again. */
	private void reload(int tick)
	{
		scanner.sceneLoading(tick);
		scanner.objectAdded(ObjectID.POH_EXIT_PORTAL, tick);
		scanner.sceneLoaded(true);
	}

	private Object scan(int tick, String category, String key)
	{
		return scanner.poll(tick).get(category).get(key);
	}

	@Test
	public void scansOwnHouse()
	{
		load(10, true, ObjectID.POH_PORTAL_MARBLE_BARROWS, ObjectID.POH_PORTAL_TEAK_LUMBRIDGE,
			ObjectID.POH_JEWELLERY_BOX_3, ObjectID.POH_SPIRIT_TREE);
		Map<String, Object> teleports = scanner.poll(12).get("teleports");
		assertEquals(Arrays.asList("LUMBRIDGE", "BARROWS"), teleports.get("portals"));
		assertEquals("ORNATE_JEWELLERY_BOX", teleports.get("jewelleryBox"));
		assertEquals("NONE", teleports.get("portalNexus"));
		assertEquals(Collections.emptyList(), teleports.get("mountedItems"));
		assertEquals(true, teleports.get("spiritTree"));
		assertEquals(false, teleports.get("fairyRing"));
		assertEquals(false, teleports.get("obelisk"));
	}

	@Test
	public void ignoresHouseWithoutKeyChange()
	{
		load(10, false, ObjectID.POH_PORTAL_TEAK_FALADOR);
		assertNull(scanner.poll(20));
	}

	@Test
	public void scansHouseWithoutKeyChangeAsVisited()
	{
		load(10, false, ObjectID.POH_PORTAL_TEAK_FALADOR);
		assertNull(scanner.pollVisited(11));
		assertEquals(Collections.singletonList("FALADOR"), scanner.pollVisited(12).get("teleports").get("portals"));
		assertNull(scanner.pollVisited(13));

		scanner.objectAdded(ObjectID.POH_FAIRY_RING, 20);
		assertEquals(true, scanner.pollVisited(22).get("teleports").get("fairyRing"));
		assertFalse(scanner.isSettled());
	}

	@Test
	public void ownHouseIsNeverVisited()
	{
		load(10, true, ObjectID.POH_PORTAL_TEAK_LUMBRIDGE);
		assertNull(scanner.pollVisited(12));
		assertNotNull(scanner.poll(12));
	}

	@Test
	public void cannotTellWhoseHouseItIsBeforeASceneHasLoaded()
	{
		scanner.reset();
		scanner.objectAdded(ObjectID.POH_EXIT_PORTAL, 10);
		assertNull(scanner.poll(20));
		assertNull(scanner.pollVisited(20));
		assertFalse(scanner.isInOtherHouse());
		assertFalse(scanner.isOtherHouseSettled());
		assertTrue(scanner.isInUnprovenHouse());

		load(30, false);
		assertTrue(scanner.isInOtherHouse());
		assertTrue(scanner.isInUnprovenHouse());
		load(40, true);
		assertFalse(scanner.isInUnprovenHouse());
	}

	@Test
	public void cannotTellWhoseHouseItIsAfterReloadingThePlayersOwn()
	{
		load(10, true);
		scanner.poll(12);
		for (int tick : new int[]{20, 30})
		{
			reload(tick);
			assertFalse(scanner.isOwnerKnown());
			assertNull(scanner.poll(tick + 5));
			assertNull(scanner.pollVisited(tick + 5));
			assertFalse(scanner.isSettled());
			assertFalse(scanner.isInOtherHouse());
			assertTrue(scanner.isInUnprovenHouse());
		}

		scanner.houseKeyChanged(++key, 40);
		reload(40);
		assertTrue(scanner.isOwnerKnown());
		assertNotNull(scanner.poll(42));
	}

	@Test
	public void theReloadedHouseIsKnownWithoutBeingProven()
	{
		load(10, true);
		scanner.poll(12);
		assertFalse(scanner.isOwnHouseReloaded());
		for (int tick : new int[]{20, 30})
		{
			scanner.sceneLoading(tick);
			assertFalse(scanner.isOwnHouseReloaded());
			scanner.objectAdded(ObjectID.POH_EXIT_PORTAL, tick);
			scanner.sceneLoaded(true);
			assertTrue(scanner.isOwnHouseReloaded());
			assertFalse(scanner.isOwnHouse());
			assertFalse(scanner.isSettled());
			assertFalse(scanner.isInOtherHouse());
			assertNull(scanner.poll(tick + 5));
			assertNull(scanner.pollVisited(tick + 5));
		}

		scanner.houseKeyChanged(++key, 40);
		reload(40);
		assertTrue(scanner.isOwnHouse());
		assertFalse(scanner.isOwnHouseReloaded());
	}

	@Test
	public void nothingElseIsTheReloadedHouse()
	{
		load(10, false);
		reload(20);
		assertFalse(scanner.isOwnHouseReloaded());

		load(30, true);
		load(40, false);
		reload(50);
		assertFalse(scanner.isOwnHouseReloaded());

		load(60, true);
		scanner.reset();
		reload(70);
		assertFalse(scanner.isOwnHouseReloaded());

		load(80, true);
		reload(90);
		scanner.reset();
		assertFalse(scanner.isOwnHouseReloaded());
		reload(100);
		assertFalse(scanner.isOwnHouseReloaded());
	}

	@Test
	public void visitedHouseIsStillVisitedAfterReloadingIt()
	{
		load(10, false);
		reload(20);
		assertTrue(scanner.isOwnerKnown());
		assertNotNull(scanner.pollVisited(22));
		assertNull(scanner.poll(22));
	}

	@Test
	public void sceneWithoutExitPortalIsNotAVisitedHouse()
	{
		scanner.sceneLoading(10);
		scanner.objectAdded(ObjectID.POH_PORTAL_TEAK_WEISS, 10);
		scanner.sceneLoaded(false);
		assertNull(scanner.pollVisited(20));
	}

	@Test
	public void ignoresOtherHouseStraightAfterOwn()
	{
		load(10, true, ObjectID.POH_PORTAL_TEAK_LUMBRIDGE);
		assertNotNull(scanner.poll(12));
		load(20, false, ObjectID.POH_PORTAL_TEAK_FALADOR);
		assertNull(scanner.poll(30));
	}

	@Test
	public void ignoresOtherHouseWhenLeavingOwnBeforeItSettles()
	{
		load(10, true, ObjectID.POH_PORTAL_TEAK_LUMBRIDGE);
		load(11, false, ObjectID.POH_PORTAL_TEAK_FALADOR);
		assertNull(scanner.poll(30));
	}

	@Test
	public void ignoresSecondLoadInTheSameTick()
	{
		load(10, true);
		load(10, false, ObjectID.POH_PORTAL_TEAK_FALADOR);
		assertNull(scanner.poll(20));
	}

	@Test
	public void ignoresKeyFromAnEarlierTick()
	{
		scanner.houseKeyChanged(++key, 5);
		load(10, false, ObjectID.POH_PORTAL_TEAK_FALADOR);
		assertNull(scanner.poll(20));
	}

	/** After a lost connection the game clears the key and sends it again, before the next tick. */
	private void reconnect(int tick)
	{
		scanner.houseKeyChanged(0, tick);
		scanner.houseKeyChanged(key, tick);
	}

	@Test
	public void ignoresOtherHouseReloadedAsTheConnectionReturns()
	{
		load(10, true);
		load(20, false, ObjectID.POH_PORTAL_TEAK_FALADOR);
		reconnect(30);
		load(30, false, ObjectID.POH_PORTAL_TEAK_FALADOR);
		assertFalse(scanner.isOwnHouse());
		assertNull(scanner.poll(40));

		load(50, true, ObjectID.POH_PORTAL_TEAK_LUMBRIDGE);
		assertEquals(Collections.singletonList("LUMBRIDGE"), scan(52, "teleports", "portals"));
	}

	@Test
	public void remembersTheKeyWhenTurnedOffAndOn()
	{
		load(10, true);
		load(20, false, ObjectID.POH_PORTAL_TEAK_FALADOR);
		scanner.reset();
		reconnect(30);
		load(30, false, ObjectID.POH_PORTAL_TEAK_FALADOR);
		assertFalse(scanner.isOwnHouse());
		assertNull(scanner.poll(40));
	}

	@Test
	public void knowsTheKeyFromBeforeItWasTurnedOn()
	{
		scanner.houseKeyHeld(key);
		load(20, false, ObjectID.POH_PORTAL_TEAK_FALADOR);
		reconnect(30);
		load(30, false, ObjectID.POH_PORTAL_TEAK_FALADOR);
		assertFalse(scanner.isOwnHouse());
		assertNull(scanner.poll(40));
	}

	@Test
	public void waitsForSceneToSettleThenReportsOnce()
	{
		load(10, true);
		assertNull(scanner.poll(11));
		assertNotNull(scanner.poll(12));
		assertNull(scanner.poll(13));
	}

	@Test
	public void rescansWhenFurnitureChanges()
	{
		load(10, true, ObjectID.POH_PORTAL_TEAK_LUMBRIDGE);
		scanner.poll(12);
		scanner.objectRemoved(ObjectID.POH_PORTAL_TEAK_LUMBRIDGE, 20);
		scanner.objectAdded(ObjectID.POH_PORTAL_TEAK_WEISS, 20);
		assertEquals(Collections.singletonList("WEISS"), scan(22, "teleports", "portals"));
	}

	@Test
	public void keepsPortalWhileAnotherCopyRemains()
	{
		load(10, true, ObjectID.POH_PORTAL_TEAK_WEISS, ObjectID.POH_PORTAL_TEAK_WEISS);
		scanner.objectRemoved(ObjectID.POH_PORTAL_TEAK_WEISS, 11);
		assertEquals(Collections.singletonList("WEISS"), scan(13, "teleports", "portals"));
	}

	@Test
	public void combinedTreeCountsAsBoth()
	{
		load(10, true, ObjectID.POH_SPIRIT_RING);
		Map<String, Object> teleports = scanner.poll(12).get("teleports");
		assertEquals(true, teleports.get("spiritTree"));
		assertEquals(true, teleports.get("fairyRing"));
	}

	@Test
	public void ignoresOwnKeyWithoutHouse()
	{
		scanner.houseKeyChanged(++key, 10);
		scanner.sceneLoading(10);
		scanner.objectAdded(ObjectID.POH_PORTAL_TEAK_WEISS, 10);
		scanner.sceneLoaded(false);
		assertNull(scanner.poll(20));
	}

	@Test
	public void resetForgetsHouse()
	{
		load(10, true);
		scanner.reset();
		assertNull(scanner.poll(20));
	}

	@Test
	public void findsMountedItemsPoolAndAltars()
	{
		load(10, true, ObjectID.POH_AMULET_DIGSITE, ObjectID.POH_MOUNTED_MYTHICALCAPE,
			ObjectID.POH_POOL_REGENERATION, ObjectID.POH_ALTAR_OCCULT, ObjectID.POH_TORCH_7_LIT);
		Map<String, Map<String, Object>> house = scanner.poll(12);
		assertEquals(Collections.singletonList("DIGSITE_PENDANT"), house.get("teleports").get("mountedItems"));
		assertEquals(Collections.singletonList("MYTHICAL_CAPE"), house.get("teleports").get("mountedCapes"));
		assertEquals("ORNATE_REJUVENATION_POOL", house.get("utilities").get("pool"));
		assertEquals("NONE", house.get("utilities").get("chapelAltar"));
		assertEquals("MARBLE_INCENSE_BURNERS", house.get("utilities").get("altarBurners"));
		assertEquals("OCCULT_ALTAR", house.get("utilities").get("spellbookAltar"));
	}

	@Test
	public void lightingBurnersIsNotAChange()
	{
		load(10, true, ObjectID.POH_TORCH_7);
		Object before = scanner.poll(12);
		scanner.objectRemoved(ObjectID.POH_TORCH_7, 20);
		scanner.objectAdded(ObjectID.POH_TORCH_7_LIT, 20);
		assertEquals(before, scanner.poll(22));
	}

	@Test
	public void reportsBestAltarAndListsDuplicateItemOnce()
	{
		load(10, true, ObjectID.POH_ALTAR_GUTHIX_7, ObjectID.POH_ALTAR_SARADOMIN_2,
			ObjectID.POH_TROPHY_MYTHICAL_CAPE, ObjectID.POH_MOUNTED_MYTHICALCAPE);
		Map<String, Map<String, Object>> house = scanner.poll(12);
		assertEquals("GILDED_ALTAR", house.get("utilities").get("chapelAltar"));
		assertEquals(Collections.singletonList("MYTHICAL_CAPE"), house.get("teleports").get("mountedCapes"));
	}

	@Test
	public void findsSkillingAndStorage()
	{
		load(10, true, ObjectID.POH_STOVE_7_KETTLE, ObjectID.POH_LARDER_2, ObjectID.POH_LECTERN_6,
			ObjectID.POH_LECTERN_8, ObjectID.POH_TOOLS1, ObjectID.POH_TOOLS3, ObjectID.POH_CLOCKMAKING_3,
			ObjectID.POH_COS_ROOM_MAGIC_WARDROBE_OPEN_MARBLE);
		Map<String, Map<String, Object>> house = scanner.poll(12);
		Map<String, Object> skilling = house.get("skilling");
		assertEquals("FANCY_RANGE", skilling.get("stove"));
		assertEquals("OAK_LARDER", skilling.get("larder"));
		assertEquals(Arrays.asList("MAHOGANY_EAGLE_LECTERN", "MARBLE_LECTERN"), skilling.get("lecterns"));
		assertEquals(Arrays.asList("TOOL_STORE_1", "TOOL_STORE_3"), skilling.get("toolStores"));
		assertEquals("CRAFTING_TABLE_3", skilling.get("craftingTable"));
		assertEquals("NONE", skilling.get("telescope"));
		assertEquals("MARBLE_MAGIC_WARDROBE", house.get("storage").get("magicWardrobe"));
		assertEquals("NONE", house.get("storage").get("petHouse"));
	}

	@Test
	public void findsPortalNexusTier()
	{
		load(10, true, ObjectID.POH_NEXUS_PORTAL_2);
		assertEquals("GILDED_PORTAL_NEXUS", scan(12, "teleports", "portalNexus"));
	}

	@Test
	public void recognisesEventDecorations()
	{
		load(10, true, ObjectID.POH_PORTAL_LEAGUE_5_WEISS, ObjectID.POH_NEXUS_PORTAL_LEAGUE_5,
			ObjectID.LEAGUE_5_POH_SPIRIT_TREE);
		Map<String, Object> teleports = scanner.poll(12).get("teleports");
		assertEquals(Collections.singletonList("WEISS"), teleports.get("portals"));
		assertEquals("CRYSTALLINE_PORTAL_NEXUS", teleports.get("portalNexus"));
		assertEquals(true, teleports.get("spiritTree"));
		assertEquals(false, teleports.get("fairyRing"));
	}

	@Test
	public void noObjectIdIsUsedTwice()
	{
		Set<Integer> seen = new HashSet<>();
		for (HouseFurniture furniture : HouseFurniture.values())
		{
			for (int id : furniture.getObjectIds())
			{
				assertTrue(furniture + " " + id, seen.add(id));
				assertNull(HousePortal.fromObjectId(id));
			}
		}
	}

	@Test
	public void acceptsTheAnnihilationExitPortal()
	{
		HouseScanner scanner = new HouseScanner();
		scanner.sceneLoading(1);
		scanner.objectAdded(ObjectID.POH_EXIT_PORTAL_WILDERNESS, 1);
		scanner.sceneLoaded(false);
		assertTrue(scanner.isInOtherHouse());

		scanner.houseKeyChanged(++key, 5);
		scanner.sceneLoading(5);
		scanner.objectAdded(ObjectID.POH_EXIT_PORTAL_WILDERNESS, 5);
		scanner.sceneLoaded(false);
		assertNotNull(scanner.poll(9));
	}
}
