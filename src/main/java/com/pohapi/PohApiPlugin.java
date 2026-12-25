package com.pohapi;

import com.google.inject.Provides;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.TileObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.DecorativeObjectDespawned;
import net.runelite.api.events.DecorativeObjectSpawned;
import net.runelite.api.events.GameObjectDespawned;
import net.runelite.api.events.GameObjectSpawned;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.NpcChanged;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.events.WallObjectDespawned;
import net.runelite.api.events.WallObjectSpawned;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatColorType;
import net.runelite.client.chat.ChatMessageBuilder;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;

@Slf4j
@PluginDescriptor(
	name = "POH API",
	description = "Detects your player-owned house layout and shares it with other plugins",
	tags = {"poh", "house", "api", "teleport", "portal", "nexus", "pool", "altar"}
)
public class PohApiPlugin extends Plugin
{
	/** Leaves time to scan the house first, for players who log in inside it. */
	private static final int REMINDER_TICKS = 10;

	/**
	 * Tiles from a town's house portal within which the player is taken to have entered a house through it,
	 * or through the advertisement board beside it. Group ironmen can also teleport to a house from anywhere.
	 */
	private static final int PORTAL_RANGE = 10;

	@Inject
	private Client client;

	@Inject
	private ChatMessageManager chatMessageManager;

	@Inject
	private PohApiConfig config;

	@Inject
	private EventBus eventBus;

	@Inject
	private HouseStore store;

	@Inject
	private ClientThread clientThread;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private HouseScanner scanner;

	@Inject
	private HouseGuide guide;

	@Inject
	private CurrentHouse currentHouse;

	@Inject
	private HouseGuideOverlay guideOverlay;

	@Inject
	private TeleportMenuOverlay menuOverlay;

	private boolean checkLocation;
	private boolean checkNexus;
	private int ticksSinceLogin;
	/** The town's house portal in this scene, or null. */
	private TileObject townPortal;
	/** The town of that portal if the player was near it at the last game tick, or null. */
	private HouseLocation nearbyTown;
	/** South-west corner of the scene the player was last logged in to, if it is an instance, or null. */
	private WorldPoint instanceBase;

	@Override
	protected void startUp()
	{
		scanner.reset();
		checkLocation = true;
		checkNexus = true;
		ticksSinceLogin = 0;
		overlayManager.add(guideOverlay);
		overlayManager.add(menuOverlay);
		clientThread.invoke(() ->
		{
			instanceBase = client.getGameState() == GameState.LOGGED_IN ? currentInstanceBase() : null;
		});
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(guideOverlay);
		overlayManager.remove(menuOverlay);
		scanner.reset();
		clientThread.invoke(() ->
		{
			townPortal = null;
			nearbyTown = null;
			send(currentHouse.lost());
			guide.stop("cleared");
			guide.sceneLoading();
			menuOverlay.findRow();
		});
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		GameState state = event.getGameState();
		if (state == GameState.LOADING)
		{
			scanner.sceneLoading(client.getTickCount());
			guide.sceneLoading();
			send(currentHouse.left(nearbyTown));
			townPortal = null;
			nearbyTown = null;
		}
		else if (state == GameState.LOGGED_IN)
		{
			// Not at LOADING, when the client may still have the base of the old scene
			WorldPoint base = currentInstanceBase();
			if (scanner.isLoading())
			{
				sceneLoaded(base);
			}
			instanceBase = base;
		}
		else if (state == GameState.LOGIN_SCREEN || state == GameState.HOPPING)
		{
			scanner.reset();
			townPortal = null;
			nearbyTown = null;
			instanceBase = null;
			send(currentHouse.left(null));
			checkLocation = true;
			checkNexus = true;
			if (state == GameState.LOGIN_SCREEN)
			{
				guide.stop("cleared");
				ticksSinceLogin = 0;
			}
		}
	}

	private void sceneLoaded(WorldPoint base)
	{
		scanner.sceneLoaded(base != null && base.equals(instanceBase));
		if (base != null)
		{
			log.debug("Instance at {}, was at {}: own house {}, owner known {}",
				base, instanceBase, scanner.isOwnHouse(), scanner.isOwnerKnown());
		}
		if (!scanner.isOwnerKnown())
		{
			send(currentHouse.lost());
		}
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged event)
	{
		if (event.getVarbitId() == VarbitID.POH_HOUSE_KEY)
		{
			scanner.houseKeyChanged(client.getTickCount());
		}
		else if (event.getVarbitId() == VarbitID.POH_HOUSE_LOCATION)
		{
			checkLocation = true;
		}
		else if (PortalNexus.isSlot(event.getVarbitId()))
		{
			checkNexus = true;
		}
	}

	@Subscribe
	public void onGameObjectSpawned(GameObjectSpawned event)
	{
		objectAdded(event.getGameObject());
	}

	@Subscribe
	public void onGameObjectDespawned(GameObjectDespawned event)
	{
		objectRemoved(event.getGameObject());
	}

	@Subscribe
	public void onDecorativeObjectSpawned(DecorativeObjectSpawned event)
	{
		objectAdded(event.getDecorativeObject());
	}

	@Subscribe
	public void onDecorativeObjectDespawned(DecorativeObjectDespawned event)
	{
		objectRemoved(event.getDecorativeObject());
	}

	@Subscribe
	public void onNpcSpawned(NpcSpawned event)
	{
		scanner.npcAdded(event.getNpc().getId(), client.getTickCount());
		guide.npcAdded(event.getNpc());
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned event)
	{
		guide.npcRemoved(event.getNpc());
	}

	@Subscribe
	public void onNpcChanged(NpcChanged event)
	{
		scanner.npcAdded(event.getNpc().getId(), client.getTickCount());
		guide.npcAdded(event.getNpc());
	}

	@Subscribe
	public void onWallObjectSpawned(WallObjectSpawned event)
	{
		if (event.getWallObject().getWorldView().isTopLevel())
		{
			guide.objectAdded(event.getWallObject());
		}
	}

	@Subscribe
	public void onWallObjectDespawned(WallObjectDespawned event)
	{
		guide.objectRemoved(event.getWallObject());
	}

	@Subscribe
	public void onWidgetLoaded(WidgetLoaded event)
	{
		if (TeleportMenu.isMenu(event.getGroupId()))
		{
			// The game adds the rows after this event
			clientThread.invokeLater(menuOverlay::findRow);
			clientThread.invokeLater(this::readVisitedNexus);
		}
	}

	@Subscribe
	public void onWidgetClosed(WidgetClosed event)
	{
		if (TeleportMenu.isMenu(event.getGroupId()))
		{
			clientThread.invokeLater(menuOverlay::findRow);
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		// Not once the next scene is loading, as the player may have moved already
		nearbyTown = townNearPlayer();

		if (checkLocation)
		{
			checkLocation = false;
			updateLocation();
		}

		Map<String, Map<String, Object>> scanned = scanner.poll(client.getTickCount());
		if (scanned != null)
		{
			updateHouse(scanned);
			// After the house is saved, so that it can be asked for
			send(currentHouse.own());
		}

		// Before the scan, so that there is one update with both
		readVisitedNexus();
		Map<String, Map<String, Object>> visited = scanner.pollVisited(client.getTickCount());
		if (visited != null)
		{
			send(currentHouse.visited(visited));
		}

		if (checkNexus)
		{
			checkNexus = false;
			updateNexus();
		}

		guide.tick();
		menuOverlay.findRow();

		if (ticksSinceLogin < REMINDER_TICKS && ++ticksSinceLogin == REMINDER_TICKS)
		{
			remindToVisit();
		}
	}

	@Subscribe
	public void onPluginMessage(PluginMessage message)
	{
		if (!HouseMessages.NAMESPACE.equals(message.getNamespace()))
		{
			return;
		}
		if ("get-current-house".equals(message.getName()))
		{
			eventBus.post(currentHouse.reply(message.getData().get("requestId")));
			return;
		}
		PluginMessage reply = HouseMessages.reply(message, store.load());
		if (reply != null)
		{
			eventBus.post(reply);
			return;
		}
		// Other plugins may send messages from any thread
		clientThread.invoke(() -> guide.handle(message));
	}

	private void objectAdded(TileObject object)
	{
		if (object.getWorldView().isTopLevel())
		{
			if (HouseLocation.fromPortal(object.getId()) != null)
			{
				townPortal = object;
			}
			scanner.objectAdded(object.getId(), client.getTickCount());
			guide.objectAdded(object);
		}
	}

	private void objectRemoved(TileObject object)
	{
		if (object.getWorldView().isTopLevel())
		{
			scanner.objectRemoved(object.getId(), client.getTickCount());
			guide.objectRemoved(object);
		}
	}

	private void remindToVisit()
	{
		// The location is 0 for players without a house
		if (!config.visitReminder() || client.getVarbitValue(VarbitID.POH_HOUSE_LOCATION) == 0
			|| store.load().isFullyScanned())
		{
			return;
		}
		chatMessageManager.queue(QueuedMessage.builder()
			.type(ChatMessageType.CONSOLE)
			.runeLiteFormattedMessage(new ChatMessageBuilder()
				.append(ChatColorType.HIGHLIGHT)
				.append("POH API: visit your house once so other plugins can use its layout.")
				.build())
			.build());
	}

	private void updateLocation()
	{
		// Always the player's own house location, even while visiting someone else
		int value = client.getVarbitValue(VarbitID.POH_HOUSE_LOCATION);
		HouseLocation location = HouseLocation.fromVarbit(value);
		if (location == null)
		{
			log.debug("No known house location for value {}", value);
			return;
		}
		HouseData house = store.load();
		if (!location.name().equals(house.getHouseLocation()))
		{
			house.setHouseLocation(location.name());
			publish(house, Collections.singletonList(HouseMessages.HOUSE_LOCATION));
		}
	}

	private void updateHouse(Map<String, Map<String, Object>> scanned)
	{
		log.debug("Scanned own house: {}", scanned);
		putNexusDestinations(scanned.get(HouseCategory.TELEPORTS.getKey()));
		HouseData house = store.load();
		List<String> changed = new ArrayList<>();
		scanned.forEach((category, values) ->
		{
			if (!values.equals(house.getCategories().put(category, values)))
			{
				changed.add(category);
			}
		});
		Map<Integer, Integer> distances = guide.measureFromPortal();
		boolean moved = distances != null && !distances.equals(house.getPortalDistances());
		if (moved)
		{
			log.debug("Tiles from the exit portal: {}", distances);
			house.setPortalDistances(distances);
		}
		if (!changed.isEmpty())
		{
			publish(house, changed);
		}
		else if (moved)
		{
			store.save(house);
		}
	}

	private void updateNexus()
	{
		// In case the slots hold the owner's destinations there
		if (scanner.isInUnprovenHouse())
		{
			return;
		}
		HouseData house = store.load();
		Map<String, Object> teleports = house.getCategories().get(HouseCategory.TELEPORTS.getKey());
		if (teleports != null && putNexusDestinations(teleports))
		{
			publish(house, Collections.singletonList(HouseCategory.TELEPORTS.getKey()));
		}
	}

	/** The nexus slots are not known to hold the owner's destinations, but the menu lists them. */
	private void readVisitedNexus()
	{
		if (!scanner.isInOtherHouse())
		{
			return;
		}
		Set<String> rows = TeleportMenu.NEXUS.rowTexts(client);
		if (!rows.isEmpty())
		{
			send(currentHouse.nexusListed(PortalNexus.listed(rows, value -> PortalNexus.menuText(client, value))));
		}
	}

	/** Returns the south-west corner of the scene if it is an instance, as houses are, or null. */
	private WorldPoint currentInstanceBase()
	{
		WorldView worldView = client.getTopLevelWorldView();
		return worldView == null || !worldView.isInstance() ? null
			: new WorldPoint(worldView.getBaseX(), worldView.getBaseY(), 0);
	}

	/** Returns the town of the house portal the player is near, or null. */
	private HouseLocation townNearPlayer()
	{
		Player player = client.getLocalPlayer();
		if (townPortal == null || player == null
			|| townPortal.getWorldLocation().distanceTo(player.getWorldLocation()) > PORTAL_RANGE)
		{
			return null;
		}
		return HouseLocation.fromPortal(townPortal.getId());
	}

	private void send(PluginMessage message)
	{
		if (message != null)
		{
			eventBus.post(message);
		}
	}

	private boolean putNexusDestinations(Map<String, Object> teleports)
	{
		// The slots may keep their values after the nexus is removed
		boolean built = !"NONE".equals(teleports.get(HouseFurniture.Type.PORTAL_NEXUS.getKey()));
		List<String> destinations = built
			? PortalNexus.destinations(client::getVarbitValue) : Collections.emptyList();
		return !destinations.equals(teleports.put(PortalNexus.DESTINATIONS_KEY, destinations));
	}

	private void publish(HouseData house, List<String> changedCategories)
	{
		store.save(house);
		log.debug("House data updated: {}", changedCategories);
		eventBus.post(HouseMessages.updated(house, changedCategories));
	}

	@Provides
	PohApiConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(PohApiConfig.class);
	}
}
