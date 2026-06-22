package handlers.effecthandlers;

import org.l2jmobius.gameserver.managers.VampireManager;
import org.l2jmobius.gameserver.model.StatSet;
import org.l2jmobius.gameserver.model.actor.Creature;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.conditions.Condition;
import org.l2jmobius.gameserver.model.effects.AbstractEffect;
import org.l2jmobius.gameserver.model.skill.Skill;

/**
 * Etreinte Sombre : transforme la cible en vampire.
 * Cast de 20 minutes. Si le cast aboutit, la cible devient vampire.
 * @author Elmoreden II Staff
 */
public class VampireEmbrace extends AbstractEffect
{
	public VampireEmbrace(Condition attachCond, Condition applyCond, StatSet set, StatSet params)
	{
		super(attachCond, applyCond, set, params);
	}

	@Override
	public boolean isInstant()
	{
		return true;
	}

	@Override
	public void onStart(Creature effector, Creature effected, Skill skill)
	{
		if (!effector.isPlayer() || !effected.isPlayer())
		{
			return;
		}

		final Player sire = effector.asPlayer();
		final Player target = effected.asPlayer();

		final VampireManager mgr = VampireManager.getInstance();

		if (!mgr.isVampire(sire.getObjectId()))
		{
			sire.sendMessage("[Vampire] Vous n'etes pas un vampire.");
			return;
		}

		if (mgr.isVampire(target.getObjectId()))
		{
			sire.sendMessage("[Vampire] Cette personne est deja un vampire.");
			return;
		}

		if (org.l2jmobius.gameserver.managers.LycanManager.getInstance().isLycan(target.getObjectId()))
		{
			sire.sendMessage("[Vampire] Le sang lycanthrope de cette personne rejette la malediction.");
			return;
		}

		if (!mgr.canTransmit(sire.getObjectId()))
		{
			if (mgr.getVampireData(sire.getObjectId()).getTotalFeeds() < VampireManager.MIN_FEEDS_TO_TRANSMIT)
			{
				sire.sendMessage("[Vampire] Vous devez vous etre nourri au moins " + VampireManager.MIN_FEEDS_TO_TRANSMIT + " fois pour transmettre la malediction.");
			}
			else
			{
				sire.sendMessage("[Vampire] Vous avez atteint le nombre maximum de descendants (" + VampireManager.MAX_DESCENDANTS + ").");
			}
			return;
		}

		if (mgr.turnPlayer(target, sire.getObjectId()))
		{
			sire.sendMessage("[Vampire] Vous avez transmis la malediction a " + target.getName() + ".");
			target.sendMessage("[Vampire] " + sire.getName() + " vous a transmis la malediction vampirique...");
		}
	}
}
