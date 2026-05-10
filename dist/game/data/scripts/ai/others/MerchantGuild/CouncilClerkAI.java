package ai.others.MerchantGuild;

import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.l2jmobius.gameserver.data.sql.CharInfoTable;
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.managers.MerchantGuildManager;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.merchantguild.MerchantGuild;
import org.l2jmobius.gameserver.model.merchantguild.MerchantGuildMember;
import org.l2jmobius.gameserver.model.merchantguild.MerchantGuildRank;
import org.l2jmobius.gameserver.model.merchantguild.MerchantLicense;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;

import ai.AbstractNpcAI;

/**
 * IA du Greffier du Conseil des Guildes Marchandes (NPC 90212).
 * Interface complète : création, membres, trésor, licences, enchères,
 * classement, permis marchand spécial.
 * @author Elmoreden II Staff
 */
public class CouncilClerkAI extends AbstractNpcAI
{
	public static final int COUNCIL_CLERK_NPC_ID = 90212;

	private static final long GUILD_CREATION_COST = 1_000_000L;
	private static final long MIN_BID              = 100_000L;
	private static final long MIN_DISTRIBUTE       = 1L;

	private CouncilClerkAI()
	{
		addStartNpc(COUNCIL_CLERK_NPC_ID);
		addTalkId(COUNCIL_CLERK_NPC_ID);
		addFirstTalkId(COUNCIL_CLERK_NPC_ID);
	}

	@Override
	public String onFirstTalk(Npc npc, Player player)
	{
		showMainPage(npc, player);
		return null;
	}

	@Override
	public String onTalk(Npc npc, Player player)
	{
		showMainPage(npc, player);
		return null;
	}

	@Override
	public String onEvent(String event, Npc npc, Player player)
	{
		switch (event)
		{
			case "main":               showMainPage(npc, player);            break;
			case "create_guild":       showCreateGuildForm(npc, player);     break;
			case "my_guild":           showMyGuildPage(npc, player);         break;
			case "members":            showMembersPage(npc, player);         break;
			case "invite_form":        showInviteForm(npc, player);          break;
			case "treasury":           showTreasuryPage(npc, player);        break;
			case "licenses":           showLicensesPage(npc, player);        break;
			case "auctions":           showAuctionsPage(npc, player);        break;
			case "ranking":            showRankingPage(npc, player);         break;
			case "invitation":         showInvitationPage(npc, player);      break;
			case "accept_invite":      handleAcceptInvite(npc, player);      break;
			case "refuse_invite":      handleRefuseInvite(npc, player);      break;
			case "special_merchant":   showSpecialMerchantPage(npc, player); break;
			case "buy_permit":         handleBuyPermit(npc, player);         break;
			case "despawn_special":    handleDespawnSpecial(npc, player);    break;
			default:
			{
				if (event.startsWith("create_guild_confirm "))
				{
					handleCreateGuild(npc, player, event.substring(21).trim());
				}
				else if (event.startsWith("promote "))
				{
					handlePromote(npc, player, safeParseInt(event.substring(8).trim(), -1));
				}
				else if (event.startsWith("demote "))
				{
					handleDemote(npc, player, safeParseInt(event.substring(7).trim(), -1));
				}
				else if (event.startsWith("kick "))
				{
					handleKick(npc, player, safeParseInt(event.substring(5).trim(), -1));
				}
				else if (event.startsWith("invite "))
				{
					handleInvite(npc, player, event.substring(7).trim());
				}
				else if (event.startsWith("distribute "))
				{
					handleDistribute(npc, player, safeParseLong(event.substring(11).trim(), 0L));
				}
				else if (event.startsWith("bid "))
				{
					final String[] parts = event.substring(4).trim().split(" ", 2);
					if (parts.length == 2)
					{
						handleBid(npc, player, parts[0], safeParseLong(parts[1], 0L));
					}
				}
				break;
			}
		}
		return null;
	}

	// =========================================================================
	// Pages HTML
	// =========================================================================

	private void showMainPage(Npc npc, Player player)
	{
		final MerchantGuild guild   = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		final MerchantGuild pending = MerchantGuildManager.getInstance().getPendingInvitation(player.getObjectId());

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>Greffier du Conseil</title><body>");
		sb.append("<center>");
		sb.append("<img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"B09878\" name=\"hs13\">Greffier du Conseil des Guildes</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=270 height=1><br>");
		sb.append("</center>");
		sb.append("<br>");
		sb.append("<font color=\"808080\">Le Conseil enregistre. Le Conseil compte.<br>Le Conseil se souvient.</font>");
		sb.append("<br><br>");

		sb.append("<center><table width=250>");

		if (pending != null)
		{
			sb.append("<tr><td align=center bgcolor=332200>");
			sb.append("<button value=\"★ Invitation en attente\" action=\"bypass -h Quest CouncilClerkAI invitation\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			sb.append("</td></tr><tr><td height=4></td></tr>");
		}

		if (guild != null)
		{
			final MerchantGuildMember self = guild.getMember(player.getObjectId());
			final String rankName = (self != null) ? self.getRank().getName() : "";
			sb.append("<tr><td align=center bgcolor=1A1A2E>");
			sb.append("<font color=\"FFAA00\">").append(sanitize(guild.getName())).append("</font>");
			sb.append(" <font color=\"808080\">— Niv.").append(guild.getLevel()).append(" — ").append(rankName).append("</font>");
			sb.append("</td></tr><tr><td height=4></td></tr>");

			sb.append("<tr><td align=center>");
			sb.append("<button value=\"Ma Guilde\" action=\"bypass -h Quest CouncilClerkAI my_guild\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			sb.append("</td></tr><tr><td height=2></td></tr>");

			sb.append("<tr><td align=center>");
			sb.append("<button value=\"Enchères de boutiques\" action=\"bypass -h Quest CouncilClerkAI auctions\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			sb.append("</td></tr><tr><td height=2></td></tr>");
		}
		else if (pending == null)
		{
			sb.append("<tr><td align=center>");
			sb.append("<button value=\"Fonder une Guilde Marchande\" action=\"bypass -h Quest CouncilClerkAI create_guild\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			sb.append("</td></tr><tr><td height=2></td></tr>");
		}

		sb.append("<tr><td align=center>");
		sb.append("<button value=\"Classement des Guildes\" action=\"bypass -h Quest CouncilClerkAI ranking\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</td></tr>");

		sb.append("</table></center>");
		sb.append("<br>");
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32></center>");
		sb.append("</body></html>");

		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	private void showCreateGuildForm(Npc npc, Player player)
	{
		if (MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId()) != null)
		{
			player.sendMessage("[Guilde] Vous êtes déjà membre d'une guilde marchande.");
			showMainPage(npc, player);
			return;
		}

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>Fonder une Guilde</title><body>");
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Fonder une Guilde Marchande</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=270 height=1></center>");
		sb.append("<br>");

		// Conditions requises
		sb.append("<table width=270 bgcolor=0D0D0D>");
		sb.append("<tr><td><font color=\"B09878\">Prérequis :</font></td></tr>");

		final boolean hasClan    = (player.getClan() != null);
		final boolean isClanLeader = hasClan && player.isClanLeader();
		final boolean hasFunds   = (player.getAdena() >= GUILD_CREATION_COST);
		final boolean noGuild    = !_playerToGuildExists(player.getObjectId());

		sb.append("<tr><td>").append(isClanLeader ? "<font color=\"00AA00\">✓</font>" : "<font color=\"FF4444\">✗</font>").append(" Être chef de clan</td></tr>");
		sb.append("<tr><td>").append(hasFunds ? "<font color=\"00AA00\">✓</font>" : "<font color=\"FF4444\">✗</font>").append(" ").append(formatAdena(GUILD_CREATION_COST)).append(" Adenas en poche</td></tr>");
		sb.append("<tr><td>").append(noGuild ? "<font color=\"00AA00\">✓</font>" : "<font color=\"FF4444\">✗</font>").append(" Ne pas être dans une guilde marchande</td></tr>");
		sb.append("</table>");
		sb.append("<br>");

		if (isClanLeader && hasFunds && noGuild)
		{
			sb.append("<font color=\"B09878\">Nom de votre guilde :</font><br><br>");
			sb.append("<center><edit var=\"gname\" width=210></edit></center><br><br>");
			sb.append("<center><table width=250><tr>");
			sb.append("<td align=center><button value=\"Fonder\" action=\"bypass -h Quest CouncilClerkAI create_guild_confirm $gname\" width=115 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td>");
			sb.append("<td align=center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI main\" width=115 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td>");
			sb.append("</tr></table></center>");
		}
		else
		{
			sb.append("<center><font color=\"808080\">Remplissez les conditions pour fonder une guilde.</font></center><br>");
			sb.append("<center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI main\" width=130 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></center>");
		}

		sb.append("</body></html>");
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	private void showMyGuildPage(Npc npc, Player player)
	{
		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		if (guild == null) { showMainPage(npc, player); return; }

		final MerchantGuildMember self = guild.getMember(player.getObjectId());
		final boolean isConsul    = (self != null) && (self.getRank() == MerchantGuildRank.CONSUL);
		final boolean isNego      = (self != null) && (self.getRank() == MerchantGuildRank.NEGOCIANT);
		final boolean isPrivileged = isConsul || isNego;

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>").append(sanitize(guild.getName())).append("</title><body>");
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"FFAA00\" name=\"hs13\">").append(sanitize(guild.getName())).append("</font><br>");

		// Badge de niveau
		sb.append("<font color=\"B09878\">").append(getLevelLabel(guild.getLevel())).append("</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=270 height=1></center><br>");

		// Tableau de statistiques
		sb.append("<table width=270 bgcolor=111111>");
		sb.append("<tr><td width=130><font color=\"B09878\">Niveau :</font></td><td>").append(guild.getLevel()).append(" / 3");
		// Barre de progression vers le prochain niveau
		if (guild.getLevel() < 3)
		{
			final long next = MerchantGuild.LEVEL_THRESHOLDS[guild.getLevel()];
			final long pct  = (long) (guild.getTotalAdenaProcessed() * 100.0 / next);
			sb.append(" <font color=\"606060\">(").append(pct).append("% du niv. suivant)</font>");
		}
		sb.append("</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Trésor :</font></td><td><font color=\"00FF00\">").append(formatAdena(guild.getAdenaTreasury())).append(" A</font></td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Licences :</font></td><td>").append(guild.getActiveLicenseCount()).append(" / ").append(guild.getMaxLicenses()).append("</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Score cycle :</font></td><td>").append(formatAdena((long) guild.getCycleScore())).append("</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Membres :</font></td><td>").append(guild.getMemberCount()).append("</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Votre rang :</font></td><td>").append(self != null ? self.getRank().getName() : "—").append("</td></tr>");
		sb.append("</table><br>");

		sb.append("<center><table width=250>");

		sb.append("<tr><td align=center><button value=\"Membres\" action=\"bypass -h Quest CouncilClerkAI members\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td></tr>");
		sb.append("<tr><td height=2></td></tr>");

		if (isPrivileged)
		{
			sb.append("<tr><td align=center><button value=\"Inviter un joueur\" action=\"bypass -h Quest CouncilClerkAI invite_form\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td></tr>");
			sb.append("<tr><td height=2></td></tr>");
		}

		sb.append("<tr><td align=center><button value=\"Trésor\" action=\"bypass -h Quest CouncilClerkAI treasury\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td></tr>");
		sb.append("<tr><td height=2></td></tr>");

		sb.append("<tr><td align=center><button value=\"Mes Licences actives\" action=\"bypass -h Quest CouncilClerkAI licenses\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td></tr>");
		sb.append("<tr><td height=2></td></tr>");

		if (guild.canSpawnSpecialMerchant() && isConsul)
		{
			sb.append("<tr><td align=center><button value=\"Marchand Spécial\" action=\"bypass -h Quest CouncilClerkAI special_merchant\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td></tr>");
			sb.append("<tr><td height=2></td></tr>");
		}

		sb.append("<tr><td align=center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI main\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td></tr>");

		sb.append("</table></center>");
		sb.append("</body></html>");

		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	private void showMembersPage(Npc npc, Player player)
	{
		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		if (guild == null) { showMainPage(npc, player); return; }

		final MerchantGuildMember self   = guild.getMember(player.getObjectId());
		final boolean isConsul = (self != null) && (self.getRank() == MerchantGuildRank.CONSUL);

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>Membres — ").append(sanitize(guild.getName())).append("</title><body>");
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Membres</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=270 height=1></center><br>");

		final List<MerchantGuildMember> members = guild.getMembers();
		if (members.isEmpty())
		{
			sb.append("<center><font color=\"808080\">Aucun membre enregistré.</font></center>");
		}
		else
		{
			sb.append("<table width=280>");
			sb.append("<tr bgcolor=1A1A1A>");
			sb.append("<td width=110><font color=\"B09878\">Nom</font></td>");
			sb.append("<td width=90><font color=\"B09878\">Rang</font></td>");
			sb.append("<td width=60><font color=\"B09878\">Statut</font></td>");
			sb.append("<td></td></tr>");

			for (MerchantGuildMember m : members)
			{
				final String charName   = getCharName(m.getPlayerObjId());
				final boolean isSelf    = (m.getPlayerObjId() == player.getObjectId());
				final boolean isOnline  = (World.getInstance().getPlayer(m.getPlayerObjId()) != null);

				sb.append("<tr>");
				sb.append("<td>").append(isSelf ? "<font color=\"FFFF00\">" : "").append(sanitize(charName)).append(isSelf ? "</font>" : "").append("</td>");
				sb.append("<td><font color=\"").append(getRankColor(m.getRank())).append("\">").append(m.getRank().getName()).append("</font></td>");
				sb.append("<td><font color=\"").append(isOnline ? "00AA00" : "606060").append("\">").append(isOnline ? "En ligne" : "Hors ligne").append("</font></td>");
				sb.append("<td>");

				if (isConsul && !isSelf)
				{
					if (m.getRank() != MerchantGuildRank.CONSUL)
					{
						sb.append("<a action=\"bypass -h Quest CouncilClerkAI promote ").append(m.getPlayerObjId()).append("\"><font color=\"00AA00\">[▲]</font></a> ");
					}
					if (m.getRank() != MerchantGuildRank.APPRENTI)
					{
						sb.append("<a action=\"bypass -h Quest CouncilClerkAI demote ").append(m.getPlayerObjId()).append("\"><font color=\"FF8800\">[▼]</font></a> ");
					}
					sb.append("<a action=\"bypass -h Quest CouncilClerkAI kick ").append(m.getPlayerObjId()).append("\"><font color=\"FF4444\">[✗]</font></a>");
				}

				sb.append("</td></tr>");
			}
			sb.append("</table>");
		}

		sb.append("<br><center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI my_guild\" width=130 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></center>");
		sb.append("</body></html>");

		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	private void showInviteForm(Npc npc, Player player)
	{
		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		if (guild == null) { showMainPage(npc, player); return; }

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>Inviter</title><body>");
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Inviter un joueur</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=270 height=1></center><br>");
		sb.append("L'invitation sera valide <font color=\"FFAA00\">48 heures</font>.<br><br>");
		sb.append("<font color=\"B09878\">Nom du joueur :</font><br><br>");
		sb.append("<center><edit var=\"pname\" width=200></edit></center><br><br>");
		sb.append("<center><table width=250><tr>");
		sb.append("<td align=center><button value=\"Inviter\" action=\"bypass -h Quest CouncilClerkAI invite $pname\" width=115 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td>");
		sb.append("<td align=center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI my_guild\" width=115 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td>");
		sb.append("</tr></table></center>");
		sb.append("</body></html>");

		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	private void showTreasuryPage(Npc npc, Player player)
	{
		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		if (guild == null) { showMainPage(npc, player); return; }

		final MerchantGuildMember self   = guild.getMember(player.getObjectId());
		final boolean isConsul = (self != null) && (self.getRank() == MerchantGuildRank.CONSUL);

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>Trésor</title><body>");
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Trésor de la guilde</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=270 height=1></center><br>");

		sb.append("<table width=270 bgcolor=111111>");
		sb.append("<tr><td width=140><font color=\"B09878\">Trésor actuel :</font></td><td><font color=\"00FF00\">").append(formatAdena(guild.getAdenaTreasury())).append(" A</font></td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Membres :</font></td><td>").append(guild.getMemberCount()).append("</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Adenas générés :</font></td><td>").append(formatAdena(guild.getTotalAdenaProcessed())).append(" A</td></tr>");
		sb.append("</table><br>");

		if (isConsul && (guild.getMemberCount() > 0))
		{
			final long sharePerMember = guild.getAdenaTreasury() / guild.getMemberCount();
			sb.append("<font color=\"808080\">Montant à distribuer par membre :</font><br><br>");
			sb.append("<center><edit var=\"dist_amount\" width=180>").append(sharePerMember).append("</edit></center><br><br>");
			sb.append("<center><table width=250><tr>");
			sb.append("<td align=center><button value=\"Distribuer\" action=\"bypass -h Quest CouncilClerkAI distribute $dist_amount\" width=115 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td>");
			sb.append("<td align=center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI my_guild\" width=115 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td>");
			sb.append("</tr></table></center>");
		}
		else
		{
			sb.append("<center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI my_guild\" width=130 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></center>");
		}

		sb.append("</body></html>");
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	private void showLicensesPage(Npc npc, Player player)
	{
		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		if (guild == null) { showMainPage(npc, player); return; }

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>Licences</title><body>");
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Licences actives</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=270 height=1></center><br>");

		final List<MerchantLicense> licenses = guild.getLicenses();
		boolean hasActive = false;

		sb.append("<table width=280>");
		sb.append("<tr bgcolor=1A1A1A>");
		sb.append("<td><font color=\"B09878\">Boutique</font></td>");
		sb.append("<td><font color=\"B09878\">Marge</font></td>");
		sb.append("<td><font color=\"B09878\">Revenus</font></td>");
		sb.append("<td><font color=\"B09878\">Expiration</font></td></tr>");

		for (MerchantLicense lic : licenses)
		{
			if (lic.isExpired()) continue;
			hasActive = true;

			final long remainingDays = lic.getTimeRemainingMs() / (24 * 60 * 60 * 1000L);
			sb.append("<tr>");
			sb.append("<td>").append(sanitize(lic.getShopKey())).append("</td>");
			sb.append("<td>").append((int) (lic.getMarginRate() * 100)).append("%</td>");
			sb.append("<td>").append(formatAdena(lic.getAdenaGenerated())).append("</td>");
			sb.append("<td><font color=\"").append(remainingDays <= 2 ? "FF4444" : "AAAAAA").append("\">").append(remainingDays).append("j</font></td>");
			sb.append("</tr>");
		}
		sb.append("</table>");

		if (!hasActive)
		{
			sb.append("<br><center><font color=\"808080\">Aucune licence active. Participez aux enchères !</font></center>");
		}

		sb.append("<br><center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI my_guild\" width=130 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></center>");
		sb.append("</body></html>");

		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	private void showAuctionsPage(Npc npc, Player player)
	{
		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		if (guild == null) { showMainPage(npc, player); return; }

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>Enchères</title><body>");
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Enchères de boutiques</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=270 height=1></center><br>");
		sb.append("<font color=\"808080\">Enchère min. : <font color=\"FFAA00\">").append(formatAdena(MIN_BID)).append(" Adenas</font> du trésor</font><br>");
		sb.append("<font color=\"808080\">Les licences durent 15 jours. La marge est versée automatiquement.</font><br><br>");

		sb.append("<table width=280>");
		sb.append("<tr bgcolor=1A1A1A>");
		sb.append("<td width=130><font color=\"B09878\">Boutique</font></td>");
		sb.append("<td width=60><font color=\"B09878\">Marge</font></td>");
		sb.append("<td width=55><font color=\"B09878\">État</font></td>");
		sb.append("<td></td></tr>");

		for (Map.Entry<String, Integer> entry : MerchantGuildManager.LICENSABLE_SHOPS.entrySet())
		{
			final String shopKey = entry.getKey();
			final int npcId      = entry.getValue();
			boolean alreadyOwned = false;
			String ownerName = "";

			for (MerchantGuild g : MerchantGuildManager.getInstance().getAllGuilds())
			{
				for (MerchantLicense lic : g.getLicenses())
				{
					if (lic.getShopKey().equals(shopKey) && !lic.isExpired())
					{
						alreadyOwned = true;
						ownerName = g.getName();
						break;
					}
				}
				if (alreadyOwned) break;
			}

			final double margin = MerchantGuildManager.getInstance().getMarginRateForNpc(npcId);

			sb.append("<tr>");
			sb.append("<td>").append(sanitize(shopKey)).append("</td>");
			sb.append("<td>").append((int) (margin * 100)).append("%</td>");

			if (alreadyOwned)
			{
				sb.append("<td><font color=\"FF8800\">Occupée</font></td>");
				sb.append("<td><font color=\"606060\">").append(sanitize(ownerName)).append("</font></td>");
			}
			else
			{
				sb.append("<td><font color=\"00AA00\">Libre</font></td>");
				sb.append("<td><a action=\"bypass -h Quest CouncilClerkAI bid ").append(shopKey).append(" ").append(MIN_BID).append("\">Enchérir</a></td>");
			}
			sb.append("</tr>");
		}
		sb.append("</table>");

		sb.append("<br><center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI my_guild\" width=130 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></center>");
		sb.append("</body></html>");

		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	private void showRankingPage(Npc npc, Player player)
	{
		final List<MerchantGuild> ranking = MerchantGuildManager.getInstance().getRanking();

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>Classement</title><body>");
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Classement du cycle</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=270 height=1></center><br>");
		sb.append("<font color=\"808080\">La guilde en tête à la clôture du cycle (15 jours) remporte le château de Giran.</font><br><br>");

		if (ranking.isEmpty())
		{
			sb.append("<center><font color=\"808080\">Aucune guilde enregistrée.</font></center>");
		}
		else
		{
			sb.append("<table width=280>");
			sb.append("<tr bgcolor=1A1A1A>");
			sb.append("<td width=25><font color=\"B09878\">#</font></td>");
			sb.append("<td><font color=\"B09878\">Guilde</font></td>");
			sb.append("<td><font color=\"B09878\">Niv.</font></td>");
			sb.append("<td><font color=\"B09878\">Score</font></td></tr>");

			final int max = Math.min(10, ranking.size());
			for (int i = 0; i < max; i++)
			{
				final MerchantGuild g = ranking.get(i);
				final boolean isFirst = (i == 0);
				sb.append("<tr>");
				sb.append("<td><font color=\"").append(isFirst ? "FFAA00" : "AAAAAA").append("\">").append(i + 1).append("</font></td>");
				sb.append("<td>").append(isFirst ? "<font color=\"FFAA00\">" : "").append(sanitize(g.getName())).append(isFirst ? "</font>" : "");
				if (g.getLevel() >= 3)
				{
					sb.append(" <font color=\"606060\">★</font>");
				}
				sb.append("</td>");
				sb.append("<td>").append(g.getLevel()).append("</td>");
				sb.append("<td>").append(formatAdena((long) g.getCycleScore())).append("</td>");
				sb.append("</tr>");
			}
			sb.append("</table>");
		}

		sb.append("<br><center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI main\" width=130 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></center>");
		sb.append("</body></html>");

		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	private void showInvitationPage(Npc npc, Player player)
	{
		final MerchantGuild guild = MerchantGuildManager.getInstance().getPendingInvitation(player.getObjectId());
		if (guild == null)
		{
			player.sendMessage("[Guilde] Aucune invitation valide.");
			showMainPage(npc, player);
			return;
		}

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>Invitation reçue</title><body>");
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Invitation de guilde</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=270 height=1></center><br>");
		sb.append("Vous avez été invité à rejoindre :<br><br>");
		sb.append("<center><font color=\"FFAA00\" name=\"hs12\">").append(sanitize(guild.getName())).append("</font></center><br>");

		sb.append("<table width=270 bgcolor=111111>");
		sb.append("<tr><td><font color=\"B09878\">Niveau :</font></td><td>").append(guild.getLevel()).append("</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Membres :</font></td><td>").append(guild.getMemberCount()).append("</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Trésor :</font></td><td>").append(formatAdena(guild.getAdenaTreasury())).append(" A</td></tr>");
		sb.append("</table><br><br>");

		sb.append("<center><table width=250><tr>");
		sb.append("<td align=center><button value=\"Accepter\" action=\"bypass -h Quest CouncilClerkAI accept_invite\" width=115 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td>");
		sb.append("<td align=center><button value=\"Refuser\" action=\"bypass -h Quest CouncilClerkAI refuse_invite\" width=115 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td>");
		sb.append("</tr></table></center>");
		sb.append("</body></html>");

		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	private void showSpecialMerchantPage(Npc npc, Player player)
	{
		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		if (guild == null) { showMainPage(npc, player); return; }

		if (!guild.canSpawnSpecialMerchant())
		{
			player.sendMessage("[Guilde] Le Marchand Spécial requiert le niveau 3.");
			showMyGuildPage(npc, player);
			return;
		}

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		final boolean hasPermit  = guild.hasPermit();
		final boolean isActive   = (MerchantGuildManager.getInstance().getSpecialMerchantNpc(guild.getId()) != null);

		sb.append("<html><title>Marchand Spécial</title><body>");
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Marchand Spécial</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=270 height=1></center><br>");

		// Statut
		sb.append("<table width=270 bgcolor=111111>");
		sb.append("<tr><td width=130><font color=\"B09878\">Permis :</font></td><td>");
		if (hasPermit)
		{
			sb.append("<font color=\"00AA00\">Actif</font>");
		}
		else
		{
			sb.append("<font color=\"FF4444\">Aucun</font>");
		}
		sb.append("</td></tr>");

		sb.append("<tr><td><font color=\"B09878\">Marchand :</font></td><td>");
		if (isActive)
		{
			sb.append("<font color=\"00FF00\">Déployé</font>");
		}
		else
		{
			sb.append("<font color=\"808080\">Non déployé</font>");
		}
		sb.append("</td></tr>");

		sb.append("<tr><td><font color=\"B09878\">Coût du permis :</font></td><td>").append(formatAdena(MerchantGuildManager.MERCHANT_PERMIT_COST)).append(" A du trésor</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Trésor actuel :</font></td><td>").append(formatAdena(guild.getAdenaTreasury())).append(" A</td></tr>");
		sb.append("</table><br>");

		sb.append("<font color=\"808080\">Le Marchand Spécial peut être attaqué et tué par les joueurs.<br>");
		sb.append("Si tué, le permis est perdu — il faudra en acheter un nouveau.<br>");
		sb.append("Utilisez <font color=\"FFAA00\">.marchand</font> pour l'invoquer/le retirer.</font><br><br>");

		sb.append("<center><table width=250>");

		if (!hasPermit)
		{
			if (guild.getAdenaTreasury() >= MerchantGuildManager.MERCHANT_PERMIT_COST)
			{
				sb.append("<tr><td align=center><button value=\"Acheter un permis (1 000 000 A)\" action=\"bypass -h Quest CouncilClerkAI buy_permit\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td></tr>");
				sb.append("<tr><td height=2></td></tr>");
			}
			else
			{
				sb.append("<tr><td align=center><font color=\"808080\">Trésor insuffisant pour acheter un permis.</font></td></tr>");
				sb.append("<tr><td height=4></td></tr>");
			}
		}

		if (isActive)
		{
			sb.append("<tr><td align=center><button value=\"Retirer le marchand\" action=\"bypass -h Quest CouncilClerkAI despawn_special\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td></tr>");
			sb.append("<tr><td height=2></td></tr>");
		}

		sb.append("<tr><td align=center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI my_guild\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td></tr>");
		sb.append("</table></center>");
		sb.append("</body></html>");

		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	// =========================================================================
	// Actions
	// =========================================================================

	private void handleCreateGuild(Npc npc, Player player, String name)
	{
		if ((name == null) || name.isEmpty() || (name.length() < 2) || (name.length() > 32))
		{
			player.sendMessage("[Guilde] Nom invalide (2 à 32 caractères).");
			showCreateGuildForm(npc, player);
			return;
		}

		final MerchantGuild guild = MerchantGuildManager.getInstance().createGuild(player, name, GUILD_CREATION_COST);
		if (guild != null)
		{
			showMyGuildPage(npc, player);
		}
		else
		{
			showCreateGuildForm(npc, player);
		}
	}

	private void handlePromote(Npc npc, Player player, int targetObjId)
	{
		final MerchantGuild guild = getGuildWithConsulCheck(player);
		if (guild == null || targetObjId < 0) return;

		MerchantGuildManager.getInstance().promoteMember(guild.getId(), targetObjId);
		player.sendMessage("[Guilde] " + getCharName(targetObjId) + " a été promu.");
		showMembersPage(npc, player);
	}

	private void handleDemote(Npc npc, Player player, int targetObjId)
	{
		final MerchantGuild guild = getGuildWithConsulCheck(player);
		if (guild == null || targetObjId < 0) return;

		MerchantGuildManager.getInstance().demoteMember(guild.getId(), targetObjId);
		player.sendMessage("[Guilde] " + getCharName(targetObjId) + " a été rétrogradé.");
		showMembersPage(npc, player);
	}

	private void handleKick(Npc npc, Player player, int targetObjId)
	{
		final MerchantGuild guild = getGuildWithConsulCheck(player);
		if (guild == null || targetObjId < 0) return;

		if (targetObjId == player.getObjectId())
		{
			player.sendMessage("[Guilde] Vous ne pouvez pas vous expulser vous-même.");
			showMembersPage(npc, player);
			return;
		}

		MerchantGuildManager.getInstance().kickMember(guild.getId(), targetObjId);
		player.sendMessage("[Guilde] " + getCharName(targetObjId) + " a été expulsé.");

		final Player target = World.getInstance().getPlayer(targetObjId);
		if (target != null)
		{
			target.sendMessage("[Guilde] Vous avez été expulsé de la guilde '" + guild.getName() + "'.");
		}

		showMembersPage(npc, player);
	}

	private void handleInvite(Npc npc, Player player, String targetName)
	{
		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		if (guild == null) { showMainPage(npc, player); return; }

		final MerchantGuildMember self = guild.getMember(player.getObjectId());
		if ((self == null) || (self.getRank() == MerchantGuildRank.APPRENTI))
		{
			player.sendMessage("[Guilde] Seuls les Négociants et Consuls peuvent inviter.");
			showMyGuildPage(npc, player);
			return;
		}

		if ((targetName == null) || targetName.isEmpty())
		{
			player.sendMessage("[Guilde] Nom de joueur invalide.");
			showInviteForm(npc, player);
			return;
		}

		Player target = World.getInstance().getPlayer(targetName);
		int targetObjId = (target != null) ? target.getObjectId() : CharInfoTable.getInstance().getIdByName(targetName);

		if (targetObjId < 0)
		{
			player.sendMessage("[Guilde] Joueur introuvable : " + targetName);
			showInviteForm(npc, player);
			return;
		}

		if (MerchantGuildManager.getInstance().getGuildByPlayer(targetObjId) != null)
		{
			player.sendMessage("[Guilde] Ce joueur est déjà dans une guilde marchande.");
			showInviteForm(npc, player);
			return;
		}

		MerchantGuildManager.getInstance().invitePlayer(guild.getId(), targetObjId);
		player.sendMessage("[Guilde] Invitation envoyée à " + targetName + " (valable 48h).");

		if (target != null)
		{
			target.sendMessage("[Guilde] Invitation de '" + guild.getName() + "'. Parlez au Greffier du Conseil pour accepter.");
		}

		showMyGuildPage(npc, player);
	}

	private void handleDistribute(Npc npc, Player player, long amount)
	{
		final MerchantGuild guild = getGuildWithConsulCheck(player);
		if (guild == null) return;

		if (amount < MIN_DISTRIBUTE)
		{
			player.sendMessage("[Guilde] Montant invalide.");
			showTreasuryPage(npc, player);
			return;
		}

		final int memberCount = guild.getMemberCount();
		if (memberCount == 0)
		{
			player.sendMessage("[Guilde] Aucun membre à distribuer.");
			showTreasuryPage(npc, player);
			return;
		}

		final long totalNeeded = amount * memberCount;
		if (!guild.withdrawFromTreasury(totalNeeded))
		{
			player.sendMessage("[Guilde] Trésor insuffisant (besoin : " + formatAdena(totalNeeded) + " Adenas).");
			showTreasuryPage(npc, player);
			return;
		}

		MerchantGuildManager.getInstance().saveGuild(guild);

		int distributed = 0;
		for (MerchantGuildMember m : guild.getMembers())
		{
			final Player memberPlayer = World.getInstance().getPlayer(m.getPlayerObjId());
			if (memberPlayer != null)
			{
				memberPlayer.addAdena(ItemProcessType.REWARD, amount, null, true);
				memberPlayer.sendMessage("[Guilde] Distribution : +" + formatAdena(amount) + " Adenas du trésor.");
				distributed++;
			}
		}

		player.sendMessage("[Guilde] Distribution effectuée pour " + distributed + " membre(s) en ligne.");
		showTreasuryPage(npc, player);
	}

	private void handleBid(Npc npc, Player player, String shopKey, long bidAmount)
	{
		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		if (guild == null) { showMainPage(npc, player); return; }

		final MerchantGuildMember self = guild.getMember(player.getObjectId());
		if ((self == null) || (self.getRank() == MerchantGuildRank.APPRENTI))
		{
			player.sendMessage("[Guilde] Seuls les Négociants et Consuls peuvent enchérir.");
			showAuctionsPage(npc, player);
			return;
		}

		if (!MerchantGuildManager.LICENSABLE_SHOPS.containsKey(shopKey))
		{
			player.sendMessage("[Guilde] Boutique inconnue.");
			showAuctionsPage(npc, player);
			return;
		}

		if (bidAmount < MIN_BID)
		{
			player.sendMessage("[Guilde] Enchère minimale : " + formatAdena(MIN_BID) + " Adenas.");
			showAuctionsPage(npc, player);
			return;
		}

		MerchantGuildManager.getInstance().placeBid(guild.getId(), shopKey, bidAmount);
		player.sendMessage("[Guilde] Enchère de " + formatAdena(bidAmount) + " Adenas placée pour '" + shopKey + "'.");
		showAuctionsPage(npc, player);
	}

	private void handleAcceptInvite(Npc npc, Player player)
	{
		MerchantGuildManager.getInstance().acceptInvitation(player);
		showMainPage(npc, player);
	}

	private void handleRefuseInvite(Npc npc, Player player)
	{
		final MerchantGuild pending = MerchantGuildManager.getInstance().getPendingInvitation(player.getObjectId());
		if (pending != null)
		{
			MerchantGuildManager.getInstance().declineInvitation(player.getObjectId());
			player.sendMessage("[Guilde] Vous avez refusé l'invitation de '" + pending.getName() + "'.");
		}
		showMainPage(npc, player);
	}

	private void handleBuyPermit(Npc npc, Player player)
	{
		final MerchantGuild guild = getGuildWithConsulCheck(player);
		if (guild == null) return;

		if (!guild.canSpawnSpecialMerchant())
		{
			player.sendMessage("[Guilde] Niveau 3 requis pour le Marchand Spécial.");
			showMyGuildPage(npc, player);
			return;
		}

		if (guild.hasPermit())
		{
			player.sendMessage("[Guilde] Vous avez déjà un permis actif.");
			showSpecialMerchantPage(npc, player);
			return;
		}

		if (!MerchantGuildManager.getInstance().buyMerchantPermit(guild.getId()))
		{
			player.sendMessage("[Guilde] Trésor insuffisant. Il faut " + formatAdena(MerchantGuildManager.MERCHANT_PERMIT_COST) + " Adenas.");
			showSpecialMerchantPage(npc, player);
			return;
		}

		player.sendMessage("[Guilde] Permis de Marchand Spécial acheté ! Utilisez .marchand pour l'invoquer.");
		showSpecialMerchantPage(npc, player);
	}

	private void handleDespawnSpecial(Npc npc, Player player)
	{
		final MerchantGuild guild = getGuildWithConsulCheck(player);
		if (guild == null) return;

		MerchantGuildManager.getInstance().despawnSpecialMerchant(guild.getId());
		player.sendMessage("[Guilde] Marchand Spécial retiré. Le permis est conservé.");
		showSpecialMerchantPage(npc, player);
	}

	// =========================================================================
	// Helpers
	// =========================================================================

	private MerchantGuild getGuildWithConsulCheck(Player player)
	{
		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		if (guild == null)
		{
			player.sendMessage("[Guilde] Vous n'appartenez à aucune guilde marchande.");
			return null;
		}
		final MerchantGuildMember self = guild.getMember(player.getObjectId());
		if ((self == null) || (self.getRank() != MerchantGuildRank.CONSUL))
		{
			player.sendMessage("[Guilde] Seul le Consul peut effectuer cette action.");
			return null;
		}
		return guild;
	}

	private static String getCharName(int objId)
	{
		final Player online = World.getInstance().getPlayer(objId);
		if (online != null) return online.getName();
		final String name = CharInfoTable.getInstance().getNameById(objId);
		return (name != null) ? name : String.valueOf(objId);
	}

	private boolean _playerToGuildExists(int playerObjId)
	{
		return MerchantGuildManager.getInstance().getGuildByPlayer(playerObjId) != null;
	}

	private static String getLevelLabel(int level)
	{
		switch (level)
		{
			case 1: return "★ Guilde Novice";
			case 2: return "★★ Guilde Établie";
			case 3: return "★★★ Guilde Marchande Majeure";
			default: return "Niveau " + level;
		}
	}

	private static String getRankColor(MerchantGuildRank rank)
	{
		switch (rank)
		{
			case CONSUL:    return "FFAA00";
			case NEGOCIANT: return "88AAFF";
			default:        return "AAAAAA";
		}
	}

	private static String sanitize(String text)
	{
		if (text == null) return "";
		return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	private static String formatAdena(long amount)
	{
		return NumberFormat.getInstance(Locale.FRENCH).format(amount);
	}

	private static int safeParseInt(String s, int def)
	{
		try { return Integer.parseInt(s); } catch (Exception e) { return def; }
	}

	private static long safeParseLong(String s, long def)
	{
		try { return Long.parseLong(s); } catch (Exception e) { return def; }
	}

	public static void main(String[] args)
	{
		new CouncilClerkAI();
	}
}
