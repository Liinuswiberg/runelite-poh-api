package com.pohapi;

import com.google.gson.Gson;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import net.runelite.api.gameval.ObjectID;
import net.runelite.client.events.PluginMessage;
import org.junit.Test;

public class HouseMessagesTest
{
	private static final HouseData HOUSE = house();

	private static HouseData house()
	{
		HouseScanner scanner = new HouseScanner();
		scanner.houseKeyChanged(1);
		scanner.sceneLoading(1);
		scanner.sceneLoaded(false);
		for (int id : new int[]{ObjectID.POH_EXIT_PORTAL, ObjectID.POH_PORTAL_TEAK_LUMBRIDGE,
			ObjectID.POH_PORTAL_TEAK_WEISS, ObjectID.POH_JEWELLERY_BOX_3, ObjectID.POH_AMULET_DIGSITE,
			ObjectID.POH_SPIRIT_TREE, ObjectID.POH_POOL_REGENERATION, ObjectID.POH_ALTAR_OCCULT,
			ObjectID.POH_LECTERN_6})
		{
			scanner.objectAdded(id, 1);
		}
		return new HouseData("RELLEKKA", scanner.poll(5), Collections.emptyMap());
	}

	@Test
	public void repliesWithTeleportsAndRequestId()
	{
		PluginMessage reply = HouseMessages.reply(
			new PluginMessage("poh-api", "get-teleports", Collections.singletonMap("requestId", "abc")), HOUSE);
		assertEquals("poh-api", reply.getNamespace());
		assertEquals("teleports", reply.getName());
		assertEquals(1, reply.getData().get("version"));
		assertEquals(true, reply.getData().get("available"));
		assertEquals("abc", reply.getData().get("requestId"));
		assertFalse(reply.getData().containsKey("houseLocation"));
		Map<?, ?> teleports = (Map<?, ?>) reply.getData().get("teleports");
		assertEquals(Arrays.asList("LUMBRIDGE", "WEISS"), teleports.get("portals"));
		assertEquals("NONE", teleports.get("portalNexus"));
		assertEquals("ORNATE_JEWELLERY_BOX", teleports.get("jewelleryBox"));
		assertEquals(true, teleports.get("spiritTree"));
		assertEquals(false, teleports.get("obelisk"));
	}

	@Test
	public void repliesWithLocation()
	{
		PluginMessage reply = HouseMessages.reply(new PluginMessage("poh-api", "get-house-location"), HOUSE);
		assertEquals("house-location", reply.getName());
		assertEquals("RELLEKKA", reply.getData().get("houseLocation"));
		assertFalse(reply.getData().containsKey("requestId"));
	}

	@Test
	public void saysWhenNothingIsKnown()
	{
		PluginMessage reply = HouseMessages.reply(new PluginMessage("poh-api", "get-teleports"), new HouseData());
		assertEquals(false, reply.getData().get("available"));
		assertFalse(reply.getData().containsKey("teleports"));
	}

	@Test
	public void ignoresOtherMessagesAndItsOwn()
	{
		assertNull(HouseMessages.reply(new PluginMessage("other", "get-teleports"), HOUSE));
		assertNull(HouseMessages.reply(new PluginMessage("poh-api", "unknown"), HOUSE));
		assertNull(HouseMessages.reply(new PluginMessage("poh-api", "teleports"), HOUSE));
		assertNull(HouseMessages.reply(HouseMessages.updated(HOUSE, Collections.singletonList("teleports")), HOUSE));
	}

	@Test
	public void savedDataSurvivesRoundTrip()
	{
		Gson gson = new Gson();
		assertEquals(HOUSE, HouseStore.parse(gson, gson.toJson(HOUSE)));
	}

	@Test
	public void missingOrBrokenSavedDataIsEmpty()
	{
		Gson gson = new Gson();
		assertEquals(new HouseData(), HouseStore.parse(gson, null));
		assertEquals(new HouseData(), HouseStore.parse(gson, "{not json"));
		assertEquals(new HouseData(), HouseStore.parse(gson, "{\"categories\":null}"));
	}

	@Test
	public void repliesWithUtilities()
	{
		PluginMessage reply = HouseMessages.reply(new PluginMessage("poh-api", "get-utilities"), HOUSE);
		assertEquals("utilities", reply.getName());
		assertFalse(reply.getData().containsKey("teleports"));
		Map<?, ?> utilities = (Map<?, ?>) reply.getData().get("utilities");
		assertEquals("ORNATE_REJUVENATION_POOL", utilities.get("pool"));
		assertEquals("NONE", utilities.get("chapelAltar"));
		assertEquals("OCCULT_ALTAR", utilities.get("spellbookAltar"));
	}

	@Test
	public void repliesWithEverything()
	{
		PluginMessage reply = HouseMessages.reply(new PluginMessage("poh-api", "get-all"), HOUSE);
		assertEquals("all-data", reply.getName());
		assertEquals(true, reply.getData().get("available"));
		assertEquals("RELLEKKA", reply.getData().get("houseLocation"));
		assertEquals(Collections.singletonList("DIGSITE_PENDANT"),
			((Map<?, ?>) reply.getData().get("teleports")).get("mountedItems"));
		assertEquals("OCCULT_ALTAR", ((Map<?, ?>) reply.getData().get("utilities")).get("spellbookAltar"));

		PluginMessage empty = HouseMessages.reply(new PluginMessage("poh-api", "get-all"), new HouseData());
		assertEquals(false, empty.getData().get("available"));
	}

	@Test
	public void repliesToEveryCategory()
	{
		for (String category : Arrays.asList("teleports", "utilities", "skilling", "storage"))
		{
			PluginMessage reply = HouseMessages.reply(new PluginMessage("poh-api", "get-" + category), HOUSE);
			assertEquals(category, reply.getName());
			assertEquals(HOUSE.getCategories().get(category), reply.getData().get(category));
			assertEquals(3, reply.getData().size());
		}
	}

	@Test(expected = UnsupportedOperationException.class)
	public void payloadCannotBeModified()
	{
		PluginMessage reply = HouseMessages.reply(new PluginMessage("poh-api", "get-all"), HOUSE);
		((Map<?, ?>) reply.getData().get("teleports")).clear();
	}

	@Test
	public void knowsWhenAVisitIsNeeded()
	{
		assertFalse(new HouseData().isFullyScanned());

		HouseData house = house();
		assertTrue(house.isFullyScanned());
		house.getCategories().get("skilling").remove("larder");
		assertFalse(house.isFullyScanned());

		house = house();
		house.getCategories().remove("storage");
		assertFalse(house.isFullyScanned());
	}

	@Test
	public void savesDistancesAndReadsOlderData()
	{
		Gson gson = new Gson();
		HouseData house = new HouseData();
		house.setPortalDistances(Collections.singletonMap(29228, 7));
		assertEquals(house, HouseStore.parse(gson, gson.toJson(house)));
		assertTrue(HouseStore.parse(gson, "{\"houseLocation\":\"RELLEKKA\",\"categories\":{}}").getPortalDistances().isEmpty());
		assertTrue(HouseStore.parse(gson, "{\"portalDistances\":null}").getPortalDistances().isEmpty());
	}
}
