package handlers.effecthandlers;

import org.l2jmobius.gameserver.managers.VampireManager;
import org.l2jmobius.gameserver.model.StatSet;
import org.l2jmobius.gameserver.model.actor.Creature;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.conditions.Condition;
import org.l2jmobius.gameserver.model.effects.AbstractEffect;
import org.l2jmobius.gameserver.model.effects.EffectType;
import org.l2jmobius.gameserver.model.skill.Skill;

/**
 * Drain de Sang vampirique.
 * Soigne le vampire, nourrit sa jauge de faim, pose la Marque du Donneur sur la cible.
 * @author Elmoreden II Staff
 */
public class VampireDrain extends AbstractEffect
{
	private final double _power;

	public VampireDrain(Condition attachCond, Condition applyCond, StatSet set, StatSet params)
	{
		super(attachCond, applyCond, set, params);
		_power = params.getDouble("power", 500);
	}

	@Override
	public EffectType getEffectType()
	{
		return EffectType.HEAL;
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

		final Player vampire = effector.asPlayer();
		final Player donor = effected.asPlayer();

		if (vampire.getObjectId() == donor.getObjectId())
		{
			vampire.sendMessage("[Vampire] Vous ne pouvez pas vous drainer vous-meme.");
			return;
		}

		final VampireManager mgr = VampireManager.getInstance();
		if (!mgr.isVampire(vampire.getObjectId()))
		{
			vampire.sendMessage("[Vampire] Vous n'etes pas un vampire.");
			return;
		}

		// Heal le vampire
		final double healAmount = Math.min(_power, vampire.getMaxHp() - vampire.getCurrentHp());
		if (healAmount > 0)
		{
			vampire.setCurrentHp(vampire.getCurrentHp() + healAmount);
		}

		// Drain HP du donneur
		final double drainAmount = Math.min(_power * 0.3, donor.getCurrentHp() - 1);
		if (drainAmount > 0)
		{
			donor.setCurrentHp(donor.getCurrentHp() - drainAmount);
		}

		// Nourrir le vampire via le manager
		mgr.onFeed(vampire, donor);
	}
}
