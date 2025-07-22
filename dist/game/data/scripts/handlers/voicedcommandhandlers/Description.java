package handlers.voicedcommandhandlers;

import org.l2jmobius.gameserver.data.sql.CharInfoTable;
import org.l2jmobius.gameserver.handler.IBypassHandler;
import org.l2jmobius.gameserver.handler.IVoicedCommandHandler;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Creature;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;

/**
 * Voiced command handler pour gérer les descriptions RP des personnages Commandes disponibles: - .desc : Affiche votre propre description - .desc [nom] : Affiche la description d'un autre joueur - .setdesc [texte] : Définit votre description
 */
public class Description implements IVoicedCommandHandler, IBypassHandler
{
	private static final String[] VOICED_COMMANDS =
	{
		"desc",
		"setdesc"
	};
	
	private static final String[] BYPASS_COMMANDS =
	{
		"voiced_desc_edit",
		"voiced_desc_save",
		"voiced_desc_clear",
		"voiced_desc"
	};
	
	// Limite de caractères pour éviter les abus
	private static final int MAX_DESCRIPTION_LENGTH = 500;
	
	@Override
	public boolean useVoicedCommand(String command, Player activeChar, String params)
	{
		if (command.equals("desc"))
		{
			handleDescCommand(activeChar, params);
		}
		else if (command.equals("setdesc"))
		{
			handleSetDescCommand(activeChar, params);
		}
		
		return true;
	}
	
	/**
	 * Gère la commande .desc [nom_joueur]
	 */
	private void handleDescCommand(Player activeChar, String params)
	{
		Player target = activeChar;
		String targetName = activeChar.getName();
		
		// Si un nom est spécifié, chercher ce joueur
		if ((params != null) && !params.isEmpty())
		{
			target = World.getInstance().getPlayer(params.trim());
			targetName = params.trim();
			
			if (target == null)
			{
				// Vérifier si le joueur existe en base (hors ligne)
				if (!CharInfoTable.getInstance().doesCharNameExist(targetName))
				{
					activeChar.sendMessage("Le joueur '" + targetName + "' n'existe pas.");
					return;
				}
				
				activeChar.sendMessage("Le joueur '" + targetName + "' n'est pas connecté.");
				return;
			}
			
			targetName = target.getName(); // Nom avec la bonne casse
		}
		
		// Utilisation de getVariables() au lieu de getVar()
		String description = target.getVariables().getString("player_description", "");
		
		if (description.trim().isEmpty())
		{
			if (target == activeChar)
			{
				activeChar.sendMessage("Vous n'avez pas encore défini de description. Utilisez .setdesc [votre description]");
			}
			else
			{
				activeChar.sendMessage(targetName + " n'a pas encore de description.");
			}
			return;
		}
		
		// Affichage de la description dans une fenêtre HTML stylée
		showDescriptionWindow(activeChar, targetName, description);
	}
	
	/**
	 * Gère la commande .setdesc [description]
	 */
	private void handleSetDescCommand(Player activeChar, String params)
	{
		if ((params == null) || params.trim().isEmpty())
		{
			activeChar.sendMessage("Usage: .setdesc [votre description RP]");
			activeChar.sendMessage("Pour supprimer votre description: .setdesc clear");
			return;
		}
		
		if (params.trim().equalsIgnoreCase("clear"))
		{
			activeChar.getVariables().remove("player_description");
			activeChar.sendMessage("Votre description a été supprimée.");
			return;
		}
		
		if (params.length() > MAX_DESCRIPTION_LENGTH)
		{
			activeChar.sendMessage("Votre description est trop longue. Maximum " + MAX_DESCRIPTION_LENGTH + " caractères.");
			return;
		}
		
		// Filtrage basique contre les balises HTML dangereuses
		String cleanDescription = sanitizeDescription(params.trim());
		
		activeChar.getVariables().set("player_description", cleanDescription);
		activeChar.sendMessage("Votre description a été mise à jour !");
		activeChar.sendMessage("Aperçu: " + cleanDescription.substring(0, Math.min(50, cleanDescription.length())) + (cleanDescription.length() > 50 ? "..." : ""));
	}
	
	/**
	 * Affiche la description dans une fenêtre HTML stylée
	 */
	private void showDescriptionWindow(Player player, String targetName, String description)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage();
		
		// Utilisation de setHtml au lieu de setFile
		html.setFile(player, "data/html/common/description.htm");
		
		// Remplacement des variables
		html.replace("%pc_name%", targetName);
		html.replace("%pc_desc%", formatDescription(description));
		
		// Boutons selon le contexte
		String buttons = "";
		if (targetName.equals(player.getName()))
		{
			// Si c'est sa propre description, proposer de la modifier
			buttons = "<button value=\"Modifier\" action=\"bypass -h voiced_desc_edit\" " + "width=75 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"><br>" + "<button value=\"Fermer\" action=\"bypass -h npc_0_Close\" " + "width=75 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\">";
		}
		else
		{
			// Sinon juste fermer
			buttons = "<button value=\"Fermer\" action=\"bypass -h npc_0_Close\" " + "width=75 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\">";
		}
		
		html.replace("%buttons%", buttons);
		
		player.sendPacket(html);
	}
	
	/**
	 * Formate la description pour l'affichage HTML
	 */
	private String formatDescription(String description)
	{
		return description.replace("\n", "<br>").replace("[br]", "<br>").replace("[b]", "<font color=\"LEVEL\">").replace("[/b]", "</font>").replace("[i]", "<font color=\"B09878\">").replace("[/i]", "</font>").replace("[center]", "<center>").replace("[/center]", "</center>");
	}
	
	/**
	 * Nettoie et sécurise la description
	 */
	private String sanitizeDescription(String description)
	{
		// Échappe les caractères XML dangereux mais conserve les balises autorisées
		String clean = description.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
		
		// Restaure les balises autorisées et supprime les dangereuses
		clean = clean.replace("&lt;br&gt;", "<br>").replace("[script]", "").replace("[/script]", "").replace("javascript:", "");
		
		return clean;
	}
	
	@Override
	public String[] getVoicedCommandList()
	{
		return VOICED_COMMANDS;
	}
	
	// Gestion des bypass pour l'interface HTML - signature correcte avec Creature
	@Override
	public boolean useBypass(String command, Player player, Creature bypassOrigin)
	{
		if (command.equals("voiced_desc_edit"))
		{
			showEditWindow(player);
			return true;
		}
		else if (command.startsWith("voiced_desc_save "))
		{
			String params = command.substring("voiced_desc_save ".length());
			handleSaveDescription(player, params);
			return true;
		}
		else if (command.equals("voiced_desc_clear"))
		{
			player.getVariables().remove("player_description");
			player.sendMessage("Votre description a été supprimée.");
			handleDescCommand(player, "");
			return true;
		}
		else if (command.startsWith("voiced_desc "))
		{
			// Gestion du bypass depuis l'interface HTML (bouton Annuler)
			String params = command.substring("voiced_desc ".length());
			handleDescCommand(player, params.equals(player.getName()) ? "" : params);
			return true;
		}
		else if (command.equals("voiced_desc"))
		{
			// Affichage de sa propre description
			handleDescCommand(player, "");
			return true;
		}
		
		return false;
	}
	
	@Override
	public String[] getBypassList()
	{
		return BYPASS_COMMANDS;
	}
	
	/**
	 * Affiche la fenêtre d'édition de description
	 */
	private void showEditWindow(Player player)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage();
		html.setFile(player, "data/html/common/description_edit.htm");
		
		String currentDesc = player.getVariables().getString("player_description", "");
		
		html.replace("%current_desc%", currentDesc);
		html.replace("%pc_name%", player.getName());
		
		player.sendPacket(html);
	}
	
	/**
	 * Sauvegarde la description depuis l'interface
	 */
	private void handleSaveDescription(Player player, String params)
	{
		if ((params == null) || params.trim().isEmpty())
		{
			player.sendMessage("Votre description ne peut pas être vide.");
			showEditWindow(player);
			return;
		}
		
		if (params.length() > MAX_DESCRIPTION_LENGTH)
		{
			player.sendMessage("Votre description est trop longue. Maximum " + MAX_DESCRIPTION_LENGTH + " caractères.");
			showEditWindow(player);
			return;
		}
		
		String cleanDescription = sanitizeDescription(params.trim());
		player.getVariables().set("player_description", cleanDescription);
		player.sendMessage("Votre description a été sauvegardée !");
		
		// Retour à l'affichage de la description
		handleDescCommand(player, "");
	}
}