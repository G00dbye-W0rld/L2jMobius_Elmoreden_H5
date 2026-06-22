package ai.others.Vampire;

import org.l2jmobius.gameserver.managers.VampireManager;
import org.l2jmobius.gameserver.managers.VampireManager.VampireData;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;

import ai.AbstractNpcAI;

/**
 * IA du Miroir de Sang (NPC 90231).
 * Permet aux vampires de consulter leurs informations.
 * @author Elmoreden II Staff
 */
public class BloodMirrorAI extends AbstractNpcAI
{
	private static final int NPC_ID = 90231;

	public BloodMirrorAI()
	{
		addStartNpc(NPC_ID);
		addFirstTalkId(NPC_ID);
		addTalkId(NPC_ID);
	}

	@Override
	public String onFirstTalk(Npc npc, Player player)
	{
		sendInfoPage(player, npc);
		return null;
	}

	@Override
	public String onTalk(Npc npc, Player player)
	{
		sendInfoPage(player, npc);
		return null;
	}

	private void sendInfoPage(Player player, Npc npc)
	{
		final VampireManager mgr = VampireManager.getInstance();
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>Miroir de Sang</title><body>");
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br1></center><br>");

		if (!mgr.isVampire(player.getObjectId()))
		{
			sb.append("<font color=\"LEVEL\">Miroir de Sang :</font><br><br>");
			sb.append("Votre reflet est normal. Vous n'etes pas des notres.<br><br>");
			sb.append("Seuls les enfants de la nuit peuvent lire ce miroir.<br>");
		}
		else
		{
			final VampireData data = mgr.getVampireData(player.getObjectId());
			if (data == null)
			{
				sb.append("<font color=\"LEVEL\">Miroir de Sang :</font><br><br>");
				sb.append("Le miroir tremble... Reconnectez-vous pour consulter vos informations.<br>");
			}
			else
			{
				sb.append("<font color=\"LEVEL\">Miroir de Sang :</font><br><br>");
				sb.append("Le miroir ne reflete pas votre visage. A la place, des inscriptions de sang apparaissent...<br><br>");

				// Jauge de faim
				final int hunger = data.getHunger();
				final String hungerLabel;
				final String hungerColor;
				if (hunger > 75)
				{
					hungerLabel = "Nourri";
					hungerColor = "00AA00";
				}
				else if (hunger > 50)
				{
					hungerLabel = "Affame";
					hungerColor = "FFAA00";
				}
				else if (hunger > 25)
				{
					hungerLabel = "Tres affame";
					hungerColor = "FF6600";
				}
				else if (hunger > 0)
				{
					hungerLabel = "Au bord de la frenesie";
					hungerColor = "FF0000";
				}
				else
				{
					hungerLabel = "FRENESIE";
					hungerColor = "FF0000";
				}

				sb.append("<table width=270 bgcolor=\"111111\">");
				sb.append("<tr><td width=130><font color=\"B09878\">Soif de Sang :</font></td><td><font color=\"" + hungerColor + "\">" + hungerLabel + " (" + hunger + "/100)</font></td></tr>");
				sb.append("<tr><td><font color=\"B09878\">Sire :</font></td><td><font color=\"FFAA00\">" + mgr.getSireName(data.getSireId()) + "</font></td></tr>");
				sb.append("<tr><td><font color=\"B09878\">Nourrissages :</font></td><td>" + data.getTotalFeeds() + "</td></tr>");
				sb.append("<tr><td><font color=\"B09878\">Descendants :</font></td><td>" + data.getDescendantsCount() + " / " + VampireManager.MAX_DESCENDANTS + "</td></tr>");

				// Date de transformation
				final long daysAsVampire = (System.currentTimeMillis() - data.getTurnedDate()) / (24 * 60 * 60 * 1000L);
				sb.append("<tr><td><font color=\"B09878\">Anciennete :</font></td><td>" + daysAsVampire + " jours</td></tr>");

				// Transmission possible ?
				final boolean canTransmit = mgr.canTransmit(player.getObjectId());
				sb.append("<tr><td><font color=\"B09878\">Transmission :</font></td><td>");
				if (canTransmit)
				{
					sb.append("<font color=\"00AA00\">Possible</font>");
				}
				else if (data.getDescendantsCount() >= VampireManager.MAX_DESCENDANTS)
				{
					sb.append("<font color=\"FF4444\">Maximum atteint</font>");
				}
				else
				{
					sb.append("<font color=\"808080\">Requiert " + VampireManager.MIN_FEEDS_TO_TRANSMIT + " nourrissages (" + data.getTotalFeeds() + "/" + VampireManager.MIN_FEEDS_TO_TRANSMIT + ")</font>");
				}
				sb.append("</td></tr>");

				sb.append("</table><br>");

				// Population vampirique
				sb.append("<font color=\"808080\">Vampires dans le monde : " + mgr.getTotalVampireCount() + "</font><br>");
			}
		}

		sb.append("<br><center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32></center>");
		sb.append("</body></html>");

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	public static void main(String[] args)
	{
		new BloodMirrorAI();
	}
}
