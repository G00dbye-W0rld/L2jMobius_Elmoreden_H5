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
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Logger;

import org.l2jmobius.commons.database.DatabaseFactory;
import org.l2jmobius.gameserver.handler.CommunityBoardHandler;
import org.l2jmobius.gameserver.handler.IWriteBoardHandler;
import org.l2jmobius.gameserver.model.actor.Player;

/**
 * Forum Roleplay – sections + tags, stockage dans cb_rp_posts.
 * Sections : univers, cites, bibliotheque, clans
 */
public class RoleplayForumBoard implements IWriteBoardHandler
{
	private static final Logger LOGGER = Logger.getLogger(RoleplayForumBoard.class.getName());
	private static final int POSTS_PER_PAGE = 10;
	private static volatile boolean _tableReady = false;

	// { key, label, color, icon_suffix, description, bgcolor }
	private static final String[][] SECTIONS =
	{
		{ "univers",      "Univers d'Elmoreden",  "f8ab3a", "scroll01", "Lore et histoire du monde",  "231a00" },
		{ "cites",        "Cites et Regions",      "88BBAA", "target",   "Geographie et lieux",        "0d1a10" },
		{ "bibliotheque", "Bibliotheque de Giran", "AA88CC", "friend",   "Espace Background Joueur",   "180a28" },
		{ "clans",        "Hall des Clans",         "CDB38B", "crown",    "Presentez votre clan",       "1a1515" }
	};

	// Tags par section – alignes avec SECTIONS
	private static final String[][][] SECTION_TAGS =
	{
		{ // univers
			{ "ere_chaos",   "L'ere du Chaos" },
			{ "chronologie", "Chronologie du monde" },
			{ "propheties",  "Propheties" },
			{ "legendes",    "Legendes" }
		},
		{ // cites
			{ "villes",  "Villes et Ruines" },
			{ "routes",  "Routes et Contrees" },
			{ "rumeurs", "Rumeurs et Chroniques" }
		},
		{ // bibliotheque
			{ "pnj",    "PNJ / Perso GM" },
			{ "kamael", "[Kamael]" },
			{ "elfe",   "[Elfe]" },
			{ "humain", "[Humain]" },
			{ "nain",   "[Nain]" },
			{ "orc",    "[Orc]" },
			{ "sombre", "[Sombre]" }
		},
		{} // clans – pas de tags
	};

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
	// DB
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
				try (PreparedStatement ps = con.prepareStatement(
					"CREATE TABLE IF NOT EXISTS `cb_rp_posts` (" +
					"`id` INT NOT NULL AUTO_INCREMENT," +
					"`player_name` VARCHAR(35) NOT NULL," +
					"`player_obj_id` INT NOT NULL DEFAULT 0," +
					"`section` VARCHAR(30) NOT NULL DEFAULT 'univers'," +
					"`tag` VARCHAR(30) NOT NULL DEFAULT ''," +
					"`title` VARCHAR(128) NOT NULL," +
					"`content` TEXT NOT NULL," +
					"`posted_at` BIGINT NOT NULL," +
					"PRIMARY KEY (`id`)" +
					") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"))
				{
					ps.execute();
				}
				// Migrations silencieuses
				for (final String migration : new String[]
				{
					"ALTER TABLE cb_rp_posts ADD COLUMN `section` VARCHAR(30) NOT NULL DEFAULT 'univers'",
					"ALTER TABLE cb_rp_posts ADD COLUMN `tag` VARCHAR(30) NOT NULL DEFAULT ''",
					"ALTER TABLE cb_rp_posts ADD COLUMN `player_obj_id` INT NOT NULL DEFAULT 0"
				})
				{
					try (PreparedStatement ps = con.prepareStatement(migration))
					{
						ps.execute();
					}
					catch (Exception ignored)
					{
					}
				}
				_tableReady = true;
				LOGGER.info("RoleplayForumBoard: Table cb_rp_posts prete.");
			}
			catch (Exception e)
			{
				LOGGER.severe("RoleplayForumBoard: Init DB: " + e.getMessage());
			}
		}
	}

	// -------------------------------------------------------------------------
	// Routing
	// -------------------------------------------------------------------------

	@Override
	public boolean parseCommunityBoardCommand(String command, Player player)
	{
		ensureTable();
		final String html;
		if (command.equals("_bbsrpforum"))
		{
			CommunityBoardHandler.getInstance().addBypass(player, "Forum RP", command);
			html = buildMainIndex(player);
		}
		else if (command.startsWith("_bbsrpforum;section;"))
		{
			final String[] parts = command.substring("_bbsrpforum;section;".length()).split(";");
			final String section = parts[0];
			int page = 1;
			String tag = null;
			for (int i = 1; i < (parts.length - 1); i++)
			{
				if ("page".equals(parts[i]))
				{
					page = parseInt(parts[i + 1], 1);
				}
				else if ("tag".equals(parts[i]))
				{
					tag = parts[i + 1];
				}
			}
			html = buildSectionList(player, section, Math.max(1, page), tag);
		}
		else if (command.startsWith("_bbsrpforum;read;"))
		{
			html = buildPostView(player, parseInt(command.substring("_bbsrpforum;read;".length()), -1));
		}
		else if (command.startsWith("_bbsrpforum;post;"))
		{
			// bypass _bbsrpforum;post;<section>;<tag>;<$rp_title>;<$rp_content>
			final String backSection = handlePostBypass(player, command.substring("_bbsrpforum;post;".length()));
			html = buildSectionList(player, backSection, 1, null);
		}
		else if (command.startsWith("_bbsrpforum;new"))
		{
			final String suffix = command.substring("_bbsrpforum;new".length());
			if (suffix.isEmpty())
			{
				html = buildSectionSelect();
			}
			else
			{
				final String[] parts = suffix.substring(1).split(";", 2); // supprime le ; initial
				final String section = parts[0];
				final int secIdx = getSectionIndex(section);
				if (secIdx < 0)
				{
					html = buildSectionSelect();
				}
				else if ((parts.length < 2) && (SECTION_TAGS[secIdx].length > 0))
				{
					html = buildTagSelect(section, secIdx);
				}
				else
				{
					final String tag = (parts.length > 1) ? parts[1] : "";
					html = buildNewTopicForm(section, tag);
				}
			}
		}
		else if (command.startsWith("_bbsrpforum;del;"))
		{
			final int id = parseInt(command.substring("_bbsrpforum;del;".length()), -1);
			final String backSection = (id > 0) ? deletePost(player, id) : null;
			html = (backSection != null) ? buildSectionList(player, backSection, 1, null) : buildMainIndex(player);
		}
		else
		{
			html = buildMainIndex(player);
		}
		CommunityBoardHandler.separateAndSend(html, player);
		return true;
	}

	// -------------------------------------------------------------------------
	// Write stub – non utilisé (le client H5 ne substitue $var que dans bypass)
	// -------------------------------------------------------------------------

	@Override
	public boolean writeCommunityBoardCommand(Player player, String arg1, String arg2, String arg3, String arg4, String arg5)
	{
		// Le client L2J H5 substitue $varname uniquement dans les actions bypass.
		// La creation de posts passe par _bbsrpforum;post; (bypass + $var).
		CommunityBoardHandler.separateAndSend(buildMainIndex(player), player);
		return true;
	}

	// -------------------------------------------------------------------------
	// Traitement du post via bypass : payload = <section>;<tag>;<titre>;<contenu>
	// Les valeurs de $rp_title et $rp_content sont substituees par le client.
	// -------------------------------------------------------------------------

	private static String handlePostBypass(Player player, String payload)
	{
		ensureTable();
		LOGGER.info("RoleplayForumBoard: post bypass recu – payload_len=" + payload.length() + " debut=[" + payload.substring(0, Math.min(80, payload.length())) + "]");

		// Format attendu : "<section>;<tag> <contenu>"
		// Le client substitue $rp_content (separe par espace) avec le texte du multiedit.
		// Premiere ligne du contenu = titre, reste = corps du recit.

		// Trouver la 1re espace (separateur entre "section;tag" et le contenu substitue)
		final int spaceIdx = payload.indexOf(' ');
		if (spaceIdx < 0)
		{
			player.sendMessage("[Forum RP] Erreur : le champ de saisie n'a pas ete lu. Reessayez.");
			LOGGER.warning("RoleplayForumBoard: pas d'espace dans le payload – substitution $var echouee ? payload=[" + payload + "]");
			return "univers";
		}

		// section;tag
		final String sectionTag = payload.substring(0, spaceIdx);
		final int semiIdx = sectionTag.indexOf(';');
		final String section = (semiIdx >= 0) ? sectionTag.substring(0, semiIdx) : sectionTag;
		final String rawTag = (semiIdx >= 0) ? sectionTag.substring(semiIdx + 1) : "";
		final String tag = ("_".equals(rawTag) || rawTag.isEmpty()) ? "" : rawTag;

		// Contenu brut (premiere ligne = titre, reste = corps)
		final String combined = payload.substring(spaceIdx + 1);

		// Garde : $rp_content non substitue
		if (combined.trim().startsWith("$"))
		{
			player.sendMessage("[Forum RP] Erreur : les champs n'ont pas ete lus. Reessayez.");
			LOGGER.warning("RoleplayForumBoard: substitution $var echouee – combined=[" + combined + "]");
			return section;
		}

		// Separation titre / corps sur la 1re ligne
		final int nlIdx = combined.indexOf('\n');
		final String title;
		final String content;
		if (nlIdx >= 0)
		{
			title = combined.substring(0, nlIdx).trim();
			content = combined.substring(nlIdx + 1).trim();
		}
		else
		{
			// Pas de retour ligne : tout est considere comme titre, corps vide
			title = combined.trim();
			content = "";
		}

		if (title.isEmpty())
		{
			player.sendMessage("[Forum RP] La premiere ligne (titre) est obligatoire.");
			return section;
		}
		if (content.isEmpty())
		{
			player.sendMessage("[Forum RP] Le corps du recit est obligatoire (a partir de la 2e ligne).");
			return section;
		}
		if (title.length() > 128)
		{
			player.sendMessage("[Forum RP] Titre trop long (max 128 caracteres, 1re ligne).");
			return section;
		}

		createPost(player, section, tag, title, content);
		return section;
	}

	// -------------------------------------------------------------------------
	// JDBC
	// -------------------------------------------------------------------------

	private static void createPost(Player player, String section, String tag, String title, String content)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"INSERT INTO cb_rp_posts (player_name, player_obj_id, section, tag, title, content, posted_at) VALUES (?,?,?,?,?,?,?)",
				PreparedStatement.RETURN_GENERATED_KEYS))
		{
			ps.setString(1, player.getName());
			ps.setInt(2, player.getObjectId());
			ps.setString(3, section);
			ps.setString(4, tag);
			ps.setString(5, title);
			ps.setString(6, content);
			ps.setLong(7, System.currentTimeMillis());
			if (ps.executeUpdate() > 0)
			{
				LOGGER.info("RoleplayForumBoard: Post par " + player.getName() + " section=" + section + " tag=" + tag + " titre=[" + title + "]");
			}
			else
			{
				LOGGER.warning("RoleplayForumBoard: INSERT sans lignes affectees !");
				player.sendMessage("[Forum RP] Erreur publication.");
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("RoleplayForumBoard: createPost: " + e.getMessage());
			player.sendMessage("[Forum RP] Erreur: " + e.getMessage());
		}
	}

	/** Retourne la section du post supprime (pour la redirection), ou null. */
	private static String deletePost(Player player, int postId)
	{
		try (Connection con = DatabaseFactory.getConnection())
		{
			String section = null;
			try (PreparedStatement ps = con.prepareStatement(
				"SELECT player_name, player_obj_id, section FROM cb_rp_posts WHERE id=?"))
			{
				ps.setInt(1, postId);
				try (ResultSet rs = ps.executeQuery())
				{
					if (!rs.next())
					{
						return null;
					}
					section = rs.getString("section");
					if (!player.isGM() && (player.getObjectId() != rs.getInt("player_obj_id")) && !player.getName().equals(rs.getString("player_name")))
					{
						player.sendMessage("[Forum RP] Vous ne pouvez supprimer que vos propres recits.");
						return section;
					}
				}
			}
			try (PreparedStatement ps = con.prepareStatement("DELETE FROM cb_rp_posts WHERE id=?"))
			{
				ps.setInt(1, postId);
				ps.execute();
				LOGGER.info("RoleplayForumBoard: Post " + postId + " supprime par " + player.getName());
			}
			return section;
		}
		catch (Exception e)
		{
			LOGGER.warning("RoleplayForumBoard: deletePost: " + e.getMessage());
			return null;
		}
	}

	private static int getPostCount(String section, String tag)
	{
		final String sql = "SELECT COUNT(*) FROM cb_rp_posts WHERE section=?" + (tag != null ? " AND tag=?" : "");
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(sql))
		{
			ps.setString(1, section);
			if (tag != null)
			{
				ps.setString(2, tag);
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
			LOGGER.warning("RoleplayForumBoard: getPostCount: " + e.getMessage());
		}
		return 0;
	}

	// -------------------------------------------------------------------------
	// HTML – Index principal (4 cartes 2x2)
	// -------------------------------------------------------------------------

	private static String buildMainIndex(Player player)
	{
		// Dernier post par section
		final Map<String, String[]> lastPosts = new HashMap<>();
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"SELECT section, title, player_name, posted_at FROM cb_rp_posts ORDER BY posted_at DESC LIMIT 100"))
		{
			try (ResultSet rs = ps.executeQuery())
			{
				final SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yy");
				while (rs.next() && (lastPosts.size() < SECTIONS.length))
				{
					final String sec = rs.getString("section");
					if (!lastPosts.containsKey(sec))
					{
						lastPosts.put(sec, new String[]
						{
							rs.getString("title"),
							rs.getString("player_name"),
							sdf.format(new Date(rs.getLong("posted_at")))
						});
					}
				}
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("RoleplayForumBoard: buildMainIndex: " + e.getMessage());
		}

		final StringBuilder sb = new StringBuilder(5000);
		sb.append(buildPageHeader(false));

		// Titre
		sb.append("<table width=680><tr>");
		sb.append("<td width=32 align=center><img src=\"L2UI_EPIC.emoji_scroll01\" width=32 height=32></td>");
		sb.append("<td align=left><font color=f8ab3a>FORUM ROLEPLAY</font>&nbsp;<font color=9A8B75>- Chroniques d'Elmoreden</font></td>");
		sb.append("<td align=right><button value=\"Nouveau recit\" action=\"bypass _bbsrpforum;new\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=110 height=23/></td>");
		sb.append("</tr></table>");
		sb.append("<br1>");
		sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
		sb.append("<br>");

		// Grille 2x2
		for (int row = 0; row < 2; row++)
		{
			if (row > 0)
			{
				sb.append("<br1>");
			}
			sb.append("<table width=680 cellspacing=0 cellpadding=0><tr>");
			for (int col = 0; col < 2; col++)
			{
				if (col > 0)
				{
					sb.append("<td width=10></td>");
				}
				appendSectionCard(sb, (row * 2) + col, lastPosts);
			}
			sb.append("</tr></table>");
		}

		sb.append("<br>");
		sb.append(buildPageFooter());
		return sb.toString();
	}

	private static void appendSectionCard(StringBuilder sb, int idx, Map<String, String[]> lastPosts)
	{
		final String[] sec = SECTIONS[idx];
		final String[][] tags = SECTION_TAGS[idx];
		final String[] lp = lastPosts.get(sec[0]);

		sb.append("<td width=335 bgcolor=").append(sec[5]).append(" valign=top>");
		sb.append("<table width=335 cellspacing=0 cellpadding=0>");
		sb.append("<tr><td height=5></td></tr>");
		sb.append("<tr><td width=8></td><td width=319 valign=top>");

		// Icone + titre cliquable
		sb.append("<table width=319 cellspacing=0 cellpadding=0><tr>");
		sb.append("<td width=44 align=center valign=middle height=40>");
		sb.append("<img src=\"L2UI_EPIC.emoji_").append(sec[3]).append("\" width=34 height=34></td>");
		sb.append("<td align=left valign=middle>");
		sb.append("<a action=\"bypass _bbsrpforum;section;").append(sec[0]).append("\">");
		sb.append("<font color=").append(sec[2]).append("><b>").append(sec[1]).append("</b></font></a><br1>");
		sb.append("<font color=9A8B75>").append(sec[4]).append("</font>");
		sb.append("</td></tr></table>");

		// Tags (max 4 affiches dans la carte d'index)
		if (tags.length > 0)
		{
			sb.append("<br1>");
			final int maxTags = Math.min(tags.length, 4);
			for (int t = 0; t < maxTags; t++)
			{
				if (t > 0)
				{
					sb.append(" ");
				}
				sb.append("<font color=6a5530>[").append(tags[t][1]).append("]</font>");
			}
			if (tags.length > 4)
			{
				sb.append(" <font color=696969>+").append(tags.length - 4).append("</font>");
			}
		}

		// Dernier recit
		sb.append("<br1>");
		if (lp != null)
		{
			final String truncTitle = (lp[0].length() > 28) ? (lp[0].substring(0, 28) + "...") : lp[0];
			sb.append("<table width=319><tr>");
			sb.append("<td align=left><font color=9A8B75>").append(escHtml(truncTitle)).append("</font></td>");
			sb.append("<td align=right width=60><font color=9A8B75>").append(lp[2]).append("</font></td>");
			sb.append("</tr></table>");
		}
		else
		{
			sb.append("<font color=696969>Aucun recit</font>");
		}

		sb.append("<br1>");
		sb.append("</td><td width=8></td></tr>");
		sb.append("<tr><td height=5></td></tr>");
		sb.append("</table></td>");
	}

	// -------------------------------------------------------------------------
	// HTML – Liste d'une section
	// -------------------------------------------------------------------------

	private static String buildSectionList(Player player, String sectionKey, int page, String filterTag)
	{
		final int secIdx = getSectionIndex(sectionKey);
		final String[] sec = (secIdx >= 0) ? SECTIONS[secIdx] : SECTIONS[0];
		final String[][] tags = (secIdx >= 0) ? SECTION_TAGS[secIdx] : new String[0][];

		final StringBuilder sb = new StringBuilder(7000);
		sb.append(buildPageHeader(true));

		// Titre section
		sb.append("<table width=680><tr>");
		sb.append("<td width=32 align=center><img src=\"L2UI_EPIC.emoji_").append(sec[3]).append("\" width=32 height=32></td>");
		sb.append("<td align=left><font color=").append(sec[2]).append(">").append(sec[1]).append("</font>");
		sb.append("&nbsp;<font color=9A8B75>- ").append(sec[4]).append("</font></td>");
		sb.append("<td align=right><button value=\"Nouveau recit\" action=\"bypass _bbsrpforum;new;").append(sec[0]).append("\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=110 height=23/></td>");
		sb.append("</tr></table>");
		sb.append("<br1>");
		sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");

		// Onglets de tags
		if (tags.length > 0)
		{
			sb.append("<table width=680><tr><td align=center height=24>");
			sb.append("<a action=\"bypass _bbsrpforum;section;").append(sec[0]).append("\">");
			sb.append("<font color=").append(filterTag == null ? "f8ab3a" : "9A8B75").append(">Tous</font></a>");
			for (final String[] t : tags)
			{
				final boolean active = t[0].equals(filterTag);
				sb.append("&nbsp;|&nbsp;<a action=\"bypass _bbsrpforum;section;").append(sec[0]).append(";tag;").append(t[0]).append("\">");
				sb.append("<font color=").append(active ? sec[2] : "9A8B75").append(">").append(t[1]).append("</font></a>");
			}
			sb.append("</td></tr></table>");
			sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
		}
		sb.append("<br1>");

		// En-tetes colonnes
		final boolean hasTags = tags.length > 0;
		sb.append("<table width=680 bgcolor=1a1a1a><tr>");
		if (hasTags)
		{
			sb.append("<td width=100 align=center height=22><font color=9A8B75>TAG</font></td>");
			sb.append("<td width=290 align=center><font color=9A8B75>TITRE</font></td>");
		}
		else
		{
			sb.append("<td width=390 align=center height=22><font color=9A8B75>TITRE</font></td>");
		}
		sb.append("<td width=155 align=center><font color=9A8B75>AUTEUR</font></td>");
		sb.append("<td width=135 align=center><font color=9A8B75>DATE</font></td>");
		sb.append("</tr></table>");

		// Posts
		final int total = getPostCount(sectionKey, filterTag);
		final int offset = POSTS_PER_PAGE * (page - 1);
		int shown = 0;
		final SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yy");
		final String sql = (filterTag != null)
			? "SELECT id, player_name, player_obj_id, tag, title, posted_at FROM cb_rp_posts WHERE section=? AND tag=? ORDER BY posted_at DESC LIMIT ? OFFSET ?"
			: "SELECT id, player_name, player_obj_id, tag, title, posted_at FROM cb_rp_posts WHERE section=? ORDER BY posted_at DESC LIMIT ? OFFSET ?";

		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(sql))
		{
			int p = 1;
			ps.setString(p++, sectionKey);
			if (filterTag != null)
			{
				ps.setString(p++, filterTag);
			}
			ps.setInt(p++, POSTS_PER_PAGE);
			ps.setInt(p, offset);

			try (ResultSet rs = ps.executeQuery())
			{
				while (rs.next())
				{
					final int id = rs.getInt("id");
					final String name = rs.getString("player_name");
					final int ownerObjId = rs.getInt("player_obj_id");
					final String tag = rs.getString("tag");
					final String title = rs.getString("title");
					final long postedAt = rs.getLong("posted_at");
					final String tagLabel = getTagLabel(secIdx, tag);
					final String bg = ((shown % 2) == 0) ? "131313" : "1c1c1c";

					sb.append("<table width=680 bgcolor=").append(bg).append("><tr>");
					if (hasTags)
					{
						sb.append("<td width=100 align=center height=22>");
						if (!tag.isEmpty())
						{
							sb.append("<font color=").append(sec[2]).append("><small>").append(tagLabel).append("</small></font>");
						}
						sb.append("</td>");
						sb.append("<td width=290 align=left><font color=CDB38B>&nbsp;<a action=\"bypass _bbsrpforum;read;").append(id).append("\">").append(escHtml(truncate(title, 40))).append("</a></font></td>");
					}
					else
					{
						sb.append("<td width=390 align=left height=22><font color=CDB38B>&nbsp;<a action=\"bypass _bbsrpforum;read;").append(id).append("\">").append(escHtml(truncate(title, 55))).append("</a></font></td>");
					}
					sb.append("<td width=155 align=center><font color=9A8B75>").append(escHtml(name)).append("</font></td>");
					sb.append("<td width=135 align=center><font color=9A8B75>").append(sdf.format(new Date(postedAt)));
					if (player.isGM() || (player.getObjectId() == ownerObjId) || player.getName().equals(name))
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
			LOGGER.warning("RoleplayForumBoard: buildSectionList: " + e.getMessage());
		}

		if (shown == 0)
		{
			sb.append("<table width=680><tr><td align=center height=50><font color=9A8B75>Aucun recit pour l'instant. Soyez le premier !</font></td></tr></table>");
		}

		// Pagination
		final int totalPages = Math.max(1, (total + POSTS_PER_PAGE - 1) / POSTS_PER_PAGE);
		final String tagParam = (filterTag != null) ? (";tag;" + filterTag) : "";
		sb.append("<table width=680><tr><td align=center height=24>");
		if (page > 1)
		{
			sb.append("<button action=\"bypass _bbsrpforum;section;").append(sectionKey).append(";page;").append(page - 1).append(tagParam).append("\" back=\"l2ui_ch3.prev1_down\" fore=\"l2ui_ch3.prev1\" width=16 height=16/>&nbsp;");
		}
		for (int i = 1; (i <= totalPages) && (i <= 10); i++)
		{
			if (i == page)
			{
				sb.append("&nbsp;<font color=f8ab3a>").append(i).append("</font>&nbsp;");
			}
			else
			{
				sb.append("&nbsp;<a action=\"bypass _bbsrpforum;section;").append(sectionKey).append(";page;").append(i).append(tagParam).append("\"><font color=CDB38B>").append(i).append("</font></a>&nbsp;");
			}
		}
		if (page < totalPages)
		{
			sb.append("&nbsp;<button action=\"bypass _bbsrpforum;section;").append(sectionKey).append(";page;").append(page + 1).append(tagParam).append("\" back=\"l2ui_ch3.next1_down\" fore=\"l2ui_ch3.next1\" width=16 height=16/>");
		}
		sb.append("</td></tr></table>");

		sb.append("<table width=680><tr><td align=left>");
		sb.append("<button value=\"Accueil Forum\" action=\"bypass _bbsrpforum\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=105 height=23/>");
		sb.append("</td></tr></table>");

		sb.append(buildPageFooter());
		return sb.toString();
	}

	// -------------------------------------------------------------------------
	// HTML – Lecture d'un recit
	// -------------------------------------------------------------------------

	private static String buildPostView(Player player, int postId)
	{
		final StringBuilder sb = new StringBuilder(6000);
		sb.append(buildPageHeader(true));

		if (postId <= 0)
		{
			sb.append("<table width=680><tr><td align=center height=40><font color=9A8B75>Recit introuvable.</font></td></tr></table>");
			appendReturnButton(sb, "_bbsrpforum");
			sb.append(buildPageFooter());
			return sb.toString();
		}

		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"SELECT id, player_name, player_obj_id, section, tag, title, content, posted_at FROM cb_rp_posts WHERE id=?"))
		{
			ps.setInt(1, postId);
			try (ResultSet rs = ps.executeQuery())
			{
				if (!rs.next())
				{
					sb.append("<table width=680><tr><td align=center height=40><font color=9A8B75>Recit introuvable.</font></td></tr></table>");
					appendReturnButton(sb, "_bbsrpforum");
					sb.append(buildPageFooter());
					return sb.toString();
				}

				final int ownerObjId = rs.getInt("player_obj_id");
				final String ownerName = rs.getString("player_name");
				final String section = rs.getString("section");
				final String tag = rs.getString("tag");
				final String title = rs.getString("title");
				final String content = rs.getString("content");
				final long postedAt = rs.getLong("posted_at");
				final int secIdx = getSectionIndex(section);
				final String[] sec = (secIdx >= 0) ? SECTIONS[secIdx] : SECTIONS[0];
				final String tagLabel = getTagLabel(secIdx, tag);
				final SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy HH:mm");

				// Titre
				sb.append("<table width=680><tr>");
				sb.append("<td width=32 align=center><img src=\"L2UI_EPIC.emoji_").append(sec[3]).append("\" width=32 height=32></td>");
				sb.append("<td align=left>");
				sb.append("<a action=\"bypass _bbsrpforum;section;").append(section).append("\">");
				sb.append("<font color=").append(sec[2]).append(">").append(sec[1]).append("</font></a>");
				if (!tagLabel.isEmpty())
				{
					sb.append("&nbsp;<font color=9A8B75>[").append(tagLabel).append("]</font>");
				}
				sb.append("<br1><font color=f8ab3a><b>").append(escHtml(title)).append("</b></font>");
				sb.append("</td></tr></table>");
				sb.append("<br1>");
				sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
				sb.append("<br1>");

				// Meta
				sb.append("<table width=680><tr>");
				sb.append("<td align=left><font color=9A8B75>par&nbsp;</font><font color=CDB38B>").append(escHtml(ownerName)).append("</font></td>");
				sb.append("<td align=right><font color=9A8B75>").append(sdf.format(new Date(postedAt))).append("</font></td>");
				sb.append("</tr></table>");
				sb.append("<br1>");
				sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
				sb.append("<br>");

				// Contenu
				final String rendered = renderContent(content);
				sb.append("<table width=680 bgcolor=131313><tr>");
				sb.append("<td width=20></td>");
				sb.append("<td width=640 align=left valign=top><br><font color=CDB38B>").append(rendered).append("</font><br></td>");
				sb.append("<td width=20></td>");
				sb.append("</tr></table>");
				sb.append("<br>");
				sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
				sb.append("<br1>");

				// Actions
				sb.append("<table width=680><tr>");
				sb.append("<td align=left><button value=\"Retour\" action=\"bypass _bbsrpforum;section;").append(section).append("\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=80 height=23/></td>");
				if (player.isGM() || (player.getObjectId() == ownerObjId) || player.getName().equals(ownerName))
				{
					sb.append("<td align=right><button value=\"Supprimer\" action=\"bypass _bbsrpforum;del;").append(postId).append("\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=80 height=23/></td>");
				}
				sb.append("</tr></table><br>");
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("RoleplayForumBoard: buildPostView " + postId + ": " + e.getMessage());
		}

		sb.append(buildPageFooter());
		return sb.toString();
	}

	// -------------------------------------------------------------------------
	// HTML – Choix de section (etape 1 creation)
	// -------------------------------------------------------------------------

	private static String buildSectionSelect()
	{
		final StringBuilder sb = new StringBuilder(3000);
		sb.append(buildPageHeader(false));

		sb.append("<table width=680><tr>");
		sb.append("<td width=32 align=center><img src=\"L2UI_EPIC.emoji_scroll01\" width=32 height=32></td>");
		sb.append("<td align=left><font color=f8ab3a>NOUVEAU RECIT</font>&nbsp;<font color=9A8B75>- Choisissez une section</font></td>");
		sb.append("</tr></table>");
		sb.append("<br1>");
		sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
		sb.append("<br>");

		for (int row = 0; row < 2; row++)
		{
			if (row > 0)
			{
				sb.append("<br1>");
			}
			sb.append("<table width=660 align=center cellspacing=0 cellpadding=0><tr>");
			for (int col = 0; col < 2; col++)
			{
				final int idx = (row * 2) + col;
				final String[] sec = SECTIONS[idx];
				if (col > 0)
				{
					sb.append("<td width=10></td>");
				}
				sb.append("<td width=325 bgcolor=").append(sec[5]).append(">");
				sb.append("<table width=325><tr>");
				sb.append("<td width=12></td>");
				sb.append("<td width=40 align=center><img src=\"L2UI_EPIC.emoji_").append(sec[3]).append("\" width=28 height=28></td>");
				sb.append("<td align=left>");
				sb.append("<button value=\"").append(sec[1]).append("\" action=\"bypass _bbsrpforum;new;").append(sec[0]).append("\"");
				sb.append(" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=210 height=23/>");
				sb.append("</td><td width=12></td></tr></table>");
				sb.append("</td>");
			}
			sb.append("</tr></table>");
		}

		sb.append("<br><br1>");
		sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
		sb.append("<br1>");
		sb.append("<table width=680><tr><td align=left>");
		sb.append("<button value=\"Retour\" action=\"bypass _bbsrpforum\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=80 height=23/>");
		sb.append("</td></tr></table>");

		sb.append(buildPageFooter());
		return sb.toString();
	}

	// -------------------------------------------------------------------------
	// HTML – Choix de tag (etape 2 creation, sections avec tags)
	// -------------------------------------------------------------------------

	private static String buildTagSelect(String sectionKey, int secIdx)
	{
		final String[] sec = SECTIONS[secIdx];
		final String[][] tags = SECTION_TAGS[secIdx];

		final StringBuilder sb = new StringBuilder(3000);
		sb.append(buildPageHeader(false));

		sb.append("<table width=680><tr>");
		sb.append("<td width=32 align=center><img src=\"L2UI_EPIC.emoji_").append(sec[3]).append("\" width=32 height=32></td>");
		sb.append("<td align=left><font color=f8ab3a>NOUVEAU RECIT</font>&nbsp;");
		sb.append("<font color=").append(sec[2]).append(">").append(sec[1]).append("</font>&nbsp;");
		sb.append("<font color=9A8B75>- Choisissez un tag</font></td>");
		sb.append("</tr></table>");
		sb.append("<br1>");
		sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
		sb.append("<br>");

		sb.append("<table width=600 align=center cellspacing=6><tr>");
		int col = 0;
		for (final String[] t : tags)
		{
			if ((col > 0) && ((col % 4) == 0))
			{
				sb.append("</tr><tr>");
			}
			sb.append("<td align=center>");
			sb.append("<button value=\"").append(t[1]).append("\" action=\"bypass _bbsrpforum;new;").append(sectionKey).append(";").append(t[0]).append("\"");
			sb.append(" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=130 height=23/>");
			sb.append("</td>");
			col++;
		}
		// Option sans tag
		if ((col % 4) == 0)
		{
			sb.append("</tr><tr>");
		}
		sb.append("<td align=center><button value=\"(Libre)\" action=\"bypass _bbsrpforum;new;").append(sectionKey).append(";_\"");
		sb.append(" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=130 height=23/></td>");
		sb.append("</tr></table>");

		sb.append("<br><br1>");
		sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
		sb.append("<br1>");
		sb.append("<table width=680><tr><td align=left>");
		sb.append("<button value=\"Retour\" action=\"bypass _bbsrpforum;new\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=80 height=23/>");
		sb.append("</td></tr></table>");

		sb.append(buildPageFooter());
		return sb.toString();
	}

	// -------------------------------------------------------------------------
	// HTML – Formulaire de creation
	// -------------------------------------------------------------------------

	private static String buildNewTopicForm(String section, String tag)
	{
		final int secIdx = getSectionIndex(section);
		final String[] sec = (secIdx >= 0) ? SECTIONS[secIdx] : SECTIONS[0];
		final String actualTag = ("_".equals(tag)) ? "" : tag;
		final String tagLabel = getTagLabel(secIdx, actualTag);

		final StringBuilder sb = new StringBuilder(5000);
		sb.append(buildPageHeader(true));

		sb.append("<table width=680><tr>");
		sb.append("<td width=32 align=center><img src=\"L2UI_EPIC.emoji_").append(sec[3]).append("\" width=32 height=32></td>");
		sb.append("<td align=left><font color=f8ab3a>NOUVEAU RECIT</font>&nbsp;");
		sb.append("<font color=").append(sec[2]).append(">").append(sec[1]).append("</font>");
		if (!tagLabel.isEmpty())
		{
			sb.append("&nbsp;<font color=9A8B75>[").append(tagLabel).append("]</font>");
		}
		sb.append("</td></tr></table>");
		sb.append("<br1>");
		sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
		sb.append("<br>");

		// Formulaire – UN SEUL champ multiedit.
		// Le client H5 substitue $var uniquement si precede d'une ESPACE dans l'action bypass.
		// Format bypass : _bbsrpforum;post;<section>;<tag> $rp_content
		// (espace entre <tag> et $rp_content = cle de la substitution)
		// Premiere ligne tapee = titre, reste = corps du recit.
		final String tagArg = actualTag.isEmpty() ? "_" : actualTag;
		final String bypassAction = "bypass _bbsrpforum;post;" + section + ";" + tagArg + " $rp_content";

		// Instruction
		sb.append("<table width=680><tr><td align=center>");
		sb.append("<font color=9A8B75>Ligne 1 :</font>&nbsp;<font color=CDB38B>Titre du recit</font>");
		sb.append("&nbsp;&nbsp;<font color=9A8B75>|</font>&nbsp;&nbsp;");
		sb.append("<font color=9A8B75>Lignes suivantes :</font>&nbsp;<font color=CDB38B>Corps du texte</font>");
		sb.append("</td></tr></table>");
		sb.append("<br1>");

		sb.append("<table width=680 bgcolor=131313><tr><td align=center valign=top>");
		sb.append("<table width=650>");
		sb.append("<tr><td height=8></td></tr>");
		sb.append("<tr>");
		sb.append("<td width=80 align=right valign=top><font color=9A8B75>Recit :</font></td>");
		sb.append("<td width=10></td>");
		sb.append("<td><multiedit var=\"rp_content\" width=540 height=220></td>");
		sb.append("</tr>");
		sb.append("<tr><td height=8></td></tr>");
		sb.append("<tr><td></td><td></td><td align=left>");
		sb.append("<button value=\"Publier\" action=\"").append(bypassAction).append("\"");
		sb.append(" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=80 height=23/>");
		sb.append("&nbsp;&nbsp;");
		sb.append("<button value=\"Annuler\" action=\"bypass _bbsrpforum;section;").append(section).append("\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=80 height=23/>");
		sb.append("</td></tr>");
		sb.append("<tr><td height=8></td></tr>");
		sb.append("</table></td></tr></table>");
		sb.append("<br1>");

		// Guide de mise en forme
		sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
		sb.append("<br1>");
		sb.append("<table width=680><tr><td align=left><font color=9A8B75>&nbsp;Mise en forme du texte :</font></td></tr></table>");
		sb.append("<br1>");
		sb.append("<table width=680 bgcolor=131313><tr>");
		sb.append("<td width=12></td>");
		sb.append("<td align=left valign=top>");
		sb.append("<font color=696969>&gt; texte</font>&nbsp;<font color=9A8B75>→ Bloc de citation indenté&nbsp;&nbsp;&nbsp;</font>");
		sb.append("<font color=696969>---</font>&nbsp;<font color=9A8B75>→ Separateur horizontal&nbsp;&nbsp;&nbsp;</font>");
		sb.append("<font color=696969>:nom:</font>&nbsp;<font color=9A8B75>→ Emoji (ex&nbsp;: :star: :sword: :dragon:)</font>");
		sb.append("</td>");
		sb.append("<td width=12></td></tr></table>");
		sb.append("<br1>");

		// Palette emojis
		sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
		sb.append("<br1>");
		sb.append("<table width=680><tr><td align=center><font color=9A8B75>Emojis disponibles :</font></td></tr></table>");
		sb.append("<br1>");
		final String[] row1 = { "star", "sword", "crown", "moon", "skull", "scroll01", "heart_01", "dragon", "wolf", "potion" };
		final String[] row2 = { "magic_circle", "clover", "cross", "diamond", "shield", "spade", "sun", "thumb", "trumpet", "friend" };
		sb.append("<table width=680 cellspacing=2><tr>");
		for (final String n : row1)
		{
			appendEmojiCell(sb, n);
		}
		sb.append("</tr><tr>");
		for (final String n : row2)
		{
			appendEmojiCell(sb, n);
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

	private static void appendReturnButton(StringBuilder sb, String target)
	{
		sb.append("<table width=680><tr><td align=center>");
		sb.append("<button value=\"Retour\" action=\"bypass ").append(target).append("\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=80 height=23/>");
		sb.append("</td></tr></table>");
	}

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
	// Helpers donnees
	// -------------------------------------------------------------------------

	private static int getSectionIndex(String key)
	{
		for (int i = 0; i < SECTIONS.length; i++)
		{
			if (SECTIONS[i][0].equals(key))
			{
				return i;
			}
		}
		return -1;
	}

	private static String getTagLabel(int secIdx, String tagKey)
	{
		if ((secIdx < 0) || (tagKey == null) || tagKey.isEmpty() || "_".equals(tagKey))
		{
			return "";
		}
		for (final String[] t : SECTION_TAGS[secIdx])
		{
			if (t[0].equals(tagKey))
			{
				return t[1];
			}
		}
		return tagKey;
	}

	private static String renderEmojis(String text)
	{
		for (final String name : EMOJI_NAMES)
		{
			text = text.replace(":" + name + ":", "<img src=\"L2UI_EPIC.emoji_" + name + "\" width=16 height=16>");
		}
		return text;
	}

	/**
	 * Rendu enrichi du contenu d'un recit :
	 * - Ligne "---" seule → separateur horizontal
	 * - Ligne commencant par "> " → bloc de citation indenté
	 * - Sinon → texte normal avec emojis
	 */
	private static String renderContent(String rawText)
	{
		if (rawText == null)
		{
			return "";
		}
		final String[] lines = rawText.replace("\r\n", "\n").replace("\r", "\n").split("\n", -1);
		final StringBuilder sb = new StringBuilder(rawText.length() * 2);
		for (int i = 0; i < lines.length; i++)
		{
			if (i > 0)
			{
				sb.append("<br1>");
			}
			final String line = lines[i];
			final String trimmed = line.trim();
			if (trimmed.equals("---"))
			{
				sb.append("<img src=\"L2UI.SquareGray\" width=600 height=1>");
			}
			else if (trimmed.startsWith("> "))
			{
				final String quoted = renderEmojis(escHtml(trimmed.substring(2)));
				sb.append("<table width=580 bgcolor=1e1e1e cellpadding=0 cellspacing=0><tr>");
				sb.append("<td width=4 bgcolor=5a4020></td>");
				sb.append("<td width=6></td>");
				sb.append("<td><font color=9A8B75>").append(quoted).append("</font></td>");
				sb.append("<td width=4></td></tr></table>");
			}
			else
			{
				sb.append(renderEmojis(escHtml(line)));
			}
		}
		return sb.toString();
	}

	private static String truncate(String s, int max)
	{
		if (s == null)
		{
			return "";
		}
		return (s.length() > max) ? (s.substring(0, max) + "…") : s;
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
