package com.pohapi;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.inject.Singleton;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.events.PluginMessage;

/**
 * Whose house the player is in, and what is built there if it is not known to be their own. That is only kept for this
 * visit: it is never saved, or reported as the player's own house. Changes return the update to send, or null if there
 * is none. Only the replies may be asked for from other threads than the client thread.
 */
@Slf4j
@Singleton
class CurrentHouse
{
	/** The names are part of the public API. */
	enum State
	{
		/** Not in a house, or it is still loading. */
		NONE,
		OWN,
		/** In a house that is not known to be the player's own. */
		OTHER,
		/** It cannot tell. The plugin was just turned on or is turned off, or the player's own house was reloaded. */
		UNKNOWN
	}

	@Value
	private static class Snapshot
	{
		private State state;
		/** By category key, or null unless in another house. Never modified once here. */
		private Map<String, Map<String, Object>> categories;
		/** The town of that house, or null if not known. */
		private HouseLocation town;
	}

	private static final String DESTINATIONS_KNOWN_KEY = "portalNexusDestinationsKnown";

	private volatile Snapshot current = new Snapshot(State.UNKNOWN, null, null);
	/** The town the player entered this scene from, or null. */
	private HouseLocation entrance;
	/** The destinations read from the nexus menu during this visit, or null. */
	private List<String> listed;

	/**
	 * The scene is being replaced, or the player logged out or hopped.
	 *
	 * @param townLeft of the house portal the player stood at, or null
	 */
	PluginMessage left(HouseLocation townLeft)
	{
		entrance = townLeft;
		listed = null;
		return replace(new Snapshot(State.NONE, null, null));
	}

	/** It can no longer tell whose house this is, or the plugin stops following the player. */
	PluginMessage lost()
	{
		entrance = null;
		listed = null;
		return replace(new Snapshot(State.UNKNOWN, null, null));
	}

	PluginMessage own()
	{
		return replace(new Snapshot(State.OWN, null, null));
	}

	/** What the scanner found in another house. */
	PluginMessage visited(Map<String, Map<String, Object>> scanned)
	{
		Map<String, Object> teleports = scanned.get(HouseCategory.TELEPORTS.getKey());
		boolean noNexus = "NONE".equals(teleports.get(HouseFurniture.Type.PORTAL_NEXUS.getKey()));
		// Otherwise they stay unknown until the player opens the menu
		List<String> destinations = noNexus ? Collections.emptyList() : listed;
		boolean known = destinations != null;
		if (known)
		{
			teleports.put(PortalNexus.DESTINATIONS_KEY, destinations);
		}
		teleports.put(DESTINATIONS_KNOWN_KEY, known);
		return replace(new Snapshot(State.OTHER, scanned, entrance));
	}

	/** The destinations listed in the nexus menu of another house. */
	PluginMessage nexusListed(List<String> destinations)
	{
		if (destinations.isEmpty())
		{
			return null;
		}
		listed = destinations;
		Snapshot snapshot = current;
		if (snapshot.getCategories() == null)
		{
			// Added once the house has been scanned
			return null;
		}
		Map<String, Object> teleports = new LinkedHashMap<>(snapshot.getCategories().get(HouseCategory.TELEPORTS.getKey()));
		teleports.put(PortalNexus.DESTINATIONS_KEY, destinations);
		teleports.put(DESTINATIONS_KNOWN_KEY, true);
		Map<String, Map<String, Object>> categories = new LinkedHashMap<>(snapshot.getCategories());
		categories.put(HouseCategory.TELEPORTS.getKey(), teleports);
		return replace(new Snapshot(State.OTHER, categories, snapshot.getTown()));
	}

	/** Of the nexus in another house: empty if there is none, and null if not known. */
	@SuppressWarnings("unchecked")
	List<String> nexusDestinations()
	{
		Map<String, Map<String, Object>> categories = current.getCategories();
		return categories == null ? null
			: (List<String>) categories.get(HouseCategory.TELEPORTS.getKey()).get(PortalNexus.DESTINATIONS_KEY);
	}

	/** True if only its unopened menu can tell whether the nexus in another house teleports there. */
	boolean mayBeInNexus(String target)
	{
		return current.getState() == State.OTHER && nexusDestinations() == null && HousePortal.fromName(target) != null;
	}

	PluginMessage reply(Object requestId)
	{
		return message("current-house", current, requestId);
	}

	private PluginMessage replace(Snapshot next)
	{
		if (next.equals(current))
		{
			return null;
		}
		current = next;
		log.debug("Current house: {}", next);
		return message("current-house-updated", next, null);
	}

	private static PluginMessage message(String name, Snapshot snapshot, Object requestId)
	{
		return HouseMessages.currentHouse(name, snapshot.getState().name(), snapshot.getCategories(),
			snapshot.getTown() == null ? null : snapshot.getTown().name(), requestId);
	}
}
