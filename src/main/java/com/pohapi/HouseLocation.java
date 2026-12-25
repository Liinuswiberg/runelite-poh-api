package com.pohapi;

import lombok.RequiredArgsConstructor;
import net.runelite.api.gameval.ObjectID;

/**
 * Values of the POH_HOUSE_LOCATION varbit, and the house portal there.
 * The constant names are part of the public API: do not rename them.
 */
@RequiredArgsConstructor
enum HouseLocation
{
	RIMMINGTON(1, ObjectID.POH_RIMMINGTON_PORTAL),
	TAVERLEY(2, ObjectID.POH_TAVERLY_PORTAL),
	POLLNIVNEACH(3, ObjectID.POH_POLLNIVNEACH_PORTAL),
	RELLEKKA(4, ObjectID.POH_RELLEKKA_PORTAL),
	BRIMHAVEN(5, ObjectID.POH_BRIMHAVEN_PORTAL),
	YANILLE(6, ObjectID.POH_YANILLE_PORTAL),
	HOSIDIUS(8, ObjectID.POH_KOUREND_PORTAL),
	PRIFDDINAS(9, ObjectID.POH_PRIFDDINAS_PORTAL),
	ALDARIN(13, ObjectID.POH_ALDARIN_PORTAL);

	private final int varbitValue;
	private final int portalId;

	static HouseLocation fromPortal(int objectId)
	{
		for (HouseLocation location : values())
		{
			if (location.portalId == objectId)
			{
				return location;
			}
		}
		return null;
	}

	static HouseLocation fromVarbit(int value)
	{
		for (HouseLocation location : values())
		{
			if (location.varbitValue == value)
			{
				return location;
			}
		}
		return null;
	}
}
