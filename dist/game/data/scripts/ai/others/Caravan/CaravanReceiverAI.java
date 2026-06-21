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

	private static final String HEADER =
		"<html><title>Receptionnaire</title><body><center>" +
		"<img src=\"L2UI_CH3.herotower_deco\" width=256 height=32>" +
		"<table><tr>" +
		"<td><img src=\"L2UI_CT1.MiniMap_DF_ICN_Center\" width=32 height=32></td>" +
		"<td valign=top><img src=alphabet.alphabet_c width=32 height=32 align=left></td>" +
		"<td valign=top><img src=alphabet.alphabet_o width=32 height=32 align=left></td>" +
		"<td valign=top><img src=alphabet.alphabet_n width=32 height=32 align=left></td>" +
		"<td valign=top><img src=alphabet.alphabet_v width=32 height=32 align=left></td>" +
		"<td valign=top><img src=alphabet.alphabet_o width=32 height=32 align=left></td>" +
		"<td valign=top><img src=alphabet.alphabet_i width=32 height=32 align=left></td>" +
		"<td valign=top><img src=alphabet.alphabet_s width=32 height=32 align=left></td>" +
		"<td><img src=\"L2UI_CT1.MiniMap_DF_ICN_Center\" width=32 height=32></td>" +
		"</tr></table><br1></center><br>";

	private static final String FOOTER =
		"<br1><center>" +
		"<img src=\"L2UI_CH3.herotower_deco\" width=256 height=32></center><br></body></html>";

	private void sendReceiverPage(Player player, Npc npc)
	{
		final CaravanManager mgr = CaravanManager.getInstance();
		final ActiveMission mission = mgr.getActiveMission(player.getObjectId());
		final StringBuilder sb = new StringBuilder();
		final int npcTemplateId = npc.getTemplate().getId();

		sb.append(HEADER);

		final String title = npc.getTitle();
		sb.append("<font color=\"LEVEL\">Receptionnaire");
		if ((title != null) && !title.isEmpty())
		{
			sb.append(" - " + title);
		}
		sb.append(" :</font><br>");

		if (mission == null)
		{
			sb.append("Bienvenue, voyageur.<br><br>");
			sb.append("Vous n'avez aucune mission de caravane en cours.<br>");
			sb.append("Rendez-vous aupres du Maitre de Caravane a Giran pour accepter un contrat.<br>");
		}
		else if (mission.getRoute().getReceiverNpcId() != npcTemplateId)
		{
			sb.append("Vous avez une mission en cours, mais votre destination est <font color=\"LEVEL\">" + mission.getRoute().getLabel() + "</font>, pas ici.<br><br>");
			sb.append("Bonne route, et mefiez-vous des bandits.<br>");
		}
		else
		{
			final long remainMin = mission.getRemainingMs() / 60_000;
			sb.append("Vous etes au bon endroit !<br><br>");
			sb.append("Cargaison : <font color=\"LEVEL\">" + mission.getCargoType().getLabel() + "</font><br1>");
			sb.append("Temps restant : <font color=\"ff6600\">" + remainMin + " min</font><br><br>");

			if (!player.hasPet() || !mgr.isBuffalo(player.getSummon()) || player.getSummon().isDead())
			{
				sb.append("<font color=\"ff0000\">Votre Buffle doit etre vivant et invoque pour livrer la cargaison !</font><br>");
			}
			else
			{
				sb.append("<center><table><tr>");
				sb.append("<td><button action=\"\" width=32 height=32 back=\"icon.etc_box_of_adventure_i00\" fore=\"icon.etc_box_of_adventure_i00\"></td>");
				sb.append("<td><button value=\"Livrer la cargaison\" action=\"bypass -h Quest CaravanReceiverAI deliver\" width=200 height=32 back=\"L2UI_CT1.Windows_DF_Drawer_Bg_Darker\" fore=\"L2UI_CT1.Windows_DF_Drawer_Bg_Darker\"></td>");
				sb.append("</tr></table></center>");
			}
		}

		sb.append(FOOTER);

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	public static void main(String[] args)
	{
		new CaravanReceiverAI();
	}
}
