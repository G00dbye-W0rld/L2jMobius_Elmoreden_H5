package fr.l2cqfd.rumor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

import org.l2jmobius.gameserver.model.actor.Player;

import fr.l2cqfd.ICustomModule;

public class RumorHolder implements ICustomModule
{
	private RumorHolder()
	{
		_rumorStorage = new RumorStorage(this);
	}
	
	private static RumorHolder INSTANCE;
	private final RumorStorage _rumorStorage;
	
	private HashMap<Long, RumorEntry> _rumors = new HashMap<Long, RumorEntry>();
	
	private final HashMap<String, Long> _rumorPlayerSpam = new HashMap<String, Long>();
	
	public static RumorHolder getInstance()
	{
		if (INSTANCE == null)
		{
			INSTANCE = new RumorHolder();
		}
		return INSTANCE;
	}
	
	public HashMap<Long, RumorEntry> getRumors()
	{
		return _rumors;
	}
	
	public boolean canPostRumor(Player player, long cooldown)
	{
		if (player == null)
		{
			return false;
		}
		
		Long lastTimeStamp = _rumorPlayerSpam.get(player.getName());
		
		if (lastTimeStamp == null)
		{
			return true;
		}
		
		if (lastTimeStamp < (System.currentTimeMillis() - cooldown))
		{
			return true;
		}
		return false;
	}
	
	public ArrayList<RumorEntry> getRumorsOrdered(int entryCount)
	{
		
		List<Long> rumorsListsKey = new ArrayList<Long>();
		rumorsListsKey.addAll(_rumors.keySet());
		Collections.sort(rumorsListsKey);
		Collections.reverse(rumorsListsKey);
		ArrayList<RumorEntry> rumorsLists = new ArrayList<RumorEntry>();
		
		int count = 0;
		for (long key : rumorsListsKey)
		{
			if (count >= entryCount)
			{
				break;
			}
			rumorsLists.add(_rumors.get(key));
			count++;
		}
		
		return rumorsLists;
	}
	
	public void addRumor(RumorEntry rumorEntry)
	{
		addRumor(rumorEntry, false);
	}
	
	public void addRumor(RumorEntry rumorEntry, boolean storeInBDD)
	{
		if (_rumors == null)
		{
			_rumors = new HashMap<Long, RumorEntry>();
		}
		
		_rumors.put(rumorEntry._timestamp, rumorEntry);
		_rumorPlayerSpam.put(rumorEntry._playerName, rumorEntry._timestamp);
		if (storeInBDD)
		{
			_rumorStorage.store(rumorEntry);
		}
	}
	
	@Override
	public void restore()
	{
		_rumorStorage.restore();
	}
	
	@Override
	public void store()
	{
		// TODO Auto-generated method stub
	}
	
	@Override
	public void reload()
	{
		_rumors.clear();
		_rumorPlayerSpam.clear();
		restore();
	}
	
}
