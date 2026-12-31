package com.pohapi;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;
import javax.inject.Singleton;
import lombok.Getter;
import net.runelite.api.gameval.ObjectID;

/**
 * Tracks the objects in the current scene, and whether that scene is the player's own house.
 * <p>
 * The game sends a new POH_HOUSE_KEY in the same tick as, and just before, the player's own house loads.
 * It does not for someone else's house, where the old key simply lingers. So only a key that changed
 * as the scene loaded proves ownership; its value means nothing. A house without that proof is treated as visited.
 * <p>
 * There are two cases in which it cannot tell. When the plugin is turned on, the client only replays the objects that
 * are there. And other plugins reload the scene to apply their settings, without a new key. After the player's own
 * house that proves nothing, and it is not assumed to be the same house, as what is found there would be saved.
 * If that was the same instance, what is found there is still not saved, but it can be pointed at.
 */
@Singleton
class HouseScanner
{
	/** Ticks without object changes before the scene is considered complete. */
	static final int SETTLE_TICKS = 2;

	private static final int NEVER = -1;

	/** Every house has at least one of these. */
	private static final int[] EXIT_PORTALS = {ObjectID.POH_EXIT_PORTAL, ObjectID.POH_EXIT_PORTAL_WILDERNESS};

	private final Map<Integer, Integer> objects = new HashMap<>();
	private int keyChangedTick = NEVER;
	/** The last house key that was not 0. Kept by reset, or the same key sent again would count as a change. */
	private int lastKey;
	private int lastChangeTick;
	private boolean ownHouse;
	/** False if it cannot tell whose house this is. See the class comment. */
	@Getter
	private boolean ownerKnown;
	/** The player's own house was loaded again as the same instance. It is not scanned, but it can be pointed at. */
	@Getter
	private boolean ownHouseReloaded;
	/** Whether the scene that was replaced last was the player's own house, proven or reloaded. */
	private boolean wasOwnHouse;
	private boolean pending;
	/** True from sceneLoading until sceneLoaded. */
	@Getter
	private boolean loading;

	/** The combat dummy that is an NPC now, or null. It stays built when the player walks away and the NPC despawns. */
	@Getter
	private HouseFurniture attachedDummy;

	void reset()
	{
		objects.clear();
		attachedDummy = null;
		keyChangedTick = NEVER;
		ownHouse = false;
		ownerKnown = false;
		ownHouseReloaded = false;
		wasOwnHouse = false;
		pending = false;
		loading = false;
	}

	/** The key that was there when the plugin was turned on. It proves nothing about the house the player is in. */
	void houseKeyHeld(int key)
	{
		if (key != 0)
		{
			lastKey = key;
		}
	}

	/** After a lost connection the game clears the key and sends the same one again. That is not a change. */
	void houseKeyChanged(int key, int tick)
	{
		if (key != 0 && key != lastKey)
		{
			lastKey = key;
			keyChangedTick = tick;
		}
	}

	/** The scene is being replaced. Until sceneLoaded, the next one may be the same instance again. */
	void sceneLoading(int tick)
	{
		objects.clear();
		attachedDummy = null;
		boolean proven = keyChangedTick == tick;
		wasOwnHouse = ownHouse || ownHouseReloaded;
		ownHouseReloaded = false;
		ownerKnown = proven || ownerKnown && !ownHouse;
		ownHouse = proven;
		keyChangedTick = NEVER;
		loading = true;
		changed(tick);
	}

	/** @param sameInstance the new scene is the instance that was there before, so the player may not have gone anywhere */
	void sceneLoaded(boolean sameInstance)
	{
		loading = false;
		ownHouseReloaded = sameInstance && wasOwnHouse && !ownHouse;
		if (!ownerKnown && !sameInstance)
		{
			ownerKnown = true;
			// Its objects were added while it still could not tell
			pending = true;
		}
	}

	/** Attaching replaces the object, just after the NPC spawns. */
	void npcAdded(int npcId, int tick)
	{
		HouseFurniture dummy = HouseFurniture.fromDummyNpcId(npcId);
		if (dummy != null && dummy != attachedDummy)
		{
			attachedDummy = dummy;
			changed(tick);
		}
	}

	void objectAdded(int id, int tick)
	{
		if (HouseFurniture.isDummyObject(id))
		{
			attachedDummy = null;
		}
		objects.merge(id, 1, Integer::sum);
		changed(tick);
	}

	void objectRemoved(int id, int tick)
	{
		objects.computeIfPresent(id, (k, count) -> count > 1 ? count - 1 : null);
		changed(tick);
	}

	private void changed(int tick)
	{
		pending = ownerKnown;
		lastChangeTick = tick;
	}

	/** True from the moment the player's own house starts loading. */
	boolean isOwnHouse()
	{
		return ownHouse;
	}

	/** True once the objects of the player's own house have stopped changing. */
	boolean isSettled()
	{
		return ownHouse && !pending;
	}

	boolean isInOtherHouse()
	{
		return ownerKnown && isInUnprovenHouse();
	}

	/** True in any house that is not known to be the player's own, also if it cannot tell. */
	boolean isInUnprovenHouse()
	{
		return !ownHouse && has(EXIT_PORTALS);
	}

	/** True once the objects of another house have stopped changing. */
	boolean isOtherHouseSettled()
	{
		return isInOtherHouse() && !pending;
	}

	/**
	 * Returns what is built by category key, once after the player's own house has loaded or changed, otherwise null.
	 */
	Map<String, Map<String, Object>> poll(int tick)
	{
		return ownHouse ? scan(tick) : null;
	}

	/** The same for a house that is not known to be the player's own. Nothing from it may be saved. */
	Map<String, Map<String, Object>> pollVisited(int tick)
	{
		return ownHouse ? null : scan(tick);
	}

	private Map<String, Map<String, Object>> scan(int tick)
	{
		if (!pending || tick - lastChangeTick < SETTLE_TICKS || !has(EXIT_PORTALS))
		{
			return null;
		}
		pending = false;

		TreeSet<HousePortal> portals = new TreeSet<>();
		TreeSet<HouseFurniture> furniture = new TreeSet<>();
		for (int id : objects.keySet())
		{
			HousePortal portal = HousePortal.fromObjectId(id);
			if (portal != null)
			{
				portals.add(portal);
			}
			HouseFurniture item = HouseFurniture.fromObjectId(id);
			if (item != null)
			{
				furniture.add(item);
			}
		}

		if (attachedDummy != null)
		{
			furniture.add(attachedDummy);
		}

		Map<String, Map<String, Object>> categories = new LinkedHashMap<>();
		for (HouseCategory category : HouseCategory.values())
		{
			categories.put(category.getKey(), new LinkedHashMap<>());
		}

		Map<String, Object> teleports = categories.get(HouseCategory.TELEPORTS.getKey());
		teleports.put("portals", portals.stream().map(Enum::name).collect(Collectors.toList()));
		for (HouseTransport transport : HouseTransport.values())
		{
			teleports.put(transport.getKey(), has(transport.getObjectIds()));
		}

		for (HouseFurniture.Type type : HouseFurniture.Type.values())
		{
			List<String> built = furniture.stream()
				.filter(item -> item.getType() == type)
				.map(Enum::name)
				.collect(Collectors.toList());
			Object value = type.isList() ? built : built.isEmpty() ? "NONE" : built.get(built.size() - 1);
			categories.get(type.getCategory().getKey()).put(type.getKey(), value);
		}
		return categories;
	}

	static boolean isExitPortal(int objectId)
	{
		return Arrays.stream(EXIT_PORTALS).anyMatch(id -> id == objectId);
	}

	private boolean has(int... ids)
	{
		return Arrays.stream(ids).anyMatch(objects::containsKey);
	}
}
