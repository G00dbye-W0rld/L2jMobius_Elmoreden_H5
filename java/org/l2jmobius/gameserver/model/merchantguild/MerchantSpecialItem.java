package org.l2jmobius.gameserver.model.merchantguild;

public class MerchantSpecialItem
{
	private final int _id;
	private final int _guildId;
	private final int _itemId;
	private long _price;
	private int _count;

	public MerchantSpecialItem(int id, int guildId, int itemId, long price, int count)
	{
		_id = id;
		_guildId = guildId;
		_itemId = itemId;
		_price = price;
		_count = count;
	}

	public int getId() { return _id; }
	public int getGuildId() { return _guildId; }
	public int getItemId() { return _itemId; }
	public long getPrice() { return _price; }
	public void setPrice(long price) { _price = price; }
	public int getCount() { return _count; }
	public void setCount(int count) { _count = count; }
	public boolean isUnlimited() { return _count < 0; }
}
