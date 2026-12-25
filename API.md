# POH API

Lets any RuneLite plugin read what is built in the player's own house, and in a [house they visit](#visited-houses),
using `PluginMessage`.
You do not need a dependency on this plugin.

- **Namespace:** `poh-api`
- **Payload version:** `1`, sent as `version` in every message
- Payloads only contain `String`, `Boolean`, `Integer`, `List` and `Map`, and cannot be modified.

## Requests

| Send | Reply | Reply data |
|---|---|---|
| `get-house-location` | `house-location` | `available`, `houseLocation` |
| `get-teleports` | `teleports` | `available`, `teleports` |
| `get-utilities` | `utilities` | `available`, `utilities` |
| `get-skilling` | `skilling` | `available`, `skilling` |
| `get-storage` | `storage` | `available`, `storage` |
| `get-all` | `all-data` | `available`, and every data field that is known |
| `get-current-house` | `current-house` | `state`, `visitedHouse`. See [Visited houses](#visited-houses) |

- `available` is `false` when nothing has been detected for this account yet. The data field is then missing.
- With `get-all`, check each field separately: the house location is often known before the first house visit.
- Replies go to every plugin. Add a `requestId` to your request to recognise your own reply: it is echoed back.
- If POH API is not installed or is turned off, there is no reply.

## Updates

`poh-data-updated` is sent whenever saved data changes. It contains:

- `changedCategories`: a list with one or more of `house-location`, `teleports`, `utilities`, `skilling` and `storage`
- `houseLocation`, `teleports`, `utilities`, `skilling` and `storage`: everything currently known, not only what changed

Data is kept per account, so send a new request after the player switches account.

## Visited houses

While the player is in someone else's house, what is built there is available as well. It is never part of the messages
above, which are always about the player's own house, and it is never saved.

Send `get-current-house`, with an optional `requestId`. The reply is `current-house`. `current-house-updated` is sent
with the same data, without a `requestId`, whenever it changes: when a house has loaded, when the player leaves it, when
more is known about a visited house or it changes, and when POH API is turned off.

| Key | Type | Value |
|---|---|---|
| `state` | `String` | `NONE`, `OWN`, `OTHER` or `UNKNOWN`, see below |
| `visitedHouse` | `Map` | Only with `OTHER`: what is built there |

| `state` | Meaning |
|---|---|
| `NONE` | The player is not in a house, or it is still loading |
| `OWN` | The player is in their own house, and its data has been saved |
| `OTHER` | The player is in someone else's house, and it has been scanned |
| `UNKNOWN` | POH API cannot tell where the player is, see below |

`visitedHouse` has `teleports`, `utilities`, `skilling` and `storage`, in the format of [Data](#data), and:

| Key | Type | Value |
|---|---|---|
| `houseLocation` | `String` | The town of that house, which is where its exit portal leads. Missing if not known |
| `teleports.portalNexusDestinationsKnown` | `Boolean` | False until the player has opened the nexus menu there. True if there is no nexus |

- `teleports.portalNexusDestinations` is only there once known, and is then what the menu lists.
- The game does not tell where a visited house is. `houseLocation` is the town of the house portal the player was near
  (within 10 tiles) when the house loaded. It is missing if there was none, and can be wrong if they used another way in
  beside a portal, such as a group ironman teleport.
- Everything is forgotten when the player leaves.
- A house counts as the player's own only if the game says so while it loads. Otherwise it is `OTHER`, or `UNKNOWN` as
  below. So if that sign is ever missed, `OTHER` can be the player's own house.
- It is `UNKNOWN` when POH API was just turned on, or when the scene was reloaded around the player in their own house.
  Some plugins do that when their settings change. It lasts until the player goes somewhere or logs in. Until then,
  arrows, outlines, paths and distances work as if the player is not in a house. `UNKNOWN` is also sent when POH API is
  turned off.
- After such a reload in a visited house, it is `NONE` and then `OTHER` again. Its town and nexus destinations are
  forgotten.
- [Arrows, outlines, paths](#arrows-outlines-and-paths) and [distances](#distance) are about the player's own house,
  unless the request has `visited`.

```java
eventBus.post(new PluginMessage("poh-api", "get-current-house", Map.of("requestId", "my-plugin")));
```

## Arrows, outlines and paths

Ask POH API to show the player where something is in their own house, or in one they visit:

| Send | Flashing arrow above the target | Outline around the target | Tiles to walk to the target |
|---|---|---|---|
| `mark` | Yes | Yes | No |
| `outline` | No | Yes | No |
| `path` | Yes | Yes | Yes |
| `path-only` | No | Yes | Yes |

`clear` removes everything. With a `requestId`, only if that request is the current one.

The other four take:

- `target` (required): any name listed under [Data](#data), such as `BARROWS` or `ORNATE_JEWELLERY_BOX`,
  or `SPIRIT_TREE`, `FAIRY_RING`, `OBELISK` or `EXIT_PORTAL`. House locations cannot be used.
  For a destination, a portal is used if there is one, and otherwise the Portal Nexus.
- `destination` (optional): the teleport to use there. See [Teleport destinations](#teleport-destinations).
- `timeoutSeconds` (optional): how long to show it, up to 3600. The default is 120.
- `requestId` (optional): echoed back in every status.
- `visited` (optional): `true` to ask about someone else's house instead of the player's own.

You can ask before the player is home: it is then shown when they arrive, if that is within 5 minutes.
It also disappears when the player leaves the house or logs out, or when the scene is reloaded. Only one thing is shown
at a time, so a new request replaces the previous one, even from another plugin.

With `visited`, the request is only about a [visited house](#visited-houses): it waits until the player is in one, and
is never shown in their own. Nexus labels leave out the key.

The reply is `guide-status`, with `target`, `destination` if you sent one, and `status`. It is sent again when the status changes:

| Status | Meaning |
|---|---|
| `waiting` | The player is not in their own house yet, or with `visited`, not in someone else's |
| `unknown` | Only with `visited`: it may be in the nexus, whose menu has not been opened. It is shown once opened, if there |
| `shown` | Everything requested is visible |
| `no-path` | There is no way to walk there, for example because the target is on another floor. Any arrow and outline are still shown |
| `not-built` | The house does not have it. The request has ended |
| `cleared` | It was shown or waiting, and has ended |
| `unknown-target` | The name does not exist |
| `unknown-destination` | The target does not have that destination |
| `disabled` | The player turned this off in the settings |

Paths ignore closed doors.

```java
eventBus.post(new PluginMessage("poh-api", "path", Map.of("target", "BARROWS", "requestId", "my-plugin")));
```

### Distance

Send `get-distance` with a `target`, and optionally a `destination` and `requestId`, to find out how far the player has
to walk to it. This helps when several teleports go to the same place: check which ones the player can use, ask for the
distance to each, and send `path` for the one you choose. It shows nothing on screen.

At home, it is measured from where the player is. Otherwise it is measured from the exit portal, where players arrive
when they teleport home, as it was at their last visit.

With `visited: true` it is about someone else's house instead, and only measured from the player while they are in it,
as nothing is saved for it.

The reply is `distance`, with `target`, `destination` if you sent one, and `status`:

| Status | Meaning |
|---|---|
| `found` | `tiles` is the number of tiles to walk, or 0 if it is right there. `from` is `player` or `portal` |
| `no-path` | There is no way to walk there, for example because it is on another floor |
| `not-built` | The house does not have it |
| `unknown` | The player has not visited their house yet since distances were added. With `visited`: they are not in such a house, it is still loading, or it may be in a nexus whose menu has not been opened |
| `unknown-target`, `unknown-destination` | As above |

`tiles` and `from` are only there with `found`. If there are several of the same object, it is the distance to the nearest one.

```java
eventBus.post(new PluginMessage("poh-api", "get-distance",
	Map.of("target", "SPIRIT_TREE", "destination", "GRAND_EXCHANGE", "requestId", "my-plugin")));
```

### Teleport destinations

With a `destination`, the player also sees which teleport to choose: a text above the object, such as
`L: Grand Exchange` with the key to press, and an outline around that row once the menu is open.
Without one, the Portal Nexus still shows this for the main destination.

| `target` | `destination` |
|---|---|
| `VARROCK` | `VARROCK`, `GRAND_EXCHANGE` |
| `CAMELOT` | `CAMELOT`, `SEERS_VILLAGE` |
| `YANILLE` | `WATCHTOWER`, `YANILLE` |
| `BOAT` | `BOAT`, `LAST_BOAT` |
| `JEWELLERY_BOX` (any), or `BASIC_JEWELLERY_BOX` and better | `EMIRS_ARENA`, `CASTLE_WARS`, `FEROX_ENCLAVE`, `FORTIS_COLOSSEUM`, `BURTHORPE`, `BARBARIAN_OUTPOST`, `CORPOREAL_BEAST`, `TEARS_OF_GUTHIX`, `WINTERTODT_CAMP` |
| `JEWELLERY_BOX` (any), or `FANCY_JEWELLERY_BOX` and better | `WARRIORS_GUILD`, `CHAMPIONS_GUILD`, `MONASTERY`, `RANGING_GUILD`, `FISHING_GUILD`, `MINING_GUILD`, `CRAFTING_GUILD`, `COOKING_GUILD`, `WOODCUTTING_GUILD`, `FARMING_GUILD` |
| `JEWELLERY_BOX` (any), or `ORNATE_JEWELLERY_BOX` | `MISCELLANIA`, `GRAND_EXCHANGE`, `FALADOR_PARK`, `DONDAKANS_ROCK`, `EDGEVILLE`, `KARAMJA`, `DRAYNOR_VILLAGE`, `AL_KHARID` |
| `SPIRIT_TREE` | `TREE_GNOME_VILLAGE`, `GNOME_STRONGHOLD`, `BATTLEFIELD_OF_KHAZARD`, `GRAND_EXCHANGE`, `FELDIP_HILLS`, `PRIFDDINAS`, `PORT_SARIM`, `ETCETERIA`, `BRIMHAVEN`, `HOSIDIUS`, `FARMING_GUILD`, `POISON_WASTE`, `LAGUNA_AURORAE` |
| `AMULET_OF_GLORY` | `EDGEVILLE`, `KARAMJA`, `DRAYNOR_VILLAGE`, `AL_KHARID` |
| `DIGSITE_PENDANT` | `DIGSITE`, `FOSSIL_ISLAND`, `LITHKREN` |
| `XERICS_TALISMAN` | `XERICS_LOOKOUT`, `XERICS_GLADE`, `XERICS_INFERNO`, `XERICS_HEART`, `XERICS_HONOUR` |
| `FAIRY_RING` | The code in capital letters, such as `CKS` |

So `VARROCK` with `GRAND_EXCHANGE` is the Varrock teleport, `JEWELLERY_BOX` with `GRAND_EXCHANGE` is the ring of
wealth teleport, and `SPIRIT_TREE` with `GRAND_EXCHANGE` is the spirit tree. For a fairy ring, the text is the code to
dial, and the outline is around its row in the travel log, if the player has been there.

If the menu needs a right-click option, the text starts with it, such as `Teleport menu > 2: Fossil Island` for a
mounted pendant, or `Tree > 4: Grand Exchange` for the combined spirit tree and fairy ring. A mounted amulet of glory has
no menu, so the text is the right-click option itself.

POH API does not check whether the player can use a destination, such as one that needs an achievement diary or quest.
Your plugin has to check that first.

```java
eventBus.post(new PluginMessage("poh-api", "path",
	Map.of("target", "JEWELLERY_BOX", "destination", "GRAND_EXCHANGE", "requestId", "my-plugin")));
```

## Data

`houseLocation` is one of:
`RIMMINGTON`, `TAVERLEY`, `POLLNIVNEACH`, `RELLEKKA`, `BRIMHAVEN`, `YANILLE`, `HOSIDIUS`, `PRIFDDINAS`, `ALDARIN`.

`teleports` is a map:

| Key | Type | Value |
|---|---|---|
| `portals` | `List<String>` | Portal chamber destinations, listed below. Does not include the nexus |
| `portalNexus` | `String` | `NONE`, `MARBLE_PORTAL_NEXUS`, `GILDED_PORTAL_NEXUS` or `CRYSTALLINE_PORTAL_NEXUS` |
| `portalNexusDestinations` | `List<String>` | Destinations stored in the Portal Nexus, listed below. Empty if there is no nexus |
| `jewelleryBox` | `String` | `NONE`, `BASIC_JEWELLERY_BOX`, `FANCY_JEWELLERY_BOX` or `ORNATE_JEWELLERY_BOX` |
| `mountedItems` | `List<String>` | Any of `AMULET_OF_GLORY`, `DIGSITE_PENDANT`, `XERICS_TALISMAN` |
| `mountedCapes` | `List<String>` | Mounted capes, listed below |
| `spiritTree` | `Boolean` | Also true for the combined spirit tree and fairy ring |
| `fairyRing` | `Boolean` | Also true for the combined spirit tree and fairy ring |
| `obelisk` | `Boolean` | Wilderness obelisk |

Destinations of portals and the Portal Nexus:
`VARROCK`, `LUMBRIDGE`, `FALADOR`, `CAMELOT`, `ARDOUGNE`, `YANILLE`, `KHARYRLL`, `LUNAR_ISLE`, `SENNTISTEN`, `ANNAKARL`, `WATERBIRTH_ISLAND`, `FISHING_GUILD`, `MARIM`, `KOUREND`, `CIVITAS_ILLA_FORTIS`, `TROLL_STRONGHOLD`, `CATHERBY`, `GHORROCK`, `CARRALLANGER`, `WEISS`, `ARCEUUS_LIBRARY`, `DRAYNOR_MANOR`, `BATTLEFRONT`, `MIND_ALTAR`, `SALVE_GRAVEYARD`, `FENKENSTRAINS_CASTLE`, `WEST_ARDOUGNE`, `HARMONY_ISLAND`, `CEMETERY`, `BARROWS`, `APE_ATOLL_DUNGEON`, `TROLLHEIM`, `PADDEWWA`, `LASSAR`, `DAREEYAK`, `OURANIA`, `BARBARIAN_OUTPOST`, `PORT_KHAZARD`, `ICE_PLATEAU`, `RESPAWN`, `BOAT`.

Some destinations have a second destination, chosen in game. They are always reported by the main name:
`VARROCK` (also Grand Exchange), `CAMELOT` (also Seers' Village) and `YANILLE` (also Watchtower).

Mounted capes:
`AGILITY_CAPE`, `ATTACK_CAPE`, `CONSTRUCTION_CAPE`, `COOKING_CAPE`, `CRAFTING_CAPE`, `DEFENCE_CAPE`, `FARMING_CAPE`, `FIREMAKING_CAPE`, `FISHING_CAPE`, `FLETCHING_CAPE`, `HERBLORE_CAPE`, `HITPOINTS_CAPE`, `HUNTER_CAPE`, `MAGIC_CAPE`, `MINING_CAPE`, `PRAYER_CAPE`, `RANGED_CAPE`, `RUNECRAFT_CAPE`, `SAILING_CAPE`, `SLAYER_CAPE`, `SMITHING_CAPE`, `STRENGTH_CAPE`, `THIEVING_CAPE`, `WOODCUTTING_CAPE`, `MYTHICAL_CAPE`, `QUEST_CAPE`, `MUSIC_CAPE`, `ACHIEVEMENT_DIARY_CAPE`, `CHAMPIONS_CAPE`, `FIRE_CAPE`, `INFERNAL_CAPE`, `MAX_CAPE`, `FIRE_MAX_CAPE`, `INFERNAL_MAX_CAPE`, `SARADOMIN_MAX_CAPE`, `ZAMORAK_MAX_CAPE`, `GUTHIX_MAX_CAPE`, `IMBUED_SARADOMIN_MAX_CAPE`, `IMBUED_ZAMORAK_MAX_CAPE`, `IMBUED_GUTHIX_MAX_CAPE`, `ACCUMULATOR_MAX_CAPE`, `ASSEMBLER_MAX_CAPE`, `MASORI_ASSEMBLER_MAX_CAPE`, `ARDOUGNE_MAX_CAPE`, `MYTHICAL_MAX_CAPE`, `DIZANAS_MAX_CAPE`.

Trimmed and untrimmed capes have the same name. Not every cape has a teleport.

In the tables below, a `String` is `NONE` if nothing is built, and otherwise the best one built.
A `List` contains everything built, and may be empty.

`utilities` is a map:

| Key | Type | Values |
|---|---|---|
| `pool` | `String` | `RESTORATION_POOL`, `REVITALISATION_POOL`, `REJUVENATION_POOL`, `FANCY_REJUVENATION_POOL`, `ORNATE_REJUVENATION_POOL` |
| `chapelAltar` | `String` | `OAK_ALTAR`, `TEAK_ALTAR`, `CLOTH_ALTAR`, `MAHOGANY_ALTAR`, `LIMESTONE_ALTAR`, `MARBLE_ALTAR`, `GILDED_ALTAR` |
| `altarBurners` | `String` | `WOODEN_TORCHES`, `STEEL_TORCHES`, `STEEL_CANDLESTICKS`, `GOLD_CANDLESTICKS`, `OAK_INCENSE_BURNERS`, `MAHOGANY_INCENSE_BURNERS`, `MARBLE_INCENSE_BURNERS` |
| `spellbookAltar` | `String` | `ANCIENT_ALTAR`, `LUNAR_ALTAR`, `DARK_ALTAR`, `OCCULT_ALTAR` |
| `combatDummy` | `String` | `COMBAT_DUMMY`, `UNDEAD_COMBAT_DUMMY`, `ORNATE_COMBAT_DUMMY`, `ORNATE_UNDEAD_COMBAT_DUMMY`, `ORNATE_WILDERNESS_COMBAT_DUMMY`, `ORNATE_KALPHITE_COMBAT_DUMMY`, `ORNATE_KURASK_COMBAT_DUMMY`, `ORNATE_VAMPYRE_COMBAT_DUMMY`, `ORNATE_DRAGON_COMBAT_DUMMY` |

`altarBurners` says what is built, not whether it is lit.

The ornate combat dummies are one piece of furniture, which the player can swap between those kinds.

`skilling` is a map:

| Key | Type | Values |
|---|---|---|
| `repairStation` | `String` | `REPAIR_BENCH`, `WHETSTONE`, `ARMOUR_STAND` |
| `craftingTable` | `String` | `CRAFTING_TABLE_1`, `CRAFTING_TABLE_2`, `CRAFTING_TABLE_3`, `CRAFTING_TABLE_4` |
| `workbench` | `String` | `WOODEN_WORKBENCH`, `OAK_WORKBENCH`, `STEEL_FRAMED_WORKBENCH`, `BENCH_WITH_VICE`, `BENCH_WITH_LATHE` |
| `toolStores` | `List<String>` | `TOOL_STORE_1`, `TOOL_STORE_2`, `TOOL_STORE_3`, `TOOL_STORE_4`, `TOOL_STORE_5` |
| `lecterns` | `List<String>` | `OAK_LECTERN`, `EAGLE_LECTERN`, `DEMON_LECTERN`, `TEAK_EAGLE_LECTERN`, `TEAK_DEMON_LECTERN`, `MAHOGANY_EAGLE_LECTERN`, `MAHOGANY_DEMON_LECTERN`, `MARBLE_LECTERN` |
| `telescope` | `String` | `OAK_TELESCOPE`, `TEAK_TELESCOPE`, `MAHOGANY_TELESCOPE` |
| `larder` | `String` | `WOODEN_LARDER`, `OAK_LARDER`, `TEAK_LARDER` |
| `stove` | `String` | `FIREPIT`, `FIREPIT_WITH_HOOK`, `FIREPIT_WITH_POT`, `SMALL_OVEN`, `LARGE_OVEN`, `STEEL_RANGE`, `FANCY_RANGE` |
| `shelves` | `String` | `WOODEN_SHELVES_1`, `WOODEN_SHELVES_2`, `WOODEN_SHELVES_3`, `OAK_SHELVES_1`, `OAK_SHELVES_2`, `TEAK_SHELVES_1`, `TEAK_SHELVES_2` |
| `sink` | `String` | `PUMP_AND_DRAIN`, `PUMP_AND_TUB`, `SINK`, `GOLD_SINK` |

`craftingTable` is the clockmaker's bench in the workshop.

`storage` is a map:

| Key | Type | Values |
|---|---|---|
| `capeRack` | `String` | `OAK_CAPE_RACK`, `TEAK_CAPE_RACK`, `MAHOGANY_CAPE_RACK`, `GILDED_CAPE_RACK`, `MARBLE_CAPE_RACK`, `MAGICAL_CAPE_RACK` |
| `magicWardrobe` | `String` | `OAK_MAGIC_WARDROBE`, `CARVED_OAK_MAGIC_WARDROBE`, `TEAK_MAGIC_WARDROBE`, `CARVED_TEAK_MAGIC_WARDROBE`, `MAHOGANY_MAGIC_WARDROBE`, `GILDED_MAGIC_WARDROBE`, `MARBLE_MAGIC_WARDROBE` |
| `toyBox` | `String` | `OAK_TOY_BOX`, `TEAK_TOY_BOX`, `MAHOGANY_TOY_BOX` |
| `treasureChest` | `String` | `OAK_TREASURE_CHEST`, `TEAK_TREASURE_CHEST`, `MAHOGANY_TREASURE_CHEST` |
| `fancyDressBox` | `String` | `OAK_FANCY_DRESS_BOX`, `TEAK_FANCY_DRESS_BOX`, `MAHOGANY_FANCY_DRESS_BOX` |
| `armourCase` | `String` | `OAK_ARMOUR_CASE`, `TEAK_ARMOUR_CASE`, `MAHOGANY_ARMOUR_CASE` |
| `petHouse` | `String` | `OAK_PET_HOUSE`, `TEAK_PET_HOUSE`, `MAHOGANY_PET_HOUSE`, `CONSECRATED_PET_HOUSE`, `DESECRATED_PET_HOUSE`, `NATURE_PET_HOUSE` |

New keys and names may be added without a version change. Ignore names you do not know, and expect a new key
to be missing until the player next visits their house.

A missing destination does not mean the player cannot reach that destination from their house.

## Example

```java
import java.util.List;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.PluginMessage;

// In your plugin class:

@Inject
private EventBus eventBus;

private void requestTeleports()
{
	eventBus.post(new PluginMessage("poh-api", "get-teleports", Map.of("requestId", "my-plugin")));
}

@Subscribe
public void onPluginMessage(PluginMessage message)
{
	if (!"poh-api".equals(message.getNamespace()))
	{
		return;
	}

	Map<String, Object> data = message.getData();
	boolean myReply = "teleports".equals(message.getName()) && "my-plugin".equals(data.get("requestId"));
	boolean update = "poh-data-updated".equals(message.getName());
	if ((myReply || update) && data.get("teleports") instanceof Map)
	{
		Map<?, ?> teleports = (Map<?, ?>) data.get("teleports");
		List<?> portals = (List<?>) teleports.get("portals");
		boolean hasFairyRing = Boolean.TRUE.equals(teleports.get("fairyRing"));
		// Use the data here
	}
}
```

Call `requestTeleports()` once the player has logged in. After that, updates arrive on their own.

For a full example that reads the house, chooses a teleport to the Grand Exchange and asks for the path to it, see
`pathToGrandExchange()` in [ApiConsumerTestPlugin](src/test/java/com/pohapi/ApiConsumerTestPlugin.java).
