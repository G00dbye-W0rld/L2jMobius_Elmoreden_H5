package org.l2jmobius.gameserver.model.merchantguild;

public class MerchantLicense
{
	private final int _id;
	private final int _guildId;
	private final int _npcId;
	private final String _shopKey;
	private final String _zoneName;
	private final int _spawnX;
	private final int _spawnY;
	private final int _spawnZ;
	private final int _heading;
	private final double _marginRate;
	private final long _expiresAt;
	private long _adenaGenerated;

	public MerchantLicense(int id, int guildId, int npcId, String shopKey, String zoneName,
		int spawnX, int spawnY, int spawnZ, int heading, double marginRate, long expiresAt, long adenaGenerated)
	{
		_id = id;
		_guildId = guildId;
		_npcId = npcId;
		_shopKey = shopKey;
		_zoneName = zoneName;
		_spawnX = spawnX;
		_spawnY = spawnY;
		_spawnZ = spawnZ;
		_heading = heading;
		_marginRate = marginRate;
		_expiresAt = expiresAt;
		_adenaGenerated = adenaGenerated;
	}

	public boolean isExpired() { return System.currentTimeMillis() > _expiresAt; }
	public long getTimeRemainingMs() { return Math.max(0, _expiresAt - System.currentTimeMillis()); }

	public int getId() { return _id; }
	public int getGuildId() { return _guildId; }
	public int getNpcId() { return _npcId; }
	public String getShopKey() { return _shopKey; }
	public String getZoneName() { return _zoneName; }
	public int getSpawnX() { return _spawnX; }
	public int getSpawnY() { return _spawnY; }
	public int getSpawnZ() { return _spawnZ; }
	public int getHeading() { return _heading; }
	public double getMarginRate() { return _marginRate; }
	public long getExpiresAt() { return _expiresAt; }
	public long getAdenaGenerated() { return _adenaGenerated; }
	public void addAdenaGenerated(long amount) { _adenaGenerated += amount; }
}
