package com.pohapi;

import java.util.HashMap;
import java.util.Map;
import net.runelite.api.gameval.ObjectID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class GuideTargetTest
{
	private final Map<Integer, Integer> varbits = new HashMap<>();
	private final Map<Integer, Integer> varps = new HashMap<>();

	private String key(HousePortal portal, String destination)
	{
		return PortalNexus.key(id -> varbits.getOrDefault(id, 0), id -> varps.getOrDefault(id, 0),
			portal.nexusValue(destination));
	}

	@Test
	public void jewelleryKeysMatchTheGame()
	{
		assertEquals("1", JewelleryDestination.EMIRS_ARENA.getKey());
		assertEquals("9", JewelleryDestination.WINTERTODT_CAMP.getKey());
		assertEquals("A", JewelleryDestination.WARRIORS_GUILD.getKey());
		assertEquals("J", JewelleryDestination.FARMING_GUILD.getKey());
		assertEquals("K", JewelleryDestination.MISCELLANIA.getKey());
		assertEquals("L", JewelleryDestination.GRAND_EXCHANGE.getKey());
		assertEquals("R", JewelleryDestination.AL_KHARID.getKey());
	}

	@Test
	public void nexusKeysFollowTheSlots()
	{
		varbits.put(VarbitID.POH_NEXUS_TELE_1, 25);
		varbits.put(VarbitID.POH_NEXUS_TELE_3, 1);
		varbits.put(VarbitID.POH_NEXUS_TELE_4, 41);
		varbits.put(VarbitID.POH_NEXUS_TELE_5, 29);
		assertEquals("1", key(HousePortal.FENKENSTRAINS_CASTLE, null));
		assertEquals("2", key(HousePortal.VARROCK, null));
		assertNull(key(HousePortal.VARROCK, "GRAND_EXCHANGE"));
		assertEquals("4", key(HousePortal.BARROWS, null));
		assertNull(key(HousePortal.WEISS, null));

		varbits.put(VarbitID.VARROCK_MEDIUM_REWARD, 1);
		assertEquals("2", key(HousePortal.VARROCK, "VARROCK"));
		assertEquals("3", key(HousePortal.VARROCK, "GRAND_EXCHANGE"));
		assertEquals("5", key(HousePortal.BARROWS, null));

		varps.put(VarPlayerID.SAILING_INTRO_PRIMARY, 50);
		assertEquals("5", key(HousePortal.BOAT, "LAST_BOAT"));
		assertEquals("6", key(HousePortal.BARROWS, null));
	}

	@Test
	public void rowsPastTheLastKeyHaveNone()
	{
		assertEquals("Z", MenuKeys.forRow(35));
		assertNull(MenuKeys.forRow(36));
	}

	@Test
	public void checksDestinations()
	{
		assertNotNull(GuideTarget.of("VARROCK", "GRAND_EXCHANGE"));
		assertNotNull(GuideTarget.of("YANILLE", "WATCHTOWER"));
		assertNotNull(GuideTarget.of("BARROWS", null));
		assertNull(GuideTarget.of("BARROWS", "GRAND_EXCHANGE"));
		assertNull(GuideTarget.of("OBELISK", "GRAND_EXCHANGE"));
		assertNotNull(GuideTarget.of("SPIRIT_TREE", null));
		assertNull(GuideTarget.of("SPIRIT_TREE", "YOUR_HOUSE"));
		assertNotNull(GuideTarget.of("FAIRY_RING", "CKS"));
		assertNull(GuideTarget.of("FAIRY_RING", "GRAND_EXCHANGE"));
		assertNull(GuideTarget.of("FAIRY_RING", "ABC"));
		assertNull(GuideTarget.of("FAIRY_RING", "cks"));
		assertNotNull(GuideTarget.of("ORNATE_JEWELLERY_BOX", "GRAND_EXCHANGE"));
		assertNull(GuideTarget.of("BASIC_JEWELLERY_BOX", "GRAND_EXCHANGE"));
		assertNull(GuideTarget.of("JEWELLERY_BOX", "VARROCK"));
		assertTrue(GuideTarget.isKnown("JEWELLERY_BOX"));
		assertFalse(GuideTarget.isKnown("GRAND_EXCHANGE"));
	}

	@Test
	public void anyJewelleryBoxMustHaveTheTeleport()
	{
		GuideTarget exchange = GuideTarget.of("JEWELLERY_BOX", "GRAND_EXCHANGE");
		assertTrue(exchange.isObject(ObjectID.POH_JEWELLERY_BOX_3));
		assertFalse(exchange.isObject(ObjectID.POH_JEWELLERY_BOX_2));
		assertFalse(exchange.isObject(ObjectID.POH_PORTAL_TEAK_VARROCK));
		assertTrue(GuideTarget.of("JEWELLERY_BOX", null).isObject(ObjectID.POH_JEWELLERY_BOX_1));
		assertEquals("L: Grand Exchange", exchange.label(null, ObjectID.POH_JEWELLERY_BOX_3, true, null));
		assertNull(GuideTarget.of("WEISS", null).label(null, ObjectID.POH_PORTAL_TEAK_WEISS, true, null));

		HouseData house = new HouseData();
		house.getCategories().put("teleports", new HashMap<>(Map.of("jewelleryBox", "FANCY_JEWELLERY_BOX")));
		assertFalse(exchange.mayBeBuilt(house));
		assertTrue(GuideTarget.of("JEWELLERY_BOX", "FARMING_GUILD").mayBeBuilt(house));
	}

	@Test
	public void leavesOutOnlyNexusKeysInAVisitedHouse()
	{
		FakeClient game = new FakeClient();
		game.varbits.put(VarbitID.POH_NEXUS_TELE_1, 29);
		GuideTarget barrows = GuideTarget.of("BARROWS", null);
		assertEquals("1: Barrows", barrows.label(game.client, ObjectID.POH_NEXUS_PORTAL_2, true, null));
		assertEquals("Barrows", barrows.label(game.client, ObjectID.POH_NEXUS_PORTAL_2, false, null));
		assertEquals("L: Grand Exchange",
			GuideTarget.of("JEWELLERY_BOX", "GRAND_EXCHANGE").label(null, ObjectID.POH_JEWELLERY_BOX_3, false, null));
	}

	@Test
	public void onlyATextWithAMenuKeyTakesAGivenKey()
	{
		FakeClient game = new FakeClient();
		game.varbits.put(VarbitID.POH_NEXUS_TELE_1, 29);
		assertEquals("Tree > Q: Grand Exchange",
			GuideTarget.of("SPIRIT_TREE", "GRAND_EXCHANGE").label(null, ObjectID.POH_SPIRIT_RING, true, "Q"));
		GuideTarget fossilIsland = GuideTarget.of("DIGSITE_PENDANT", "FOSSIL_ISLAND");
		assertEquals("Teleport menu > Q: Fossil Island",
			fossilIsland.label(null, ObjectID.POH_AMULET_DIGSITE, true, "Q"));
		assertEquals("Fossil Island", fossilIsland.label(null, ObjectID.POH_AMULET_DIG_FOSSIL, true, "Q"));
		assertEquals("CKS", GuideTarget.of("FAIRY_RING", "CKS").label(null, ObjectID.POH_FAIRY_RING, true, "Q"));
		assertEquals("Edgeville",
			GuideTarget.of("AMULET_OF_GLORY", "EDGEVILLE").label(null, ObjectID.POH_TROPHY_AMULETOFGLORY_4, true, "Q"));

		GuideTarget barrows = GuideTarget.of("BARROWS", "BARROWS");
		assertEquals("Barrows", barrows.label(game.client, ObjectID.POH_PORTAL_TEAK_BARROWS, true, "Q"));
		assertEquals("Q: Barrows", barrows.label(game.client, ObjectID.POH_NEXUS_PORTAL_2, true, "Q"));
		assertEquals("Q: Barrows", barrows.label(game.client, ObjectID.POH_NEXUS_PORTAL_2, false, "Q"));
		assertEquals("Barrows", barrows.label(game.client, ObjectID.POH_NEXUS_PORTAL_2, true, ""));
		assertEquals("Barrows", barrows.label(game.client, ObjectID.POH_NEXUS_PORTAL_2, false, ""));
	}

	@Test
	public void combinedTreeAndRingShowsWhatWasAskedFor()
	{
		GuideTarget tree = GuideTarget.of("SPIRIT_TREE", "GRAND_EXCHANGE");
		GuideTarget ring = GuideTarget.of("FAIRY_RING", "CKS");
		assertTrue(tree.isObject(ObjectID.POH_SPIRIT_RING));
		assertTrue(ring.isObject(ObjectID.POH_SPIRIT_RING));
		assertFalse(ring.isObject(ObjectID.POH_SPIRIT_TREE));
		assertEquals("Tree > 4: Grand Exchange", tree.label(null, ObjectID.POH_SPIRIT_RING, true, null));
		assertEquals("Ring-configure > CKS", ring.label(null, ObjectID.POH_SPIRIT_RING, true, null));
		assertEquals("4: Grand Exchange", tree.label(null, ObjectID.POH_SPIRIT_TREE, true, null));
		assertEquals("CKS", ring.label(null, ObjectID.POH_FAIRY_RING, true, null));
		assertNull(GuideTarget.of("FAIRY_RING", null).label(null, ObjectID.POH_SPIRIT_RING, true, null));
	}

	@Test
	public void mountedItemsShowHowToTeleport()
	{
		GuideTarget fossilIsland = GuideTarget.of("DIGSITE_PENDANT", "FOSSIL_ISLAND");
		assertEquals("Teleport menu > 2: Fossil Island",
			fossilIsland.label(null, ObjectID.POH_AMULET_DIGSITE, true, null));
		assertEquals("Teleport menu > 2: Fossil Island",
			fossilIsland.label(null, ObjectID.POH_AMULET_DIG_DIGSITE, true, null));
		assertEquals("Fossil Island", fossilIsland.label(null, ObjectID.POH_AMULET_DIG_FOSSIL, true, null));
		assertEquals("Teleport menu > 5: Xeric's Honour",
			GuideTarget.of("XERICS_TALISMAN", "XERICS_HONOUR").label(null, ObjectID.POH_AMULET_XERIC, true, null));

		GuideTarget glory = GuideTarget.of("AMULET_OF_GLORY", "EDGEVILLE");
		assertEquals("Edgeville", glory.label(null, ObjectID.POH_TROPHY_AMULETOFGLORY_4, true, null));
		assertNull(glory.getMenu());
		assertNull(GuideTarget.of("AMULET_OF_GLORY", "GRAND_EXCHANGE"));
		assertNull(GuideTarget.of("DIGSITE_PENDANT", "EDGEVILLE"));
		assertNull(GuideTarget.of("MYTHICAL_CAPE", "EDGEVILLE"));
		assertNull(GuideTarget.of("DIGSITE_PENDANT", null).label(null, ObjectID.POH_AMULET_DIGSITE, true, null));
	}

	@Test
	public void readsMenuRows()
	{
		assertEquals("Grand Exchange", TeleportMenu.withoutKey("<col=ccccff>L:</col> Grand Exchange"));
		assertEquals("Varrock", TeleportMenu.withoutKey("<col=ffffff>1</col> :  Varrock"));
		assertEquals("Fortis Colosseum", TeleportMenu.withoutKey("<col=ccccff>4:</col> <str>Fortis Colosseum</str>"));
		assertEquals("Varrock", TeleportMenu.withoutKey("Varrock"));
		assertEquals("Laguna Aurorae",
			TeleportMenu.withoutKey("<col=735a28>E</col>: <col=5f5f5f>Laguna Aurorae</col>"));
		assertEquals("AIQ", TeleportMenu.code("<col=ff981f>A I Q</col>"));
	}
}
