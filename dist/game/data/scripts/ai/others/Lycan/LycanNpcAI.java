package ai.others.Lycan;

import org.l2jmobius.gameserver.managers.LycanManager;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;

import ai.AbstractNpcAI;

/**
 * IA du NPC 900060 — Murken le Chamane (Ancien de la Meute).
 *
 * <p>Pages HTML servies depuis {@code data/html/mobs/900060/} :</p>
 * <ul>
 *   <li>{@code index.htm}   — Accueil (non-lycan)</li>
 *   <li>{@code lore.htm}    — Lore complet de la Meute</li>
 *   <li>{@code join.htm}    — Conditions d'adhésion</li>
 *   <li>{@code confirm.htm} — Avertissement final + bouton de confirmation</li>
 *   <li>{@code welcome.htm} — Accueil post-inscription</li>
 *   <li>{@code member.htm}  — Statut pour un membre existant</li>
 * </ul>
 */
public class LycanNpcAI extends AbstractNpcAI
{
	private static final int NPC_ID = LycanManager.LYCAN_NPC_ID;

	// Base path pour les fichiers HTML (colocalisés avec le script)
	private static final String HTML_BASE = "data/scripts/ai/others/Lycan/";

	public LycanNpcAI()
	{
		addStartNpc(NPC_ID);
		addFirstTalkId(NPC_ID);
		addTalkId(NPC_ID);

		// Forcer l'initialisation du manager (idempotent, Singleton)
		LycanManager.getInstance();
	}

	// =========================================================================
	// Dialogue principal
	// =========================================================================

	@Override
	public String onFirstTalk(Npc npc, Player player)
	{
		sendHtml(player, npc, getEntryPage(player));
		return null;
	}

	@Override
	public String onTalk(Npc npc, Player player)
	{
		sendHtml(player, npc, getEntryPage(player));
		return null;
	}

	private String getEntryPage(Player player)
	{
		return LycanManager.getInstance().isLycan(player.getObjectId())
			? "member.htm"
			: "index.htm";
	}

	// =========================================================================
	// Navigation et actions
	// =========================================================================

	@Override
	public String onEvent(String event, Npc npc, Player player)
	{
		final LycanManager mgr = LycanManager.getInstance();

		switch (event)
		{
			// --- Navigation lore ---
			case "lore":
			{
				sendHtml(player, npc, "lore.htm");
				return null;
			}

			// --- Conditions d'adhésion ---
			case "join_ask":
			{
				if (mgr.isLycan(player.getObjectId()))
				{
					sendHtml(player, npc, "member.htm");
					return null;
				}
				sendHtml(player, npc, "join.htm");
				return null;
			}

			// --- Confirmation ---
			case "join_confirm":
			{
				if (mgr.isLycan(player.getObjectId()))
				{
					sendHtml(player, npc, "member.htm");
					return null;
				}

				// Vérifier que le joueur n'est pas dans un autre clan (s'il l'est, il doit en sortir lui-même)
				if ((player.getClan() != null) && (mgr.getLycanClan() != null) &&
					(player.getClanId() != mgr.getLycanClan().getId()))
				{
					sendHtmlMsg(player, npc,
						"<font color='FF6666'>Vous appartenez déjà à un autre clan.<br>" +
						"Vous devez en partir avant de rejoindre la Meute.</font><br><br>" +
						"<a action=\"bypass -h npc_%objectId%_join_ask\">Revenir</a>");
					return null;
				}

				sendHtml(player, npc, "confirm.htm");
				return null;
			}

			// --- Inscription finale ---
			case "join_final":
			{
				if (mgr.isLycan(player.getObjectId()))
				{
					sendHtml(player, npc, "member.htm");
					return null;
				}

				final boolean ok = mgr.joinLycan(player);
				if (ok)
				{
					sendHtml(player, npc, "welcome.htm");
				}
				else
				{
					sendHtmlMsg(player, npc,
						"<font color='FF6666'>Une erreur inattendue s'est produite.<br>" +
						"Contactez le staff si ce problème persiste.</font><br><br>" +
						"<a action=\"bypass -h npc_%objectId%_join_ask\">Retour</a>");
				}
				return null;
			}

			// --- Page membre (statut, cooldown, alpha) ---
			case "member_status":
			{
				if (!mgr.isLycan(player.getObjectId()))
				{
					sendHtml(player, npc, "index.htm");
					return null;
				}
				sendMemberStatus(player, npc, mgr);
				return null;
			}

			// --- Retour accueil ---
			case "home":
			{
				sendHtml(player, npc, getEntryPage(player));
				return null;
			}
		}

		sendHtml(player, npc, getEntryPage(player));
		return null;
	}

	// =========================================================================
	// Page membre dynamique
	// =========================================================================

	/**
	 * Génère la page de statut en temps réel (cooldown, alpha, meute en ligne).
	 */
	private void sendMemberStatus(Player player, Npc npc, LycanManager mgr)
	{
		final long cooldownMs = mgr.getRemainingCooldownMs(player);
		final boolean transformed = player.getTransformationId() == LycanManager.LYCAN_TRANSFORM_ID;
		final String alphaName = mgr.getAlphaName();
		final boolean isAlpha = (player.getObjectId() == mgr.getAlphaCharId());
		final int onlineCount = mgr.getOnlineLycans().size();
		final int totalCount = mgr.getLycanCount();

		final StringBuilder sb = new StringBuilder();
		sb.append("<html><body>");
		sb.append("<table width=293 bgcolor='100808'>");
		sb.append("<tr><td align=center>");

		sb.append("<font color='B09878'><b>— Statut de la Meute —</b></font><br>");
		sb.append("<br>");

		// Alpha
		sb.append("<table width=280><tr>");
		sb.append("<td width=140><font color='999999'>Alpha actuel</font></td>");
		sb.append("<td><font color='LEVEL'>").append(alphaName);
		if (isAlpha) sb.append(" <font color='FF9900'>(Vous)</font>");
		sb.append("</font></td></tr>");

		// Meute
		sb.append("<tr><td><font color='999999'>Membres en ligne</font></td>");
		sb.append("<td><font color='FFFFFF'>").append(onlineCount).append(" / ").append(totalCount).append("</font></td></tr>");

		// Transformation
		sb.append("<tr><td><font color='999999'>Forme de loup</font></td>");
		if (transformed)
		{
			sb.append("<td><font color='FF6666'>Active en ce moment</font></td>");
		}
		else if (cooldownMs > 0)
		{
			final long minutes = cooldownMs / 60_000L;
			final long seconds = (cooldownMs % 60_000L) / 1_000L;
			sb.append("<td><font color='FF9900'>").append(minutes).append("m ").append(seconds).append("s</font></td>");
		}
		else
		{
			sb.append("<td><font color='00FF00'>Disponible !</font></td>");
		}
		sb.append("</tr></table>");

		sb.append("<br>");
		sb.append("<font color='999999'><i>La malédiction est permanente.<br>Vous ne pouvez pas quitter la Meute.</i></font>");
		sb.append("<br><br>");
		sb.append("<button value=\"Retour\" action=\"bypass -h npc_%objectId%_home\" width=140 height=27 back=\"L2UI_ct1.button_df\" fore=\"L2UI_ct1.button_df\">");

		sb.append("</td></tr></table>");
		sb.append("</body></html>");

		sendHtmlMsg(player, npc, sb.toString());
	}

	// =========================================================================
	// Utilitaires
	// =========================================================================

	/** Envoie une page HTML depuis le dossier 900060/. */
	private void sendHtml(Player player, Npc npc, String filename)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		html.setFile(player, HTML_BASE + filename);
		player.sendPacket(html);
	}

	/** Envoie du contenu HTML inline (pour les messages d'erreur dynamiques). */
	private void sendHtmlMsg(Player player, Npc npc, String content)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		html.setHtml(
			"<html><body>" +
			"<table width=293 bgcolor='100808'><tr><td align=center><br>" +
			content +
			"<br></td></tr></table>" +
			"</body></html>");
		player.sendPacket(html);
	}

	public static void main(String[] args)
	{
		new LycanNpcAI();
	}
}
