package org.l2jmobius.gameserver.model.merchantguild;

public enum MerchantGuildRank
{
	CONSUL(1, "Consul"),
	NEGOCIANT(2, "Nu{00E9}gociant"),
	APPRENTI(3, "Apprenti");

	private final int _id;
	private final String _name;

	MerchantGuildRank(int id, String name)
	{
		_id = id;
		_name = name;
	}

	public int getId() { return _id; }
	public String getName() { return _name; }

	public static MerchantGuildRank fromId(int id)
	{
		for (MerchantGuildRank r : values())
		{
			if (r._id == id) return r;
		}
		return APPRENTI;
	}
}
