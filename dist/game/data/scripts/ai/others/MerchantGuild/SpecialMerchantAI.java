package ai.others.MerchantGuild;

import org.l2jmobius.gameserver.managers.MerchantGuildManager;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;

import ai.AbstractNpcAI;

/**
 * IA du Marchand Spécial de guilde marchande (NPC 90210).
 * - Attaquable et tuable par les joueurs.
 * - Tuer ce NPC donne un point de PK et du karma au tueur.
 * - 100% des achats vont dans le trésor de la guilde propriétaire.
 * - La liste de vente est définie dans le buylist XML 9021000.xml.
 * @author Elmoreden II Staff
 */
public class SpecialMerchantAI extends AbstractNpcAI
{
	public static final int SPECIAL_MERCHANT_NPC_ID = MerchantGuildManager.SPECIAL_MERCHANT_TEMPLATE_ID;

	/** Karma donné au tueur du marchand spécial. */
	private static final int KARMA_ON_KILL = 500;

	private SpecialMerchantAI()
	{
		addStartNpc(SPECIAL_MERCHANT_NPC_ID);
		addTalkId(SPECIAL_MERCHANT_NPC_ID);
		addFirstTalkId(SPECIAL_MERCHANT_NPC_ID);
		addKillId(SPECIAL_MERCHANT_NPC_ID);
	}

	@Override
	public String onFirstTalk(Npc npc, Player player)
	{
		// Le client ouvre directement la fenêtre d'achat via le buylist XML
		return null;
	}

	@Override
	public String onTalk(Npc npc, Player player)
	{
		return null;
	}

	@Override
	public void onKill(Npc npc, Player killer, boolean isSummon)
	{
		if (killer != null)
		{
			// Donne un PK kill et du karma au tueur
			killer.setPkKills(killer.getPkKills() + 1);
			killer.setKarma(killer.getKarma() + KARMA_ON_KILL);
			killer.broadcastUserInfo();
			killer.sendMessage("[Guildes Marchandes] Vous avez tué le Marchand Spécial ! +" + KARMA_ON_KILL + " karma.");
		}

		// Notifie le manager (consomme le permis, notifie le consul)
		MerchantGuildManager.getInstance().onSpecialMerchantKilled(npc);

		super.onKill(npc, killer, isSummon);
	}

	public static void main(String[] args)
	{
		new SpecialMerchantAI();
	}
}
