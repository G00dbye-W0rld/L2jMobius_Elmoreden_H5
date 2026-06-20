package ai.others.BuffleCaravane;

import org.l2jmobius.commons.util.Rnd;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.actor.Summon;
import org.l2jmobius.gameserver.network.enums.ChatType;
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;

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

	private static final String[] SPAWN_MESSAGES =
	{
		"Le buffle vous observe d'un oeil calme. Il est pret a porter votre charge.",
		"Le buffle souffle bruyamment et frappe le sol du sabot. Il vous reconnait.",
		"Buffle de charge pret. Charge maximale : 54 kg.",
		"Un grognement sourd. Le buffle des plaines d'Elmoreden se tient a vos cotes, impassible.",
		"Le buffle vous sniffe, eternue sur votre armure, puis attend docilement."
	};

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
		announceSpawn(summon);
	}

	// =========================================================================
	// Utilitaires
	// =========================================================================

	/**
	 * Ajuste le niveau du buffle au niveau du joueur (plafonne a 85).
	 */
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

	/**
	 * Restaure HP et MP a plein a l'invocation.
	 */
	private void resetStats(Summon pet)
	{
		pet.setCurrentHp(pet.getMaxHp());
		pet.setCurrentMp(pet.getMaxMp());
		pet.broadcastStatusUpdate();
	}

	private void announceSpawn(Summon pet)
	{
		pet.broadcastPacket(new CreatureSay(pet, ChatType.GENERAL, pet.getName(), SPAWN_MESSAGES[Rnd.get(SPAWN_MESSAGES.length)]));
	}

	// =========================================================================
	// Point d'entree
	// =========================================================================

	public static void main(String[] args)
	{
		new BuffleCaravane();
	}
}
