package org.l2jmobius.gameserver.model.merchantguild;

public class MerchantGuildMember
{
	private final int _playerObjId;
	private int _guildId;
	private MerchantGuildRank _rank;

	public MerchantGuildMember(int playerObjId, int guildId, MerchantGuildRank rank)
	{
		_playerObjId = playerObjId;
		_guildId = guildId;
		_rank = rank;
	}

	public int getPlayerObjId() { return _playerObjId; }
	public int getGuildId() { return _guildId; }
	public MerchantGuildRank getRank() { return _rank; }
	public void setRank(MerchantGuildRank rank) { _rank = rank; }
}
