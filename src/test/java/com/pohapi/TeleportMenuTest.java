package com.pohapi;

import java.util.Collections;
import java.util.Set;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import org.junit.Test;

public class TeleportMenuTest
{
	private final FakeClient game = new FakeClient();

	@Test
	public void readsNexusRowsWithAndWithoutAKey()
	{
		// There are only keys for the first 35 rows
		game.openNexus("<col=ffffff>1</col> : Varrock", "<col=ffffff>Z</col> : Grand Exchange", "Barrows");
		assertEquals(Set.of("Varrock", "Grand Exchange", "Barrows"), TeleportMenu.NEXUS.rowTexts(game.client));
		assertEquals("<col=ffffff>1</col> : Varrock", TeleportMenu.NEXUS.findRow(game.client, "Varrock")[0].getText());
		assertEquals("Barrows", TeleportMenu.NEXUS.findRow(game.client, "Barrows")[0].getText());
		assertNull(TeleportMenu.NEXUS.findRow(game.client, "Weiss"));
	}

	@Test
	public void closedMenuHasNoRows()
	{
		assertEquals(Collections.emptySet(), TeleportMenu.NEXUS.rowTexts(game.client));
		assertNull(TeleportMenu.NEXUS.findRow(game.client, "Varrock"));
	}
}
