package ai.others.BuffleCaravane;

import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.actor.Summon;

import ai.AbstractNpcAI;

/**
 * IA du Buffle de Charge (NPC 90101 — skin 61000).
 * <p>
 * Comportement Option A :
 * </p>
 * <ul>
 * <li>A l'invocation, ajuste le niveau du buffle au niveau du joueur (max 80).</li>
 * <li>Restaure HP/MP a plein a chaque invocation.</li>
 * <li>Aucun comportement de combat autonome — le buffle suit simplement son maitre.</li>
 * </ul>
 * <p>
 * Ce script est prevu pour accueillir la logique de caravane commerciale (Option C) en temps voulu.
 * </p>
 */
public class BuffleCaravane extends AbstractNpcAI
{
	private static final int BUFFLE_ID = 90101;

	public BuffleCaravane()
	{
		addSummonSpawnId(BUFFLE_ID);
	}

	// =========================================================================
	// Invocation
	// =========================================================================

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

	// =========================================================================
	// Utilitaires
	// =========================================================================

	/**
	 * Ajuste le niveau du buffle au niveau du joueur (plafonné à 80).
	 */
	private void adjustLevelToPlayer(Player player, Summon pet)
	{
		final int targetLevel = Math.min(player.getLevel(), 80);
		if (pet.getLevel() == targetLevel)
		{
			return;
		}

		final long requiredExp = pet.getStat().getExpForLevel(targetLevel);
		pet.getStat().addExp(requiredExp - pet.getStat().getExp());
		pet.broadcastStatusUpdate();
		pet.sendInfo(player);
	}

	/**
	 * Restaure HP et MP a plein a l'invocation.
	 */
	private void resetStats(Summon pet)
	{
		pet.setCurrentHp(pet.getMaxHp());
		pet.setCurrentMp(pet.getMaxMp());
		pet.broadcastStatusUpdate();
	}

	// =========================================================================
	// Point d'entree
	// =========================================================================

	public static void main(String[] args)
	{
		new BuffleCaravane();
	}
}
