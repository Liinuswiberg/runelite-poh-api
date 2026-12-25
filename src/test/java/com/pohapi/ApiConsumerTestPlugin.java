package com.pohapi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javax.inject.Inject;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.events.CommandExecuted;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Only loaded by the development client, never released. Uses the API as another plugin would, and logs the result.
 * For a complete example, see {@link #pathToGrandExchange()}: it reads what is in the house, chooses a teleport and asks
 * for the path to it.
 */
@PluginDescriptor(name = "POH API test consumer")
public class ApiConsumerTestPlugin extends Plugin
{
	private static final Logger log = LoggerFactory.getLogger(ApiConsumerTestPlugin.class);
	private static final String[] REQUESTS = {
		"get-house-location", "get-teleports", "get-utilities", "get-skilling", "get-storage", "get-all",
		"get-current-house"
	};

	private static final Map<String, String> GUIDES = Map.of(
		"pohmark", "mark", "pohoutline", "outline", "pohpath", "path", "pohpathonly", "path-only");
	private static final int CHAT_LIMIT = 200;

	@Inject
	private Client client;

	@Inject
	private EventBus eventBus;

	@Inject
	private ConfigManager configManager;

	private int ticks;

	/** From the last reply or update, or null if the house is not known. */
	private Map<?, ?> teleports;

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOGIN_SCREEN || event.getGameState() == GameState.HOPPING)
		{
			ticks = 0;
			teleports = null;
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		if (++ticks == 5)
		{
			request();
		}
	}

	/**
	 * In-game commands: ::pohreset forgets the saved house, to test the first visit again.
	 * ::pohmark, ::pohoutline, ::pohpath and ::pohpathonly take NAME [DESTINATION] [seconds]. ::pohclear ends them.
	 * ::pohdistance NAME [DESTINATION] writes the number of tiles to walk in the chat.
	 * Add "visited" to any of these five to ask about someone else's house that the player is in.
	 * ::pohge paths to a teleport to the Grand Exchange.
	 */
	@Subscribe
	public void onCommandExecuted(CommandExecuted event)
	{
		if ("pohreset".equalsIgnoreCase(event.getCommand()))
		{
			configManager.unsetRSProfileConfiguration(PohApiConfig.GROUP, "house");
			log.debug("[consumer] saved house cleared");
		}
		else if ("pohclear".equalsIgnoreCase(event.getCommand()))
		{
			eventBus.post(new PluginMessage("poh-api", "clear"));
		}
		else if ("pohdistance".equalsIgnoreCase(event.getCommand()) && event.getArguments().length > 0)
		{
			Map<String, Object> data = new HashMap<>();
			data.put("requestId", "consumer-distance");
			data.put("target", event.getArguments()[0].toUpperCase());
			for (int i = 1; i < event.getArguments().length; i++)
			{
				putOption(data, event.getArguments()[i]);
			}
			eventBus.post(new PluginMessage("poh-api", "get-distance", data));
		}
		else if ("pohge".equalsIgnoreCase(event.getCommand()))
		{
			pathToGrandExchange();
		}
		else if (GUIDES.containsKey(event.getCommand().toLowerCase()))
		{
			String[] arguments = event.getArguments();
			Map<String, Object> data = new HashMap<>();
			data.put("requestId", "consumer-guide");
			data.put("target", arguments.length > 0 ? arguments[0].toUpperCase() : "");
			for (int i = 1; i < arguments.length; i++)
			{
				if (arguments[i].matches("\\d+"))
				{
					data.put("timeoutSeconds", Integer.parseInt(arguments[i]));
				}
				else
				{
					putOption(data, arguments[i]);
				}
			}
			eventBus.post(new PluginMessage("poh-api", GUIDES.get(event.getCommand().toLowerCase()), data));
		}
	}

	private static void putOption(Map<String, Object> data, String argument)
	{
		if ("visited".equalsIgnoreCase(argument))
		{
			data.put("visited", true);
		}
		else
		{
			data.put("destination", argument.toUpperCase());
		}
	}

	private void pathToGrandExchange()
	{
		if (teleports == null)
		{
			log.debug("[consumer] the house is not known yet");
			return;
		}
		String target;
		if ("ORNATE_JEWELLERY_BOX".equals(teleports.get("jewelleryBox")))
		{
			target = "JEWELLERY_BOX";
		}
		else if (Boolean.TRUE.equals(teleports.get("spiritTree"))
			&& Quest.TREE_GNOME_VILLAGE.getState(client) == QuestState.FINISHED)
		{
			target = "SPIRIT_TREE";
		}
		else if ((contains("portals", "VARROCK") || contains("portalNexusDestinations", "VARROCK"))
			&& client.getVarbitValue(VarbitID.VARROCK_MEDIUM_REWARD) == 1)
		{
			// POH API does not check this, so the plugin that asks has to
			target = "VARROCK";
		}
		else
		{
			log.debug("[consumer] no teleport to the Grand Exchange");
			return;
		}
		eventBus.post(new PluginMessage("poh-api", "path",
			Map.of("target", target, "destination", "GRAND_EXCHANGE", "requestId", "consumer-guide")));
	}

	private boolean contains(String key, String value)
	{
		return teleports.get(key) instanceof List && ((List<?>) teleports.get(key)).contains(value);
	}

	@Subscribe
	public void onPluginMessage(PluginMessage message)
	{
		if (!"poh-api".equals(message.getNamespace()) || message.getName().startsWith("get-")
			|| "clear".equals(message.getName())
			|| GUIDES.containsValue(message.getName()))
		{
			return;
		}
		boolean update = "poh-data-updated".equals(message.getName());
		log.debug("[consumer] {} {} plainTypes={} data={}", update ? "UPDATE" : "REPLY", message.getName(),
			isPlain(message.getData()), message.getData());
		if ("distance".equals(message.getName()))
		{
			Map<String, Object> data = message.getData();
			client.addChatMessage(ChatMessageType.GAMEMESSAGE, "",
				data.get("target") + ": " + data.get("status") + ", tiles: " + data.get("tiles") + ", from: " + data.get("from"), null);
		}
		for (String line : houseLines(message))
		{
			client.addChatMessage(ChatMessageType.GAMEMESSAGE, "", line, null);
		}
		if (message.getData().get("teleports") instanceof Map)
		{
			teleports = (Map<?, ?>) message.getData().get("teleports");
		}
		if (update)
		{
			request();
		}
	}

	/**
	 * What the chat says when the house state changes. The reply to a request says nothing, as it is asked for often
	 * and would repeat the line. A long line is split as a precaution, in case the chat cuts it.
	 */
	static List<String> houseLines(PluginMessage message)
	{
		if (!"current-house-updated".equals(message.getName()))
		{
			return Collections.emptyList();
		}
		Map<String, Object> data = message.getData();
		String line = "POH house: " + data.get("state");
		if (data.get("visitedHouse") instanceof Map)
		{
			Map<?, ?> house = (Map<?, ?>) data.get("visitedHouse");
			Map<?, ?> built = (Map<?, ?>) house.get("teleports");
			Object town = house.get("houseLocation");
			List<?> portals = (List<?>) built.get("portals");
			Object box = built.get("jewelleryBox");
			line += ", town " + (town == null ? "unknown" : town)
				+ "; portals " + (portals.isEmpty() ? "none"
					: portals.stream().map(String::valueOf).collect(Collectors.joining(", ")))
				+ "; " + nexus(built)
				+ "; box " + ("NONE".equals(box) ? "none" : box);
		}
		List<String> lines = new ArrayList<>();
		while (line.length() > CHAT_LIMIT)
		{
			int cut = line.lastIndexOf(' ', CHAT_LIMIT);
			lines.add(line.substring(0, cut));
			line = line.substring(cut + 1);
		}
		lines.add(line);
		return lines;
	}

	private static String nexus(Map<?, ?> teleports)
	{
		// Without a nexus the list of destinations is empty, so this comes first
		if ("NONE".equals(teleports.get("portalNexus")))
		{
			return "no nexus";
		}
		Object destinations = teleports.get("portalNexusDestinations");
		return destinations instanceof List
			? "nexus " + ((List<?>) destinations).size() + " destinations" : "nexus not opened";
	}

	private void request()
	{
		for (String name : REQUESTS)
		{
			eventBus.post(new PluginMessage("poh-api", name, Map.of("requestId", "consumer-" + name)));
		}
	}

	private static boolean isPlain(Object value)
	{
		if (value instanceof Map)
		{
			return ((Map<?, ?>) value).entrySet().stream().allMatch(e -> e.getKey() instanceof String && isPlain(e.getValue()));
		}
		if (value instanceof List)
		{
			return ((List<?>) value).stream().allMatch(ApiConsumerTestPlugin::isPlain);
		}
		return value instanceof String || value instanceof Boolean || value instanceof Integer;
	}
}
