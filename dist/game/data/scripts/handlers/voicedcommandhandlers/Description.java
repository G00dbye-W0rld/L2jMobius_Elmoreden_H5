package handlers.voicedcommandhandlers;

import org.l2jmobius.gameserver.data.sql.CharInfoTable;
import org.l2jmobius.gameserver.handler.IBypassHandler;
import org.l2jmobius.gameserver.handler.IVoicedCommandHandler;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Creature;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;

/**
 * Voiced command handler pour gerer les descriptions RP des personnages Commandes disponibles: - .desc : Affiche votre propre description - .desc [nom] : Affiche la description d'un autre joueur - .setdesc [texte] : Definit votre description
 * @author Harda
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
		"voiced_desc_new",
		"voiced_desc_save",
		"voiced_desc_clear",
		"voiced_desc_clear_confirm",
		"voiced_desc"
	};
	
	// Limite de caracteres pour eviter les abus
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
	 * Gere la commande .desc [nom_joueur]
	 */
	private void handleDescCommand(Player activeChar, String params)
	{
		Player target = activeChar;
		String targetName = activeChar.getName();
		
		// Si un nom est specifie, chercher ce joueur
		if ((params != null) && !params.isEmpty())
		{
			target = World.getInstance().getPlayer(params.trim());
			targetName = params.trim();
			
			if (target == null)
			{
				// Verifier si le joueur existe en base (hors ligne)
				if (!CharInfoTable.getInstance().doesCharNameExist(targetName))
				{
					activeChar.sendMessage("Le joueur '" + targetName + "' n'existe pas.");
					return;
				}
				
				activeChar.sendMessage("Le joueur '" + targetName + "' n'est pas connecte.");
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
				// AMeLIORATION : Au lieu d'un simple message, ouvrir directement la fenêtre d'edition
				activeChar.sendMessage("Vous n'avez pas encore de description. Creons-en une !");
				showEditWindowEmpty(activeChar);
				return;
			}
			else
			{
				activeChar.sendMessage(targetName + " n'a pas encore de description.");
				return;
			}
		}
		
		// Affichage de la description dans une fenêtre HTML stylee
		showDescriptionWindow(activeChar, targetName, description);
	}
	
	/**
	 * Gere la commande .setdesc [description]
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
			activeChar.sendMessage("Votre description a ete supprimee.");
			return;
		}
		
		if (params.length() > MAX_DESCRIPTION_LENGTH)
		{
			activeChar.sendMessage("Votre description est trop longue. Maximum " + MAX_DESCRIPTION_LENGTH + " caracteres.");
			return;
		}
		
		// Filtrage basique contre les balises HTML dangereuses
		String cleanDescription = sanitizeDescription(params.trim());
		
		activeChar.getVariables().set("player_description", cleanDescription);
		activeChar.sendMessage("Votre description a ete mise a jour !");
		activeChar.sendMessage("Aperçu: " + cleanDescription.substring(0, Math.min(50, cleanDescription.length())) + (cleanDescription.length() > 50 ? "..." : ""));
	}
	
	/**
	 * Affiche la description dans une fenêtre HTML stylee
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
			// AMeLIORATION : Ajout d'un bouton "Nouvelle description" pour creer une description vide
			buttons = "<table><tr>" + "<td><button value=\"Modifier\" action=\"bypass -h voiced_desc_edit\" " + "width=75 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>" + "<td width=10></td>" + "<td><button value=\"Nouvelle\" action=\"bypass -h voiced_desc_new\" " + "width=75 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>" + "<td width=10></td>" + "<td><button value=\"Fermer\" action=\"bypass -h npc_0_Close\" " + "width=75 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>" + "</tr></table>";
		}
		else
		{
			// Pour les autres joueurs, juste fermer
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
	 * Nettoie et securise la description
	 */
	private String sanitizeDescription(String description)
	{
		// echappe les caracteres XML dangereux mais conserve les balises autorisees
		String clean = description.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
		
		// Restaure les balises autorisees et supprime les dangereuses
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
		else if (command.equals("voiced_desc_new"))
		{
			// NOUVEAU : Fenêtre d'edition avec description vide
			showEditWindowEmpty(player);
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
			// AMeLIORATION : Confirmation avant suppression
			showConfirmClearWindow(player);
			return true;
		}
		else if (command.equals("voiced_desc_clear_confirm"))
		{
			player.getVariables().remove("player_description");
			player.sendMessage("Votre description a ete supprimee.");
			// Ouvrir directement l'editeur pour en creer une nouvelle
			showEditWindowEmpty(player);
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
	 * Affiche la fenêtre d'edition de description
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
	 * Affiche la fenêtre d'edition avec description vide
	 */
	private void showEditWindowEmpty(Player player)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage();
		html.setFile(player, "data/html/common/description_edit.htm");
		
		html.replace("%current_desc%", ""); // Description vide
		html.replace("%pc_name%", player.getName());
		
		player.sendPacket(html);
	}
	
	/**
	 * Affiche une fenêtre de confirmation pour la suppression
	 */
	private void showConfirmClearWindow(Player player)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage();
		
		StringBuilder sb = new StringBuilder();
		sb.append("<html><title>Confirmation</title><body>");
		sb.append("<table border=0 cellpadding=0 cellspacing=0 width=292 height=200>");
		sb.append("<tr><td background=\"L2UI_CH3.refinewnd_back_Pattern\">");
		sb.append("<table border=0 cellpadding=15 cellspacing=0 width=262>");
		sb.append("<tr><td>");
		
		sb.append("<center>");
		sb.append("<font name=\"hs12\" color=\"LEVEL\">Confirmation</font><br>");
		sb.append("<img src=\"L2UI.SquareWhite\" width=230 height=1>");
		sb.append("</center><br>");
		
		sb.append("<center><font color=\"B09878\">");
		sb.append("Êtes-vous sûr de vouloir supprimer<br>votre description RP ?");
		sb.append("</font></center><br><br>");
		
		sb.append("<center>");
		sb.append("<table><tr>");
		sb.append("<td><button value=\"Oui\" action=\"bypass -h voiced_desc_clear_confirm\" ");
		sb.append("width=75 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>");
		sb.append("<td width=20></td>");
		sb.append("<td><button value=\"Non\" action=\"bypass -h voiced_desc\" ");
		sb.append("width=75 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>");
		sb.append("</tr></table>");
		sb.append("</center>");
		
		sb.append("</td></tr></table>");
		sb.append("</td></tr></table>");
		sb.append("</body></html>");
		
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}
	
	/**
	 * Sauvegarde la description depuis l'interface
	 */
	private void handleSaveDescription(Player player, String params)
	{
		if ((params == null) || params.trim().isEmpty())
		{
			player.sendMessage("Votre description ne peut pas etre vide.");
			showEditWindow(player);
			return;
		}
		
		if (params.length() > MAX_DESCRIPTION_LENGTH)
		{
			player.sendMessage("Votre description est trop longue. Maximum " + MAX_DESCRIPTION_LENGTH + " caracteres.");
			showEditWindow(player);
			return;
		}
		
		String cleanDescription = sanitizeDescription(params.trim());
		player.getVariables().set("player_description", cleanDescription);
		player.sendMessage("Votre description a ete sauvegardee !");
		
		// Retour a l'affichage de la description
		handleDescCommand(player, "");
	}
}