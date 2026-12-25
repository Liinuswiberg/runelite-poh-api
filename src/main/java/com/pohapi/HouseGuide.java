package com.pohapi;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.IntPredicate;
import java.util.stream.Collectors;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.CollisionData;
import net.runelite.api.Constants;
import net.runelite.api.GameObject;
import net.runelite.api.NPC;
import net.runelite.api.TileObject;
import net.runelite.api.WallObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.PluginMessage;

/**
 * Points at something in the player's house when another plugin asks: their own, or if asked for, another one they
 * are in. Only one thing at a time.
 * Must only be used on the client thread.
 */
@Slf4j
@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
class HouseGuide
{
	private static final int WAIT_TICKS = seconds(300);
	private static final int DEFAULT_SHOW_TICKS = seconds(120);
	private static final int MAX_SECONDS = 3600;
	private static final int NEVER = -1;

	private final Client client;
	private final EventBus eventBus;
	private final HouseStore store;
	private final HouseScanner scanner;
	private final PohApiConfig config;
	private final CurrentHouse currentHouse;

	private final Set<TileObject> targets = new HashSet<>();
	private final Set<WallObject> walls = new HashSet<>();
	private final Set<NPC> dummies = new HashSet<>();

	/** The exit portal where the player arrived, or null. */
	private TileObject arrivalPortal;

	private Request request;
	private int requestedTick;
	private int shownTick;
	private String lastStatus;

	/** Object for the overlay to put the arrow on, or null. */
	@Getter
	private TileObject arrowObject;

	/** Object for the overlay to outline, or null. */
	@Getter
	private TileObject outlineObject;

	/** Outlined instead of the object while it is attached and in view, or null. */
	@Getter
	private NPC outlineNpc;

	/** Object for the overlay to put the label on. */
	@Getter
	private TileObject labelObject;

	/** Tells which teleport to choose, or null. */
	@Getter
	private String label;

	/** Tiles for the overlay to draw. */
	@Getter
	private List<LocalPoint> path = Collections.emptyList();

	@RequiredArgsConstructor
	private static class Request
	{
		private final GuideTarget target;
		private final GuideType type;
		private final int showTicks;
		private final Object id;
		/** About another house than the player's own. */
		private final boolean visited;
	}

	/** The nearest object, and the tiles to walk there or null. */
	@RequiredArgsConstructor
	private static class Nearest
	{
		private final TileObject object;
		private final List<Point> tiles;
	}

	/** Handles a {@link GuideType}, clear or distance message, and ignores others. */
	void handle(PluginMessage message)
	{
		Object id = message.getData().get("requestId");
		if ("clear".equals(message.getName()))
		{
			if (request != null && (id == null || id.equals(request.id)))
			{
				stop("cleared");
			}
			return;
		}
		boolean distance = "get-distance".equals(message.getName());
		boolean visited = Boolean.TRUE.equals(message.getData().get("visited"));
		GuideType type = GuideType.fromMessageName(message.getName());
		if (type == null && !distance)
		{
			return;
		}

		String name = text(message.getData().get("target"));
		Object rawDestination = message.getData().get("destination");
		String destination = text(rawDestination);
		GuideTarget target = null;
		String problem = null;
		if (name == null || !GuideTarget.isKnown(name))
		{
			problem = "unknown-target";
		}
		else if (rawDestination != null && destination == null || (target = GuideTarget.of(name, destination)) == null)
		{
			problem = "unknown-destination";
		}
		else if (!distance && !config.showGuides())
		{
			problem = "disabled";
		}
		if (distance)
		{
			replyDistance(name, destination, target, problem, id, visited);
			return;
		}
		if (problem != null)
		{
			eventBus.post(HouseMessages.guideStatus(name, destination, problem, id));
			return;
		}
		stop("cleared");
		request = new Request(target, type, showTicks(message.getData().get("timeoutSeconds")), id, visited);
		requestedTick = client.getTickCount();
		shownTick = NEVER;
		lastStatus = null;
		update();
	}

	/**
	 * Measured from the player at home, and otherwise from the exit portal at the last visit. In another house it is
	 * only measured from the player, as nothing is saved for it. Shows nothing, and leaves the current request alone.
	 */
	private void replyDistance(String name, String destination, GuideTarget target, String problem, Object id,
		boolean visited)
	{
		String status = problem;
		String from = null;
		Integer tiles = null;
		if (status == null)
		{
			List<TileObject> found = isThere(visited) ? findTargets(target, visited) : Collections.emptyList();
			Nearest nearest = found.isEmpty() ? null : nearest(found, true);
			if (nearest != null)
			{
				from = "player";
				tiles = nearest.tiles == null ? -1 : nearest.tiles.size();
			}
			else if (visited)
			{
				boolean cannotTell = !found.isEmpty() || !scanner.isOtherHouseSettled()
					|| currentHouse.mayBeInNexus(target.getName());
				status = cannotTell ? "unknown" : null;
			}
			else if (!found.isEmpty() || !scanner.isSettled())
			{
				Map<Integer, Integer> saved = store.load().getPortalDistances();
				from = "portal";
				tiles = savedDistance(saved, target, nexusHas(target, false));
				status = saved.isEmpty() ? "unknown" : null;
			}
			if (status == null)
			{
				status = tiles == null ? "not-built" : tiles < 0 ? "no-path" : "found";
			}
			if (!"found".equals(status))
			{
				from = null;
				tiles = null;
			}
		}
		log.debug("Distance to {} {}: {} {} from {}", name, destination, status, tiles, from);
		eventBus.post(HouseMessages.distance(name, destination, status, tiles, from, id));
	}

	/** Returns -1 if there is no way to walk there, or null if it is not built. */
	static Integer savedDistance(Map<Integer, Integer> saved, GuideTarget target, boolean nexusHasTarget)
	{
		Integer tiles = nearest(saved, target::isObject);
		return tiles == null && nexusHasTarget ? nearest(saved, HouseTargets::isNexus) : tiles;
	}

	private static Integer nearest(Map<Integer, Integer> saved, IntPredicate objects)
	{
		Integer nearest = null;
		for (Map.Entry<Integer, Integer> entry : saved.entrySet())
		{
			int tiles = entry.getValue();
			if (objects.test(entry.getKey()) && (nearest == null || nearest < 0 || tiles >= 0 && tiles < nearest))
			{
				nearest = tiles;
			}
		}
		return nearest;
	}

	/** Returns the tiles to walk from the exit portal by object ID, or -1 if there is no way. Null if it cannot tell. */
	Map<Integer, Integer> measureFromPortal()
	{
		WorldView worldView = client.getTopLevelWorldView();
		LocalPoint player = LocalPoint.fromWorld(worldView, client.getLocalPlayer().getWorldLocation());
		if (arrivalPortal == null && player != null)
		{
			// There can be more than one. The player has only just arrived, so it is the nearest
			arrivalPortal = targets.stream()
				.filter(object -> HouseScanner.isExitPortal(object.getId()))
				.min(Comparator.comparingInt(portal -> portal.getLocalLocation().distanceTo(player)))
				.orElse(null);
		}
		int[][] flags = arrivalPortal == null ? null : collisionWithoutDoors(worldView, arrivalPortal.getPlane());
		if (flags == null)
		{
			return null;
		}
		// Players arrive just north of it
		Rectangle portal = area(arrivalPortal);
		Map<Integer, Integer> measured = new TreeMap<>();
		int[][] distances = HousePath.distances(flags, new Point(portal.x, portal.y + portal.height));
		for (TileObject object : targets)
		{
			int tiles = object.getPlane() == arrivalPortal.getPlane()
				? HousePath.distance(flags, distances, area(object)) : -1;
			measured.merge(object.getId(), tiles, (a, b) -> a < 0 ? b : b < 0 ? a : Integer.valueOf(Math.min(a, b)));
		}
		return measured;
	}

	private static String text(Object value)
	{
		return value instanceof String ? (String) value : null;
	}

	/** Returns what is shown now, or null. */
	GuideTarget getShownTarget()
	{
		return labelObject == null ? null : request.target;
	}

	void tick()
	{
		if (request != null)
		{
			update();
		}
	}

	void sceneLoading()
	{
		hide();
		targets.clear();
		walls.clear();
		dummies.clear();
		arrivalPortal = null;
		// The next house may be another one. Last, because the other plugin may react with a new request
		if (request != null && request.visited && shownTick != NEVER)
		{
			stop("cleared");
		}
	}

	void npcAdded(NPC npc)
	{
		if (HouseFurniture.fromDummyNpcId(npc.getId()) != null)
		{
			dummies.add(npc);
		}
	}

	void npcRemoved(NPC npc)
	{
		dummies.remove(npc);
		if (npc == outlineNpc)
		{
			outlineNpc = null;
		}
	}

	void objectAdded(TileObject object)
	{
		if (object instanceof WallObject)
		{
			// Only doors in houses matter, and another house is always an instance
			if (scanner.isOwnHouse() || object.getWorldView().isInstance())
			{
				walls.add((WallObject) object);
			}
		}
		else
		{
			if (HouseFurniture.isDummyObject(object.getId()))
			{
				// Replaces the one kept while it was attached
				targets.removeIf(other -> HouseFurniture.isDummyObject(other.getId())
					&& other.getLocalLocation().equals(object.getLocalLocation()));
			}
			if (HouseTargets.isTarget(object.getId()))
			{
				targets.add(object);
			}
		}
	}

	void objectRemoved(TileObject object)
	{
		HouseFurniture attached = scanner.getAttachedDummy();
		if (attached == null || HouseFurniture.fromObjectId(object.getId()) != attached)
		{
			targets.remove(object);
		}
		if (object instanceof WallObject)
		{
			walls.remove(object);
		}
		if (object == arrivalPortal)
		{
			arrivalPortal = null;
		}
	}

	/** Removes everything shown. The status is sent to the plugin that asked for them. */
	void stop(String status)
	{
		if (request == null)
		{
			return;
		}
		hide();
		Request ended = request;
		// First, because the other plugin may react with a new request
		request = null;
		log.debug("Guide to {} {}: {}", ended.target.getName(), ended.target.getDestination(), status);
		eventBus.post(HouseMessages.guideStatus(ended.target.getName(), ended.target.getDestination(), status, ended.id));
	}

	private void update()
	{
		int now = client.getTickCount();
		boolean shown = shownTick != NEVER;
		if (!config.showGuides()
			|| shown && (!isThere(request.visited) || now - shownTick >= request.showTicks)
			|| !shown && now - requestedTick >= WAIT_TICKS)
		{
			stop("cleared");
			return;
		}
		// Shown as soon as it appears, but only missing once the whole house has loaded
		List<TileObject> found = isThere(request.visited)
			? findTargets(request.target, request.visited) : Collections.emptyList();
		if (found.isEmpty())
		{
			reportMissing(shown);
			return;
		}
		if (!shown)
		{
			shownTick = now;
		}
		show(found);
	}

	/** Nothing in the current scene matches the request. */
	private void reportMissing(boolean shown)
	{
		boolean settled = request.visited ? scanner.isOtherHouseSettled() : scanner.isSettled();
		// The saved data only says what is in the player's own house
		boolean ruledOut = !request.visited && !scanner.isOwnHouse() && isRuledOut();
		boolean unread = settled && request.visited && currentHouse.mayBeInNexus(request.target.getName());
		if ((settled || ruledOut) && !unread)
		{
			stop("not-built");
		}
		else if (!shown)
		{
			report(unread ? "unknown" : "waiting");
		}
	}

	/** True if the player is in the house the request is about. */
	private boolean isThere(boolean visited)
	{
		return visited ? scanner.isInOtherHouse() : scanner.isOwnHouse();
	}

	private boolean isRuledOut()
	{
		HouseData house = store.load();
		return house.isFullyScanned() && !request.target.mayBeBuilt(house);
	}

	private List<TileObject> findTargets(GuideTarget target, boolean visited)
	{
		List<TileObject> found = targets.stream()
			.filter(object -> target.isObject(object.getId()))
			.collect(Collectors.toList());
		if (found.isEmpty() && nexusHas(target, visited))
		{
			found = targets.stream()
				.filter(object -> HouseTargets.isNexus(object.getId()))
				.collect(Collectors.toList());
		}
		return found;
	}

	private boolean nexusHas(GuideTarget target, boolean visited)
	{
		List<String> destinations = visited
			? currentHouse.nexusDestinations() : PortalNexus.destinations(client::getVarbitValue);
		return destinations != null && destinations.contains(target.getName());
	}

	/** Returns null if the player's tile is unknown. */
	private Nearest nearest(List<TileObject> found, boolean walk)
	{
		WorldView worldView = client.getTopLevelWorldView();
		LocalPoint player = LocalPoint.fromWorld(worldView, client.getLocalPlayer().getWorldLocation());
		if (player == null)
		{
			return null;
		}
		Point start = new Point(player.getSceneX(), player.getSceneY());

		TileObject nearest = null;
		int nearestDistance = Integer.MAX_VALUE;
		List<Point> tiles = null;
		int[][] flags = walk ? collisionWithoutDoors(worldView, worldView.getPlane()) : null;
		for (TileObject object : found)
		{
			boolean sameFloor = object.getPlane() == worldView.getPlane();
			Rectangle area = area(object);
			List<Point> candidate = flags != null && sameFloor ? HousePath.find(flags, start, area) : null;
			// Prefer what can be walked to, then the same floor
			int distance = candidate != null ? candidate.size()
				: (sameFloor ? 1000 : 2000) + (int) start.distance(area.getCenterX(), area.getCenterY());
			if (distance < nearestDistance)
			{
				nearest = object;
				nearestDistance = distance;
				tiles = candidate;
			}
		}
		return new Nearest(nearest, tiles);
	}

	private void show(List<TileObject> found)
	{
		Nearest result = nearest(found, request.type.isPath());
		if (result == null)
		{
			return;
		}
		WorldView worldView = client.getTopLevelWorldView();
		TileObject nearest = result.object;
		List<Point> tiles = result.tiles;
		arrowObject = request.type.isArrow() ? nearest : null;
		outlineObject = request.type.isOutline() ? nearest : null;
		labelObject = nearest;
		label = request.target.label(client, nearest.getId(), !request.visited);
		outlineNpc = outlineObject == null ? null : dummyAt(area(nearest));
		path = tiles == null ? Collections.emptyList() : tiles.stream()
			.map(tile -> LocalPoint.fromScene(tile.x, tile.y, worldView))
			.collect(Collectors.toList());
		report(request.type.isPath() && tiles == null ? "no-path" : "shown");
	}

	/** Players can open the doors in a house, so a closed one is no obstacle. */
	private int[][] collisionWithoutDoors(WorldView worldView, int plane)
	{
		CollisionData[] maps = worldView.getCollisionMaps();
		if (maps == null || maps[plane] == null)
		{
			return null;
		}
		int[][] flags = Arrays.stream(maps[plane].getFlags()).map(int[]::clone).toArray(int[][]::new);
		for (WallObject wall : walls)
		{
			if (wall.getPlane() == plane
				&& Arrays.asList(client.getObjectDefinition(wall.getId()).getActions()).contains("Open"))
			{
				LocalPoint tile = wall.getLocalLocation();
				HousePath.removeWall(flags, tile.getSceneX(), tile.getSceneY(), wall.getOrientationA());
			}
		}
		return flags;
	}

	private NPC dummyAt(Rectangle area)
	{
		return dummies.stream()
			.filter(npc -> area.contains(npc.getLocalLocation().getSceneX(), npc.getLocalLocation().getSceneY()))
			.findFirst()
			.orElse(null);
	}

	private static Rectangle area(TileObject object)
	{
		if (object instanceof GameObject)
		{
			net.runelite.api.Point min = ((GameObject) object).getSceneMinLocation();
			net.runelite.api.Point max = ((GameObject) object).getSceneMaxLocation();
			return new Rectangle(min.getX(), min.getY(), max.getX() - min.getX() + 1, max.getY() - min.getY() + 1);
		}
		LocalPoint tile = object.getLocalLocation();
		return new Rectangle(tile.getSceneX(), tile.getSceneY(), 1, 1);
	}

	private void hide()
	{
		arrowObject = null;
		outlineObject = null;
		labelObject = null;
		label = null;
		outlineNpc = null;
		path = Collections.emptyList();
	}

	private void report(String status)
	{
		if (!status.equals(lastStatus))
		{
			lastStatus = status;
			log.debug("Guide to {} {}: {}", request.target.getName(), request.target.getDestination(), status);
			eventBus.post(HouseMessages.guideStatus(request.target.getName(), request.target.getDestination(), status,
				request.id));
		}
	}

	private static int showTicks(Object timeoutSeconds)
	{
		if (!(timeoutSeconds instanceof Number) || ((Number) timeoutSeconds).intValue() <= 0)
		{
			return DEFAULT_SHOW_TICKS;
		}
		return seconds(Math.min(((Number) timeoutSeconds).intValue(), MAX_SECONDS));
	}

	private static int seconds(int seconds)
	{
		return (int) Math.ceil(seconds * 1000.0 / Constants.GAME_TICK_LENGTH);
	}
}
