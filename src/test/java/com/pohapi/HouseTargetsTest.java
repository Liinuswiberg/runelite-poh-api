package com.pohapi;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import net.runelite.api.gameval.NpcID;
import net.runelite.api.gameval.ObjectID;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class HouseTargetsTest
{
	@Test
	public void namesAreUnique()
	{
		Set<String> names = new HashSet<>();
		Stream.of(HousePortal.values(), HouseFurniture.values(), HouseTransport.values())
			.flatMap(Arrays::stream)
			.forEach(name -> assertTrue(name.toString(), names.add(name.toString())));
	}

	@Test
	public void findsObjects()
	{
		assertTrue(HouseTargets.objects("BARROWS").test(ObjectID.POH_PORTAL_TEAK_BARROWS));
		assertFalse(HouseTargets.objects("BARROWS").test(ObjectID.POH_PORTAL_TEAK_WEISS));
		assertTrue(HouseTargets.objects("ORNATE_JEWELLERY_BOX").test(ObjectID.POH_JEWELLERY_BOX_3));
		assertTrue(HouseTargets.objects("FAIRY_RING").test(ObjectID.POH_SPIRIT_RING));
		assertTrue(HouseTargets.objects("SPIRIT_TREE").test(ObjectID.POH_SPIRIT_RING));
		assertNull(HouseTargets.objects("NONE"));
		assertTrue(HouseTargets.isNexus(ObjectID.POH_NEXUS_PORTAL_1));
		assertTrue(HouseTargets.isTarget(ObjectID.POH_FAIRY_RING));
		assertTrue(HouseTargets.isTarget(ObjectID.POH_EXIT_PORTAL));
		assertTrue(HouseTargets.objects("EXIT_PORTAL").test(ObjectID.POH_EXIT_PORTAL_WILDERNESS));
		assertTrue(HouseTargets.mayBeBuilt("EXIT_PORTAL", new HouseData()));
	}

	@Test
	public void knowsWhatIsBuilt()
	{
		HouseScanner scanner = new HouseScanner();
		scanner.houseKeyChanged(1);
		scanner.sceneLoading(1);
		scanner.sceneLoaded(false);
		for (int id : new int[]{ObjectID.POH_EXIT_PORTAL, ObjectID.POH_PORTAL_TEAK_WEISS,
			ObjectID.POH_JEWELLERY_BOX_3, ObjectID.POH_FAIRY_RING})
		{
			scanner.objectAdded(id, 1);
		}
		assertFalse(scanner.isSettled());
		HouseData house = new HouseData("RELLEKKA", scanner.poll(5), Collections.emptyMap());
		assertTrue(scanner.isSettled());
		assertTrue(HouseTargets.mayBeBuilt("WEISS", house));
		assertTrue(HouseTargets.mayBeBuilt("ORNATE_JEWELLERY_BOX", house));
		assertTrue(HouseTargets.mayBeBuilt("FAIRY_RING", house));
		// Only the best jewellery box is saved
		assertTrue(HouseTargets.mayBeBuilt("BASIC_JEWELLERY_BOX", house));
		assertFalse(HouseTargets.mayBeBuilt("MARBLE_PORTAL_NEXUS", house));
		assertFalse(HouseTargets.mayBeBuilt("SPIRIT_TREE", house));
		assertFalse(HouseTargets.mayBeBuilt("BARROWS", house));
	}

	@Test
	public void remembersAnAttachedCombatDummy()
	{
		HouseScanner scanner = new HouseScanner();
		scanner.houseKeyChanged(1);
		scanner.sceneLoading(1);
		scanner.sceneLoaded(false);
		scanner.objectAdded(ObjectID.POH_EXIT_PORTAL, 1);
		scanner.objectAdded(ObjectID.POH_COMBAT_DUMMY, 1);
		assertEquals("COMBAT_DUMMY", scanner.poll(5).get("utilities").get("combatDummy"));

		// Attach
		scanner.npcAdded(NpcID.POH_COMBAT_DUMMY_NPC, 10);
		scanner.objectRemoved(ObjectID.POH_COMBAT_DUMMY, 10);
		assertEquals("COMBAT_DUMMY", scanner.poll(15).get("utilities").get("combatDummy"));

		// Detach
		scanner.objectAdded(ObjectID.POH_COMBAT_DUMMY, 20);
		assertNull(scanner.getAttachedDummy());
		assertEquals("COMBAT_DUMMY", scanner.poll(25).get("utilities").get("combatDummy"));

		// Remove
		scanner.objectRemoved(ObjectID.POH_COMBAT_DUMMY, 30);
		scanner.objectAdded(ObjectID.POH_COMBAT_ROOM_6, 30);
		assertEquals("NONE", scanner.poll(35).get("utilities").get("combatDummy"));

		// Remove while attached
		scanner.npcAdded(NpcID.POH_COMBAT_DUMMY_UPGRADED_KQ_NPC, 40);
		assertEquals("ORNATE_KALPHITE_COMBAT_DUMMY", scanner.poll(45).get("utilities").get("combatDummy"));
		scanner.objectAdded(ObjectID.POH_COMBAT_ROOM_6, 50);
		assertEquals("NONE", scanner.poll(55).get("utilities").get("combatDummy"));

		// Leave the house
		scanner.npcAdded(NpcID.POH_COMBAT_DUMMY_NPC, 60);
		scanner.sceneLoading(61);
		scanner.sceneLoaded(false);
		assertNull(scanner.getAttachedDummy());
	}

	@Test
	public void findsMountedCapes()
	{
		HouseScanner scanner = new HouseScanner();
		scanner.houseKeyChanged(1);
		scanner.sceneLoading(1);
		scanner.sceneLoaded(false);
		for (int id : new int[]{ObjectID.POH_EXIT_PORTAL, ObjectID.POH_MOUNTED_CRAFTING_CAPE_TRIM,
			ObjectID.POH_MOUNTED_CRAFTING_CAPE, ObjectID.POH_MOUNTED_MAX_CAPE_ARDY})
		{
			scanner.objectAdded(id, 1);
		}
		assertEquals(Arrays.asList("CRAFTING_CAPE", "ARDOUGNE_MAX_CAPE"),
			scanner.poll(5).get("teleports").get("mountedCapes"));
		assertTrue(HouseTargets.objects("CRAFTING_CAPE").test(ObjectID.POH_MOUNTED_CRAFTING_CAPE_TRIM));
	}

	@Test
	public void recognisesGuideMessages()
	{
		assertEquals(GuideType.PATH_ONLY, GuideType.fromMessageName("path-only"));
		assertFalse(GuideType.PATH_ONLY.isArrow());
		assertTrue(GuideType.PATH_ONLY.isOutline());
		assertNull(GuideType.fromMessageName("guide-status"));
		assertNull(GuideType.fromMessageName("get-all"));
	}

	@Test
	public void guideStatusEchoesTheRequest()
	{
		assertEquals("abc", HouseMessages.guideStatus("WEISS", null, "shown", "abc").getData().get("requestId"));
		assertFalse(HouseMessages.guideStatus(null, null, "unknown-target", null).getData().containsKey("target"));
	}

	@Test
	public void picksTheNearestSavedDistance()
	{
		Map<Integer, Integer> saved = Map.of(ObjectID.POH_PORTAL_TEAK_WEISS, 20, ObjectID.POH_PORTAL_MARBLE_WEISS, 9,
			ObjectID.POH_SPIRIT_RING, -1, ObjectID.POH_FAIRY_RING, 7, ObjectID.POH_NEXUS_PORTAL_3, 12);
		assertEquals(9, distance(saved, "WEISS", false));
		assertEquals(7, distance(saved, "FAIRY_RING", false));
		assertEquals(-1, distance(saved, "SPIRIT_TREE", false));
		assertEquals(12, distance(saved, "BARROWS", true));
		assertNull(HouseGuide.savedDistance(saved, GuideTarget.of("BARROWS", null), false));
	}

	private static int distance(Map<Integer, Integer> saved, String name, boolean nexus)
	{
		return HouseGuide.savedDistance(saved, GuideTarget.of(name, null), nexus);
	}

	@Test
	public void distanceOnlyHasTilesWhenFound()
	{
		assertEquals(Map.of("target", "WEISS", "status", "found", "tiles", 0, "from", "player", "requestId", "abc", "version", 1),
			HouseMessages.distance("WEISS", null, "found", 0, "player", "abc").getData());
		assertFalse(HouseMessages.distance("WEISS", null, "no-path", null, null, null).getData().containsKey("tiles"));
	}
}
