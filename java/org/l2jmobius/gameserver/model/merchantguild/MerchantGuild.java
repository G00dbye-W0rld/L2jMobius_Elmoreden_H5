package org.l2jmobius.gameserver.model.merchantguild;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class MerchantGuild
{
	// 3 niveaux : seuils d'adenas traités cumulés (revenus de commerce uniquement)
	public static final long[] LEVEL_THRESHOLDS =
	{
		0L,          // niveau 1 (départ)
		10_000_000L, // niveau 2 — 10M de revenus commerciaux
		50_000_000L  // niveau 3 — 50M de revenus commerciaux
	};
	
	// Licences max par niveau
	public static final int[] MAX_LICENSES =
	{
		2,
		5,
		10
	};
	
	private final int _id;
	private final String _name;
	private int _consulObjId;
	private int _clanId;
	private long _adenaTreasury;
	private int _level;
	private long _totalAdenaProcessed;
	private long _cycleAdenaProcessed;
	private int _cycleLicenseTicks;
	private int _cycleTickCount;
	private boolean _hasPermit;
	private int _merchantSpec; // 0=Guerrier, 1=Rogue/Archer, 2=Mage/Support

	private final CopyOnWriteArrayList<MerchantGuildMember> _members = new CopyOnWriteArrayList<>();
	private final CopyOnWriteArrayList<MerchantLicense> _licenses = new CopyOnWriteArrayList<>();

	public MerchantGuild(int id, String name, int consulObjId, int clanId, long adenaTreasury, int level, long totalAdenaProcessed, long cycleAdenaProcessed, int cycleLicenseTicks, int cycleTickCount, boolean hasPermit, int merchantSpec)
	{
		_id = id;
		_name = name;
		_consulObjId = consulObjId;
		_clanId = clanId;
		_adenaTreasury = adenaTreasury;
		_level = level;
		_totalAdenaProcessed = totalAdenaProcessed;
		_cycleAdenaProcessed = cycleAdenaProcessed;
		_cycleLicenseTicks = cycleLicenseTicks;
		_cycleTickCount = cycleTickCount;
		_hasPermit = hasPermit;
		_merchantSpec = merchantSpec;
	}
	
	public int getMaxLicenses()
	{
		return MAX_LICENSES[Math.max(0, Math.min(_level - 1, MAX_LICENSES.length - 1))];
	}
	
	public boolean canSpawnSpecialMerchant()
	{
		return _level >= 3;
	}
	
	/** Score de classement pour le cycle en cours. */
	public double getCycleScore()
	{
		final double avgLicenses = _cycleTickCount > 0 ? (double) _cycleLicenseTicks / _cycleTickCount : 0;
		return (_cycleAdenaProcessed * 0.7) + (avgLicenses * 1_000_000 * 0.3);
	}
	
	// =========================================================================
	// Members
	// =========================================================================
	
	public void addMember(MerchantGuildMember member)
	{
		_members.add(member);
	}
	
	public void removeMember(int playerObjId)
	{
		_members.removeIf(m -> m.getPlayerObjId() == playerObjId);
	}
	
	public MerchantGuildMember getMember(int playerObjId)
	{
		for (MerchantGuildMember m : _members)
		{
			if (m.getPlayerObjId() == playerObjId)
			{
				return m;
			}
		}
		return null;
	}
	
	public List<MerchantGuildMember> getMembers()
	{
		return Collections.unmodifiableList(_members);
	}
	
	public int getMemberCount()
	{
		return _members.size();
	}
	
	// =========================================================================
	// Licenses
	// =========================================================================
	
	public void addLicense(MerchantLicense license)
	{
		_licenses.add(license);
	}
	
	public void removeLicense(int licenseId)
	{
		_licenses.removeIf(l -> l.getId() == licenseId);
	}
	
	public List<MerchantLicense> getLicenses()
	{
		return Collections.unmodifiableList(_licenses);
	}
	
	public int getActiveLicenseCount()
	{
		return (int) _licenses.stream().filter(l -> !l.isExpired()).count();
	}
	
	// =========================================================================
	// Economy
	// =========================================================================
	
	public void addToTreasury(long amount)
	{
		_adenaTreasury += amount;
	}
	
	public boolean withdrawFromTreasury(long amount)
	{
		if (_adenaTreasury < amount)
		{
			return false;
		}
		_adenaTreasury -= amount;
		return true;
	}
	
	public void recordTransaction(long amount)
	{
		_totalAdenaProcessed += amount;
		_cycleAdenaProcessed += amount;
		// Mise à jour du niveau
		for (int i = LEVEL_THRESHOLDS.length - 1; i >= 0; i--)
		{
			if (_totalAdenaProcessed >= LEVEL_THRESHOLDS[i])
			{
				_level = Math.max(_level, i + 1);
				break;
			}
		}
	}
	
	public void tickLicenseCount()
	{
		_cycleLicenseTicks += getActiveLicenseCount();
		_cycleTickCount++;
	}
	
	public void resetCycle()
	{
		_cycleAdenaProcessed = 0;
		_cycleLicenseTicks = 0;
		_cycleTickCount = 0;
	}
	
	// =========================================================================
	// Permit
	// =========================================================================
	
	public boolean hasPermit()
	{
		return _hasPermit;
	}
	
	public void setHasPermit(boolean value)
	{
		_hasPermit = value;
	}

	public int getMerchantSpec()
	{
		return _merchantSpec;
	}

	public void setMerchantSpec(int spec)
	{
		_merchantSpec = spec;
	}
	
	// =========================================================================
	// Getters / Setters
	// =========================================================================
	
	public int getId()
	{
		return _id;
	}
	
	public String getName()
	{
		return _name;
	}
	
	public int getConsulObjId()
	{
		return _consulObjId;
	}
	
	public void setConsulObjId(int id)
	{
		_consulObjId = id;
	}
	
	public int getClanId()
	{
		return _clanId;
	}
	
	public void setClanId(int id)
	{
		_clanId = id;
	}
	
	public long getAdenaTreasury()
	{
		return _adenaTreasury;
	}
	
	public int getLevel()
	{
		return _level;
	}
	
	public long getTotalAdenaProcessed()
	{
		return _totalAdenaProcessed;
	}
	
	public long getCycleAdenaProcessed()
	{
		return _cycleAdenaProcessed;
	}
	
	public int getCycleLicenseTicks()
	{
		return _cycleLicenseTicks;
	}
	
	public int getCycleTickCount()
	{
		return _cycleTickCount;
	}
}
