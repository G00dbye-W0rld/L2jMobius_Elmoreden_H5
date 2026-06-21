package ai.others.Caravan;

import org.l2jmobius.gameserver.managers.CaravanManager;
import org.l2jmobius.gameserver.managers.CaravanManager.ActiveMission;
import org.l2jmobius.gameserver.managers.CaravanManager.CaravanRoute;
import org.l2jmobius.gameserver.managers.CaravanManager.CargoType;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;

import ai.AbstractNpcAI;

/**
 * IA du PNJ Maître de Caravane (NPC 90220).
 * Gère l'acceptation des missions de caravane.
 * @author Elmoreden II Staff
 */
public class CaravanMasterAI extends AbstractNpcAI
{
	private static final int NPC_ID = CaravanManager.NPC_CARAVAN_MASTER;

	public CaravanMasterAI()
	{
		addStartNpc(NPC_ID);
		addFirstTalkId(NPC_ID);
		addTalkId(NPC_ID);
	}

	@Override
	public String onFirstTalk(Npc npc, Player player)
	{
		sendMainPage(player, npc);
		return null;
	}

	@Override
	public String onTalk(Npc npc, Player player)
	{
		sendMainPage(player, npc);
		return null;
	}

	@Override
	public String onEvent(String event, Npc npc, Player player)
	{
		final CaravanManager mgr = CaravanManager.getInstance();

		if (event.startsWith("select_route_"))
		{
			final String routeName = event.substring("select_route_".length());
			try
			{
				final CaravanRoute route = CaravanRoute.valueOf(routeName);
				sendCargoSelectionPage(player, npc, route);
			}
			catch (Exception e)
			{
				player.sendMessage("[Caravane] Route inconnue.");
			}
			return null;
		}

		if (event.startsWith("start_"))
		{
			final String[] parts = event.substring("start_".length()).split("_", 2);
			if (parts.length == 2)
			{
				try
				{
					final CaravanRoute route = CaravanRoute.valueOf(parts[0]);
					final CargoType cargo = CargoType.valueOf(parts[1]);
					mgr.startMission(player, route, cargo);
				}
				catch (Exception e)
				{
					player.sendMessage("[Caravane] Paramètres de mission invalides.");
				}
			}
			return null;
		}

		if ("status".equals(event))
		{
			sendStatusPage(player, npc);
			return null;
		}

		if ("cancel".equals(event))
		{
			mgr.cancelMission(player, "Mission abandonnée volontairement.");
			sendMainPage(player, npc);
			return null;
		}

		if ("return".equals(event))
		{
			sendMainPage(player, npc);
			return null;
		}

		return null;
	}

	// =========================================================================
	// Pages HTML
	// =========================================================================

	private void sendMainPage(Player player, Npc npc)
	{
		final CaravanManager mgr = CaravanManager.getInstance();
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><body>");
		sb.append("<center><br><font color=\"LEVEL\">Maître de Caravane</font><br>");
		sb.append("<font color=\"aaaaaa\">Caravanes Marchandes d'Elmoreden</font></center><br>");

		if (mgr.hasActiveMission(player.getObjectId()))
		{
			final ActiveMission mission = mgr.getActiveMission(player.getObjectId());
			final long remainMin = mission.getRemainingMs() / 60_000;
			sb.append("<br>Vous avez une mission en cours :<br1>");
			sb.append("<font color=\"LEVEL\">" + mission.getCargoType().getLabel() + "</font> vers <font color=\"LEVEL\">" + mission.getRoute().getLabel() + "</font><br1>");
			sb.append("Temps restant : <font color=\"ff6600\">" + remainMin + " min</font><br><br>");
			sb.append("<center>");
			sb.append("<button value=\"Statut\" action=\"bypass -h Quest CaravanMasterAI status\" width=120 height=25 back=\"L2UI_ct1.button_df\" fore=\"L2UI_ct1.button_df\">");
			sb.append("<button value=\"Abandonner\" action=\"bypass -h Quest CaravanMasterAI cancel\" width=120 height=25 back=\"L2UI_ct1.button_df\" fore=\"L2UI_ct1.button_df\">");
			sb.append("</center>");
		}
		else
		{
			sb.append("Voyageur ! Les routes marchandes d'Elmoreden ont besoin de convoyeurs courageux.<br>");
			sb.append("Choisissez votre Buffle, chargez-le de marchandises et livrez-les à destination.<br>");
			sb.append("Mais prenez garde... les bandits rôdent sur les chemins.<br><br>");

			if (!player.hasPet() || !mgr.isBuffalo(player.getSummon()))
			{
				sb.append("<font color=\"ff0000\">Vous devez invoquer votre Buffle de Charge pour accepter une mission.</font><br><br>");
			}
			else
			{
				final int completed = mgr.getCompletedCountThisWeek(player.getObjectId());
				sb.append("Missions cette semaine : <font color=\"LEVEL\">" + completed + " / 9</font><br><br>");
				sb.append("<font color=\"LEVEL\">Choisissez une destination :</font><br><br>");
				sb.append("<table width=280>");

				sb.append("<tr><td><font color=\"aaaaaa\">— Routes courtes (1h) —</font></td></tr>");
				appendRouteButton(sb, CaravanRoute.DION, player);
				appendRouteButton(sb, CaravanRoute.OREN, player);

				sb.append("<tr><td><br><font color=\"aaaaaa\">— Routes moyennes (1h30) —</font></td></tr>");
				appendRouteButton(sb, CaravanRoute.HEINE, player);
				appendRouteButton(sb, CaravanRoute.ADEN, player);

				sb.append("<tr><td><br><font color=\"aaaaaa\">— Routes longues (2h) —</font></td></tr>");
				appendRouteButton(sb, CaravanRoute.GODDARD, player);
				appendRouteButton(sb, CaravanRoute.GLUDIN, player);

				sb.append("</table>");
			}
		}

		sb.append("</body></html>");

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	private void appendRouteButton(StringBuilder sb, CaravanRoute route, Player player)
	{
		sb.append("<tr><td>");
		sb.append("<button value=\"" + route.getLabel() + "\" action=\"bypass -h Quest CaravanMasterAI select_route_" + route.name() + "\" width=200 height=25 back=\"L2UI_ct1.button_df\" fore=\"L2UI_ct1.button_df\">");
		sb.append("</td></tr>");
	}

	private void sendCargoSelectionPage(Player player, Npc npc, CaravanRoute route)
	{
		final CaravanManager mgr = CaravanManager.getInstance();
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><body>");
		sb.append("<center><br><font color=\"LEVEL\">Route vers " + route.getLabel() + "</font></center><br>");

		final String[] distLabels = {"Courte", "Moyenne", "Longue"};
		sb.append("Distance : <font color=\"LEVEL\">" + distLabels[route.getDistanceIndex()] + "</font><br>");
		sb.append("Temps imparti : <font color=\"LEVEL\">" + (route.getTimerMs() / 60_000) + " minutes</font><br><br>");

		sb.append("<font color=\"LEVEL\">Choisissez votre cargaison :</font><br><br>");

		for (CargoType cargo : CargoType.values())
		{
			final String missionKey = route.getDistanceIndex() + "_" + cargo.getDifficultyIndex();
			final boolean done = mgr.hasCompletedThisWeek(player.getObjectId(), missionKey);

			sb.append("<table width=280 bgcolor=\"111111\"><tr><td>");
			sb.append("<font color=\"LEVEL\">" + cargo.getLabel() + "</font>");

			if (done)
			{
				sb.append(" <font color=\"ff0000\">[Déjà fait]</font>");
			}

			sb.append("<br1>");
			sb.append("<font color=\"aaaaaa\">Ingrédients : " + getIngredientsText(cargo) + "</font><br1>");

			final int dist = route.getDistanceIndex();
			final int diff = cargo.getDifficultyIndex();
			sb.append("<font color=\"aaaaaa\">Récompense : " + CaravanManager.REWARD_IMPERIAL_COINS[dist][diff] + " PI");
			if (CaravanManager.REWARD_GOLD_BARS[dist][diff] > 0)
			{
				sb.append(" + " + CaravanManager.REWARD_GOLD_BARS[dist][diff] + " LO (guilde)");
			}
			sb.append("</font><br1>");

			if (!done)
			{
				sb.append("<center><button value=\"Charger\" action=\"bypass -h Quest CaravanMasterAI start_" + route.name() + "_" + cargo.name() + "\" width=120 height=25 back=\"L2UI_ct1.button_df\" fore=\"L2UI_ct1.button_df\"></center>");
			}

			sb.append("</td></tr></table><br>");
		}

		sb.append("<center><button value=\"Retour\" action=\"bypass -h Quest CaravanMasterAI return\" width=120 height=25 back=\"L2UI_ct1.button_df\" fore=\"L2UI_ct1.button_df\"></center>");
		sb.append("</body></html>");

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	private void sendStatusPage(Player player, Npc npc)
	{
		final CaravanManager mgr = CaravanManager.getInstance();
		final ActiveMission mission = mgr.getActiveMission(player.getObjectId());
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><body>");
		sb.append("<center><br><font color=\"LEVEL\">Statut de Mission</font></center><br>");

		if (mission == null)
		{
			sb.append("Aucune mission en cours.<br>");
		}
		else
		{
			final long remainMin = mission.getRemainingMs() / 60_000;
			final long remainSec = (mission.getRemainingMs() % 60_000) / 1000;
			sb.append("Cargaison : <font color=\"LEVEL\">" + mission.getCargoType().getLabel() + "</font><br1>");
			sb.append("Destination : <font color=\"LEVEL\">" + mission.getRoute().getLabel() + "</font><br1>");
			sb.append("Temps restant : <font color=\"ff6600\">" + remainMin + " min " + remainSec + " sec</font><br><br>");

			if (player.hasPet() && mgr.isBuffalo(player.getSummon()) && !player.getSummon().isDead())
			{
				sb.append("<font color=\"00ff00\">Buffle : OK</font><br>");
			}
			else
			{
				sb.append("<font color=\"ff0000\">Buffle : PROBLÈME — Invoquez votre Buffle !</font><br>");
			}
		}

		sb.append("</body></html>");

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	private String getIngredientsText(CargoType cargo)
	{
		switch (cargo)
		{
			case RAW_MATERIALS: return "Stem ×500, Varnish ×200, Animal Skin ×200";
			case CRYSTALS: return "Crystal B ×50, Crystal A ×20";
			case WEAPONS: return "Oriharukon Ore ×100, Charcoal ×50, Mold Glue ×20, Thons ×10";
			default: return "";
		}
	}

	public static void main(String[] args)
	{
		new CaravanMasterAI();
	}
}
