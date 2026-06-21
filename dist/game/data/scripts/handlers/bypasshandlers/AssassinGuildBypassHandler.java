/*
 * This file is part of the L2J Mobius project.
 * 
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 * 
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * General Public License for more details.
 * 
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package handlers.bypasshandlers;

import java.util.StringTokenizer;
import java.util.logging.Logger;

import org.l2jmobius.gameserver.handler.IBypassHandler;
import org.l2jmobius.gameserver.model.actor.Creature;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;

import custom.events.TheHunt.AssassinGuildManagerDB;

/**
 * Bypass handler pour la Guilde des Assassins. Gère les inscriptions et désinscriptions via HTML.
 * @author Harda
 */
public class AssassinGuildBypassHandler implements IBypassHandler
{
	private static final Logger LOGGER = Logger.getLogger(AssassinGuildBypassHandler.class.getName());
	private static final boolean DEBUG = false;
	
	private static final String[] COMMANDS =
	{
		"AssassinGuild"
	};
	
	// Configuration
	private static final int ASSASSIN_GUILD_NPC = 90007;
	private static final int MIN_LEVEL_TO_JOIN = 52;
	private static final int REGISTRATION_FEE = 1000000;
	private static final int UNREGISTRATION_REFUND = 50000; // Remboursement partiel
	
	@Override
	public boolean useBypass(String command, Player player, Creature target)
	{
		if (!(target instanceof Npc))
		{
			LOGGER.fine("AssassinGuildBypassHandler: Target is not an NPC");
			return false;
		}
		
		final Npc npc = (Npc) target;
		
		if (npc.getId() != ASSASSIN_GUILD_NPC)
		{
			LOGGER.fine("AssassinGuildBypassHandler: Wrong NPC ID: " + npc.getId());
			return false;
		}
		
		if (DEBUG)
		{
			LOGGER.info("AssassinGuildBypassHandler: Processing command from player " + player.getName() + " at NPC " + npc.getId() + " - Command: " + command);
		}
		
		try
		{
			final StringTokenizer st = new StringTokenizer(command, " ");
			final String actualCommand = st.nextToken();
			
			if (!actualCommand.equalsIgnoreCase("AssassinGuild"))
			{
				return false;
			}
			
			// Affichage du menu principal si aucun paramètre
			if (!st.hasMoreTokens())
			{
				sendHtmlFile(player, npc, "assassin_guild_main");
				return true;
			}
			
			final String subCommand = st.nextToken();
			
			switch (subCommand.toLowerCase())
			{
				case "register":
				{
					return handleRegistration(player, npc);
				}
				case "confirm_register":
				{
					return handleConfirmRegistration(player, npc);
				}
				case "unregister":
				{
					return handleUnregistration(player, npc);
				}
				case "confirm_unregister":
				{
					return handleConfirmUnregistration(player, npc);
				}
				case "status":
				{
					return handleStatus(player, npc);
				}
				case "info":
				{
					return handleInfo(player, npc);
				}
				default:
				{
					LOGGER.warning("AssassinGuildBypassHandler: Unknown subcommand: " + subCommand);
					sendHtmlFile(player, npc, "assassin_guild_main");
					return true;
				}
			}
		}
		catch (Exception e)
		{
			LOGGER.severe("AssassinGuildBypassHandler: Exception in bypass handler: " + e.getMessage());
			e.printStackTrace();
			sendErrorMessage(player, npc, "Une erreur s'est produite lors du traitement de la commande.");
		}
		
		return false;
	}
	
	/**
	 * Gère la demande d'inscription initiale
	 */
	private boolean handleRegistration(Player player, Npc npc)
	{
		// Vérification du niveau minimum
		if (player.getLevel() < MIN_LEVEL_TO_JOIN)
		{
			sendHtmlFile(player, npc, "assassin_guild_level_too_low");
			return true;
		}
		
		// Vérification si déjà membre
		if (AssassinGuildManagerDB.isPlayerAssassin(player.getObjectId()))
		{
			sendHtmlFile(player, npc, "assassin_guild_already_member");
			return true;
		}
		
		// Vérification des adenas
		if (player.getAdena() < REGISTRATION_FEE)
		{
			sendHtmlFile(player, npc, "assassin_guild_not_enough_money");
			return true;
		}
		
		// Affichage de la confirmation
		sendHtmlFile(player, npc, "assassin_guild_confirm_register");
		return true;
	}
	
	/**
	 * Gère la confirmation d'inscription
	 */
	private boolean handleConfirmRegistration(Player player, Npc npc)
	{
		// Double vérification des conditions
		if (player.getLevel() < MIN_LEVEL_TO_JOIN)
		{
			sendHtmlFile(player, npc, "assassin_guild_level_too_low");
			return true;
		}
		
		if (AssassinGuildManagerDB.isPlayerAssassin(player.getObjectId()))
		{
			sendHtmlFile(player, npc, "assassin_guild_already_member");
			return true;
		}
		
		if (player.getAdena() < REGISTRATION_FEE)
		{
			sendHtmlFile(player, npc, "assassin_guild_not_enough_money");
			return true;
		}
		
		// Tentative d'inscription
		if (AssassinGuildManagerDB.addPlayerToGuild(player.getObjectId()))
		{
			// Prélèvement des adenas
			player.reduceAdena(ItemProcessType.BUY, REGISTRATION_FEE, player, true);
			
			// Confirmation d'inscription
			sendHtmlFile(player, npc, "assassin_guild_registered_success");
			
			LOGGER.info("AssassinGuildBypassHandler: Player " + player.getName() + " (" + player.getObjectId() + ") successfully joined the Assassin Guild");
			
			// Message de succès personnalisé
			player.sendMessage("Bienvenue dans la Guilde des Assassins !");
			player.sendMessage("Vous recevrez désormais des missions spéciales...");
		}
		else
		{
			sendErrorMessage(player, npc, "Une erreur s'est produite lors de votre inscription. Veuillez réessayer.");
			LOGGER.warning("AssassinGuildBypassHandler: Failed to add player " + player.getName() + " (" + player.getObjectId() + ") to assassin guild");
		}
		
		return true;
	}
	
	/**
	 * Gère la demande de désinscription initiale
	 */
	private boolean handleUnregistration(Player player, Npc npc)
	{
		// Vérification si membre
		if (!AssassinGuildManagerDB.isPlayerAssassin(player.getObjectId()))
		{
			sendHtmlFile(player, npc, "assassin_guild_not_member");
			return true;
		}
		
		// Affichage de la confirmation
		sendHtmlFile(player, npc, "assassin_guild_confirm_unregister");
		return true;
	}
	
	/**
	 * Gère la confirmation de désinscription
	 */
	private boolean handleConfirmUnregistration(Player player, Npc npc)
	{
		// Vérification si membre
		if (!AssassinGuildManagerDB.isPlayerAssassin(player.getObjectId()))
		{
			sendHtmlFile(player, npc, "assassin_guild_not_member");
			return true;
		}
		
		// Tentative de désinscription
		if (AssassinGuildManagerDB.removePlayerFromGuild(player.getObjectId()))
		{
			// Remboursement partiel
			player.getInventory().addAdena(ItemProcessType.REFUND, UNREGISTRATION_REFUND, player, true);
			
			// Confirmation de désinscription
			sendHtmlFile(player, npc, "assassin_guild_unregistered_success");
			
			LOGGER.info("AssassinGuildBypassHandler: Player " + player.getName() + " (" + player.getObjectId() + ") successfully left the Assassin Guild");
			
			// Message de confirmation personnalisé
			player.sendMessage("Vous avez quitté la Guilde des Assassins.");
			player.sendMessage("Remboursement partiel de " + UNREGISTRATION_REFUND + " adenas accordé.");
			player.sendMessage("Vous ne recevrez plus de missions spéciales.");
		}
		else
		{
			sendErrorMessage(player, npc, "Une erreur s'est produite lors de votre désinscription. Veuillez réessayer.");
			LOGGER.warning("AssassinGuildBypassHandler: Failed to remove player " + player.getName() + " (" + player.getObjectId() + ") from assassin guild");
		}
		
		return true;
	}
	
	/**
	 * Gère l'affichage du statut du joueur
	 */
	private boolean handleStatus(Player player, Npc npc)
	{
		if (AssassinGuildManagerDB.isPlayerAssassin(player.getObjectId()))
		{
			sendHtmlFile(player, npc, "assassin_guild_status_member");
		}
		else
		{
			sendHtmlFile(player, npc, "assassin_guild_status_not_member");
		}
		
		return true;
	}
	
	/**
	 * Gère l'affichage des informations générales
	 */
	private boolean handleInfo(Player player, Npc npc)
	{
		sendHtmlFile(player, npc, "assassin_guild_info");
		return true;
	}
	
	/**
	 * Envoie un fichier HTML au joueur avec les variables remplacées
	 */
	private void sendHtmlFile(Player player, Npc npc, String fileName)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		String path = "data/html/AssassinGuild/" + fileName + ".htm";
		
		if (DEBUG)
		{
			LOGGER.info("AssassinGuildBypassHandler: Sending HTML file: " + path + " to player " + player.getName());
		}
		
		html.setFile(player, path);
		
		// Variables de remplacement standard
		html.replace("%objectId%", String.valueOf(npc.getObjectId()));
		html.replace("%npcname%", npc.getName());
		html.replace("%playername%", player.getName());
		html.replace("%fee%", String.valueOf(REGISTRATION_FEE));
		html.replace("%refund%", String.valueOf(UNREGISTRATION_REFUND));
		html.replace("%minlevel%", String.valueOf(MIN_LEVEL_TO_JOIN));
		html.replace("%playerlevel%", String.valueOf(player.getLevel()));
		html.replace("%playeradena%", String.valueOf(player.getAdena()));
		
		// Variables spécifiques au statut
		boolean isAssassin = AssassinGuildManagerDB.isPlayerAssassin(player.getObjectId());
		html.replace("%ismember%", isAssassin ? "Oui" : "Non");
		html.replace("%totalassassins%", String.valueOf(AssassinGuildManagerDB.getTotalAssassinsCount()));

		// Variables de stats
		final int[] stats = AssassinGuildManagerDB.getPlayerStats(player.getObjectId());
		html.replace("%huntkills%", String.valueOf(stats[0]));
		html.replace("%huntsurvival%", String.valueOf(stats[1]));
		html.replace("%huntscount%", String.valueOf(stats[2]));

		// Variables conditionnelles
		if (player.getLevel() >= MIN_LEVEL_TO_JOIN)
		{
			html.replace("%levelcheck%", "<font color=\"00FF00\">✓</font>");
		}
		else
		{
			html.replace("%levelcheck%", "<font color=\"FF0000\">✗</font>");
		}
		
		if (player.getAdena() >= REGISTRATION_FEE)
		{
			html.replace("%adenacheck%", "<font color=\"00FF00\">✓</font>");
		}
		else
		{
			html.replace("%adenacheck%", "<font color=\"FF0000\">✗</font>");
		}
		
		player.sendPacket(html);
	}
	
	/**
	 * Envoie un message d'erreur simple au joueur
	 */
	private void sendErrorMessage(Player player, Npc npc, String message)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		
		StringBuilder sb = new StringBuilder();
		sb.append("<html><body>");
		sb.append("<title>Guilde des Assassins</title>");
		sb.append("<center>");
		sb.append("<img src=\"L2UI_CH3.herotower_deco\" width=256 height=32>");
		sb.append("<br><br>");
		sb.append("<font color=\"FF0000\">ERREUR</font>");
		sb.append("<br><br>");
		sb.append(message);
		sb.append("<br><br>");
		sb.append("<button value=\"Retour\" action=\"bypass -h AssassinGuild\" ");
		sb.append("width=80 height=21 back=\"L2UI_CT1.button_df\" fore=\"L2UI_CT1.button_df\">");
		sb.append("</center>");
		sb.append("</body></html>");
		
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}
	
	@Override
	public String[] getBypassList()
	{
		return COMMANDS;
	}
}