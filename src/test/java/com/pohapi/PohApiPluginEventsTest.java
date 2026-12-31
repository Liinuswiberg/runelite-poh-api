package com.pohapi;

import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.Provides;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.events.GameObjectSpawned;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.gameval.ObjectID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.config.ChatColorConfig;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.ui.overlay.OverlayManager;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import org.junit.Before;
import org.junit.Test;
import static org.mockito.Mockito.mock;

/**
 * Sends the plugin the events of the game, in the order in which the client does.
 */
public class PohApiPluginEventsTest
{
	/** South-west corners of scenes. */
	private static final int TOWN = 3200;
	private static final int HOUSE = 6400;
	private static final int NEXT_HOUSE = 6528;

	private static final String BARROWS_ROW = "<col=ffffff>1</col> : Barrows";

	private final FakeClient game = new FakeClient();
	private final MemoryHouseStore store = new MemoryHouseStore();
	private final EventBus eventBus = new EventBus(e ->
	{
		throw new AssertionError(e);
	});
	private final List<PluginMessage> sent = new ArrayList<>();
	private PohApiPlugin plugin;
	/** Of the last varbit that changed. Another one each time, as a new house key is. */
	private int value;
	/** Whether the client already has the new scene's base when it posts LOADING. Not so for a house from the server. */
	private boolean newBaseAtLoading;

	@Before
	public void createPlugin()
	{
		plugin = Guice.createInjector(new AbstractModule()
		{
			@Override
			protected void configure()
			{
				bind(Client.class).toInstance(game.client);
				bind(EventBus.class).toInstance(eventBus);
				bind(HouseStore.class).toInstance(store);
				bind(PohApiConfig.class).toInstance(new PohApiConfig() {});
				bind(ChatColorConfig.class).toInstance(mock(ChatColorConfig.class));
				bind(OverlayManager.class).toInstance(mock(OverlayManager.class));
			}

			@Provides
			HouseGuideOverlay guideOverlay(HouseGuide guide, PohApiConfig config)
			{
				return new HouseGuideOverlay(game.client, guide, config, null, null);
			}
		}).getInstance(PohApiPlugin.class);
		eventBus.register(PluginMessage.class, sent::add, 0);
	}

	private void turnOn()
	{
		plugin.startUp();
		eventBus.register(plugin);
	}

	private void turnOff()
	{
		eventBus.unregister(plugin);
		plugin.shutDown();
	}

	private void state(GameState state)
	{
		game.state = state;
		GameStateChanged event = new GameStateChanged();
		event.setGameState(state);
		eventBus.post(event);
	}

	/** The client spawns the objects of the new scene before it says that it is logged in again. */
	private void loadScene(Runnable swap)
	{
		state(GameState.LOADING);
		swap.run();
		state(GameState.LOGGED_IN);
	}

	private void load(int baseX, boolean instance)
	{
		load(baseX, instance, () ->
		{
		});
	}

	private void load(int baseX, boolean instance, Runnable spawns)
	{
		if (newBaseAtLoading)
		{
			game.moveTo(baseX, instance);
		}
		loadScene(() ->
		{
			game.moveTo(baseX, instance);
			spawns.run();
		});
	}

	private void varbitChanged(int varbitId)
	{
		VarbitChanged event = new VarbitChanged();
		event.setVarbitId(varbitId);
		event.setValue(++value);
		eventBus.post(event);
	}

	private void spawn(int id, int distance)
	{
		GameObjectSpawned event = new GameObjectSpawned();
		event.setGameObject(game.object(id, FakeClient.ARRIVAL + distance, FakeClient.ARRIVAL));
		eventBus.post(event);
	}

	private void spawnHouse(int... objects)
	{
		spawn(ObjectID.POH_EXIT_PORTAL, 0);
		for (int id : objects)
		{
			spawn(id, 5);
		}
	}

	private void enterOwn(int baseX, int... objects)
	{
		varbitChanged(VarbitID.POH_HOUSE_KEY);
		enterOther(baseX, objects);
	}

	private void enterOther(int baseX, int... objects)
	{
		load(baseX, true, () -> spawnHouse(objects));
	}

	/** Another plugin applies its settings, for which the same house is loaded again. */
	private void reload(int... objects)
	{
		loadScene(() -> spawnHouse(objects));
	}

	private void tick(int ticks)
	{
		for (int i = 0; i < ticks; i++)
		{
			game.tick++;
			eventBus.post(new GameTick());
		}
	}

	private void settle()
	{
		tick(HouseScanner.SETTLE_TICKS);
	}

	private void ask(String name, String target)
	{
		eventBus.post(new PluginMessage("poh-api", name, Map.of("target", target, "visited", true)));
	}

	/** As ask, about the player's own house. */
	private void askAtHome(String name, String target)
	{
		eventBus.post(new PluginMessage("poh-api", name, Map.of("target", target)));
	}

	private List<PluginMessage> sent(String name)
	{
		return sent.stream().filter(message -> name.equals(message.getName())).collect(Collectors.toList());
	}

	/** Of the current house, as they were sent. */
	private List<Object> states()
	{
		return sent("current-house-updated").stream()
			.map(message -> message.getData().get("state"))
			.collect(Collectors.toList());
	}

	private Object currentState()
	{
		eventBus.post(new PluginMessage("poh-api", "get-current-house", Collections.emptyMap()));
		List<PluginMessage> replies = sent("current-house");
		return replies.get(replies.size() - 1).getData().get("state");
	}

	private List<Object> guideStatuses()
	{
		return sent("guide-status").stream()
			.map(message -> message.getData().get("status"))
			.collect(Collectors.toList());
	}

	private Map<?, ?> visitedHouse()
	{
		List<PluginMessage> updates = sent("current-house-updated");
		return (Map<?, ?>) updates.get(updates.size() - 1).getData().get("visitedHouse");
	}

	private Map<?, ?> visitedTeleports()
	{
		return (Map<?, ?>) visitedHouse().get("teleports");
	}

	@Test
	public void savesThePlayersOwnHouseBeforeSayingSo()
	{
		turnOn();
		enterOwn(HOUSE, ObjectID.POH_PORTAL_TEAK_WEISS);
		settle();
		assertEquals(Arrays.asList("current-house-updated", "poh-data-updated", "current-house-updated"),
			sent.stream().map(PluginMessage::getName).collect(Collectors.toList()));
		assertEquals(Arrays.asList("NONE", "OWN"), states());
		assertEquals(Collections.singletonList("WEISS"), store.load().getCategories().get("teleports").get("portals"));
	}

	@Test
	public void neverSavesAVisitedHouse()
	{
		turnOn();
		enterOwn(HOUSE, ObjectID.POH_NEXUS_PORTAL_2, ObjectID.POH_PORTAL_TEAK_WEISS);
		settle();
		String saved = store.load().toString();
		int saves = store.saves;

		enterOther(NEXT_HOUSE, ObjectID.POH_NEXUS_PORTAL_2, ObjectID.POH_PORTAL_TEAK_FALADOR);
		game.varbits.put(VarbitID.POH_NEXUS_TELE_1, 1);
		varbitChanged(VarbitID.POH_NEXUS_TELE_1);
		settle();
		game.openNexus(BARROWS_ROW);
		tick(1);
		spawn(ObjectID.POH_FAIRY_RING, 5);
		settle();
		load(TOWN, false);
		tick(3);

		assertEquals(saves, store.saves);
		assertEquals(saved, store.load().toString());
		assertEquals(1, sent("poh-data-updated").size());
	}

	@Test
	public void readsTheNexusMenuInAVisitedHouse()
	{
		turnOn();
		enterOther(HOUSE, ObjectID.POH_NEXUS_PORTAL_2);
		settle();
		assertEquals(false, visitedTeleports().get("portalNexusDestinationsKnown"));
		game.openNexus(BARROWS_ROW);
		tick(1);
		game.closeNexus();
		tick(1);
		assertEquals(Collections.singletonList("BARROWS"), visitedTeleports().get("portalNexusDestinations"));
		assertEquals(Arrays.asList("NONE", "OTHER", "OTHER"), states());
	}

	@Test
	public void remembersANexusMenuClosedBeforeTheHouseIsScanned()
	{
		turnOn();
		enterOther(HOUSE, ObjectID.POH_NEXUS_PORTAL_2);
		game.openNexus(BARROWS_ROW);
		tick(1);
		game.closeNexus();
		settle();
		assertEquals(Arrays.asList("NONE", "OTHER"), states());
		assertEquals(Collections.singletonList("BARROWS"), visitedTeleports().get("portalNexusDestinations"));
	}

	@Test
	public void sendsOneUpdateIfTheNexusMenuOpensAsTheHouseIsScanned()
	{
		turnOn();
		enterOther(HOUSE, ObjectID.POH_NEXUS_PORTAL_2);
		ask("mark", "BARROWS");
		tick(1);
		game.openNexus(BARROWS_ROW);
		tick(2);
		assertEquals(Arrays.asList("NONE", "OTHER"), states());
		assertEquals(Collections.singletonList("BARROWS"), visitedTeleports().get("portalNexusDestinations"));
		assertEquals(Arrays.asList("waiting", "shown"), guideStatuses());
	}

	@Test
	public void saysOnceThatTheHouseIsLeft()
	{
		turnOn();
		enterOther(HOUSE);
		settle();
		state(GameState.HOPPING);
		load(TOWN, false);
		tick(3);
		state(GameState.LOGIN_SCREEN);
		assertEquals(Arrays.asList("NONE", "OTHER", "NONE"), states());
	}

	@Test
	public void cannotTellWhoseHouseItIsWhenTurnedOnInside()
	{
		game.moveTo(HOUSE, true);
		turnOn();
		// The client replays the objects that are there, but nothing that tells whose house it is
		spawnHouse(ObjectID.POH_PORTAL_TEAK_WEISS);
		ask("mark", "WEISS");
		tick(5);
		assertEquals(Collections.emptyList(), states());
		assertEquals("UNKNOWN", currentState());
		assertEquals(Collections.singletonList("waiting"), guideStatuses());
		assertEquals(0, store.saves);

		enterOther(NEXT_HOUSE, ObjectID.POH_PORTAL_TEAK_WEISS);
		settle();
		assertEquals(Arrays.asList("NONE", "OTHER"), states());
		assertEquals(Arrays.asList("waiting", "shown"), guideStatuses());
	}

	@Test
	public void cannotTellWhoseHouseItIsWhenTurnedOnWhileItLoads()
	{
		game.moveTo(HOUSE, true);
		game.state = GameState.LOADING;
		// It missed the start of the load, so it cannot know whether the house is the player's own
		turnOn();
		spawnHouse(ObjectID.POH_PORTAL_TEAK_WEISS);
		state(GameState.LOGGED_IN);
		settle();
		assertEquals(Collections.emptyList(), states());
		assertEquals("UNKNOWN", currentState());
	}

	@Test
	public void stillCannotTellIfThatHouseIsReloaded()
	{
		game.moveTo(HOUSE, true);
		turnOn();
		spawnHouse();
		tick(1);
		reload();
		tick(5);
		assertEquals(Arrays.asList("NONE", "UNKNOWN"), states());
		assertEquals("UNKNOWN", currentState());
	}

	@Test
	public void cannotTellWhoseHouseItIsWhenThePlayersOwnIsReloaded()
	{
		turnOn();
		enterOwn(HOUSE, ObjectID.POH_PORTAL_TEAK_WEISS);
		settle();
		ask("mark", "WEISS");
		int saves = store.saves;

		reload(ObjectID.POH_PORTAL_TEAK_WEISS, ObjectID.POH_PORTAL_TEAK_FALADOR);
		tick(5);
		assertEquals(Arrays.asList("NONE", "OWN", "NONE", "UNKNOWN"), states());
		assertEquals(saves, store.saves);
		assertEquals(Collections.singletonList("waiting"), guideStatuses());

		load(TOWN, false);
		enterOwn(HOUSE);
		settle();
		assertEquals(Arrays.asList("NONE", "OWN", "NONE", "UNKNOWN", "NONE", "OWN"), states());
	}

	@Test
	public void aGuideGoesOnWhenThePlayersOwnHouseIsReloaded()
	{
		turnOn();
		enterOwn(HOUSE, ObjectID.POH_PORTAL_TEAK_WEISS);
		settle();
		askAtHome("outline", "WEISS");
		int saves = store.saves;

		reload(ObjectID.POH_PORTAL_TEAK_WEISS, ObjectID.POH_PORTAL_TEAK_FALADOR);
		tick(5);
		reload(ObjectID.POH_PORTAL_TEAK_WEISS, ObjectID.POH_PORTAL_TEAK_FALADOR);
		tick(5);
		assertEquals(Collections.singletonList("shown"), guideStatuses());

		// Not there when the house was last scanned
		askAtHome("outline", "FALADOR");
		assertEquals(Arrays.asList("shown", "cleared", "shown"), guideStatuses());
		askAtHome("get-distance", "WEISS");
		assertEquals("found", sent("distance").get(0).getData().get("status"));
		assertEquals("player", sent("distance").get(0).getData().get("from"));
		assertEquals(saves, store.saves);
		assertEquals("UNKNOWN", currentState());

		load(TOWN, false);
		tick(1);
		assertEquals(Arrays.asList("shown", "cleared", "shown", "cleared"), guideStatuses());

		// Someone else's house, on the instance base that the player's own had
		enterOther(HOUSE, ObjectID.POH_PORTAL_TEAK_WEISS);
		settle();
		askAtHome("outline", "WEISS");
		assertEquals(Arrays.asList("shown", "cleared", "shown", "cleared", "waiting"), guideStatuses());
	}

	@Test
	public void aRequestMadeWhileTheHouseReloadsIsShownOnceItHasLoaded()
	{
		turnOn();
		enterOwn(HOUSE, ObjectID.POH_PORTAL_TEAK_WEISS);
		settle();

		loadScene(() ->
		{
			askAtHome("outline", "WEISS");
			spawnHouse(ObjectID.POH_PORTAL_TEAK_WEISS);
		});
		assertEquals(Collections.singletonList("waiting"), guideStatuses());
		tick(1);
		assertEquals(Arrays.asList("waiting", "shown"), guideStatuses());
	}

	@Test
	public void neverCallsThePlayersReloadedHouseVisited()
	{
		reloadAfterBuildingModeThenVisit();
	}

	@Test
	public void neverCallsItVisitedIfTheClientHasTheNewBaseWhenLoading()
	{
		newBaseAtLoading = true;
		reloadAfterBuildingModeThenVisit();
	}

	/** Building mode on and off and two reloads by other plugins at home, then someone else's house. */
	private void reloadAfterBuildingModeThenVisit()
	{
		turnOn();
		enterOwn(HOUSE, ObjectID.POH_PORTAL_TEAK_WEISS);
		settle();
		// Building mode loads the house again, with a new key and here as another instance
		enterOwn(NEXT_HOUSE, ObjectID.POH_PORTAL_TEAK_WEISS);
		settle();
		enterOwn(HOUSE, ObjectID.POH_PORTAL_TEAK_WEISS);
		settle();
		// Reconnecting loads no scene
		state(GameState.CONNECTION_LOST);
		state(GameState.LOGGED_IN);
		assertEquals(Arrays.asList("NONE", "OWN", "NONE", "OWN", "NONE", "OWN"), states());
		int saves = store.saves;

		reload(ObjectID.POH_PORTAL_TEAK_WEISS);
		settle();
		reload(ObjectID.POH_PORTAL_TEAK_WEISS);
		settle();
		assertEquals(Arrays.asList("NONE", "OWN", "NONE", "OWN", "NONE", "OWN", "NONE", "UNKNOWN", "NONE", "UNKNOWN"),
			states());
		assertEquals(saves, store.saves);

		sent.clear();
		load(TOWN, false);
		enterOwn(HOUSE);
		settle();
		enterOther(NEXT_HOUSE);
		settle();
		reload();
		settle();
		assertEquals(Arrays.asList("NONE", "OWN", "NONE", "OTHER", "NONE", "OTHER"), states());
	}

	@Test
	public void newKeyProvesOwnershipInTheSameInstance()
	{
		turnOn();
		enterOwn(HOUSE);
		settle();
		enterOwn(HOUSE);
		settle();
		assertEquals(Arrays.asList("NONE", "OWN", "NONE", "OWN"), states());
	}

	@Test
	public void anotherHouseStraightAfterThePlayersOwnIsVisited()
	{
		turnOn();
		enterOwn(HOUSE);
		settle();
		enterOther(NEXT_HOUSE);
		settle();
		assertEquals(Arrays.asList("NONE", "OWN", "NONE", "OTHER"), states());
	}

	@Test
	public void houseAfterAHopIsNotTheSameInstance()
	{
		turnOn();
		enterOwn(HOUSE);
		settle();
		state(GameState.HOPPING);
		enterOther(HOUSE);
		settle();
		assertEquals(Arrays.asList("NONE", "OWN", "NONE", "OTHER"), states());
	}

	@Test
	public void reloadedVisitedHouseForgetsItsTownAndNexusDestinations()
	{
		turnOn();
		spawn(ObjectID.POH_KOUREND_PORTAL, 1);
		tick(1);
		enterOther(HOUSE, ObjectID.POH_NEXUS_PORTAL_2);
		settle();
		game.openNexus(BARROWS_ROW);
		tick(1);
		game.closeNexus();
		assertEquals("HOSIDIUS", visitedHouse().get("houseLocation"));

		reload(ObjectID.POH_NEXUS_PORTAL_2);
		settle();
		assertEquals(Arrays.asList("NONE", "OTHER", "OTHER", "NONE", "OTHER"), states());
		assertFalse(visitedHouse().containsKey("houseLocation"));
		assertEquals(false, visitedTeleports().get("portalNexusDestinationsKnown"));
	}

	@Test
	public void givesTheTownOfTheHousePortalThePlayerWasNear()
	{
		turnOn();
		spawn(ObjectID.POH_KOUREND_PORTAL, 10);
		tick(1);
		// The player may already be in the next scene when it starts loading
		newBaseAtLoading = true;
		enterOther(HOUSE);
		settle();
		assertEquals("HOSIDIUS", visitedHouse().get("houseLocation"));

		enterOther(NEXT_HOUSE);
		settle();
		assertFalse(visitedHouse().containsKey("houseLocation"));
	}

	@Test
	public void givesNoTownIfTheHousePortalWasFurtherAway()
	{
		turnOn();
		spawn(ObjectID.POH_KOUREND_PORTAL, 10);
		tick(1);
		game.player = game.player.dx(-1);
		tick(1);
		enterOther(HOUSE);
		settle();
		assertFalse(visitedHouse().containsKey("houseLocation"));
	}

	@Test
	public void forgetsTheTownAfterAHop()
	{
		turnOn();
		spawn(ObjectID.POH_KOUREND_PORTAL, 1);
		tick(1);
		state(GameState.HOPPING);
		enterOther(HOUSE);
		settle();
		assertFalse(visitedHouse().containsKey("houseLocation"));
	}

	@Test
	public void doesNotSaveNexusSlotsWhenTurnedOnInAHouse()
	{
		turnOn();
		enterOwn(HOUSE, ObjectID.POH_NEXUS_PORTAL_2);
		settle();
		turnOff();
		int saves = store.saves;

		game.moveTo(NEXT_HOUSE, true);
		game.varbits.put(VarbitID.POH_NEXUS_TELE_1, 1);
		turnOn();
		spawnHouse(ObjectID.POH_NEXUS_PORTAL_2);
		settle();
		assertEquals(saves, store.saves);
	}

	@Test
	public void cannotTellOnceTurnedOff()
	{
		turnOn();
		enterOther(HOUSE);
		settle();
		turnOff();
		assertEquals(Arrays.asList("NONE", "OTHER", "UNKNOWN"), states());
	}
}
