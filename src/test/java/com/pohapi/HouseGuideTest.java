package com.pohapi;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.runelite.api.gameval.ObjectID;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.PluginMessage;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import org.junit.Before;
import org.junit.Test;

public class HouseGuideTest
{
	private static final boolean OWN = true;
	private static final boolean OTHER = false;

	private final FakeClient game = new FakeClient();
	private final EventBus eventBus = new EventBus();
	private final HouseScanner scanner = new HouseScanner();
	private final CurrentHouse currentHouse = new CurrentHouse();
	private final HouseGuide guide = new HouseGuide(game.client, eventBus, new MemoryHouseStore(), scanner,
		new PohApiConfig() {}, currentHouse);

	private final List<Object> statuses = new ArrayList<>();
	private Map<String, Object> distance;
	/** The game sends another one each time that the player's own house loads. */
	private int key;

	@Before
	public void listen()
	{
		eventBus.register(PluginMessage.class, message ->
		{
			if ("guide-status".equals(message.getName()))
			{
				statuses.add(message.getData().get("status"));
			}
			else if ("distance".equals(message.getName()))
			{
				distance = message.getData();
			}
		}, 0);
	}

	private void leave()
	{
		load(OTHER);
	}

	/** Arrives beside the exit portal. The objects are 5 tiles to the east. */
	private void enter(boolean own, int... objects)
	{
		load(own);
		add(ObjectID.POH_EXIT_PORTAL, FakeClient.ARRIVAL);
		for (int id : objects)
		{
			add(id, FakeClient.ARRIVAL + 5);
		}
	}

	private void load(boolean own)
	{
		if (own)
		{
			scanner.houseKeyChanged(++key, game.tick);
		}
		scanner.sceneLoading(game.tick);
		scanner.sceneLoaded(false);
		guide.sceneLoading();
		currentHouse.left(null);
	}

	private void add(int id, int sceneX)
	{
		scanner.objectAdded(id, game.tick);
		guide.objectAdded(game.object(id, sceneX, FakeClient.ARRIVAL));
	}

	private void settle()
	{
		game.tick += HouseScanner.SETTLE_TICKS;
		scanner.poll(game.tick);
		Map<String, Map<String, Object>> visited = scanner.pollVisited(game.tick);
		if (visited != null)
		{
			currentHouse.visited(visited, null);
		}
		guide.tick();
	}

	private void readNexus(String... destinations)
	{
		currentHouse.nexusListed(Arrays.asList(destinations));
		guide.tick();
	}

	private void ask(String name, String target, boolean visited)
	{
		Map<String, Object> data = new HashMap<>();
		data.put("target", target);
		if (visited)
		{
			data.put("visited", true);
		}
		guide.handle(new PluginMessage("poh-api", name, data));
	}

	private Object distanceInVisited(String target)
	{
		ask("get-distance", target, true);
		return distance.get("status");
	}

	/** Asks for the Grand Exchange of a jewellery box, without a key if it is null, and returns the text shown. */
	private String labelWithKey(Object givenKey)
	{
		Map<String, Object> data = new HashMap<>();
		data.put("target", "JEWELLERY_BOX");
		data.put("destination", "GRAND_EXCHANGE");
		if (givenKey != null)
		{
			data.put("key", givenKey);
		}
		guide.handle(new PluginMessage("poh-api", "outline", data));
		return guide.getLabel();
	}

	@Test
	public void aGivenKeyIsShownInsteadOfTheKnownOne()
	{
		enter(OWN, ObjectID.POH_JEWELLERY_BOX_3);
		settle();

		assertEquals("L: Grand Exchange", labelWithKey(null));
		assertEquals("Shift+C: Grand Exchange", labelWithKey("Shift+C"));
		assertEquals("Grand Exchange", labelWithKey(""));
		assertEquals("L: Grand Exchange", labelWithKey(5));
	}

	@Test
	public void visitedRequestWaitsForAVisitedHouse()
	{
		ask("mark", "WEISS", true);
		assertEquals(Collections.singletonList("waiting"), statuses);

		enter(OTHER, ObjectID.POH_PORTAL_TEAK_WEISS);
		settle();
		assertEquals(Arrays.asList("waiting", "shown"), statuses);
		assertEquals(ObjectID.POH_PORTAL_TEAK_WEISS, guide.getArrowObject().getId());
	}

	@Test
	public void visitedRequestEndsWhenGoingStraightToAnotherHouse()
	{
		enter(OTHER, ObjectID.POH_PORTAL_TEAK_WEISS);
		settle();
		ask("mark", "WEISS", true);
		enter(OTHER, ObjectID.POH_PORTAL_TEAK_WEISS);
		settle();
		assertEquals(Arrays.asList("shown", "cleared"), statuses);
		assertNull(guide.getArrowObject());
	}

	@Test
	public void requestThatWasNotShownWaitsForTheNextHouse()
	{
		enter(OTHER, ObjectID.POH_NEXUS_PORTAL_2);
		settle();
		ask("mark", "BARROWS", true);
		enter(OTHER, ObjectID.POH_PORTAL_TEAK_BARROWS);
		settle();
		assertEquals(Arrays.asList("unknown", "shown"), statuses);
	}

	@Test
	public void newRequestInReactionToALeftHouseWaitsForTheNextOne()
	{
		enter(OTHER, ObjectID.POH_PORTAL_TEAK_WEISS);
		settle();
		ask("mark", "WEISS", true);
		eventBus.register(PluginMessage.class, message ->
		{
			if ("cleared".equals(message.getData().get("status")))
			{
				ask("outline", "WEISS", true);
			}
		}, 0);
		load(OTHER);
		assertNull(guide.getOutlineObject());
		add(ObjectID.POH_EXIT_PORTAL, FakeClient.ARRIVAL);
		add(ObjectID.POH_PORTAL_TEAK_WEISS, FakeClient.ARRIVAL + 5);
		settle();
		assertEquals(ObjectID.POH_PORTAL_TEAK_WEISS, guide.getOutlineObject().getId());
	}

	@Test
	public void visitedRequestIsNotShownInThePlayersOwnHouse()
	{
		enter(OWN, ObjectID.POH_PORTAL_TEAK_WEISS);
		settle();
		ask("mark", "WEISS", true);
		settle();
		assertEquals(Collections.singletonList("waiting"), statuses);
		assertNull(guide.getArrowObject());
	}

	@Test
	public void ordinaryRequestIsNotShownInAVisitedHouse()
	{
		enter(OTHER, ObjectID.POH_PORTAL_TEAK_WEISS);
		settle();
		ask("mark", "WEISS", false);
		settle();
		assertEquals(Collections.singletonList("waiting"), statuses);
		assertNull(guide.getArrowObject());

		enter(OWN, ObjectID.POH_PORTAL_TEAK_WEISS);
		settle();
		assertEquals(Arrays.asList("waiting", "shown"), statuses);
	}

	@Test
	public void requestsGoOnAfterReloadingThePlayersOwn()
	{
		enter(OWN, ObjectID.POH_PORTAL_TEAK_WEISS);
		settle();
		ask("mark", "WEISS", false);

		scanner.sceneLoading(game.tick);
		scanner.sceneLoaded(true);
		guide.sceneLoading();
		currentHouse.lost();
		add(ObjectID.POH_EXIT_PORTAL, FakeClient.ARRIVAL);
		add(ObjectID.POH_PORTAL_TEAK_WEISS, FakeClient.ARRIVAL + 5);
		settle();
		assertEquals(Collections.singletonList("shown"), statuses);
		assertEquals(ObjectID.POH_PORTAL_TEAK_WEISS, guide.getArrowObject().getId());

		ask("mark", "WEISS", false);
		ask("mark", "WEISS", true);
		settle();
		assertEquals(Arrays.asList("shown", "cleared", "shown", "cleared", "waiting"), statuses);
		assertEquals("unknown", distanceInVisited("WEISS"));
	}

	@Test
	public void visitedHouseLacksSomethingOnlyOnceItHasLoaded()
	{
		enter(OTHER);
		ask("mark", "WEISS", true);
		assertEquals(Collections.singletonList("waiting"), statuses);
		settle();
		assertEquals(Arrays.asList("waiting", "not-built"), statuses);
	}

	@Test
	public void teleportIsUnknownUntilTheNexusMenuShowsIt()
	{
		enter(OTHER, ObjectID.POH_NEXUS_PORTAL_2);
		settle();
		ask("mark", "BARROWS", true);
		assertEquals(Collections.singletonList("unknown"), statuses);
		readNexus("BARROWS");
		assertEquals(Arrays.asList("unknown", "shown"), statuses);
		assertEquals(ObjectID.POH_NEXUS_PORTAL_2, guide.getArrowObject().getId());
	}

	@Test
	public void teleportIsNotBuiltOnceTheNexusMenuLacksIt()
	{
		enter(OTHER, ObjectID.POH_NEXUS_PORTAL_2);
		settle();
		ask("mark", "BARROWS", true);
		readNexus("WEISS");
		assertEquals(Arrays.asList("unknown", "not-built"), statuses);
	}

	@Test
	public void visitedDistanceIsUnknownUnlessInALoadedVisitedHouse()
	{
		assertEquals("unknown", distanceInVisited("WEISS"));
		enter(OTHER);
		assertEquals("unknown", distanceInVisited("WEISS"));
		settle();
		assertEquals("not-built", distanceInVisited("WEISS"));
		leave();
		settle();
		assertEquals("unknown", distanceInVisited("WEISS"));
		enter(OWN, ObjectID.POH_PORTAL_TEAK_WEISS);
		settle();
		assertEquals("unknown", distanceInVisited("WEISS"));
		assertFalse(distance.containsKey("tiles"));
	}

	@Test
	public void visitedDistanceIsMeasuredFromThePlayer()
	{
		enter(OTHER, ObjectID.POH_PORTAL_TEAK_WEISS);
		settle();
		assertEquals("found", distanceInVisited("WEISS"));
		assertEquals("player", distance.get("from"));
		// 5 tiles away, and the last one is the portal itself
		assertEquals(4, distance.get("tiles"));
	}

	@Test
	public void visitedDistanceToATeleportIsUnknownUntilTheNexusMenuIsRead()
	{
		enter(OTHER, ObjectID.POH_NEXUS_PORTAL_2);
		settle();
		assertEquals("unknown", distanceInVisited("BARROWS"));
		readNexus("BARROWS");
		assertEquals("found", distanceInVisited("BARROWS"));
		assertEquals("not-built", distanceInVisited("WEISS"));
	}
}
