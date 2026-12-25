package com.pohapi;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.stream.Collectors;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import net.runelite.api.gameval.ObjectID;
import net.runelite.client.events.PluginMessage;
import org.junit.Test;

public class CurrentHouseTest
{
	private final HouseScanner scanner = new HouseScanner();
	private final CurrentHouse house = new CurrentHouse();

	private void enter(int tick, int... objects)
	{
		scanner.sceneLoading(tick);
		scanner.sceneLoaded(false);
		scanner.objectAdded(ObjectID.POH_EXIT_PORTAL, tick);
		for (int id : objects)
		{
			scanner.objectAdded(id, tick);
		}
	}

	private PluginMessage scan(int tick)
	{
		return house.visited(scanner.pollVisited(tick));
	}

	private static Map<?, ?> visitedHouse(PluginMessage message)
	{
		return (Map<?, ?>) message.getData().get("visitedHouse");
	}

	private static Map<?, ?> category(PluginMessage message, String category)
	{
		return (Map<?, ?>) visitedHouse(message).get(category);
	}

	private String state()
	{
		return (String) house.reply(null).getData().get("state");
	}

	@Test
	public void reportsWhatIsBuiltApartFromOwnData()
	{
		enter(10, ObjectID.POH_PORTAL_TEAK_WEISS, ObjectID.POH_JEWELLERY_BOX_3, ObjectID.POH_SPIRIT_RING,
			ObjectID.POH_WILDERNESS_OBELISK, ObjectID.POH_POOL_REGENERATION);
		PluginMessage update = scan(12);

		assertEquals("poh-api", update.getNamespace());
		assertEquals("current-house-updated", update.getName());
		assertEquals(1, update.getData().get("version"));
		assertEquals("OTHER", update.getData().get("state"));
		// Nothing where consumers look for the player's own house
		assertEquals(Arrays.asList("state", "version", "visitedHouse"),
			update.getData().keySet().stream().sorted().collect(Collectors.toList()));
		Map<?, ?> teleports = category(update, "teleports");
		assertEquals(Collections.singletonList("WEISS"), teleports.get("portals"));
		assertEquals("ORNATE_JEWELLERY_BOX", teleports.get("jewelleryBox"));
		assertEquals(true, teleports.get("fairyRing"));
		assertEquals(true, teleports.get("spiritTree"));
		assertEquals(true, teleports.get("obelisk"));
		assertEquals("ORNATE_REJUVENATION_POOL", category(update, "utilities").get("pool"));
	}

	@Test
	public void cannotTellBeforeASceneHasLoaded()
	{
		PluginMessage reply = house.reply("abc");
		assertEquals("current-house", reply.getName());
		assertEquals("UNKNOWN", reply.getData().get("state"));
		assertEquals("abc", reply.getData().get("requestId"));
		assertFalse(reply.getData().containsKey("visitedHouse"));
	}

	@Test
	public void saysOnEveryLoadAndWhenTheHouseIsLeft()
	{
		assertEquals("NONE", house.left(null).getData().get("state"));
		assertNull(house.left(null));

		PluginMessage own = house.own();
		assertEquals("OWN", own.getData().get("state"));
		assertFalse(own.getData().containsKey("visitedHouse"));
		assertNull(house.own());

		assertEquals("NONE", house.left(null).getData().get("state"));
		enter(10);
		assertEquals("OTHER", scan(12).getData().get("state"));
		PluginMessage left = house.left(null);
		assertEquals("NONE", left.getData().get("state"));
		assertFalse(left.getData().containsKey("visitedHouse"));
		assertNull(house.nexusListed(Collections.singletonList("BARROWS")));

		assertEquals("UNKNOWN", house.lost().getData().get("state"));
		assertEquals("UNKNOWN", state());
	}

	@Test
	public void repliesWithTheCurrentVisit()
	{
		enter(10, ObjectID.POH_PORTAL_TEAK_WEISS);
		scan(12);
		PluginMessage reply = house.reply(null);
		assertEquals("OTHER", reply.getData().get("state"));
		assertEquals(Collections.singletonList("WEISS"), category(reply, "teleports").get("portals"));
		assertFalse(reply.getData().containsKey("requestId"));
	}

	@Test
	public void givesTheTownThePlayerEnteredFrom()
	{
		house.left(HouseLocation.fromPortal(ObjectID.POH_KOUREND_PORTAL));
		enter(10);
		assertEquals("HOSIDIUS", visitedHouse(scan(12)).get("houseLocation"));
		// A later change in the house keeps it
		scanner.objectAdded(ObjectID.POH_FAIRY_RING, 20);
		assertEquals("HOSIDIUS", visitedHouse(scan(22)).get("houseLocation"));

		house.left(null);
		enter(30);
		assertFalse(visitedHouse(scan(32)).containsKey("houseLocation"));
	}

	@Test
	public void forgetsTheTownWhenNoLongerFollowingThePlayer()
	{
		house.left(HouseLocation.HOSIDIUS);
		house.lost();
		enter(10);
		assertFalse(visitedHouse(scan(12)).containsKey("houseLocation"));
	}

	@Test
	public void nexusDestinationsAreUnknownUntilItsMenuIsRead()
	{
		enter(10, ObjectID.POH_NEXUS_PORTAL_2);
		PluginMessage scanned = scan(12);
		assertEquals(false, category(scanned, "teleports").get("portalNexusDestinationsKnown"));
		assertFalse(category(scanned, "teleports").containsKey("portalNexusDestinations"));
		assertNull(house.nexusDestinations());
		assertNull(house.nexusListed(Collections.emptyList()));

		PluginMessage update = house.nexusListed(Collections.singletonList("BARROWS"));
		assertEquals(true, category(update, "teleports").get("portalNexusDestinationsKnown"));
		assertEquals(Collections.singletonList("BARROWS"),
			category(update, "teleports").get("portalNexusDestinations"));
		assertNull(house.nexusListed(Collections.singletonList("BARROWS")));

		// A later change in the house keeps them
		scanner.objectAdded(ObjectID.POH_FAIRY_RING, 20);
		assertEquals(Collections.singletonList("BARROWS"),
			category(scan(22), "teleports").get("portalNexusDestinations"));
	}

	@Test
	public void remembersNexusDestinationsReadBeforeTheScan()
	{
		enter(10, ObjectID.POH_NEXUS_PORTAL_2);
		assertNull(house.nexusListed(Collections.singletonList("BARROWS")));
		PluginMessage scanned = scan(12);
		assertEquals(true, category(scanned, "teleports").get("portalNexusDestinationsKnown"));
		assertEquals(Collections.singletonList("BARROWS"),
			category(scanned, "teleports").get("portalNexusDestinations"));

		house.left(null);
		enter(20, ObjectID.POH_NEXUS_PORTAL_2);
		house.nexusListed(Collections.singletonList("BARROWS"));
		house.lost();
		assertEquals(false, category(scan(22), "teleports").get("portalNexusDestinationsKnown"));
	}

	@Test
	public void forgetsNexusDestinationsInTheNextHouse()
	{
		enter(10, ObjectID.POH_NEXUS_PORTAL_2);
		scan(12);
		house.nexusListed(Collections.singletonList("BARROWS"));
		house.left(null);

		enter(20, ObjectID.POH_NEXUS_PORTAL_2);
		assertEquals(false, category(scan(22), "teleports").get("portalNexusDestinationsKnown"));
	}

	@Test
	public void houseWithoutNexusHasNoDestinations()
	{
		enter(10);
		PluginMessage scanned = scan(12);
		assertEquals(true, category(scanned, "teleports").get("portalNexusDestinationsKnown"));
		assertEquals(Collections.emptyList(), category(scanned, "teleports").get("portalNexusDestinations"));

		// One that appears afterwards is not known
		scanner.objectAdded(ObjectID.POH_NEXUS_PORTAL_1, 20);
		assertEquals(false, category(scan(22), "teleports").get("portalNexusDestinationsKnown"));
	}

	@Test
	public void onlyAnUnreadNexusLeavesATeleportOpen()
	{
		assertFalse(house.mayBeInNexus("BARROWS"));
		enter(10, ObjectID.POH_NEXUS_PORTAL_2);
		scan(12);
		assertTrue(house.mayBeInNexus("BARROWS"));
		// Not something a nexus has
		assertFalse(house.mayBeInNexus("FAIRY_RING"));

		house.nexusListed(Collections.singletonList("WEISS"));
		assertFalse(house.mayBeInNexus("BARROWS"));

		house.left(null);
		enter(20);
		scan(22);
		assertFalse(house.mayBeInNexus("BARROWS"));
	}

	@Test
	public void saysWhenTheVisitedHouseHasFullyLoaded()
	{
		enter(10);
		assertFalse(scanner.isOtherHouseSettled());
		scan(12);
		assertTrue(scanner.isOtherHouseSettled());
		assertFalse(scanner.isSettled());
		scanner.objectAdded(ObjectID.POH_FAIRY_RING, 20);
		assertFalse(scanner.isOtherHouseSettled());

		// Own houses are not other houses
		scanner.houseKeyChanged(30);
		enter(30);
		scanner.poll(32);
		assertFalse(scanner.isOtherHouseSettled());
	}

	@Test
	public void saysNothingWhenARescanFindsTheSame()
	{
		enter(10, ObjectID.POH_TORCH_7);
		scan(12);
		scanner.objectRemoved(ObjectID.POH_TORCH_7, 20);
		scanner.objectAdded(ObjectID.POH_TORCH_7_LIT, 20);
		assertNull(scan(22));
	}

	@Test(expected = UnsupportedOperationException.class)
	public void payloadCannotBeModified()
	{
		enter(10);
		category(scan(12), "teleports").clear();
	}

	@Test
	public void eachTownHasItsOwnPortal()
	{
		assertEquals(HouseLocation.RIMMINGTON, HouseLocation.fromPortal(15478));
		assertEquals(HouseLocation.ALDARIN, HouseLocation.fromPortal(55353));
		assertNull(HouseLocation.fromPortal(ObjectID.POH_EXIT_PORTAL));
	}
}
