package ai.others.Caravan;

import org.l2jmobius.gameserver.managers.CaravanManager;
import org.l2jmobius.gameserver.managers.CaravanManager.ActiveMission;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;

import ai.AbstractNpcAI;

/**
 * IA des PNJs Réceptionnaires de Caravane (NPCs 90221-90226).
 * Vérifie la livraison et distribue les récompenses.
 * @author Elmoreden II Staff
 */
public class CaravanReceiverAI extends AbstractNpcAI
{
	private static final int[] RECEIVER_IDS =
	{
		CaravanManager.NPC_RECEIVER_DION,
		CaravanManager.NPC_RECEIVER_OREN,
		CaravanManager.NPC_RECEIVER_HEINE,
		CaravanManager.NPC_RECEIVER_ADEN,
		CaravanManager.NPC_RECEIVER_GODDARD,
		CaravanManager.NPC_RECEIVER_GLUDIN,
	};

	public CaravanReceiverAI()
	{
		for (int npcId : RECEIVER_IDS)
		{
			addStartNpc(npcId);
			addFirstTalkId(npcId);
			addTalkId(npcId);
		}
	}

	@Override
	public String onFirstTalk(Npc npc, Player player)
	{
		sendReceiverPage(player, npc);
		return null;
	}

	@Override
	public String onTalk(Npc npc, Player player)
	{
		sendReceiverPage(player, npc);
		return null;
	}

	@Override
	public String onEvent(String event, Npc npc, Player player)
	{
		if ("deliver".equals(event))
		{
			CaravanManager.getInstance().deliverMission(player, npc.getTemplate().getId());
			sendReceiverPage(player, npc);
		}
		return null;
	}

	private void sendReceiverPage(Player player, Npc npc)
	{
		final CaravanManager mgr = CaravanManager.getInstance();
		final ActiveMission mission = mgr.getActiveMission(player.getObjectId());
		final StringBuilder sb = new StringBuilder();
		final int npcTemplateId = npc.getTemplate().getId();

		sb.append("<html><body>");
		sb.append("<center><br><font color=\"LEVEL\">Réceptionnaire de Caravane</font><br>");
		sb.append("<font color=\"aaaaaa\">" + npc.getTitle() + "</font></center><br>");

		if (mission == null)
		{
			sb.append("Bienvenue, voyageur.<br><br>");
			sb.append("Vous n'avez aucune mission de caravane en cours.<br>");
			sb.append("Rendez-vous auprès du Maître de Caravane à Giran pour accepter un contrat.<br>");
		}
		else if (mission.getRoute().getReceiverNpcId() != npcTemplateId)
		{
			sb.append("Vous avez une mission en cours, mais votre destination est <font color=\"LEVEL\">" + mission.getRoute().getLabel() + "</font>, pas ici.<br><br>");
			sb.append("Bonne route, et méfiez-vous des bandits.<br>");
		}
		else
		{
			final long remainMin = mission.getRemainingMs() / 60_000;
			sb.append("Vous êtes au bon endroit !<br><br>");
			sb.append("Cargaison : <font color=\"LEVEL\">" + mission.getCargoType().getLabel() + "</font><br1>");
			sb.append("Temps restant : <font color=\"ff6600\">" + remainMin + " min</font><br><br>");

			if (!player.hasPet() || !mgr.isBuffalo(player.getSummon()) || player.getSummon().isDead())
			{
				sb.append("<font color=\"ff0000\">Votre Buffle doit être vivant et invoqué pour livrer la cargaison !</font><br>");
			}
			else
			{
				sb.append("<center>");
				sb.append("<button value=\"Livrer la cargaison\" action=\"bypass -h Quest CaravanReceiverAI deliver\" width=200 height=30 back=\"L2UI_ct1.button_df\" fore=\"L2UI_ct1.button_df\">");
				sb.append("</center>");
			}
		}

		sb.append("</body></html>");

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	public static void main(String[] args)
	{
		new CaravanReceiverAI();
	}
}
