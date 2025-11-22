package ai.others.GuildReferent;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

import org.l2jmobius.commons.database.DatabaseFactory;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;

import ai.AbstractNpcAI;

/**
 * NPC Référent de la Guilde des Aventuriers Permet de consulter les fiches RP publiques (et privées selon droits)
 * @author Harda
 */
public class GuildReferent extends AbstractNpcAI
{
	private static final int NPC_ID = 901010; // ID du NPC
	
	public GuildReferent()
	{
		addStartNpc(NPC_ID);
		addTalkId(NPC_ID);
		addFirstTalkId(NPC_ID);
	}
	
	@Override
	public String onEvent(String event, Npc npc, Player player)
	{
		if (event.startsWith("viewProfile_"))
		{
			try
			{
				int charObjId = Integer.parseInt(event.substring(12));
				showFullProfile(player, charObjId);
			}
			catch (NumberFormatException e)
			{
				player.sendMessage("Erreur lors de la consultation de la fiche.");
				showMainPage(player);
			}
		}
		else if (event.startsWith("main"))
		{
			showMainPage(player);
		}
		else
		{
			showMainPage(player);
		}
		
		return null;
	}
	
	@Override
	public String onFirstTalk(Npc npc, Player player)
	{
		return showMainPage(player);
	}
	
	/**
	 * Affiche la page principale avec la liste des fiches disponibles
	 */
	private String showMainPage(Player player)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage();
		
		StringBuilder sb = new StringBuilder();
		sb.append("<html><title>Référent de la Guilde des Aventuriers</title><body>");
		sb.append("<center>");
		sb.append("<img src=\"L2UI_CH3.herotower_deco\" width=256 height=32>");
		sb.append("<br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Archives de la Guilde</font>");
		sb.append("<br>");
		sb.append("<img src=\"L2UI.SquareWhite\" width=260 height=1>");
		sb.append("</center>");
		sb.append("<br>");
		
		sb.append("<font color=\"B09878\">Bienvenue, aventurier !</font>");
		sb.append("<br><br>");
		sb.append("Je conserve ici les récits des membres de notre guilde. Consultez leurs histoires si elles sont partagées.");
		sb.append("<br><br>");
		
		List<PublicProfile> profiles = getPublicProfiles(player);
		
		if (profiles.isEmpty())
		{
			sb.append("<center><font color=\"808080\">Aucune fiche n’est disponible pour le moment.</font></center>");
		}
		else
		{
			sb.append("<center><font color=\"LEVEL\">Fiches disponibles :</font></center><br>");
			sb.append("<table width=280 border=0 cellpadding=2 cellspacing=0>");
			
			for (PublicProfile profile : profiles)
			{
				sb.append("<tr>");
				sb.append("<td width=200><font color=\"C5C5C5\">").append(profile.characterName);
				
				if (!profile.isPublic)
				{
					sb.append(" <font color=\"999999\">[Privée]</font>");
				}
				
				sb.append("</font></td>");
				sb.append("<td width=80 align=right>");
				sb.append("<button value=\"Consulter\" action=\"bypass -h Quest GuildReferent viewProfile_").append(profile.charObjId).append("\" width=75 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\">");
				sb.append("</td>");
				sb.append("</tr>");
			}
			
			sb.append("</table>");
		}
		
		sb.append("<br><br><center>");
		sb.append("<button value=\"Fermer\" action=\"bypass -h npc_0_Close\" width=75 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\">");
		sb.append("</center></body></html>");
		
		html.setHtml(sb.toString());
		player.sendPacket(html);
		return null;
	}
	
	/**
	 * Affiche la fiche complète d’un personnage
	 */
	private String showFullProfile(Player viewer, int charObjId)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage();
		
		FullProfile profile = getFullProfile(viewer, charObjId);
		
		if (profile == null)
		{
			viewer.sendMessage("Cette fiche n’existe pas ou n’est pas accessible.");
			return showMainPage(viewer);
		}
		
		StringBuilder sb = new StringBuilder();
		sb.append("<html><title>Fiche de ").append(profile.characterName).append("</title><body>");
		sb.append("<center>");
		sb.append("<img src=\"L2UI_CH3.herotower_deco\" width=256 height=32>");
		sb.append("<br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">").append(profile.characterName).append("</font>");
		sb.append("<br>");
		sb.append("<img src=\"L2UI.SquareWhite\" width=260 height=1>");
		sb.append("</center><br>");
		
		// Informations de base
		sb.append("<table width=280 border=0 cellpadding=2>");
		sb.append("<tr><td width=100><font color=\"B09878\">Race :</font></td><td>").append(formatRace(profile.race)).append("</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Métier :</font></td><td>").append(profile.characterClass != null ? profile.characterClass : "Inconnu").append("</td></tr>");
		sb.append("</table><br>");
		
		// Sections RP
		if (notEmpty(profile.appearance))
		{
			sb.append("<center><font color=\"LEVEL\">Apparence</font></center><br>");
			sb.append("<font color=\"C5C5C5\">").append(profile.appearance).append("</font><br><br>");
		}
		
		if (notEmpty(profile.traits))
		{
			sb.append("<center><font color=\"LEVEL\">Traits de caractère</font></center><br>");
			sb.append("<font color=\"C5C5C5\">").append(profile.traits).append("</font><br><br>");
		}
		
		if (notEmpty(profile.origin))
		{
			sb.append("<center><font color=\"LEVEL\">Origine</font></center><br>");
			sb.append("<font color=\"C5C5C5\">").append(profile.origin).append("</font><br><br>");
		}
		
		if (notEmpty(profile.background))
		{
			sb.append("<center><font color=\"LEVEL\">Histoire</font></center><br>");
			sb.append("<font color=\"C5C5C5\">").append(formatLongText(profile.background)).append("</font><br><br>");
		}
		
		if (notEmpty(profile.goals))
		{
			sb.append("<center><font color=\"LEVEL\">Objectifs</font></center><br>");
			sb.append("<font color=\"C5C5C5\">").append(formatLongText(profile.goals)).append("</font><br><br>");
		}
		
		sb.append("<br><center>");
		sb.append("<button value=\"Retour\" action=\"bypass -h Quest GuildReferent main " + viewer.getLastQuestNpcObject() + "\" width=75 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\">");
		sb.append("</center></body></html>");
		
		html.setHtml(sb.toString());
		viewer.sendPacket(html);
		return null;
	}
	
	/**
	 * Récupère toutes les fiches disponibles selon le rôle du joueur
	 */
	private List<PublicProfile> getPublicProfiles(Player player)
	{
		List<PublicProfile> profiles = new ArrayList<>();
		
		StringBuilder sql = new StringBuilder();
		sql.append("SELECT cp.char_obj_id, cp.character_name, cp.is_public ");
		sql.append("FROM character_profiles cp ");
		sql.append("INNER JOIN characters c ON cp.char_obj_id = c.charId ");
		
		// Condition selon les droits
		if (player.isGM())
		{
			sql.append("WHERE 1=1 ");
		}
		else
		{
			sql.append("WHERE (cp.is_public = 1 OR cp.account_name = ?) ");
		}
		
		sql.append("ORDER BY cp.character_name ASC");
		
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(sql.toString()))
		{
			if (!player.isGM())
			{
				ps.setString(1, player.getAccountName());
			}
			
			try (ResultSet rs = ps.executeQuery())
			{
				while (rs.next())
				{
					PublicProfile profile = new PublicProfile();
					profile.charObjId = rs.getInt("char_obj_id");
					profile.characterName = rs.getString("character_name");
					profile.isPublic = rs.getInt("is_public") == 1;
					profiles.add(profile);
				}
			}
		}
		catch (Exception e)
		{
			e.printStackTrace();
		}
		
		return profiles;
	}
	
	/**
	 * Récupère la fiche complète selon les droits du joueur
	 */
	private FullProfile getFullProfile(Player viewer, int charObjId)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("SELECT account_name, character_name, race, class, appearance, traits, origin, background, goals, is_public " + "FROM character_profiles WHERE char_obj_id = ?"))
		{
			ps.setInt(1, charObjId);
			
			try (ResultSet rs = ps.executeQuery())
			{
				if (rs.next())
				{
					boolean isPublic = rs.getInt("is_public") == 1;
					String ownerAccount = rs.getString("account_name");
					
					// Vérification d’accès
					if (!isPublic && !viewer.isGM() && !viewer.getAccountName().equals(ownerAccount))
					{
						return null;
					}
					
					FullProfile profile = new FullProfile();
					profile.characterName = rs.getString("character_name");
					profile.race = rs.getString("race");
					profile.characterClass = rs.getString("class");
					profile.appearance = rs.getString("appearance");
					profile.traits = rs.getString("traits");
					profile.origin = rs.getString("origin");
					profile.background = rs.getString("background");
					profile.goals = rs.getString("goals");
					profile.isPublic = isPublic;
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
	
	/** Vérifie qu’un texte n’est pas vide */
	private boolean notEmpty(String text)
	{
		return (text != null) && !text.trim().isEmpty();
	}
	
	/** Formate le nom de la race */
	private String formatRace(String race)
	{
		if (race == null)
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
	
	/** Formate les textes longs */
	private String formatLongText(String text)
	{
		if (text == null)
		{
			return "";
		}
		return text.replace("\n", "<br>");
	}
	
	/** Classe : résumé de profil */
	private static class PublicProfile
	{
		int charObjId;
		String characterName;
		boolean isPublic;
	}
	
	/** Classe : fiche complète */
	private static class FullProfile
	{
		String characterName;
		String race;
		String characterClass;
		String appearance;
		String traits;
		String origin;
		String background;
		String goals;
		boolean isPublic;
	}
	
	public static void main(String[] args)
	{
		new GuildReferent();
	}
}
