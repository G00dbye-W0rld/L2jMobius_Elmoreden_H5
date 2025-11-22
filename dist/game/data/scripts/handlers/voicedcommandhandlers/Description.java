package handlers.voicedcommandhandlers;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

import org.l2jmobius.commons.database.DatabaseFactory;
import org.l2jmobius.gameserver.data.sql.CharInfoTable;
import org.l2jmobius.gameserver.handler.IBypassHandler;
import org.l2jmobius.gameserver.handler.IVoicedCommandHandler;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Creature;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;

/**
 * Commande .desc pour observer l'apparence d'un personnage Récupère et modifie l'apparence depuis character_profiles.appearance Affiche uniquement l'apparence physique visible (anti-metagaming) Permet l'édition en jeu via .setdesc pour modifier la colonne appearance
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
		"voiced_desc_save",
		"voiced_desc_clear",
		"voiced_desc_clear_confirm",
		"voiced_desc"
	};
	
	// Limite de caractères (max du champ appearance dans la BDD : 150)
	private static final int MAX_DESCRIPTION_LENGTH = 150;
	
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
		Player target = null;
		String targetName = null;
		
		// Si un nom est spécifié, chercher ce joueur
		if ((params != null) && !params.isEmpty())
		{
			target = World.getInstance().getPlayer(params.trim());
			
			if (target == null)
			{
				// Vérifier si le joueur existe en base (hors ligne)
				if (!CharInfoTable.getInstance().doesCharNameExist(params.trim()))
				{
					activeChar.sendMessage("Le joueur '" + params.trim() + "' n'existe pas.");
					return;
				}
				
				activeChar.sendMessage("Le joueur '" + params.trim() + "' n'est pas connecté.");
				return;
			}
			
			targetName = target.getName();
		}
		// Si pas de paramètre, vérifier si le joueur a une cible
		else if ((activeChar.getTarget() != null) && (activeChar.getTarget() instanceof Player))
		{
			target = (Player) activeChar.getTarget();
			targetName = target.getName();
		}
		// Sinon, afficher sa propre description
		else
		{
			target = activeChar;
			targetName = activeChar.getName();
		}
		
		// Message RP visible par tous les joueurs proches
		if (target != activeChar)
		{
			activeChar.broadcastPacket(new org.l2jmobius.gameserver.network.serverpackets.CreatureSay(activeChar, org.l2jmobius.gameserver.network.enums.ChatType.GENERAL, activeChar.getName(), "*observe attentivement " + targetName + "*"));
		}
		
		// Récupérer l'apparence depuis la BDD externe
		CharacterProfile profile = getCharacterProfile(target.getObjectId());
		
		// Si aucune fiche n'existe
		if ((profile == null) || ((profile.appearance == null) || profile.appearance.trim().isEmpty()))
		{
			if (target == activeChar)
			{
				activeChar.sendMessage("Vous n'avez pas encore de description d'apparence.");
				activeChar.sendMessage("Créez une fiche sur le site ou utilisez .setdesc [description]");
			}
			else
			{
				activeChar.sendMessage(targetName + " n'a pas encore de description.");
			}
			return;
		}
		
		// Afficher la fenêtre HTML
		showDescriptionWindow(activeChar, targetName, profile, target == activeChar);
	}
	
	/**
	 * Récupère le profil depuis la BDD via DatabaseFactory
	 */
	private CharacterProfile getCharacterProfile(int charObjId)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("SELECT character_name, race, class, appearance FROM character_profiles WHERE char_obj_id = ?"))
		{
			ps.setInt(1, charObjId);
			
			try (ResultSet rs = ps.executeQuery())
			{
				if (rs.next())
				{
					CharacterProfile profile = new CharacterProfile();
					profile.characterName = rs.getString("character_name");
					profile.race = rs.getString("race");
					profile.characterClass = rs.getString("class");
					profile.appearance = rs.getString("appearance");
					return profile;
				}
			}
		}
		catch (Exception e)
		{
			e.printStackTrace();
		}
		
		return null;
	}
	
	/**
	 * Gère la commande .setdesc [description] pour édition de l'apparence
	 */
	private void handleSetDescCommand(Player activeChar, String params)
	{
		if ((params == null) || params.trim().isEmpty())
		{
			activeChar.sendMessage("Usage: .setdesc [description de votre apparence]");
			activeChar.sendMessage("Pour supprimer: .setdesc clear");
			return;
		}
		
		if (params.trim().equalsIgnoreCase("clear"))
		{
			if (updateAppearance(activeChar.getObjectId(), ""))
			{
				activeChar.sendMessage("Votre apparence a été supprimée.");
			}
			else
			{
				activeChar.sendMessage("Erreur lors de la suppression. Avez-vous une fiche liée ?");
			}
			return;
		}
		
		if (params.length() > MAX_DESCRIPTION_LENGTH)
		{
			activeChar.sendMessage("Description trop longue. Maximum " + MAX_DESCRIPTION_LENGTH + " caractères.");
			return;
		}
		
		String cleanDescription = sanitizeDescription(params.trim());
		
		if (updateAppearance(activeChar.getObjectId(), cleanDescription))
		{
			activeChar.sendMessage("Votre apparence a été mise à jour !");
			activeChar.sendMessage("Aperçu: " + cleanDescription.substring(0, Math.min(50, cleanDescription.length())) + (cleanDescription.length() > 50 ? "..." : ""));
		}
		else
		{
			activeChar.sendMessage("Erreur lors de la mise à jour. Vérifiez que votre fiche est liée à votre personnage.");
		}
	}
	
	/**
	 * Met à jour la colonne appearance dans la BDD via DatabaseFactory
	 */
	private boolean updateAppearance(int charObjId, String appearance)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("UPDATE character_profiles SET appearance = ? WHERE char_obj_id = ?"))
		{
			ps.setString(1, appearance);
			ps.setInt(2, charObjId);
			
			int rowsAffected = ps.executeUpdate();
			return rowsAffected > 0;
		}
		catch (Exception e)
		{
			e.printStackTrace();
			return false;
		}
	}
	
	/**
	 * Affiche la fenêtre de description
	 */
	private void showDescriptionWindow(Player player, String targetName, CharacterProfile profile, boolean isOwner)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage();
		
		StringBuilder sb = new StringBuilder();
		sb.append("<html><title>Observation</title><body>");
		sb.append("<center>");
		sb.append("<img src=\"L2UI_CH3.herotower_deco\" width=256 height=32>");
		sb.append("<br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Observation de ").append(targetName).append("</font>");
		sb.append("<br>");
		sb.append("<img src=\"L2UI.SquareWhite\" width=260 height=1>");
		sb.append("</center>");
		sb.append("<br>");
		
		// Informations de base
		sb.append("<table width=280 border=0>");
		sb.append("<tr><td width=100><font color=\"B09878\">Nom :</font></td><td>").append(profile.characterName != null ? profile.characterName : targetName).append("</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Race :</font></td><td>").append(formatRace(profile.race)).append("</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Métier :</font></td><td>").append(profile.characterClass != null ? profile.characterClass : "Inconnu").append("</td></tr>");
		sb.append("</table>");
		sb.append("<br>");
		
		// Apparence physique
		if ((profile.appearance != null) && !profile.appearance.trim().isEmpty())
		{
			sb.append("<center><font color=\"LEVEL\">Apparence</font></center>");
			sb.append("<br>");
			sb.append("<font color=\"C5C5C5\">").append(formatText(profile.appearance)).append("</font>");
			sb.append("<br><br>");
		}
		else
		{
			sb.append("<center><font color=\"808080\">Aucune description physique</font></center>");
			sb.append("<br>");
		}
		
		sb.append("<br>");
		sb.append("<center>");
		
		// Boutons selon contexte
		if (isOwner)
		{
			sb.append("<table><tr>");
			sb.append("<td><button value=\"Modifier\" action=\"bypass -h voiced_desc_edit\" ");
			sb.append("width=75 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>");
			sb.append("<td width=10></td>");
			sb.append("<td><button value=\"Fermer\" action=\"bypass -h npc_0_Close\" ");
			sb.append("width=75 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>");
			sb.append("</tr></table>");
		}
		else
		{
			sb.append("<button value=\"Fermer\" action=\"bypass -h npc_0_Close\" ");
			sb.append("width=75 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\">");
		}
		
		sb.append("</center>");
		sb.append("</body></html>");
		
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}
	
	/**
	 * Formate le nom de la race en français
	 */
	private String formatRace(String race)
	{
		if ((race == null) || race.isEmpty())
		{
			return "Inconnue";
		}
		
		switch (race)
		{
			case "Human":
				return "Humain";
			case "Elf":
				return "Elfe";
			case "DarkElf":
				return "Elfe Noir";
			case "Orc":
				return "Orc";
			case "Dwarf":
				return "Nain";
			case "Kamael":
				return "Kamael";
			default:
				return race;
		}
	}
	
	/**
	 * Formate le texte pour l'affichage HTML
	 */
	private String formatText(String text)
	{
		if (text == null)
		{
			return "";
		}
		
		String formatted = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
		
		formatted = formatted.replace("\n", "<br>").replace("\r", "");
		
		return formatted;
	}
	
	/**
	 * Nettoie la description
	 */
	private String sanitizeDescription(String description)
	{
		if (description == null)
		{
			return "";
		}
		
		String clean = description.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
		
		clean = clean.replace("[script]", "").replace("[/script]", "").replace("javascript:", "");
		
		return clean;
	}
	
	@Override
	public String[] getVoicedCommandList()
	{
		return VOICED_COMMANDS;
	}
	
	// === GESTION DES BYPASS (édition en jeu) ===
	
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
			showConfirmClearWindow(player);
			return true;
		}
		else if (command.equals("voiced_desc_clear_confirm"))
		{
			if (updateAppearance(player.getObjectId(), ""))
			{
				player.sendMessage("Votre apparence a été supprimée.");
			}
			else
			{
				player.sendMessage("Erreur lors de la suppression.");
			}
			handleDescCommand(player, "");
			return true;
		}
		else if (command.equals("voiced_desc"))
		{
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
	 * Affiche la fenêtre d'édition
	 */
	private void showEditWindow(Player player)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage();
		
		CharacterProfile profile = getCharacterProfile(player.getObjectId());
		String currentDesc = ((profile != null) && (profile.appearance != null)) ? profile.appearance : "";
		
		String htmlContent = "<html><title>Édition</title><body>" + "<center>" + "<font name=\"hs12\" color=\"LEVEL\">Édition de votre apparence</font><br>" + "<img src=\"L2UI.SquareWhite\" width=260 height=1>" + "</center><br>" + "<font color=\"B09878\">Description physique visible (max 150 car.) :</font><br>" + "<multiedit var=\"desc\" width=260 height=80>" + currentDesc + "</multiedit><br>" + "<font color=\"808080\" size=\"10\">Cette description sera visible par les autres joueurs via .desc</font><br><br>" + "<center>" + "<table><tr>" + "<td><button value=\"Sauver\" action=\"bypass -h voiced_desc_save $desc\" width=90 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>" + "<td width=5></td>" + "<td><button value=\"Effacer\" action=\"bypass -h voiced_desc_clear\" width=75 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>" + "<td width=5></td>" + "<td><button value=\"Annuler\" action=\"bypass -h voiced_desc\" width=75 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>" + "</tr></table>" + "</center>" + "</body></html>";
		
		html.setHtml(htmlContent);
		player.sendPacket(html);
	}
	
	/**
	 * Fenêtre de confirmation de suppression
	 */
	private void showConfirmClearWindow(Player player)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage();
		
		StringBuilder sb = new StringBuilder();
		sb.append("<html><title>Confirmation</title><body>");
		sb.append("<center>");
		sb.append("<font name=\"hs12\" color=\"LEVEL\">Confirmation</font><br>");
		sb.append("<img src=\"L2UI.SquareWhite\" width=230 height=1>");
		sb.append("</center><br>");
		
		sb.append("<center><font color=\"B09878\">");
		sb.append("Êtes-vous sûr de vouloir supprimer<br>votre description d'apparence ?");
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
		
		sb.append("</body></html>");
		
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}
	
	/**
	 * Sauvegarde la description dans la BDD
	 */
	private void handleSaveDescription(Player player, String params)
	{
		if ((params == null) || params.trim().isEmpty())
		{
			player.sendMessage("La description ne peut pas être vide.");
			showEditWindow(player);
			return;
		}
		
		if (params.length() > MAX_DESCRIPTION_LENGTH)
		{
			player.sendMessage("Description trop longue. Maximum " + MAX_DESCRIPTION_LENGTH + " caractères.");
			showEditWindow(player);
			return;
		}
		
		String cleanDescription = sanitizeDescription(params.trim());
		
		if (updateAppearance(player.getObjectId(), cleanDescription))
		{
			player.sendMessage("Votre apparence a été sauvegardée !");
			handleDescCommand(player, "");
		}
		else
		{
			player.sendMessage("Erreur lors de la sauvegarde. Vérifiez que votre fiche est liée à votre personnage.");
			showEditWindow(player);
		}
	}
	
	/**
	 * Classe interne pour stocker les données du profil
	 */
	private static class CharacterProfile
	{
		String characterName;
		String race;
		String characterClass;
		String appearance;
	}
}