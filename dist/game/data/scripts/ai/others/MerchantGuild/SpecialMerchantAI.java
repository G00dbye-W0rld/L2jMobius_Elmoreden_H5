package ai.others.MerchantGuild;

import org.l2jmobius.gameserver.data.xml.BuyListData;
import org.l2jmobius.gameserver.managers.MerchantGuildManager;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.buylist.BuyListHolder;
import org.l2jmobius.gameserver.network.serverpackets.ActionFailed;
import org.l2jmobius.gameserver.network.serverpackets.BuyList;
import org.l2jmobius.gameserver.network.serverpackets.ExBuySellList;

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

	private static final int[] BUYLIST_IDS = {9021001, 9021002, 9021003};

	@Override
	public String onFirstTalk(Npc npc, Player player)
	{
		final int guildId = npc.getScriptValue();
		final org.l2jmobius.gameserver.model.merchantguild.MerchantGuild guild = MerchantGuildManager.getInstance().getGuildById(guildId);
		final int spec = (guild != null) ? guild.getMerchantSpec() : 0;
		final int buylistId = BUYLIST_IDS[Math.max(0, Math.min(spec, BUYLIST_IDS.length - 1))];
		final BuyListHolder buyList = BuyListData.getInstance().getBuyList(buylistId);
		if (buyList == null)
		{
			player.sendMessage("[Guilde] La boutique est temporairement indisponible.");
			player.sendPacket(ActionFailed.STATIC_PACKET);
			return null;
		}
		player.setLastFolkNPC(npc);
		player.setInventoryBlockingStatus(true);
		player.sendPacket(new BuyList(buyList, player.getAdena(), 0));
		player.sendPacket(new ExBuySellList(player, false));
		player.sendPacket(ActionFailed.STATIC_PACKET);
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
