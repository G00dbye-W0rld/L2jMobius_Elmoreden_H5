package org.l2jmobius.gameserver.model.merchantguild;

public class MerchantLicense
{
	private final int _id;
	private final int _guildId;
	private final int _npcId;
	private final String _shopKey;
	private double _marginRate;
	private final long _expiresAt;
	private long _adenaGenerated;

	public MerchantLicense(int id, int guildId, int npcId, String shopKey, double marginRate, long expiresAt, long adenaGenerated)
	{
		_id = id;
		_guildId = guildId;
		_npcId = npcId;
		_shopKey = shopKey;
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
	public double getMarginRate() { return _marginRate; }
	public long getExpiresAt() { return _expiresAt; }
	public long getAdenaGenerated() { return _adenaGenerated; }
	public void addAdenaGenerated(long amount) { _adenaGenerated += amount; }
	public void setMarginRate(double rate) { _marginRate = rate; }
}
