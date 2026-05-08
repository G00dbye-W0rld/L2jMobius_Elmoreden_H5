package org.l2jmobius.gameserver.model.actor.stat;

import org.l2jmobius.gameserver.model.actor.Creature;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.skill.Skill;

/**
 * Stats d'un compagnon personnel : délègue les valeurs offensives,
 * défensives et de vie au joueur propriétaire.
 * Le compagnon a ainsi exactement les mêmes capacités que son maître.
 * @author Elmoreden II Staff
 */
public class CompanionNpcStat extends NpcStat
{
	/** Propriétaire du compagnon — volatile pour la visibilité multi-thread. */
	private volatile Player _owner;

	public CompanionNpcStat(Npc npc, Player owner)
	{
		super(npc);
		_owner = owner;
	}

	// =========================================================================
	// Niveau
	// =========================================================================

	/** Le compagnon est au même niveau que son maître. */
	@Override
	public byte getLevel()
	{
		return (byte) _owner.getLevel();
	}

	// =========================================================================
	// Points de vie / mana
	// =========================================================================

	@Override
	public int getMaxHp()
	{
		return _owner.getStat().getMaxHp();
	}

	@Override
	public int getMaxMp()
	{
		return _owner.getStat().getMaxMp();
	}

	// =========================================================================
	// Attaque physique
	// =========================================================================

	@Override
	public double getPAtk(Creature target)
	{
		return _owner.getStat().getPAtk(target);
	}

	@Override
	public double getPAtkSpd()
	{
		return _owner.getStat().getPAtkSpd();
	}

	@Override
	public int getAccuracy()
	{
		return _owner.getStat().getAccuracy();
	}

	// =========================================================================
	// Défense physique
	// =========================================================================

	@Override
	public double getPDef(Creature target)
	{
		return _owner.getStat().getPDef(target);
	}

	@Override
	public int getEvasionRate(Creature target)
	{
		return _owner.getStat().getEvasionRate(target);
	}

	// =========================================================================
	// Magie
	// =========================================================================

	@Override
	public double getMAtk(Creature target, Skill skill)
	{
		return _owner.getStat().getMAtk(target, skill);
	}

	@Override
	public double getMDef(Creature target, Skill skill)
	{
		return _owner.getStat().getMDef(target, skill);
	}
}
