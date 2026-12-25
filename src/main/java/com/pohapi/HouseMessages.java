package com.pohapi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.runelite.client.events.PluginMessage;

/**
 * Builds the messages described in API.md. Payloads only hold standard Java types,
 * because other plugins cannot see this plugin's classes.
 */
final class HouseMessages
{
	static final String NAMESPACE = "poh-api";
	static final int VERSION = 1;
	static final String HOUSE_LOCATION = "house-location";

	private HouseMessages()
	{
	}

	/**
	 * Returns the reply to a request, or null if the message is not a request this plugin answers.
	 */
	static PluginMessage reply(PluginMessage request, HouseData house)
	{
		if (!NAMESPACE.equals(request.getNamespace()))
		{
			return null;
		}

		Map<String, Object> data = new HashMap<>();
		String name = null;
		if ("get-all".equals(request.getName()))
		{
			name = "all-data";
			putAll(data, house);
		}
		else if (("get-" + HOUSE_LOCATION).equals(request.getName()))
		{
			name = HOUSE_LOCATION;
			putLocation(data, house);
		}
		for (HouseCategory category : HouseCategory.values())
		{
			if (("get-" + category.getKey()).equals(request.getName()))
			{
				name = category.getKey();
				putCategory(data, house.getCategories(), category);
			}
		}
		if (name == null)
		{
			return null;
		}

		data.put("available", !data.isEmpty());
		Object requestId = request.getData().get("requestId");
		if (requestId != null)
		{
			data.put("requestId", requestId);
		}
		return message(name, data);
	}

	static PluginMessage updated(HouseData house, List<String> changedCategories)
	{
		Map<String, Object> data = new HashMap<>();
		data.put("changedCategories", copy(changedCategories));
		putAll(data, house);
		return message("poh-data-updated", data);
	}

	/**
	 * Unlike the player's own house, another one is nested, so it cannot be taken for it.
	 * The categories are null if the player is not in another house, and the town if it is not known.
	 */
	static PluginMessage currentHouse(String name, String state, Map<String, Map<String, Object>> categories,
		String town, Object requestId)
	{
		Map<String, Object> data = new HashMap<>();
		data.put("state", state);
		if (categories != null)
		{
			Map<String, Object> house = new HashMap<>();
			for (HouseCategory category : HouseCategory.values())
			{
				putCategory(house, categories, category);
			}
			if (town != null)
			{
				house.put("houseLocation", town);
			}
			data.put("visitedHouse", Collections.unmodifiableMap(house));
		}
		if (requestId != null)
		{
			data.put("requestId", requestId);
		}
		return message(name, data);
	}

	/** The tiles, and what they are measured from, are null if there is no distance. */
	static PluginMessage distance(String target, String destination, String status, Integer tiles, String from,
		Object requestId)
	{
		Map<String, Object> data = status(target, destination, status, requestId);
		if (tiles != null)
		{
			data.put("tiles", tiles);
			data.put("from", from);
		}
		return message("distance", data);
	}

	static PluginMessage guideStatus(String target, String destination, String status, Object requestId)
	{
		return message("guide-status", status(target, destination, status, requestId));
	}

	private static Map<String, Object> status(String target, String destination, String status, Object requestId)
	{
		Map<String, Object> data = new HashMap<>();
		data.put("status", status);
		if (target != null)
		{
			data.put("target", target);
		}
		if (destination != null)
		{
			data.put("destination", destination);
		}
		if (requestId != null)
		{
			data.put("requestId", requestId);
		}
		return data;
	}

	private static PluginMessage message(String name, Map<String, Object> data)
	{
		data.put("version", VERSION);
		return new PluginMessage(NAMESPACE, name, Collections.unmodifiableMap(data));
	}

	private static void putAll(Map<String, Object> data, HouseData house)
	{
		putLocation(data, house);
		for (HouseCategory category : HouseCategory.values())
		{
			putCategory(data, house.getCategories(), category);
		}
	}

	private static void putLocation(Map<String, Object> data, HouseData house)
	{
		if (house.getHouseLocation() != null)
		{
			data.put("houseLocation", house.getHouseLocation());
		}
	}

	private static void putCategory(Map<String, Object> data, Map<String, Map<String, Object>> categories,
		HouseCategory category)
	{
		Map<String, Object> values = categories.get(category.getKey());
		if (values == null)
		{
			return;
		}
		Map<String, Object> copy = new HashMap<>();
		values.forEach((key, value) -> copy.put(key, value instanceof List ? copy((List<?>) value) : value));
		data.put(category.getKey(), Collections.unmodifiableMap(copy));
	}

	private static List<Object> copy(List<?> list)
	{
		return Collections.unmodifiableList(new ArrayList<>(list));
	}
}
