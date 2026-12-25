package com.pohapi;

import java.awt.Color;
import net.runelite.client.config.Alpha;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup(PohApiConfig.GROUP)
public interface PohApiConfig extends Config
{
	String GROUP = "pohapi";

	@ConfigItem(
		keyName = "visitReminder",
		name = "Remind me to visit my house",
		description = "Shows a chat message at login if your house has not been scanned yet, or needs a new visit after an "
			+ "update.<br>Visit your own house once and the reminder goes away.",
		position = 0
	)
	default boolean visitReminder()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showGuides",
		name = "Show arrows, outlines and paths",
		description = "Lets other plugins point at something in your house, or in one you visit, such as the portal you "
			+ "need.",
		position = 1
	)
	default boolean showGuides()
	{
		return true;
	}

	@Alpha
	@ConfigItem(
		keyName = "outlineColor",
		name = "Outline colour",
		description = "Colour of the outline around the object.",
		position = 2
	)
	default Color outlineColor()
	{
		return Color.YELLOW;
	}

	@Alpha
	@ConfigItem(
		keyName = "pathColor",
		name = "Path colour",
		description = "Colour of the tiles leading there.",
		position = 3
	)
	default Color pathColor()
	{
		return new Color(255, 255, 0, 80);
	}
}
