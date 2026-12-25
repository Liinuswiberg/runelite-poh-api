package com.pohapi;

import java.lang.reflect.Array;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import net.runelite.api.Client;
import net.runelite.api.CollisionData;
import net.runelite.api.EnumComposition;
import net.runelite.api.GameObject;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.StructComposition;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;

/**
 * The parts of the game client that the plugin uses. Everything else answers null, 0 or false.
 */
final class FakeClient
{
	private static final int SCENE_SIZE = 104;
	/** Where the player arrives in a scene, both ways. */
	static final int ARRIVAL = 50;

	/** In the game's table of nexus destinations. The other ones are named after their value. */
	private static final Map<Integer, String> NEXUS_NAMES = Map.of(1, "Varrock", 151, "Grand Exchange", 19, "Weiss",
		29, "Barrows");

	final Map<Integer, Integer> varbits = new HashMap<>();
	GameState state = GameState.LOGGED_IN;
	int tick = 100;
	WorldPoint player;

	private WorldPoint base;
	private boolean instance;
	/** Null while the nexus menu is closed. */
	private Widget[] nexusRows;

	private final CollisionData openFloor = fake(CollisionData.class,
		Map.of("getFlags", arguments -> new int[SCENE_SIZE][SCENE_SIZE]));

	private final WorldView worldView = fake(WorldView.class, Map.of(
		"isTopLevel", arguments -> true,
		"isInstance", arguments -> instance,
		"getBaseX", arguments -> base.getX(),
		"getBaseY", arguments -> base.getY(),
		"getSizeX", arguments -> SCENE_SIZE,
		"getSizeY", arguments -> SCENE_SIZE,
		"getCollisionMaps", arguments -> new CollisionData[]{openFloor}));

	private final Player localPlayer = fake(Player.class, Map.of("getWorldLocation", arguments -> player));

	final Client client = fake(Client.class, Map.of(
		"isClientThread", arguments -> true,
		"getGameState", arguments -> state,
		"getTickCount", arguments -> tick,
		"getTopLevelWorldView", arguments -> worldView,
		"getLocalPlayer", arguments -> localPlayer,
		"getVarbitValue", arguments -> varbits.getOrDefault((Integer) arguments[0], 0),
		"getWidget", arguments -> widget((Integer) arguments[0]),
		"getEnum", arguments -> fake(EnumComposition.class, Map.of("getIntValue", key -> key[0])),
		"getStructComposition", arguments -> nexusDestination((Integer) arguments[0])));

	FakeClient()
	{
		moveTo(3200, false);
	}

	/** The south-west corner of the next scene, and whether it is an instance, as houses are. The player moves along. */
	void moveTo(int baseX, boolean instance)
	{
		base = new WorldPoint(baseX, 3200, 0);
		this.instance = instance;
		player = base.dx(ARRIVAL).dy(ARRIVAL);
	}

	/** An object of one tile in the current scene. */
	GameObject object(int id, int sceneX, int sceneY)
	{
		WorldPoint location = base.dx(sceneX).dy(sceneY);
		Point tile = new Point(sceneX, sceneY);
		return fake(GameObject.class, Map.of(
			"getId", arguments -> id,
			"getWorldView", arguments -> worldView,
			"getWorldLocation", arguments -> location,
			"getLocalLocation", arguments -> LocalPoint.fromScene(sceneX, sceneY, worldView),
			"getSceneMinLocation", arguments -> tile,
			"getSceneMaxLocation", arguments -> tile));
	}

	void openNexus(String... rows)
	{
		nexusRows = Arrays.stream(rows)
			.map(row -> fake(Widget.class, Map.of("getText", arguments -> row)))
			.toArray(Widget[]::new);
	}

	void closeNexus()
	{
		nexusRows = null;
	}

	private Widget widget(int componentId)
	{
		return nexusRows == null || componentId != InterfaceID.TelenexusTeleport.TEXT1 ? null
			: fake(Widget.class, Map.of("getDynamicChildren", arguments -> nexusRows));
	}

	private static StructComposition nexusDestination(int value)
	{
		return fake(StructComposition.class,
			Map.of("getStringValue", arguments -> NEXUS_NAMES.getOrDefault(value, "Destination " + value)));
	}

	/** @param answers by method name, from the arguments */
	@SuppressWarnings("unchecked")
	static <T> T fake(Class<T> type, Map<String, Function<Object[], Object>> answers)
	{
		return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, arguments) ->
		{
			switch (method.getName())
			{
				case "equals":
					return proxy == arguments[0];
				case "hashCode":
					return System.identityHashCode(proxy);
				case "toString":
					return "Fake " + type.getSimpleName();
			}
			Function<Object[], Object> answer = answers.get(method.getName());
			return answer == null ? emptyValue(method.getReturnType()) : answer.apply(arguments);
		});
	}

	private static Object emptyValue(Class<?> type)
	{
		return type.isPrimitive() && type != void.class ? Array.get(Array.newInstance(type, 1), 0) : null;
	}
}
