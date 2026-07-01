package ai.others.BuffleCaravane;

import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.actor.Summon;

import ai.AbstractNpcAI;

public class BuffleCaravane extends AbstractNpcAI
{
	private static final int BUFFLE_ID = 90101;

	public BuffleCaravane()
	{
		addSummonSpawnId(BUFFLE_ID);
	}

	@Override
	public void onSummonSpawn(Summon summon)
	{
		if ((summon == null) || (summon.getId() != BUFFLE_ID))
		{
			return;
		}

		final Player owner = summon.getOwner();
		if (owner == null)
		{
			return;
		}

		adjustLevelToPlayer(owner, summon);
		resetStats(summon);
	}

	private void adjustLevelToPlayer(Player player, Summon pet)
	{
		final int targetLevel = Math.min(player.getLevel(), 85);
		if (pet.getLevel() == targetLevel)
		{
			return;
		}

		final long currentExp = pet.getStat().getExp();
		final long targetExp = pet.getStat().getExpForLevel(targetLevel);
		final long delta = targetExp - currentExp;
		if (delta > 0)
		{
			pet.getStat().addExp(delta);
		}

		pet.broadcastStatusUpdate();
		pet.sendInfo(player);
	}

	private void resetStats(Summon pet)
	{
		pet.setCurrentHp(pet.getMaxHp());
		pet.setCurrentMp(pet.getMaxMp());
		pet.broadcastStatusUpdate();
	}

	public static void main(String[] args)
	{
		new BuffleCaravane();
	}
}
