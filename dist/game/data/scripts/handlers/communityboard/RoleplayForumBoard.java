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
 * Catégories, emojis (:nom:), suppression auteur/GM.
 */
public class RoleplayForumBoard implements IWriteBoardHandler
{
	private static final Logger LOGGER = Logger.getLogger(RoleplayForumBoard.class.getName());

	private static final int POSTS_PER_PAGE = 10;
	private static volatile boolean _tableReady = false;

	// Catégories disponibles
	private static final String[][] CATEGORIES =
	{
		{ "chronique", "Chronique", "f8ab3a" },
		{ "journal", "Journal", "CDB38B" },
		{ "conte", "Conte", "9A8B75" },
		{ "prophetie", "Prophetie", "AA88CC" },
		{ "lettre", "Lettre", "88BBAA" },
		{ "autre", "Autre", "888888" }
	};

	// Emojis disponibles (nom = suffixe de L2UI_EPIC.emoji_<nom>)
	private static final String[] EMOJI_NAMES =
	{
		"bawi", "bo", "box", "clover", "cross", "cross_sword", "crown", "crystal",
		"diamond", "dragon", "friend", "gawi", "hammer", "heart_01", "heart_02",
		"magic_circle", "moon", "potion", "present", "sack", "scroll01", "scroll02",
		"shield", "siren", "skull", "spade", "star", "sun", "sword", "sword_and_shield",
		"target", "thumb", "trumpet", "wing", "wolf"
	};

	private static final String[] COMMANDS = { "_bbsrpforum" };

	@Override
	public String[] getCommunityBoardCommands()
	{
		return COMMANDS;
	}

	// -------------------------------------------------------------------------
	// Initialisation DB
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
			try (Connection con = DatabaseFactory.getConnection())
			{
				// Création de la table principale
				try (PreparedStatement ps = con.prepareStatement(
					"CREATE TABLE IF NOT EXISTS `cb_rp_posts` (" +
					"`id` INT NOT NULL AUTO_INCREMENT," +
					"`player_name` VARCHAR(35) NOT NULL," +
					"`player_obj_id` INT NOT NULL DEFAULT 0," +
					"`category` VARCHAR(30) NOT NULL DEFAULT 'autre'," +
					"`title` VARCHAR(128) NOT NULL," +
					"`content` TEXT NOT NULL," +
					"`posted_at` BIGINT NOT NULL," +
					"PRIMARY KEY (`id`)" +
					") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"))
				{
					ps.execute();
				}
				// Migration : ajout de la colonne category si absente
				try (PreparedStatement ps = con.prepareStatement(
					"ALTER TABLE cb_rp_posts ADD COLUMN `category` VARCHAR(30) NOT NULL DEFAULT 'autre'"))
				{
					ps.execute();
					LOGGER.info("RoleplayForumBoard: Colonne 'category' ajoutee a cb_rp_posts.");
				}
				catch (Exception ignored)
				{
					// Colonne déjà présente – normal après première exécution
				}
				_tableReady = true;
				LOGGER.info("RoleplayForumBoard: Table cb_rp_posts prete.");
			}
			catch (Exception e)
			{
				LOGGER.severe("RoleplayForumBoard: Impossible d'initialiser cb_rp_posts: " + e.getMessage());
			}
		}
	}

	// -------------------------------------------------------------------------
	// Routing bypass
	// -------------------------------------------------------------------------

	@Override
	public boolean parseCommunityBoardCommand(String command, Player player)
	{
		ensureTable();
		String html;

		if (command.equals("_bbsrpforum"))
		{
			CommunityBoardHandler.getInstance().addBypass(player, "Forum RP", command);
			html = buildTopicList(player, 1, null);
		}
		else if (command.startsWith("_bbsrpforum;list;"))
		{
			final String[] parts = command.substring("_bbsrpforum;list;".length()).split(";", 2);
			final int page = parseInt(parts[0], 1);
			final String cat = (parts.length > 1) ? parts[1] : null;
			html = buildTopicList(player, Math.max(1, page), cat);
		}
		else if (command.startsWith("_bbsrpforum;read;"))
		{
			html = buildPostView(player, parseInt(command.substring("_bbsrpforum;read;".length()), -1));
		}
		else if (command.startsWith("_bbsrpforum;new"))
		{
			// _bbsrpforum;new ou _bbsrpforum;new;<categorie>
			final String cat = command.length() > "_bbsrpforum;new;".length() - 1
				? command.substring("_bbsrpforum;new;".length())
				: null;
			html = (cat == null || cat.isEmpty()) ? buildCategorySelect() : buildNewTopicForm(cat);
		}
		else if (command.startsWith("_bbsrpforum;del;"))
		{
			final int id = parseInt(command.substring("_bbsrpforum;del;".length()), -1);
			if (id > 0)
			{
				deletePost(player, id);
			}
			html = buildTopicList(player, 1, null);
		}
		else
		{
			html = buildTopicList(player, 1, null);
		}

		CommunityBoardHandler.separateAndSend(html, player);
		return true;
	}

	// -------------------------------------------------------------------------
	// Handler écriture : Write RoleplayForum crea <categorie> rp_title rp_content _
	// -------------------------------------------------------------------------

	@Override
	public boolean writeCommunityBoardCommand(Player player, String arg1, String arg2, String arg3, String arg4, String arg5)
	{
		ensureTable();
		LOGGER.info("RoleplayForumBoard: write recu – arg1=[" + arg1 + "] arg2=[" + arg2 + "] title_len=" + (arg3 != null ? arg3.length() : -1) + " content_len=" + (arg4 != null ? arg4.length() : -1));

		if ("crea".equals(arg1))
		{
			final String category = (arg2 != null && !arg2.trim().isEmpty()) ? arg2.trim() : "autre";
			final String title = (arg3 != null) ? arg3.trim() : "";
			final String content = (arg4 != null) ? arg4.trim() : "";

			if (title.isEmpty() || content.isEmpty())
			{
				player.sendMessage("[Forum RP] Le titre et le contenu sont obligatoires.");
			}
			else if (title.length() > 128)
			{
				player.sendMessage("[Forum RP] Le titre ne peut depasser 128 caracteres.");
			}
			else
			{
				createPost(player, category, title, content);
			}
		}

		CommunityBoardHandler.separateAndSend(buildTopicList(player, 1, null), player);
		return true;
	}

	// -------------------------------------------------------------------------
	// Opérations JDBC
	// -------------------------------------------------------------------------

	private static void createPost(Player player, String category, String title, String content)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"INSERT INTO cb_rp_posts (player_name, player_obj_id, category, title, content, posted_at) VALUES (?,?,?,?,?,?)",
				PreparedStatement.RETURN_GENERATED_KEYS))
		{
			ps.setString(1, player.getName());
			ps.setInt(2, player.getObjectId());
			ps.setString(3, category);
			ps.setString(4, title);
			ps.setString(5, content);
			ps.setLong(6, System.currentTimeMillis());
			final int rows = ps.executeUpdate();
			if (rows > 0)
			{
				LOGGER.info("RoleplayForumBoard: Post cree par " + player.getName() + " – cat=" + category + " titre=[" + title + "]");
			}
			else
			{
				LOGGER.warning("RoleplayForumBoard: INSERT n'a modifie aucune ligne !");
				player.sendMessage("[Forum RP] Erreur lors de la publication.");
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("RoleplayForumBoard: Erreur creation post: " + e.getMessage());
			player.sendMessage("[Forum RP] Erreur lors de la publication: " + e.getMessage());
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
				if (!player.isGM() && player.getObjectId() != rs.getInt("player_obj_id") && !player.getName().equals(rs.getString("player_name")))
				{
					player.sendMessage("[Forum RP] Vous ne pouvez supprimer que vos propres recits.");
					return;
				}
			}
			try (PreparedStatement del = con.prepareStatement("DELETE FROM cb_rp_posts WHERE id=?"))
			{
				del.setInt(1, postId);
				del.execute();
				LOGGER.info("RoleplayForumBoard: Post " + postId + " supprime par " + player.getName());
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("RoleplayForumBoard: Erreur suppression post " + postId + ": " + e.getMessage());
		}
	}

	private static int getPostCount(String category)
	{
		final String sql = (category == null)
			? "SELECT COUNT(*) FROM cb_rp_posts"
			: "SELECT COUNT(*) FROM cb_rp_posts WHERE category=?";
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(sql))
		{
			if (category != null)
			{
				ps.setString(1, category);
			}
			try (ResultSet rs = ps.executeQuery())
			{
				if (rs.next())
				{
					return rs.getInt(1);
				}
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("RoleplayForumBoard: Erreur count: " + e.getMessage());
		}
		return 0;
	}

	// -------------------------------------------------------------------------
	// Construction HTML – sélection de catégorie
	// -------------------------------------------------------------------------

	private static String buildCategorySelect()
	{
		final StringBuilder sb = new StringBuilder(3000);
		sb.append(buildPageHeader(false));

		sb.append("<table width=680><tr>");
		sb.append("<td width=32 align=center><img src=\"L2UI_EPIC.emoji_scroll01\" width=32 height=32></td>");
		sb.append("<td align=left><font color=f8ab3a>NOUVEAU RECIT</font>&nbsp;<font color=9A8B75>- Choisissez une categorie</font></td>");
		sb.append("</tr></table>");
		sb.append("<br1>");
		sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
		sb.append("<br>");

		sb.append("<table width=680><tr><td align=center><font color=9A8B75>Quelle est la nature de votre ecrit ?</font></td></tr></table>");
		sb.append("<br>");

		// Grille de catégories 3×2
		sb.append("<table width=500 align=center cellspacing=8><tr>");
		int col = 0;
		for (String[] cat : CATEGORIES)
		{
			if (col == 3)
			{
				sb.append("</tr><tr>");
				col = 0;
			}
			sb.append("<td align=center>");
			sb.append("<button value=\"").append(cat[1]).append("\" action=\"bypass _bbsrpforum;new;").append(cat[0]).append("\"");
			sb.append(" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=130 height=28/>");
			sb.append("</td>");
			col++;
		}
		sb.append("</tr></table>");
		sb.append("<br>");

		sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
		sb.append("<br1>");
		sb.append("<table width=680><tr><td align=left>");
		sb.append("<button value=\"Retour\" action=\"bypass _bbsrpforum\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=80 height=23/>");
		sb.append("</td></tr></table>");

		sb.append(buildPageFooter());
		return sb.toString();
	}

	// -------------------------------------------------------------------------
	// Construction HTML – liste des récits
	// -------------------------------------------------------------------------

	private static String buildTopicList(Player player, int page, String filterCat)
	{
		final StringBuilder sb = new StringBuilder(7000);
		sb.append(buildPageHeader(false));

		// Titre + bouton nouveau
		sb.append("<table width=680><tr>");
		sb.append("<td width=32 align=center><img src=\"L2UI_EPIC.emoji_scroll01\" width=32 height=32></td>");
		sb.append("<td align=left><font color=f8ab3a>FORUM ROLEPLAY</font>&nbsp;<font color=9A8B75>- Chroniques d'Elmoreden</font></td>");
		sb.append("<td align=right><button value=\"Nouveau recit\" action=\"bypass _bbsrpforum;new\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=110 height=23/></td>");
		sb.append("</tr></table>");
		sb.append("<br1>");
		sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");

		// Filtres par catégorie
		sb.append("<table width=680><tr><td align=center height=26>");
		sb.append("<a action=\"bypass _bbsrpforum\"><font color=").append(filterCat == null ? "f8ab3a" : "9A8B75").append(">Tous</font></a>");
		for (String[] cat : CATEGORIES)
		{
			final boolean active = cat[0].equals(filterCat);
			sb.append("&nbsp;|&nbsp;<a action=\"bypass _bbsrpforum;list;1;").append(cat[0]).append("\">");
			sb.append("<font color=").append(active ? cat[2] : "9A8B75").append(">").append(cat[1]).append("</font></a>");
		}
		sb.append("</td></tr></table>");
		sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
		sb.append("<br1>");

		// En-têtes
		sb.append("<table width=680 bgcolor=1a1a1a><tr>");
		sb.append("<td width=80 align=center height=22><font color=9A8B75>CATEGORIE</font></td>");
		sb.append("<td width=310 align=center><font color=9A8B75>TITRE</font></td>");
		sb.append("<td width=155 align=center><font color=9A8B75>AUTEUR</font></td>");
		sb.append("<td width=135 align=center><font color=9A8B75>DATE</font></td>");
		sb.append("</tr></table>");

		final int total = getPostCount(filterCat);
		final SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yy");
		int shown = 0;
		final int offset = POSTS_PER_PAGE * (page - 1);
		final String sql = (filterCat == null)
			? "SELECT id, player_name, player_obj_id, category, title, posted_at FROM cb_rp_posts ORDER BY posted_at DESC LIMIT ? OFFSET ?"
			: "SELECT id, player_name, player_obj_id, category, title, posted_at FROM cb_rp_posts WHERE category=? ORDER BY posted_at DESC LIMIT ? OFFSET ?";

		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(sql))
		{
			if (filterCat != null)
			{
				ps.setString(1, filterCat);
				ps.setInt(2, POSTS_PER_PAGE);
				ps.setInt(3, offset);
			}
			else
			{
				ps.setInt(1, POSTS_PER_PAGE);
				ps.setInt(2, offset);
			}
			try (ResultSet rs = ps.executeQuery())
			{
				while (rs.next())
				{
					final int id = rs.getInt("id");
					final String name = rs.getString("player_name");
					final int ownerObjId = rs.getInt("player_obj_id");
					final String cat = rs.getString("category");
					final String title = rs.getString("title");
					final long postedAt = rs.getLong("posted_at");
					final String catColor = getCatColor(cat);
					final String bg = (shown % 2 == 0) ? "131313" : "1c1c1c";
					sb.append("<table width=680 bgcolor=").append(bg).append("><tr>");
					sb.append("<td width=80 align=center height=22><font color=").append(catColor).append("><small>").append(getCatLabel(cat)).append("</small></font></td>");
					sb.append("<td width=310 align=left><font color=CDB38B>&nbsp;<a action=\"bypass _bbsrpforum;read;").append(id).append("\">").append(escHtml(title)).append("</a></font></td>");
					sb.append("<td width=155 align=center><font color=9A8B75>").append(escHtml(name)).append("</font></td>");
					sb.append("<td width=135 align=center><font color=9A8B75>").append(sdf.format(new Date(postedAt)));
					// Bouton suppression pour l'auteur et les GMs
					if (player.isGM() || player.getObjectId() == ownerObjId || player.getName().equals(name))
					{
						sb.append("&nbsp;<a action=\"bypass _bbsrpforum;del;").append(id).append("\"><font color=882222>[X]</font></a>");
					}
					sb.append("</font></td>");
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
			sb.append("<table width=680><tr><td align=center height=50><font color=9A8B75>Aucun recit dans cette categorie. Soyez le premier !</font></td></tr></table>");
		}

		for (int i = shown; i < POSTS_PER_PAGE; i++)
		{
			sb.append("<table width=680 bgcolor=").append((i % 2 == 0) ? "131313" : "1c1c1c").append("><tr><td height=22></td></tr></table>");
		}

		// Pagination
		final int totalPages = Math.max(1, (total + POSTS_PER_PAGE - 1) / POSTS_PER_PAGE);
		final String pageBase = "_bbsrpforum;list;" ;
		final String catSuffix = (filterCat != null) ? ";" + filterCat : "";
		sb.append("<table width=680><tr><td align=center height=24>");
		if (page > 1)
		{
			sb.append("<button action=\"bypass ").append(pageBase).append(page - 1).append(catSuffix).append("\" back=\"l2ui_ch3.prev1_down\" fore=\"l2ui_ch3.prev1\" width=16 height=16/>&nbsp;");
		}
		for (int i = 1; (i <= totalPages) && (i <= 10); i++)
		{
			if (i == page)
			{
				sb.append("&nbsp;<font color=f8ab3a>").append(i).append("</font>&nbsp;");
			}
			else
			{
				sb.append("&nbsp;<a action=\"bypass ").append(pageBase).append(i).append(catSuffix).append("\"><font color=CDB38B>").append(i).append("</font></a>&nbsp;");
			}
		}
		if (page < totalPages)
		{
			sb.append("&nbsp;<button action=\"bypass ").append(pageBase).append(page + 1).append(catSuffix).append("\" back=\"l2ui_ch3.next1_down\" fore=\"l2ui_ch3.next1\" width=16 height=16/>");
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

		if (postId <= 0)
		{
			sb.append("<table width=680><tr><td align=center><font color=9A8B75>Recit introuvable.</font></td></tr></table>");
			appendBackButton(sb);
			sb.append(buildPageFooter());
			return sb.toString();
		}

		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"SELECT id, player_name, player_obj_id, category, title, content, posted_at FROM cb_rp_posts WHERE id=?"))
		{
			ps.setInt(1, postId);
			try (ResultSet rs = ps.executeQuery())
			{
				if (!rs.next())
				{
					sb.append("<table width=680><tr><td align=center height=40><font color=9A8B75>Recit introuvable.</font></td></tr></table>");
					appendBackButton(sb);
					sb.append(buildPageFooter());
					return sb.toString();
				}

				final int ownerObjId = rs.getInt("player_obj_id");
				final String ownerName = rs.getString("player_name");
				final String cat = rs.getString("category");
				final String catColor = getCatColor(cat);
				final String catLabel = getCatLabel(cat);
				final String title = rs.getString("title");
				final String content = rs.getString("content");
				final long postedAt = rs.getLong("posted_at");
				final SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy HH:mm");

				// Titre
				sb.append("<table width=680><tr>");
				sb.append("<td width=32 align=center><img src=\"L2UI_EPIC.emoji_scroll01\" width=32 height=32></td>");
				sb.append("<td align=left><font color=").append(catColor).append("><small>[").append(catLabel).append("]</small></font>&nbsp;<font color=f8ab3a>").append(escHtml(title)).append("</font></td>");
				sb.append("</tr></table>");
				sb.append("<br1>");
				sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
				sb.append("<br1>");

				// Méta
				sb.append("<table width=680><tr>");
				sb.append("<td align=left><font color=9A8B75>par&nbsp;<font color=CDB38B>").append(escHtml(ownerName)).append("</font></font></td>");
				sb.append("<td align=right><font color=9A8B75>").append(sdf.format(new Date(postedAt))).append("</font></td>");
				sb.append("</tr></table>");
				sb.append("<br1>");
				sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
				sb.append("<br>");

				// Corps
				final String rendered = renderEmojis(escHtml(content)
					.replace("\r\n", "<br1>")
					.replace("\r", "<br1>")
					.replace("\n", "<br1>"));
				sb.append("<table width=680 bgcolor=131313><tr><td width=20></td>");
				sb.append("<td width=640 align=left valign=top><br><font color=CDB38B>").append(rendered).append("</font><br></td>");
				sb.append("<td width=20></td></tr></table>");
				sb.append("<br>");
				sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
				sb.append("<br1>");

				// Actions
				sb.append("<table width=680><tr>");
				sb.append("<td align=left><button value=\"Retour\" action=\"bypass _bbsrpforum\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=80 height=23/></td>");
				if (player.isGM() || player.getObjectId() == ownerObjId || player.getName().equals(ownerName))
				{
					sb.append("<td align=right><button value=\"Supprimer\" action=\"bypass _bbsrpforum;del;").append(postId).append("\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=80 height=23/></td>");
				}
				sb.append("</tr></table><br>");
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("RoleplayForumBoard: Erreur lecture post " + postId + ": " + e.getMessage());
			sb.append("<table width=680><tr><td align=center><font color=9A8B75>Erreur de chargement.</font></td></tr></table>");
			appendBackButton(sb);
		}

		sb.append(buildPageFooter());
		return sb.toString();
	}

	// -------------------------------------------------------------------------
	// Construction HTML – formulaire de création
	// -------------------------------------------------------------------------

	private static String buildNewTopicForm(String category)
	{
		final String catLabel = getCatLabel(category);
		final String catColor = getCatColor(category);

		final StringBuilder sb = new StringBuilder(5000);
		sb.append(buildPageHeader(true));

		sb.append("<table width=680><tr>");
		sb.append("<td width=32 align=center><img src=\"L2UI_EPIC.emoji_scroll01\" width=32 height=32></td>");
		sb.append("<td align=left><font color=f8ab3a>NOUVEAU RECIT</font>&nbsp;");
		sb.append("<font color=").append(catColor).append(">[").append(catLabel).append("]</font></td>");
		sb.append("</tr></table>");
		sb.append("<br1>");
		sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
		sb.append("<br>");

		// Formulaire
		// IMPORTANT : noms de vars en minuscules, sans majuscules
		sb.append("<table width=680 bgcolor=131313><tr><td align=center valign=top>");
		sb.append("<table width=650>");
		sb.append("<tr><td height=10></td></tr>");
		sb.append("<tr>");
		sb.append("<td width=80 align=right><font color=9A8B75>Titre :</font></td>");
		sb.append("<td width=10></td>");
		sb.append("<td><edit var=\"rp_title\" width=550 height=13></td>");
		sb.append("</tr>");
		sb.append("<tr><td height=6></td></tr>");
		sb.append("<tr>");
		sb.append("<td width=80 align=right valign=top><font color=9A8B75>Recit :</font></td>");
		sb.append("<td width=10></td>");
		sb.append("<td><MultiEdit var=\"rp_content\" width=550 height=220></td>");
		sb.append("</tr>");
		sb.append("<tr><td height=8></td></tr>");
		sb.append("<tr><td></td><td></td><td align=left>");
		// arg2 = categorie (littéral dans l'URL), arg3 = var rp_title, arg4 = var rp_content
		sb.append("<button value=\"Publier\" action=\"Write RoleplayForum crea ").append(category).append(" rp_title rp_content _\"");
		sb.append(" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=80 height=23/>");
		sb.append("&nbsp;&nbsp;");
		sb.append("<button value=\"Annuler\" action=\"bypass _bbsrpforum\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=80 height=23/>");
		sb.append("</td></tr>");
		sb.append("<tr><td height=8></td></tr>");
		sb.append("</table></td></tr></table>");
		sb.append("<br1>");

		// Référence des emojis
		sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
		sb.append("<br1>");
		sb.append("<table width=680><tr><td align=center><font color=9A8B75>Emojis disponibles : tapez :nom: dans votre texte</font></td></tr></table>");
		sb.append("<br1>");
		sb.append("<table width=680 cellspacing=2><tr>");
		final String[] row1 = { "star", "sword", "crown", "moon", "skull", "scroll01", "heart_01", "dragon", "wolf", "potion" };
		final String[] row2 = { "magic_circle", "clover", "cross", "diamond", "shield", "spade", "sun", "thumb", "trumpet", "friend" };
		for (String name : row1)
		{
			appendEmojiCell(sb, name);
		}
		sb.append("</tr><tr>");
		for (String name : row2)
		{
			appendEmojiCell(sb, name);
		}
		sb.append("</tr></table><br>");

		sb.append(buildPageFooter());
		return sb.toString();
	}

	// -------------------------------------------------------------------------
	// Helpers HTML
	// -------------------------------------------------------------------------

	private static void appendEmojiCell(StringBuilder sb, String name)
	{
		sb.append("<td align=center width=68>");
		sb.append("<img src=\"L2UI_EPIC.emoji_").append(name).append("\" width=20 height=20><br1>");
		sb.append("<font color=696969>:").append(name).append(":</font>");
		sb.append("</td>");
	}

	private static void appendBackButton(StringBuilder sb)
	{
		sb.append("<table width=680><tr><td align=center>");
		sb.append("<button value=\"Retour\" action=\"bypass _bbsrpforum\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=80 height=23/>");
		sb.append("</td></tr></table>");
	}

	// -------------------------------------------------------------------------
	// Helpers structure EPIC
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
			return "<html><title>Community Board</title><body><br>" +
				"<table width=773><tr><td>" +
				"<table width=773 background=\"L2UI_EPIC.CollectionSystemMainBG\"><tr><td valign=top align=center>" +
				NAV_BAR +
				"<table width=737 background=\"L2UI_EPIC.WorldSiegeWnd_Bg\"><tr><td align=center valign=top>" +
				"<table width=721 cellspacing=0 cellpadding=0 background=\"L2UI_EPIC.EventFestivalWnd_BgPattern\"><tr><td align=center valign=top>" +
				"<br>";
		}
		return "<html noscrollbar><title>Community Board</title><body><br>" +
			"<table width=773><tr><td>" +
			"<table width=773 height=496 background=\"L2UI_EPIC.CollectionSystemMainBG\"><tr><td valign=top align=center>" +
			NAV_BAR +
			"<table width=737 height=410 background=\"L2UI_EPIC.WorldSiegeWnd_Bg\"><tr><td align=center valign=top>" +
			"<table width=721 height=404 cellspacing=0 cellpadding=0 background=\"L2UI_EPIC.EventFestivalWnd_BgPattern\"><tr><td align=center valign=top>" +
			"<br>";
	}

	private static String buildPageFooter()
	{
		return "</td></tr></table></td></tr></table></td></tr></table></td></tr></table></body></html>";
	}

	// -------------------------------------------------------------------------
	// Helpers données
	// -------------------------------------------------------------------------

	private static String getCatLabel(String cat)
	{
		for (String[] c : CATEGORIES)
		{
			if (c[0].equals(cat))
			{
				return c[1];
			}
		}
		return "Autre";
	}

	private static String getCatColor(String cat)
	{
		for (String[] c : CATEGORIES)
		{
			if (c[0].equals(cat))
			{
				return c[2];
			}
		}
		return "888888";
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

	private static String escHtml(String text)
	{
		if (text == null)
		{
			return "";
		}
		return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	private static int parseInt(String s, int def)
	{
		try
		{
			return Integer.parseInt(s.trim());
		}
		catch (Exception e)
		{
			return def;
		}
	}
}
