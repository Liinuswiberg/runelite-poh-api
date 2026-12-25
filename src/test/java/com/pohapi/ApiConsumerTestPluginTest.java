package com.pohapi;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class ApiConsumerTestPluginTest
{
	private static final String UPDATE = "current-house-updated";

	@Test
	public void saysOnlyTheStateOutsideAVisitedHouse()
	{
		for (String state : new String[]{"NONE", "OWN", "UNKNOWN"})
		{
			assertEquals(Collections.singletonList("POH house: " + state), lines(UPDATE, state, null, null));
		}
	}

	@Test
	public void saysNothingForTheReplyToARequest()
	{
		for (String state : new String[]{"NONE", "OWN", "UNKNOWN"})
		{
			assertEquals(Collections.emptyList(), lines("current-house", state, null, null));
		}
		assertEquals(Collections.emptyList(), lines("current-house", "OTHER",
			built(Arrays.asList("BARROWS", "KHARYRLL"), "GILDED_PORTAL_NEXUS", destinations(12), "ORNATE_JEWELLERY_BOX"),
			"RIMMINGTON"));
	}

	@Test
	public void saysWhatIsBuiltInAVisitedHouse()
	{
		assertEquals(Collections.singletonList("POH house: OTHER, town RIMMINGTON; portals BARROWS, KHARYRLL; "
				+ "nexus 12 destinations; box ORNATE_JEWELLERY_BOX"),
			lines(UPDATE, "OTHER",
				built(Arrays.asList("BARROWS", "KHARYRLL"), "GILDED_PORTAL_NEXUS", destinations(12),
					"ORNATE_JEWELLERY_BOX"),
				"RIMMINGTON"));
	}

	@Test
	public void saysWhatAVisitedHouseLacks()
	{
		assertEquals(Collections.singletonList("POH house: OTHER, town unknown; portals none; no nexus; box none"),
			lines(UPDATE, "OTHER", built(Collections.emptyList(), "NONE", Collections.emptyList(), "NONE"), null));
	}

	@Test
	public void saysThatTheNexusHasNotBeenOpened()
	{
		assertEquals(Collections.singletonList(
				"POH house: OTHER, town RIMMINGTON; portals none; nexus not opened; box none"),
			lines(UPDATE, "OTHER", built(Collections.emptyList(), "MARBLE_PORTAL_NEXUS", null, "NONE"),
				"RIMMINGTON"));
	}

	@Test
	public void splitsALongLine()
	{
		List<String> portals = Arrays.stream(HousePortal.values()).map(Enum::name).collect(Collectors.toList());

		List<String> lines = lines(UPDATE, "OTHER", built(portals, "NONE", Collections.emptyList(), "NONE"), null);

		assertTrue(lines.size() > 1);
		assertTrue(lines.stream().allMatch(line -> line.length() <= 200));
		assertEquals("POH house: OTHER, town unknown; portals " + String.join(", ", portals) + "; no nexus; box none",
			String.join(" ", lines));
	}

	private static List<String> lines(String name, String state, Map<String, Map<String, Object>> categories,
		String town)
	{
		return ApiConsumerTestPlugin.houseLines(HouseMessages.currentHouse(name, state, categories, town, null));
	}

	/** The teleports of a visited house. The destinations are null while its nexus menu has not been opened. */
	private static Map<String, Map<String, Object>> built(List<String> portals, String nexus,
		List<String> destinations, String box)
	{
		Map<String, Object> teleports = new HashMap<>();
		teleports.put("portals", portals);
		teleports.put("portalNexus", nexus);
		if (destinations != null)
		{
			teleports.put("portalNexusDestinations", destinations);
		}
		teleports.put("jewelleryBox", box);
		return Collections.singletonMap("teleports", teleports);
	}

	private static List<String> destinations(int count)
	{
		return Arrays.stream(HousePortal.values()).limit(count).map(Enum::name).collect(Collectors.toList());
	}
}
