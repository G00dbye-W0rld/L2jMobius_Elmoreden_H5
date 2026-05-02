/*
 * Copyright (c) 2013 L2jMobius
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be
 * included in all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR
 * IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */
package handlers.communityboard;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.logging.Logger;

import org.l2jmobius.commons.database.DatabaseFactory;
import org.l2jmobius.gameserver.handler.CommunityBoardHandler;
import org.l2jmobius.gameserver.handler.IWriteBoardHandler;
import org.l2jmobius.gameserver.model.actor.Player;

/**
 * Forum Roleplay – textes narratifs/RP stockés dans cb_rp_posts.
 * Supporte les emojis via la syntaxe :nom: (ex: :star:, :sword:).
 */
public class RoleplayForumBoard implements IWriteBoardHandler
{
	private static final Logger LOGGER = Logger.getLogger(RoleplayForumBoard.class.getName());

	private static final int POSTS_PER_PAGE = 10;

	private static volatile boolean _tableReady = false;

	// Noms des emojis L2UI_EPIC disponibles
	private static final String[] EMOJI_NAMES =
	{
		"bawi", "bo", "box", "clover", "cross", "cross_sword", "crown", "crystal",
		"diamond", "dragon", "friend", "gawi", "hammer", "heart_01", "heart_02",
		"magic_circle", "moon", "potion", "present", "sack", "scroll01", "scroll02",
		"shield", "siren", "skull", "spade", "star", "sun", "sword", "sword_and_shield",
		"target", "thumb", "trumpet", "wing", "wolf"
	};

	private static final String[] COMMANDS =
	{
		"_bbsrpforum"
	};

	@Override
	public String[] getCommunityBoardCommands()
	{
		return COMMANDS;
	}

	// -------------------------------------------------------------------------
	// Initialisation de la table DB
	// -------------------------------------------------------------------------

	private static void ensureTable()
	{
		if (_tableReady)
		{
			return;
		}
		synchronized (RoleplayForumBoard.class)
		{
			if (_tableReady)
			{
				return;
			}
			try (Connection con = DatabaseFactory.getConnection();
				PreparedStatement ps = con.prepareStatement(
					"CREATE TABLE IF NOT EXISTS `cb_rp_posts` (" +
					"`id` INT NOT NULL AUTO_INCREMENT," +
					"`player_name` VARCHAR(35) NOT NULL," +
					"`player_obj_id` INT NOT NULL DEFAULT 0," +
					"`title` VARCHAR(128) NOT NULL," +
					"`content` TEXT NOT NULL," +
					"`posted_at` BIGINT NOT NULL," +
					"PRIMARY KEY (`id`)" +
					") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"))
			{
				ps.execute();
				_tableReady = true;
				LOGGER.info("RoleplayForumBoard: Table cb_rp_posts prête.");
			}
			catch (Exception e)
			{
				LOGGER.severe("RoleplayForumBoard: Impossible de créer la table cb_rp_posts: " + e.getMessage());
			}
		}
	}

	// -------------------------------------------------------------------------
	// Routing des commandes bypass
	// -------------------------------------------------------------------------

	@Override
	public boolean parseCommunityBoardCommand(String command, Player player)
	{
		ensureTable();
		String returnHtml;

		if (command.equals("_bbsrpforum"))
		{
			CommunityBoardHandler.getInstance().addBypass(player, "Forum RP", command);
			returnHtml = buildTopicList(player, 1);
		}
		else if (command.startsWith("_bbsrpforum;list;"))
		{
			final int page = Integer.parseInt(command.substring("_bbsrpforum;list;".length()));
			returnHtml = buildTopicList(player, Math.max(1, page));
		}
		else if (command.startsWith("_bbsrpforum;read;"))
		{
			final int postId = Integer.parseInt(command.substring("_bbsrpforum;read;".length()));
			returnHtml = buildPostView(player, postId);
		}
		else if (command.equals("_bbsrpforum;new"))
		{
			returnHtml = buildNewTopicForm();
		}
		else if (command.startsWith("_bbsrpforum;del;"))
		{
			final int postId = Integer.parseInt(command.substring("_bbsrpforum;del;".length()));
			deletePost(player, postId);
			returnHtml = buildTopicList(player, 1);
		}
		else
		{
			returnHtml = buildTopicList(player, 1);
		}

		CommunityBoardHandler.separateAndSend(returnHtml, player);
		return true;
	}

	// -------------------------------------------------------------------------
	// Handler écriture (Write RoleplayForum crea 0 Title Content _)
	// -------------------------------------------------------------------------

	@Override
	public boolean writeCommunityBoardCommand(Player player, String arg1, String arg2, String arg3, String arg4, String arg5)
	{
		ensureTable();
		if ("crea".equals(arg1))
		{
			final String title = (arg3 != null) ? arg3.trim() : "";
			final String content = (arg4 != null) ? arg4.trim() : "";
			if (title.isEmpty() || content.isEmpty())
			{
				player.sendMessage("Le titre et le contenu sont obligatoires.");
			}
			else if (title.length() > 128)
			{
				player.sendMessage("Le titre ne peut pas dépasser 128 caractères.");
			}
			else
			{
				createPost(player, title, content);
			}
		}

		CommunityBoardHandler.separateAndSend(buildTopicList(player, 1), player);
		return true;
	}

	// -------------------------------------------------------------------------
	// Opérations JDBC
	// -------------------------------------------------------------------------

	private static void createPost(Player player, String title, String content)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"INSERT INTO cb_rp_posts (player_name, player_obj_id, title, content, posted_at) VALUES (?,?,?,?,?)"))
		{
			ps.setString(1, player.getName());
			ps.setInt(2, player.getObjectId());
			ps.setString(3, title);
			ps.setString(4, content);
			ps.setLong(5, System.currentTimeMillis());
			ps.execute();
		}
		catch (Exception e)
		{
			LOGGER.warning("RoleplayForumBoard: Erreur création post: " + e.getMessage());
			player.sendMessage("Erreur lors de la publication du récit.");
		}
	}

	private static void deletePost(Player player, int postId)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement check = con.prepareStatement(
				"SELECT player_name, player_obj_id FROM cb_rp_posts WHERE id=?"))
		{
			check.setInt(1, postId);
			try (ResultSet rs = check.executeQuery())
			{
				if (!rs.next())
				{
					return;
				}
				final int ownerObjId = rs.getInt("player_obj_id");
				final String ownerName = rs.getString("player_name");
				if (!player.isGM() && player.getObjectId() != ownerObjId && !player.getName().equals(ownerName))
				{
					player.sendMessage("Vous ne pouvez supprimer que vos propres récits.");
					return;
				}
			}
			try (PreparedStatement del = con.prepareStatement("DELETE FROM cb_rp_posts WHERE id=?"))
			{
				del.setInt(1, postId);
				del.execute();
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("RoleplayForumBoard: Erreur suppression post " + postId + ": " + e.getMessage());
		}
	}

	private static int getPostCount()
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("SELECT COUNT(*) FROM cb_rp_posts");
			ResultSet rs = ps.executeQuery())
		{
			if (rs.next())
			{
				return rs.getInt(1);
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("RoleplayForumBoard: Erreur count: " + e.getMessage());
		}
		return 0;
	}

	// -------------------------------------------------------------------------
	// Construction HTML – liste des récits
	// -------------------------------------------------------------------------

	private static String buildTopicList(Player player, int page)
	{
		final StringBuilder sb = new StringBuilder(6000);
		sb.append(buildPageHeader(false));

		sb.append("<table width=680><tr>");
		sb.append("<td width=32 align=center><img src=\"L2UI_EPIC.emoji_scroll01\" width=32 height=32></td>");
		sb.append("<td align=left><font color=f8ab3a>FORUM ROLEPLAY</font>&nbsp;<font color=9A8B75>- Chroniques d'Elmoreden</font></td>");
		sb.append("<td align=right><button value=\"Nouveau recit\" action=\"bypass _bbsrpforum;new\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=110 height=23/></td>");
		sb.append("</tr></table>");
		sb.append("<br1>");
		sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
		sb.append("<br1>");

		sb.append("<table width=680 bgcolor=1a1a1a><tr>");
		sb.append("<td width=390 align=center height=22><font color=9A8B75>TITRE</font></td>");
		sb.append("<td width=155 align=center><font color=9A8B75>AUTEUR</font></td>");
		sb.append("<td width=135 align=center><font color=9A8B75>DATE</font></td>");
		sb.append("</tr></table>");

		final int total = getPostCount();
		final SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yy");
		int shown = 0;
		final int offset = POSTS_PER_PAGE * (page - 1);

		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"SELECT id, player_name, title, posted_at FROM cb_rp_posts ORDER BY posted_at DESC LIMIT ? OFFSET ?"))
		{
			ps.setInt(1, POSTS_PER_PAGE);
			ps.setInt(2, offset);
			try (ResultSet rs = ps.executeQuery())
			{
				while (rs.next())
				{
					final int id = rs.getInt("id");
					final String name = rs.getString("player_name");
					final String title = rs.getString("title");
					final long postedAt = rs.getLong("posted_at");
					final String bg = (shown % 2 == 0) ? "131313" : "1c1c1c";
					sb.append("<table width=680 bgcolor=").append(bg).append("><tr>");
					sb.append("<td width=390 align=left height=22><font color=CDB38B>&nbsp;&nbsp;<a action=\"bypass _bbsrpforum;read;").append(id).append("\">").append(escHtml(title)).append("</a></font></td>");
					sb.append("<td width=155 align=center><font color=9A8B75>").append(escHtml(name)).append("</font></td>");
					sb.append("<td width=135 align=center><font color=9A8B75>").append(sdf.format(new Date(postedAt))).append("</font></td>");
					sb.append("</tr></table>");
					shown++;
				}
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("RoleplayForumBoard: Erreur chargement liste: " + e.getMessage());
		}

		if (shown == 0)
		{
			sb.append("<table width=680><tr><td align=center height=50><font color=9A8B75>Aucun recit pour l'instant. Soyez le premier a ecrire !</font></td></tr></table>");
		}

		for (int i = shown; i < POSTS_PER_PAGE; i++)
		{
			final String bg = (i % 2 == 0) ? "131313" : "1c1c1c";
			sb.append("<table width=680 bgcolor=").append(bg).append("><tr><td height=22></td></tr></table>");
		}

		final int totalPages = Math.max(1, (total + POSTS_PER_PAGE - 1) / POSTS_PER_PAGE);
		sb.append("<table width=680><tr><td align=center height=24>");
		if (page > 1)
		{
			sb.append("<button action=\"bypass _bbsrpforum;list;").append(page - 1).append("\" back=\"l2ui_ch3.prev1_down\" fore=\"l2ui_ch3.prev1\" width=16 height=16/>&nbsp;");
		}
		for (int i = 1; (i <= totalPages) && (i <= 10); i++)
		{
			if (i == page)
			{
				sb.append("&nbsp;<font color=f8ab3a>").append(i).append("</font>&nbsp;");
			}
			else
			{
				sb.append("&nbsp;<a action=\"bypass _bbsrpforum;list;").append(i).append("\"><font color=CDB38B>").append(i).append("</font></a>&nbsp;");
			}
		}
		if (page < totalPages)
		{
			sb.append("&nbsp;<button action=\"bypass _bbsrpforum;list;").append(page + 1).append("\" back=\"l2ui_ch3.next1_down\" fore=\"l2ui_ch3.next1\" width=16 height=16/>");
		}
		sb.append("</td></tr></table>");

		sb.append(buildPageFooter());
		return sb.toString();
	}

	// -------------------------------------------------------------------------
	// Construction HTML – lecture d'un récit
	// -------------------------------------------------------------------------

	private static String buildPostView(Player player, int postId)
	{
		final StringBuilder sb = new StringBuilder(6000);
		sb.append(buildPageHeader(true));

		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"SELECT id, player_name, player_obj_id, title, content, posted_at FROM cb_rp_posts WHERE id=?"))
		{
			ps.setInt(1, postId);
			try (ResultSet rs = ps.executeQuery())
			{
				if (!rs.next())
				{
					sb.append("<table width=680><tr><td align=center height=40><font color=9A8B75>Recit introuvable.</font></td></tr></table>");
					sb.append("<table width=680><tr><td align=center><button value=\"Retour\" action=\"bypass _bbsrpforum\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=80 height=23/></td></tr></table>");
					sb.append(buildPageFooter());
					return sb.toString();
				}

				final int ownerObjId = rs.getInt("player_obj_id");
				final String ownerName = rs.getString("player_name");
				final String title = rs.getString("title");
				final String content = rs.getString("content");
				final long postedAt = rs.getLong("posted_at");
				final SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy HH:mm");

				sb.append("<table width=680><tr>");
				sb.append("<td width=32 align=center><img src=\"L2UI_EPIC.emoji_scroll01\" width=32 height=32></td>");
				sb.append("<td align=left><font color=f8ab3a>").append(escHtml(title)).append("</font></td>");
				sb.append("</tr></table>");
				sb.append("<br1>");
				sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
				sb.append("<br1>");

				sb.append("<table width=680><tr>");
				sb.append("<td align=left><font color=9A8B75>par&nbsp;<font color=CDB38B>").append(escHtml(ownerName)).append("</font></font></td>");
				sb.append("<td align=right><font color=9A8B75>").append(sdf.format(new Date(postedAt))).append("</font></td>");
				sb.append("</tr></table>");
				sb.append("<br1>");
				sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
				sb.append("<br>");

				sb.append("<table width=680 bgcolor=131313><tr>");
				sb.append("<td width=20></td>");
				sb.append("<td width=640 align=left valign=top>");
				sb.append("<br><font color=CDB38B>").append(renderEmojis(escHtml(content).replace("\r\n", "<br1>").replace("\r", "<br1>").replace("\n", "<br1>"))).append("</font><br>");
				sb.append("</td>");
				sb.append("<td width=20></td>");
				sb.append("</tr></table>");
				sb.append("<br>");
				sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
				sb.append("<br1>");

				sb.append("<table width=680><tr>");
				sb.append("<td align=left><button value=\"Retour\" action=\"bypass _bbsrpforum\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=80 height=23/></td>");
				if (player.isGM() || player.getObjectId() == ownerObjId || player.getName().equals(ownerName))
				{
					sb.append("<td align=right><button value=\"Supprimer\" action=\"bypass _bbsrpforum;del;").append(postId).append("\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=80 height=23/></td>");
				}
				sb.append("</tr></table>");
				sb.append("<br>");
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("RoleplayForumBoard: Erreur lecture post " + postId + ": " + e.getMessage());
			sb.append("<table width=680><tr><td align=center><font color=9A8B75>Erreur de chargement.</font></td></tr></table>");
		}

		sb.append(buildPageFooter());
		return sb.toString();
	}

	// -------------------------------------------------------------------------
	// Construction HTML – formulaire de création
	// -------------------------------------------------------------------------

	private static String buildNewTopicForm()
	{
		final StringBuilder sb = new StringBuilder(5000);
		sb.append(buildPageHeader(false));

		sb.append("<table width=680><tr>");
		sb.append("<td width=32 align=center><img src=\"L2UI_EPIC.emoji_scroll01\" width=32 height=32></td>");
		sb.append("<td align=left><font color=f8ab3a>NOUVEAU RECIT</font>&nbsp;<font color=9A8B75>- Partagez votre histoire</font></td>");
		sb.append("</tr></table>");
		sb.append("<br1>");
		sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
		sb.append("<br>");

		sb.append("<table width=680 bgcolor=131313><tr><td align=center valign=top>");
		sb.append("<table width=650>");
		sb.append("<tr><td height=10></td></tr>");
		sb.append("<tr>");
		sb.append("<td width=80 align=right><font color=9A8B75>Titre :</font></td>");
		sb.append("<td width=10></td>");
		sb.append("<td width=560><edit var=\"Title\" width=555 height=13></td>");
		sb.append("</tr>");
		sb.append("<tr><td height=8></td></tr>");
		sb.append("<tr>");
		sb.append("<td width=80 align=right valign=top><font color=9A8B75>Recit :</font></td>");
		sb.append("<td width=10></td>");
		sb.append("<td width=560><MultiEdit var=\"Content\" width=555 height=230></td>");
		sb.append("</tr>");
		sb.append("<tr><td height=8></td></tr>");
		sb.append("<tr><td></td><td></td><td align=left>");
		sb.append("<button value=\"Publier\" action=\"Write RoleplayForum crea 0 Title Content _\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=80 height=23/>");
		sb.append("&nbsp;&nbsp;");
		sb.append("<button value=\"Annuler\" action=\"bypass _bbsrpforum\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=80 height=23/>");
		sb.append("</td></tr>");
		sb.append("<tr><td height=8></td></tr>");
		sb.append("</table></td></tr></table>");
		sb.append("<br1>");

		// Référence des emojis
		sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
		sb.append("<br1>");
		sb.append("<table width=680><tr><td align=center><font color=9A8B75>Emojis : tapez :nom: dans votre texte. Ex: :star: :sword: :crown:</font></td></tr></table>");
		sb.append("<br1>");
		sb.append("<table width=680 cellspacing=2><tr>");
		appendEmojiCell(sb, "star");
		appendEmojiCell(sb, "sword");
		appendEmojiCell(sb, "crown");
		appendEmojiCell(sb, "moon");
		appendEmojiCell(sb, "skull");
		appendEmojiCell(sb, "scroll01");
		appendEmojiCell(sb, "heart_01");
		appendEmojiCell(sb, "dragon");
		appendEmojiCell(sb, "wolf");
		appendEmojiCell(sb, "potion");
		sb.append("</tr><tr>");
		appendEmojiCell(sb, "magic_circle");
		appendEmojiCell(sb, "clover");
		appendEmojiCell(sb, "cross");
		appendEmojiCell(sb, "diamond");
		appendEmojiCell(sb, "shield");
		appendEmojiCell(sb, "spade");
		appendEmojiCell(sb, "sun");
		appendEmojiCell(sb, "thumb");
		appendEmojiCell(sb, "trumpet");
		appendEmojiCell(sb, "friend");
		sb.append("</tr></table>");
		sb.append("<br>");

		sb.append(buildPageFooter());
		return sb.toString();
	}

	private static void appendEmojiCell(StringBuilder sb, String name)
	{
		sb.append("<td align=center width=68>");
		sb.append("<img src=\"L2UI_EPIC.emoji_").append(name).append("\" width=20 height=20><br1>");
		sb.append("<font color=696969>:").append(name).append(":</font>");
		sb.append("</td>");
	}

	// -------------------------------------------------------------------------
	// Helpers HTML – structure EPIC commune
	// -------------------------------------------------------------------------

	private static final String NAV_BAR =
		"<table width=755 height=60 background=\"L2UI_EPIC.EventFestivalWnd_BgPattern\">" +
		"<tr><td align=center valign=top><br1>" +
		"<table width=740 height=58><tr>" +
		"<td width=30 align=center><img src=\"L2UI_EPIC.ClanIcon\" width=57 height=57></td>" +
		"<td width=108 align=center valign=middle><button value=\"Accueil\" action=\"bypass _bbshome\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=95 height=23/></td>" +
		"<td width=108 align=center valign=middle><button value=\"Buffer\" action=\"bypass _bbstop;buffer/main.html\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=95 height=23/></td>" +
		"<td width=108 align=center valign=middle><button value=\"Forum RP\" action=\"bypass _bbsrpforum\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=95 height=23/></td>" +
		"<td width=108 align=center valign=middle><button value=\"Online\" action=\"bypass _bbsonline\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=95 height=23/></td>" +
		"<td width=108 align=center valign=middle><button value=\"Compendium\" action=\"bypass _bbstop;compendium/main.html\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=95 height=23/></td>" +
		"<td width=108 align=center valign=middle><button value=\"Rumeurs\" action=\"bypass _bbsrumors\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=95 height=23/></td>" +
		"</tr></table>" +
		"</td></tr></table>" +
		"<br1>";

	private static String buildPageHeader(boolean scrollable)
	{
		if (scrollable)
		{
			return "<html><title>Community Board</title><body>" +
				"<br>" +
				"<table width=773><tr><td>" +
				"<table width=773 background=\"L2UI_EPIC.CollectionSystemMainBG\">" +
				"<tr><td valign=top align=center>" +
				NAV_BAR +
				"<table width=737 background=\"L2UI_EPIC.WorldSiegeWnd_Bg\">" +
				"<tr><td align=center valign=top>" +
				"<table width=721 cellspacing=0 cellpadding=0 background=\"L2UI_EPIC.EventFestivalWnd_BgPattern\">" +
				"<tr><td align=center valign=top>" +
				"<br>";
		}
		return "<html noscrollbar><title>Community Board</title><body>" +
			"<br>" +
			"<table width=773><tr><td>" +
			"<table width=773 height=496 background=\"L2UI_EPIC.CollectionSystemMainBG\">" +
			"<tr><td valign=top align=center>" +
			NAV_BAR +
			"<table width=737 height=410 background=\"L2UI_EPIC.WorldSiegeWnd_Bg\">" +
			"<tr><td align=center valign=top>" +
			"<table width=721 height=404 cellspacing=0 cellpadding=0 background=\"L2UI_EPIC.EventFestivalWnd_BgPattern\">" +
			"<tr><td align=center valign=top>" +
			"<br>";
	}

	private static String buildPageFooter()
	{
		return "</td></tr></table>" +
			"</td></tr></table>" +
			"</td></tr></table>" +
			"</td></tr></table>" +
			"</body></html>";
	}

	/** Remplace :nom: par l'image emoji correspondante. Appeler APRÈS escHtml(). */
	private static String renderEmojis(String text)
	{
		for (String name : EMOJI_NAMES)
		{
			text = text.replace(":" + name + ":", "<img src=\"L2UI_EPIC.emoji_" + name + "\" width=16 height=16>");
		}
		return text;
	}

	/** Échappe les caractères HTML dangereux dans les données utilisateur. */
	private static String escHtml(String text)
	{
		if (text == null)
		{
			return "";
		}
		return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}
}
