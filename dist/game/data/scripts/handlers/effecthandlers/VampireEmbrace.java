package handlers.effecthandlers;

import org.l2jmobius.gameserver.managers.LycanManager;
import org.l2jmobius.gameserver.managers.VampireManager;
import org.l2jmobius.gameserver.model.StatSet;
import org.l2jmobius.gameserver.model.actor.Creature;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.conditions.Condition;
import org.l2jmobius.gameserver.model.effects.AbstractEffect;
import org.l2jmobius.gameserver.model.skill.BuffInfo;
import org.l2jmobius.gameserver.model.skill.Skill;

/**
 * Etreinte Sombre : transforme la cible en vampire.
 * Cast de 20 minutes. Les conditions sont verifiees AVANT le cast (canStart)
 * et la transformation s'applique a la fin du cast (onStart).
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
	public boolean canStart(BuffInfo info)
	{
		final Creature effector = info.getEffector();
		final Creature effected = info.getEffected();

		if (!effector.isPlayer() || !effected.isPlayer())
		{
			return false;
		}

		final Player sire = effector.asPlayer();
		final Player target = effected.asPlayer();
		final VampireManager mgr = VampireManager.getInstance();

		if (!mgr.isVampire(sire.getObjectId()))
		{
			sire.sendMessage("[Vampire] Vous n'etes pas un vampire.");
			return false;
		}

		if (mgr.isVampire(target.getObjectId()))
		{
			sire.sendMessage("[Vampire] Cette personne est deja un vampire.");
			return false;
		}

		if (LycanManager.getInstance().isLycan(target.getObjectId()))
		{
			sire.sendMessage("[Vampire] Le sang lycanthrope de cette personne rejette la malediction.");
			return false;
		}

		if (!mgr.canTransmit(sire.getObjectId()))
		{
			final VampireManager.VampireData data = mgr.getVampireData(sire.getObjectId());
			if ((data != null) && (data.getTotalFeeds() < VampireManager.MIN_FEEDS_TO_TRANSMIT))
			{
				sire.sendMessage("[Vampire] Vous devez avoir bu au moins " + VampireManager.MIN_FEEDS_TO_TRANSMIT + " repas de sang pour transmettre la malediction.");
			}
			else
			{
				sire.sendMessage("[Vampire] Vous avez atteint le nombre maximum de descendants (" + VampireManager.MAX_DESCENDANTS + ").");
			}
			return false;
		}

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

		// Double verification au cas ou les conditions changent pendant le cast
		if (!mgr.isVampire(sire.getObjectId()) || mgr.isVampire(target.getObjectId()) || LycanManager.getInstance().isLycan(target.getObjectId()) || !mgr.canTransmit(sire.getObjectId()))
		{
			sire.sendMessage("[Vampire] Les conditions de transmission ne sont plus remplies.");
			return;
		}

		if (mgr.turnPlayer(target, sire.getObjectId()))
		{
			sire.sendMessage("[Vampire] Vous avez transmis la malediction a " + target.getName() + ".");
			target.sendMessage("[Vampire] " + sire.getName() + " vous a transmis la malediction vampirique...");
		}
	}
}
