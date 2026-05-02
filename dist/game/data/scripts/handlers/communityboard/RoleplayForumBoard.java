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

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.logging.Logger;

import org.l2jmobius.gameserver.communitybbs.BB.Forum;
import org.l2jmobius.gameserver.communitybbs.BB.Post;
import org.l2jmobius.gameserver.communitybbs.BB.Topic;
import org.l2jmobius.gameserver.communitybbs.Manager.ForumsBBSManager;
import org.l2jmobius.gameserver.communitybbs.Manager.PostBBSManager;
import org.l2jmobius.gameserver.communitybbs.Manager.TopicBBSManager;
import org.l2jmobius.gameserver.communitybbs.TopicConstructorType;
import org.l2jmobius.gameserver.handler.CommunityBoardHandler;
import org.l2jmobius.gameserver.handler.IWriteBoardHandler;
import org.l2jmobius.gameserver.model.actor.Player;

/**
 * Forum Roleplay – permet aux joueurs de poster des textes narratifs/RP.
 * Repose sur l'infrastructure Forum/Topic/Post existante (type NORMAL).
 */
public class RoleplayForumBoard implements IWriteBoardHandler
{
	private static final Logger LOGGER = Logger.getLogger(RoleplayForumBoard.class.getName());

	private static final String FORUM_NAME = "ElmoredenRP";
	private static final int TOPICS_PER_PAGE = 10;

	/** ID du forum RP, résolu au premier accès. */
	private static volatile int _forumId = -1;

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
	// Initialisation du forum
	// -------------------------------------------------------------------------

	private static int getForumId()
	{
		if (_forumId < 0)
		{
			initForum();
		}
		return _forumId;
	}

	private static synchronized void initForum()
	{
		if (_forumId >= 0)
		{
			return;
		}

		Forum rpForum = ForumsBBSManager.getInstance().getForumByName(FORUM_NAME);
		if (rpForum == null)
		{
			final Forum normalRoot = ForumsBBSManager.getInstance().getForumByName("NormalRoot");
			if (normalRoot == null)
			{
				LOGGER.warning("RoleplayForumBoard: Forum parent 'NormalRoot' introuvable – le forum RP ne peut pas être créé.");
				return;
			}
			normalRoot.vload();
			rpForum = ForumsBBSManager.getInstance().createNewForum(FORUM_NAME, normalRoot, Forum.NORMAL, Forum.ALL, 0);
			LOGGER.info("RoleplayForumBoard: Forum '" + FORUM_NAME + "' créé (id=" + rpForum.getID() + ").");
		}
		rpForum.vload();
		_forumId = rpForum.getID();
	}

	// -------------------------------------------------------------------------
	// Routing des commandes bypass
	// -------------------------------------------------------------------------

	@Override
	public boolean parseCommunityBoardCommand(String command, Player player)
	{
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
			final int topicId = Integer.parseInt(command.substring("_bbsrpforum;read;".length()));
			returnHtml = buildPostView(player, topicId);
		}
		else if (command.equals("_bbsrpforum;new"))
		{
			returnHtml = buildNewTopicForm();
		}
		else if (command.startsWith("_bbsrpforum;del;"))
		{
			final int topicId = Integer.parseInt(command.substring("_bbsrpforum;del;".length()));
			deleteTopic(player, topicId);
			returnHtml = buildTopicList(player, 1);
		}
		else
		{
			returnHtml = buildTopicList(player, 1);
		}

		if (returnHtml != null)
		{
			CommunityBoardHandler.separateAndSend(returnHtml, player);
		}
		return true;
	}

	// -------------------------------------------------------------------------
	// Handler écriture (Write RoleplayForum crea 0 Title Content _)
	// -------------------------------------------------------------------------

	@Override
	public boolean writeCommunityBoardCommand(Player player, String arg1, String arg2, String arg3, String arg4, String arg5)
	{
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
				createTopic(player, title, content);
			}
		}

		CommunityBoardHandler.separateAndSend(buildTopicList(player, 1), player);
		return true;
	}

	// -------------------------------------------------------------------------
	// Opérations métier
	// -------------------------------------------------------------------------

	private void createTopic(Player player, String title, String content)
	{
		final int forumId = getForumId();
		if (forumId < 0)
		{
			player.sendMessage("Le forum RP est temporairement indisponible.");
			return;
		}
		final Forum forum = ForumsBBSManager.getInstance().getForumByID(forumId);
		if (forum == null)
		{
			return;
		}
		forum.vload();
		final long now = System.currentTimeMillis();
		final Topic t = new Topic(TopicConstructorType.CREATE, TopicBBSManager.getInstance().getMaxID(forum) + 1, forumId, title, now, player.getName(), player.getObjectId(), Topic.NORMAL, 0);
		forum.addTopic(t);
		TopicBBSManager.getInstance().setMaxID(t.getID(), forum);
		final Post p = new Post(player.getName(), player.getObjectId(), now, t.getID(), forumId, content);
		PostBBSManager.getInstance().addPostByTopic(p, t);
	}

	private void deleteTopic(Player player, int topicId)
	{
		final int forumId = getForumId();
		if (forumId < 0)
		{
			return;
		}
		final Forum forum = ForumsBBSManager.getInstance().getForumByID(forumId);
		if (forum == null)
		{
			return;
		}
		forum.vload();
		final Topic t = forum.getTopic(topicId);
		if (t == null)
		{
			return;
		}
		if (!player.isGM() && !player.getName().equals(t.getOwnerName()))
		{
			player.sendMessage("Vous ne pouvez supprimer que vos propres récits.");
			return;
		}
		final Post p = PostBBSManager.getInstance().getGPosttByTopic(t);
		if (p != null)
		{
			p.deleteMe(t);
		}
		t.deleteme(forum);
	}

	// -------------------------------------------------------------------------
	// Construction HTML – liste des topics
	// -------------------------------------------------------------------------

	private String buildTopicList(Player player, int page)
	{
		final int forumId = getForumId();
		final Forum forum = (forumId >= 0) ? ForumsBBSManager.getInstance().getForumByID(forumId) : null;

		final StringBuilder sb = new StringBuilder(6000);
		sb.append(buildPageHeader(false));

		// Titre de section
		sb.append("<table width=680><tr>");
		sb.append("<td width=32 align=center><img src=\"L2UI_EPIC.RevengeWnd_PledgeIcon\" width=32 height=32></td>");
		sb.append("<td align=left><font color=f8ab3a>FORUM ROLEPLAY</font>&nbsp;<font color=9A8B75>- Chroniques d'Elmoreden</font></td>");
		sb.append("<td align=right><button value=\"Nouveau recit\" action=\"bypass _bbsrpforum;new\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=110 height=23/></td>");
		sb.append("</tr></table>");
		sb.append("<br1>");
		sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
		sb.append("<br1>");

		// En-têtes colonnes
		sb.append("<table width=680 bgcolor=1a1a1a><tr>");
		sb.append("<td width=390 align=center height=22><font color=9A8B75>TITRE</font></td>");
		sb.append("<td width=155 align=center><font color=9A8B75>AUTEUR</font></td>");
		sb.append("<td width=135 align=center><font color=9A8B75>DATE</font></td>");
		sb.append("</tr></table>");

		if (forum == null)
		{
			sb.append("<table width=680><tr><td align=center height=30><font color=9A8B75>Forum indisponible.</font></td></tr></table>");
		}
		else
		{
			forum.vload();
			final SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yy");
			final int maxId = TopicBBSManager.getInstance().getMaxID(forum);
			final int total = forum.getTopicSize();
			int shown = 0;
			int skipped = 0;
			final int skip = TOPICS_PER_PAGE * (page - 1);

			for (int j = maxId; (j >= 0) && (shown < TOPICS_PER_PAGE); j--)
			{
				final Topic t = forum.getTopic(j);
				if (t == null)
				{
					continue;
				}
				if (skipped < skip)
				{
					skipped++;
					continue;
				}
				final String bg = (shown % 2 == 0) ? "131313" : "1c1c1c";
				sb.append("<table width=680 bgcolor=").append(bg).append("><tr>");
				sb.append("<td width=390 align=left height=22><font color=CDB38B>&nbsp;&nbsp;<a action=\"bypass _bbsrpforum;read;").append(t.getID()).append("\">").append(escHtml(t.getName())).append("</a></font></td>");
				sb.append("<td width=155 align=center><font color=9A8B75>").append(t.getOwnerName()).append("</font></td>");
				sb.append("<td width=135 align=center><font color=9A8B75>").append(sdf.format(new Date(t.getDate()))).append("</font></td>");
				sb.append("</tr></table>");
				shown++;
			}

			if (shown == 0)
			{
				sb.append("<table width=680><tr><td align=center height=50><font color=9A8B75>Aucun recit pour l'instant. Soyez le premier a ecrire !</font></td></tr></table>");
			}

			// Lignes vides pour maintenir la hauteur de la fenêtre
			for (int i = shown; i < TOPICS_PER_PAGE; i++)
			{
				final String bg = (i % 2 == 0) ? "131313" : "1c1c1c";
				sb.append("<table width=680 bgcolor=").append(bg).append("><tr><td height=22></td></tr></table>");
			}

			// Pagination
			final int totalPages = Math.max(1, (total + TOPICS_PER_PAGE - 1) / TOPICS_PER_PAGE);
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
		}

		sb.append(buildPageFooter());
		return sb.toString();
	}

	// -------------------------------------------------------------------------
	// Construction HTML – lecture d'un récit
	// -------------------------------------------------------------------------

	private String buildPostView(Player player, int topicId)
	{
		final int forumId = getForumId();
		final Forum forum = (forumId >= 0) ? ForumsBBSManager.getInstance().getForumByID(forumId) : null;

		// Page scrollable pour lire des textes longs
		final StringBuilder sb = new StringBuilder(6000);
		sb.append(buildPageHeader(true));

		if (forum == null)
		{
			sb.append("<table width=680><tr><td align=center><font color=9A8B75>Forum indisponible.</font></td></tr></table>");
			sb.append(buildPageFooter());
			return sb.toString();
		}

		forum.vload();
		final Topic t = forum.getTopic(topicId);

		if (t == null)
		{
			sb.append("<table width=680><tr><td align=center height=40><font color=9A8B75>Recit introuvable.</font></td></tr></table>");
			sb.append("<table width=680><tr><td align=left><button value=\"Retour\" action=\"bypass _bbsrpforum\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=80 height=23/></td></tr></table>");
			sb.append(buildPageFooter());
			return sb.toString();
		}

		final Post p = PostBBSManager.getInstance().getGPosttByTopic(t);
		final String content = (p != null && p.getCPost(0) != null) ? p.getCPost(0).getPostText() : "(contenu vide)";
		final SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy HH:mm");

		// Titre du récit
		sb.append("<table width=680><tr>");
		sb.append("<td width=32 align=center><img src=\"L2UI_EPIC.RevengeWnd_PledgeIcon\" width=32 height=32></td>");
		sb.append("<td align=left><font color=f8ab3a>").append(escHtml(t.getName())).append("</font></td>");
		sb.append("</tr></table>");
		sb.append("<br1>");
		sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
		sb.append("<br1>");

		// Méta-infos
		sb.append("<table width=680><tr>");
		sb.append("<td align=left><font color=9A8B75>par&nbsp;<font color=CDB38B>").append(escHtml(t.getOwnerName())).append("</font></font></td>");
		sb.append("<td align=right><font color=9A8B75>").append(sdf.format(new Date(t.getDate()))).append("</font></td>");
		sb.append("</tr></table>");
		sb.append("<br1>");
		sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
		sb.append("<br>");

		// Corps du texte RP
		sb.append("<table width=680 bgcolor=131313><tr>");
		sb.append("<td width=20></td>");
		sb.append("<td width=640 align=left valign=top>");
		sb.append("<br><font color=CDB38B>").append(content).append("</font><br>");
		sb.append("</td>");
		sb.append("<td width=20></td>");
		sb.append("</tr></table>");
		sb.append("<br>");
		sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
		sb.append("<br1>");

		// Boutons d'action
		sb.append("<table width=680><tr>");
		sb.append("<td align=left><button value=\"Retour\" action=\"bypass _bbsrpforum\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=80 height=23/></td>");
		if (player.isGM() || player.getName().equals(t.getOwnerName()))
		{
			sb.append("<td align=right><button value=\"Supprimer\" action=\"bypass _bbsrpforum;del;").append(t.getID()).append("\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=80 height=23/></td>");
		}
		sb.append("</tr></table>");
		sb.append("<br>");

		sb.append(buildPageFooter());
		return sb.toString();
	}

	// -------------------------------------------------------------------------
	// Construction HTML – formulaire de création
	// -------------------------------------------------------------------------

	private String buildNewTopicForm()
	{
		final StringBuilder sb = new StringBuilder(2500);
		sb.append(buildPageHeader(false));

		// Titre de section
		sb.append("<table width=680><tr>");
		sb.append("<td width=32 align=center><img src=\"L2UI_EPIC.RevengeWnd_PledgeIcon\" width=32 height=32></td>");
		sb.append("<td align=left><font color=f8ab3a>NOUVEAU RECIT</font>&nbsp;<font color=9A8B75>- Partagez votre histoire</font></td>");
		sb.append("</tr></table>");
		sb.append("<br1>");
		sb.append("<table width=680><tr><td><img src=\"L2UI.SquareGray\" width=680 height=1></td></tr></table>");
		sb.append("<br>");

		// Formulaire
		sb.append("<table width=680 bgcolor=131313><tr><td align=center valign=top>");
		sb.append("<table width=650>");
		sb.append("<tr><td height=12></td></tr>");
		// Champ titre
		sb.append("<tr>");
		sb.append("<td width=80 align=right><font color=9A8B75>Titre :</font></td>");
		sb.append("<td width=10></td>");
		sb.append("<td width=560><edit var=\"Title\" width=555 height=13></td>");
		sb.append("</tr>");
		sb.append("<tr><td height=8></td></tr>");
		// Champ contenu
		sb.append("<tr>");
		sb.append("<td width=80 align=right valign=top><font color=9A8B75>Recit :</font></td>");
		sb.append("<td width=10></td>");
		sb.append("<td width=560><MultiEdit var=\"Content\" width=555 height=260></td>");
		sb.append("</tr>");
		sb.append("<tr><td height=10></td></tr>");
		// Boutons
		sb.append("<tr><td></td><td></td><td align=left>");
		sb.append("<button value=\"Publier\" action=\"Write RoleplayForum crea 0 Title Content _\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=80 height=23/>");
		sb.append("&nbsp;&nbsp;");
		sb.append("<button value=\"Annuler\" action=\"bypass _bbsrpforum\" back=\"l2ui_ct1.Button_DF_Msn_down\" fore=\"l2ui_ct1.Button_DF_Msn\" width=80 height=23/>");
		sb.append("</td></tr>");
		sb.append("<tr><td height=10></td></tr>");
		sb.append("</table></td></tr></table>");

		sb.append(buildPageFooter());
		return sb.toString();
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

	/**
	 * @param scrollable false = fenêtre fixe (noscrollbar, hauteurs figées) ; true = contenu scrollable (vue lecture)
	 */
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
