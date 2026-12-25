package com.pohapi;

/**
 * Keeps the house data in memory, and counts how often it is saved.
 */
class MemoryHouseStore extends HouseStore
{
	int saves;
	private HouseData house = new HouseData();

	MemoryHouseStore()
	{
		super(null, null);
	}

	@Override
	HouseData load()
	{
		return house;
	}

	@Override
	void save(HouseData house)
	{
		this.house = house;
		saves++;
	}
}
