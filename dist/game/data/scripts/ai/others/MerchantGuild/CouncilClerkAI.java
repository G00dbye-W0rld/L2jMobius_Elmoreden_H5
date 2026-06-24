package ai.others.MerchantGuild;

import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.l2jmobius.gameserver.data.sql.CharInfoTable;
import org.l2jmobius.gameserver.managers.MerchantGuildManager;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.model.merchantguild.MerchantGuild;
import org.l2jmobius.gameserver.model.merchantguild.MerchantGuildMember;
import org.l2jmobius.gameserver.model.merchantguild.MerchantGuildRank;
import org.l2jmobius.gameserver.model.merchantguild.MerchantLicense;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;

import ai.AbstractNpcAI;

/**
 * IA du Greffier du Conseil des Guildes Marchandes (NPC 90212). Interface complète : création, membres, trésor, licences, enchères, classement, permis marchand spécial.
 * @author Elmoreden II Staff
 */
public class CouncilClerkAI extends AbstractNpcAI
{
	public static final int COUNCIL_CLERK_NPC_ID = 90212;
	
	private static final long GUILD_CREATION_COST = 1_000_000L;
	private static final long MIN_DISTRIBUTE = 1L;
	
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
			case "main":
				showMainPage(npc, player);
				break;
			case "create_guild":
				showCreateGuildForm(npc, player);
				break;
			case "my_guild":
				showMyGuildPage(npc, player);
				break;
			case "members":
				showMembersPage(npc, player);
				break;
			case "invite_form":
				showInviteForm(npc, player);
				break;
			case "treasury":
				showTreasuryPage(npc, player);
				break;
			case "licenses":
				showLicensesPage(npc, player);
				break;
			case "auctions":
				showAuctionsPage(npc, player);
				break;
			case "ranking":
				showRankingPage(npc, player);
				break;
			case "rules":
				showRulesPage(npc, player);
				break;
			case "invitation":
				showInvitationPage(npc, player);
				break;
			case "accept_invite":
				handleAcceptInvite(npc, player);
				break;
			case "refuse_invite":
				handleRefuseInvite(npc, player);
				break;
			case "special_merchant":
				showSpecialMerchantPage(npc, player);
				break;
			case "buy_permit":
				showBuyPermitForm(npc, player);
				break;
			case "buy_permit_warrior":
				handleBuyPermitWithSpec(npc, player, 0);
				break;
			case "buy_permit_rogue":
				handleBuyPermitWithSpec(npc, player, 1);
				break;
			case "buy_permit_mage":
				handleBuyPermitWithSpec(npc, player, 2);
				break;
			case "despawn_special":
				handleDespawnSpecial(npc, player);
				break;
			case "confirm_disband":
				showDisbandConfirm(npc, player);
				break;
			case "do_disband":
				handleDisband(npc, player);
				break;
			case "deposit_gold_form":
				showDepositGoldForm(npc, player);
				break;
			case "withdraw_gold_form":
				showWithdrawGoldForm(npc, player);
				break;
			case "distribute_form":
				showDistributeForm(npc, player);
				break;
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
				else if (event.startsWith("bid_form "))
				{
					showBidForm(npc, player, safeParseInt(event.substring(9).trim(), -1));
				}
				else if (event.startsWith("bid "))
				{
					// Format : "bid SHOPINDEX LINGOTCOUNT"
					final String[] parts = event.substring(4).trim().split(" ", 2);
					if (parts.length == 2)
					{
						handleBid(npc, player, safeParseInt(parts[0], -1), safeParseLong(parts[1], 0L));
					}
				}
				else if (event.startsWith("deposit_gold "))
				{
					handleDepositGold(npc, player, safeParseInt(event.substring(13).trim(), 0));
				}
				else if (event.startsWith("withdraw_gold "))
				{
					handleWithdrawGold(npc, player, safeParseInt(event.substring(14).trim(), 0));
				}
				else if (event.startsWith("set_tax "))
				{
					// Format : "set_tax LICENSEID TIERINDEX"
					final String[] parts = event.substring(8).trim().split(" ", 2);
					if (parts.length == 2)
					{
						handleSetTax(npc, player, safeParseInt(parts[0], -1), safeParseInt(parts[1], -1));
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
		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		final MerchantGuild pending = MerchantGuildManager.getInstance().getPendingInvitation(player.getObjectId());
		
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();
		
		sb.append("<html><title>Greffier du Conseil</title><body>");
		sb.append("<center>");
		sb.append("<img src=\"L2UI_EPIC.HtmlWnd_PremiumManagerWnd_Store_IMG\" width=256 height=64><br>");
		sb.append("<font color=\"B09878\">Greffier du Conseil des Guildes</font><br>");
		sb.append("<table width=270><tr><td bgcolor=\"3D2B1F\" height=1></td></tr></table><br>");
		sb.append("</center>");
		sb.append("<br>");
		sb.append("<font color=\"808080\">Le Conseil enregistre. Le Conseil compte.<br>Le Conseil se souvient.</font>");
		sb.append("<br>");
		sb.append("<font color=\"FFAA00\">Dominez les boutiques de Giran pour conquerir</font><br>");
		sb.append("<font color=\"FFAA00\">le chateau de la cite marchande !</font>");
		sb.append("<br><br>");
		
		sb.append("<center><table width=250>");
		
		if (pending != null)
		{
			sb.append("<tr><td align=center bgcolor=\"332200\">");
			sb.append("<button value=\"[!] Invitation en attente\" action=\"bypass -h Quest CouncilClerkAI invitation\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			sb.append("</td></tr><tr><td height=4></td></tr>");
		}
		
		if (guild != null)
		{
			final MerchantGuildMember self = guild.getMember(player.getObjectId());
			final String rankName = (self != null) ? self.getRank().getName() : "";
			sb.append("<tr><td align=center bgcolor=\"1A1A2E\">");
			sb.append("<font color=\"FFAA00\">").append(sanitize(guild.getName())).append("</font>");
			sb.append(" <font color=\"808080\"> - Niv.").append(guild.getLevel()).append(" - ").append(rankName).append("</font>");
			sb.append("</td></tr><tr><td height=4></td></tr>");
			
			sb.append("<tr><td align=center>");
			sb.append("<button value=\"Ma Guilde\" action=\"bypass -h Quest CouncilClerkAI my_guild\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			sb.append("</td></tr><tr><td height=2></td></tr>");
			
			sb.append("<tr><td align=center>");
			sb.append("<button value=\"Encheres de boutiques\" action=\"bypass -h Quest CouncilClerkAI auctions\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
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
		sb.append("</td></tr><tr><td height=2></td></tr>");
		
		sb.append("<tr><td align=center>");
		sb.append("<button value=\"Regles du systeme\" action=\"bypass -h Quest CouncilClerkAI rules\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</td></tr>");
		
		sb.append("</table></center>");
		sb.append("<br>");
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
		sb.append("<center><img src=\"L2UI_EPIC.HtmlWnd_PremiumManagerWnd_Store_IMG\" width=256 height=64><br>");
		sb.append("<font color=\"FFAA00\">Fonder une Guilde Marchande</font><br>");
		sb.append("<table width=270><tr><td bgcolor=\"3D2B1F\" height=1></td></tr></table></center>");
		sb.append("<br>");
		
		// Conditions requises
		sb.append("<table width=270 bgcolor=\"0D0D0D\">");
		sb.append("<tr><td><font color=\"B09878\">Prerequis :</font></td></tr>");
		
		final boolean hasClan = (player.getClan() != null);
		final boolean isClanLeader = hasClan && player.isClanLeader();
		final boolean hasFunds = (player.getAdena() >= GUILD_CREATION_COST);
		final boolean noGuild = !_playerToGuildExists(player.getObjectId());
		
		sb.append("<tr><td>").append(isClanLeader ? "<font color=\"00AA00\">[O]</font>" : "<font color=\"FF4444\">[X]</font>").append(" Etre chef de clan</td></tr>");
		sb.append("<tr><td>").append(hasFunds ? "<font color=\"00AA00\">[O]</font>" : "<font color=\"FF4444\">[X]</font>").append(" ").append(formatAdena(GUILD_CREATION_COST)).append(" Adenas en poche</td></tr>");
		sb.append("<tr><td>").append(noGuild ? "<font color=\"00AA00\">[O]</font>" : "<font color=\"FF4444\">[X]</font>").append(" Ne pas etre dans une guilde marchande</td></tr>");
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
		if (guild == null)
		{
			showMainPage(npc, player);
			return;
		}
		
		final MerchantGuildMember self = guild.getMember(player.getObjectId());
		final boolean isConsul = (self != null) && (self.getRank() == MerchantGuildRank.CONSUL);
		final boolean isNego = (self != null) && (self.getRank() == MerchantGuildRank.NEGOCIANT);
		final boolean isPrivileged = isConsul || isNego;
		
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();
		
		sb.append("<html><title>").append(sanitize(guild.getName())).append("</title><body>");
		sb.append("<center><img src=\"L2UI_EPIC.HtmlWnd_PremiumManagerWnd_Store_IMG\" width=256 height=64><br>");
		sb.append("<font color=\"FFAA00\">").append(sanitize(guild.getName())).append("</font><br>");
		
		// Badge de niveau
		sb.append("<font color=\"B09878\">").append(getLevelLabel(guild.getLevel())).append("</font><br>");
		sb.append("<table width=270><tr><td bgcolor=\"3D2B1F\" height=1></td></tr></table></center><br>");
		
		// Tableau de statistiques
		sb.append("<table width=270 bgcolor=\"111111\">");
		sb.append("<tr><td width=130><font color=\"B09878\">Niveau :</font></td><td>").append(guild.getLevel()).append(" / 3");
		// Barre de progression vers le prochain niveau
		if (guild.getLevel() < 3)
		{
			final long next = MerchantGuild.LEVEL_THRESHOLDS[guild.getLevel()];
			final long pct = (long) ((guild.getTotalAdenaProcessed() * 100.0) / next);
			sb.append(" <font color=\"606060\">(").append(pct).append("% du niv. suivant)</font>");
		}
		sb.append("</td></tr>");
		sb.append("<tr><td colspan=2><font color=\"4A4A4A\">Niv. via revenus de commerce. Depots de Lingots sans effet.</font></td></tr>");
		final long gTreasury = guild.getAdenaTreasury();
		final long gLingots = gTreasury / MerchantGuildManager.GOLD_BAR_VALUE;
		final long gRem = gTreasury % MerchantGuildManager.GOLD_BAR_VALUE;
		sb.append("<tr><td><font color=\"B09878\">Tresor :</font></td><td>");
		sb.append("<font color=\"FFD700\">").append(gLingots).append(" L</font>");
		if (gRem > 0)
		{
			sb.append(" <font color=\"00FF00\">+").append(formatCompact(gRem)).append(" A</font>");
		}
		sb.append("</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Licences :</font></td><td>").append(guild.getActiveLicenseCount()).append(" / ").append(guild.getMaxLicenses()).append("</td></tr>");
		final long cycleScoreLingots = (long) guild.getCycleScore() / MerchantGuildManager.GOLD_BAR_VALUE;
		sb.append("<tr><td><font color=\"B09878\">Score cycle :</font></td><td><font color=\"FFD700\">").append(cycleScoreLingots).append(" L</font></td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Membres :</font></td><td>").append(guild.getMemberCount()).append("</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Votre rang :</font></td><td>").append(self != null ? self.getRank().getName() : "-").append("</td></tr>");
		sb.append("</table><br>");
		
		sb.append("<center><table width=250>");
		
		sb.append("<tr><td align=center><button value=\"Membres\" action=\"bypass -h Quest CouncilClerkAI members\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td></tr>");
		sb.append("<tr><td height=2></td></tr>");
		
		if (isPrivileged)
		{
			sb.append("<tr><td align=center><button value=\"Inviter un joueur\" action=\"bypass -h Quest CouncilClerkAI invite_form\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td></tr>");
			sb.append("<tr><td height=2></td></tr>");
		}
		
		sb.append("<tr><td align=center><button value=\"Tresor\" action=\"bypass -h Quest CouncilClerkAI treasury\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td></tr>");
		sb.append("<tr><td height=2></td></tr>");
		
		sb.append("<tr><td align=center><button value=\"Mes Licences actives\" action=\"bypass -h Quest CouncilClerkAI licenses\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td></tr>");
		sb.append("<tr><td height=2></td></tr>");
		
		if (guild.canSpawnSpecialMerchant() && isConsul)
		{
			sb.append("<tr><td align=center><button value=\"Marchand Special\" action=\"bypass -h Quest CouncilClerkAI special_merchant\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td></tr>");
			sb.append("<tr><td height=2></td></tr>");
		}
		
		if (isConsul)
		{
			sb.append("<tr><td height=8></td></tr>");
			sb.append("<tr><td align=center><button value=\"Dissoudre la guilde\" action=\"bypass -h Quest CouncilClerkAI confirm_disband\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td></tr>");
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
		if (guild == null)
		{
			showMainPage(npc, player);
			return;
		}
		
		final MerchantGuildMember self = guild.getMember(player.getObjectId());
		final boolean isConsul = (self != null) && (self.getRank() == MerchantGuildRank.CONSUL);
		
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();
		
		sb.append("<html><title>Membres - ").append(sanitize(guild.getName())).append("</title><body>");
		sb.append("<center><img src=\"L2UI_EPIC.HtmlWnd_PremiumManagerWnd_Store_IMG\" width=256 height=64><br>");
		sb.append("<font color=\"FFAA00\">Membres</font><br>");
		sb.append("<table width=270><tr><td bgcolor=\"3D2B1F\" height=1></td></tr></table></center><br>");
		
		final List<MerchantGuildMember> members = guild.getMembers();
		if (members.isEmpty())
		{
			sb.append("<center><font color=\"808080\">Aucun membre enregistre.</font></center>");
		}
		else
		{
			sb.append("<table width=280>");
			sb.append("<tr>");
			sb.append("<td bgcolor=\"1A1A1A\" width=110><font color=\"B09878\">Nom</font></td>");
			sb.append("<td bgcolor=\"1A1A1A\" width=90><font color=\"B09878\">Rang</font></td>");
			sb.append("<td bgcolor=\"1A1A1A\" width=60><font color=\"B09878\">Statut</font></td>");
			sb.append("<td bgcolor=\"1A1A1A\"></td></tr>");
			
			for (MerchantGuildMember m : members)
			{
				final String charName = getCharName(m.getPlayerObjId());
				final boolean isSelf = (m.getPlayerObjId() == player.getObjectId());
				final boolean isOnline = (World.getInstance().getPlayer(m.getPlayerObjId()) != null);
				
				sb.append("<tr>");
				sb.append("<td>").append(isSelf ? "<font color=\"FFFF00\">" : "").append(sanitize(charName)).append(isSelf ? "</font>" : "").append("</td>");
				sb.append("<td><font color=\"").append(getRankColor(m.getRank())).append("\">").append(m.getRank().getName()).append("</font></td>");
				sb.append("<td><font color=\"").append(isOnline ? "00AA00" : "606060").append("\">").append(isOnline ? "En ligne" : "Hors ligne").append("</font></td>");
				sb.append("<td>");
				
				if (isConsul && !isSelf)
				{
					if (m.getRank() != MerchantGuildRank.CONSUL)
					{
						sb.append("<a action=\"bypass -h Quest CouncilClerkAI promote ").append(m.getPlayerObjId()).append("\"><font color=\"00AA00\">[+]</font></a> ");
					}
					if (m.getRank() != MerchantGuildRank.APPRENTI)
					{
						sb.append("<a action=\"bypass -h Quest CouncilClerkAI demote ").append(m.getPlayerObjId()).append("\"><font color=\"FF8800\">[-]</font></a> ");
					}
					sb.append("<a action=\"bypass -h Quest CouncilClerkAI kick ").append(m.getPlayerObjId()).append("\"><font color=\"FF4444\">[X]</font></a>");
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
		if (guild == null)
		{
			showMainPage(npc, player);
			return;
		}
		
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();
		
		sb.append("<html><title>Inviter</title><body>");
		sb.append("<center><img src=\"L2UI_EPIC.HtmlWnd_PremiumManagerWnd_Store_IMG\" width=256 height=64><br>");
		sb.append("<font color=\"FFAA00\">Inviter un joueur</font><br>");
		sb.append("<table width=270><tr><td bgcolor=\"3D2B1F\" height=1></td></tr></table></center><br>");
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
		if (guild == null)
		{
			showMainPage(npc, player);
			return;
		}

		final MerchantGuildMember self = guild.getMember(player.getObjectId());
		final boolean isConsul = (self != null) && (self.getRank() == MerchantGuildRank.CONSUL);

		final long treasury = guild.getAdenaTreasury();
		final long lingots = treasury / MerchantGuildManager.GOLD_BAR_VALUE;
		final long remainder = treasury % MerchantGuildManager.GOLD_BAR_VALUE;
		final long playerLingots = player.getInventory().getInventoryItemCount(MerchantGuildManager.GOLD_BAR_ID, -1);

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>Tresor</title><body>");
		sb.append("<center><img src=\"L2UI_EPIC.HtmlWnd_PremiumManagerWnd_Store_IMG\" width=256 height=64><br>");
		sb.append("<font color=\"FFAA00\">Tresor de la guilde</font><br>");
		sb.append("<table width=270><tr><td bgcolor=\"3D2B1F\" height=1></td></tr></table></center><br>");

		sb.append("<table width=270 bgcolor=\"111111\">");
		sb.append("<tr><td width=140><font color=\"B09878\">Tresor :</font></td><td>");
		sb.append("<font color=\"FFD700\">").append(lingots).append(" L</font>");
		if (remainder > 0)
		{
			sb.append(" <font color=\"808080\">+").append(formatCompact(remainder)).append(" A</font>");
		}
		sb.append("</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Total Adenas :</font></td><td><font color=\"606060\">").append(formatCompact(treasury)).append(" A</font></td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Membres :</font></td><td>").append(guild.getMemberCount()).append("</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Total traite :</font></td><td>").append(formatCompact(guild.getTotalAdenaProcessed())).append(" A</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Vos Lingots :</font></td><td><font color=\"FFD700\">").append(playerLingots).append(" L</font></td></tr>");
		sb.append("</table><br>");

		// Boutons d'action — chaque formulaire est sur sa propre page (1 seul edit par page)
		sb.append("<center><table width=250>");
		sb.append("<tr><td align=center>");
		sb.append("<button value=\"Deposer des Lingots\" action=\"bypass -h Quest CouncilClerkAI deposit_gold_form\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</td></tr><tr><td height=2></td></tr>");

		if (isConsul && (lingots > 0))
		{
			sb.append("<tr><td align=center>");
			sb.append("<button value=\"Retirer des Lingots\" action=\"bypass -h Quest CouncilClerkAI withdraw_gold_form\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			sb.append("</td></tr><tr><td height=2></td></tr>");
		}

		if (isConsul && (guild.getMemberCount() > 0) && (treasury > 0))
		{
			sb.append("<tr><td align=center>");
			sb.append("<button value=\"Distribuer des Adenas\" action=\"bypass -h Quest CouncilClerkAI distribute_form\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			sb.append("</td></tr><tr><td height=2></td></tr>");
		}

		sb.append("<tr><td align=center>");
		sb.append("<button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI my_guild\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</td></tr>");
		sb.append("</table></center>");
		sb.append("</body></html>");
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	private void showDepositGoldForm(Npc npc, Player player)
	{
		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		if (guild == null)
		{
			showMainPage(npc, player);
			return;
		}

		final long playerLingots = player.getInventory().getInventoryItemCount(MerchantGuildManager.GOLD_BAR_ID, -1);
		final long treasury = guild.getAdenaTreasury();
		final long lingots = treasury / MerchantGuildManager.GOLD_BAR_VALUE;

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>Deposer</title><body>");
		sb.append("<center><img src=\"L2UI_EPIC.HtmlWnd_PremiumManagerWnd_Store_IMG\" width=256 height=64><br>");
		sb.append("<font color=\"FFAA00\">Deposer des Lingots</font><br>");
		sb.append("<table width=270><tr><td bgcolor=\"3D2B1F\" height=1></td></tr></table></center><br>");

		sb.append("<table width=270 bgcolor=\"111111\">");
		sb.append("<tr><td width=140><font color=\"B09878\">Tresor actuel :</font></td><td><font color=\"FFD700\">").append(lingots).append(" L</font></td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Vos Lingots :</font></td><td><font color=\"FFD700\">").append(playerLingots).append(" L</font></td></tr>");
		sb.append("</table><br>");

		sb.append("<font color=\"808080\">Quantite de Lingots a deposer :</font><br><br>");
		sb.append("<center><edit var=\"dep_qty\" width=200>1</edit></center><br><br>");
		sb.append("<center><table width=250><tr>");
		sb.append("<td align=center><button value=\"Deposer\" action=\"bypass -h Quest CouncilClerkAI deposit_gold $dep_qty\" width=115 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td>");
		sb.append("<td align=center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI treasury\" width=115 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td>");
		sb.append("</tr></table></center>");
		sb.append("</body></html>");
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	private void showWithdrawGoldForm(Npc npc, Player player)
	{
		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		if (guild == null)
		{
			showMainPage(npc, player);
			return;
		}

		final MerchantGuildMember self = guild.getMember(player.getObjectId());
		if ((self == null) || (self.getRank() != MerchantGuildRank.CONSUL))
		{
			showTreasuryPage(npc, player);
			return;
		}

		final long treasury = guild.getAdenaTreasury();
		final long lingots = treasury / MerchantGuildManager.GOLD_BAR_VALUE;

		if (lingots <= 0)
		{
			player.sendMessage("[Guilde] Aucun Lingot disponible dans le tresor.");
			showTreasuryPage(npc, player);
			return;
		}

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>Retirer</title><body>");
		sb.append("<center><img src=\"L2UI_EPIC.HtmlWnd_PremiumManagerWnd_Store_IMG\" width=256 height=64><br>");
		sb.append("<font color=\"FFAA00\">Retirer des Lingots</font><br>");
		sb.append("<table width=270><tr><td bgcolor=\"3D2B1F\" height=1></td></tr></table></center><br>");

		sb.append("<table width=270 bgcolor=\"111111\">");
		sb.append("<tr><td width=140><font color=\"B09878\">Disponibles :</font></td><td><font color=\"FFD700\">").append(lingots).append(" L</font></td></tr>");
		sb.append("</table><br>");

		sb.append("<font color=\"808080\">Quantite de Lingots a retirer :</font><br><br>");
		sb.append("<center><edit var=\"wit_qty\" width=200>1</edit></center><br><br>");
		sb.append("<center><table width=250><tr>");
		sb.append("<td align=center><button value=\"Retirer\" action=\"bypass -h Quest CouncilClerkAI withdraw_gold $wit_qty\" width=115 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td>");
		sb.append("<td align=center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI treasury\" width=115 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td>");
		sb.append("</tr></table></center>");
		sb.append("</body></html>");
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	private void showDistributeForm(Npc npc, Player player)
	{
		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		if (guild == null)
		{
			showMainPage(npc, player);
			return;
		}

		final MerchantGuildMember self = guild.getMember(player.getObjectId());
		if ((self == null) || (self.getRank() != MerchantGuildRank.CONSUL))
		{
			showTreasuryPage(npc, player);
			return;
		}

		final long treasury = guild.getAdenaTreasury();
		if (treasury <= 0)
		{
			player.sendMessage("[Guilde] Tresor vide.");
			showTreasuryPage(npc, player);
			return;
		}

		final long sharePerMember = (guild.getMemberCount() > 0) ? (treasury / guild.getMemberCount()) : treasury;

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>Distribuer</title><body>");
		sb.append("<center><img src=\"L2UI_EPIC.HtmlWnd_PremiumManagerWnd_Store_IMG\" width=256 height=64><br>");
		sb.append("<font color=\"FFAA00\">Distribuer des Adenas</font><br>");
		sb.append("<table width=270><tr><td bgcolor=\"3D2B1F\" height=1></td></tr></table></center><br>");

		sb.append("<table width=270 bgcolor=\"111111\">");
		sb.append("<tr><td width=140><font color=\"B09878\">Tresor :</font></td><td><font color=\"FFD700\">").append(formatCompact(treasury)).append(" A</font></td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Membres :</font></td><td>").append(guild.getMemberCount()).append("</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Part suggere/membre :</font></td><td><font color=\"00FF00\">").append(formatCompact(sharePerMember)).append(" A</font></td></tr>");
		sb.append("</table><br>");

		sb.append("<font color=\"808080\">Montant (Adenas) par membre en ligne :</font><br><br>");
		sb.append("<center><edit var=\"dist_amount\" width=200>").append(sharePerMember).append("</edit></center><br><br>");
		sb.append("<center><table width=250><tr>");
		sb.append("<td align=center><button value=\"Distribuer\" action=\"bypass -h Quest CouncilClerkAI distribute $dist_amount\" width=115 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td>");
		sb.append("<td align=center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI treasury\" width=115 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td>");
		sb.append("</tr></table></center>");
		sb.append("</body></html>");
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}
	
	private void showLicensesPage(Npc npc, Player player)
	{
		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		if (guild == null)
		{
			showMainPage(npc, player);
			return;
		}
		
		final MerchantGuildMember self = guild.getMember(player.getObjectId());
		final boolean isConsul = (self != null) && (self.getRank() == MerchantGuildRank.CONSUL);
		
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();
		
		sb.append("<html><title>Licences</title><body>");
		sb.append("<center><img src=\"L2UI_EPIC.HtmlWnd_PremiumManagerWnd_Store_IMG\" width=256 height=64><br>");
		sb.append("<font color=\"FFAA00\">Licences actives</font><br>");
		sb.append("<table width=270><tr><td bgcolor=\"3D2B1F\" height=1></td></tr></table></center><br>");
		if (isConsul)
		{
			sb.append("<font color=\"606060\">Cliquez sur un palier pour modifier la taxe (effet immediat sur les acheteurs).</font><br><br>");
		}
		
		final List<MerchantLicense> licenses = guild.getLicenses();
		boolean hasActive = false;
		
		for (MerchantLicense lic : licenses)
		{
			if (lic.isExpired())
			{
				continue;
			}
			hasActive = true;
			
			final long remainingDays = lic.getTimeRemainingMs() / (24 * 60 * 60 * 1000L);
			final int currentTierPct = (int) (lic.getMarginRate() * 100);
			
			sb.append("<table width=280 bgcolor=\"0D0D0D\">");
			sb.append("<tr><td colspan=4><font color=\"FFAA00\">").append(sanitize(lic.getShopKey())).append("</font></td></tr>");
			sb.append("<tr>");
			sb.append("<td width=80><font color=\"B09878\">Taxe :</font> <font color=\"FFFF00\">").append(currentTierPct).append("%</font></td>");
			sb.append("<td width=60><font color=\"B09878\">Revenus :</font></td><td>").append(formatCompact(lic.getAdenaGenerated())).append(" A</td>");
			sb.append("<td><font color=\"").append(remainingDays <= 2 ? "FF4444" : "606060").append("\">").append(remainingDays).append("j</font></td>");
			sb.append("</tr>");
			
			if (isConsul)
			{
				sb.append("<tr><td colspan=4>");
				for (int t = 0; t < MerchantGuildManager.TAX_TIERS.length; t++)
				{
					final int pct = (int) (MerchantGuildManager.TAX_TIERS[t] * 100);
					final boolean isCurrent = (Math.abs(lic.getMarginRate() - MerchantGuildManager.TAX_TIERS[t]) < 0.001);
					final String color = isCurrent ? "FFAA00" : "606060";
					sb.append("<a action=\"bypass -h Quest CouncilClerkAI set_tax ").append(lic.getId()).append(" ").append(t).append("\">");
					sb.append("<font color=\"").append(color).append("\">[").append(pct).append("%]</font></a> ");
				}
				sb.append("</td></tr>");
			}
			sb.append("</table><br>");
		}
		
		if (!hasActive)
		{
			sb.append("<center><font color=\"808080\">Aucune licence active. Participez aux encheres !</font></center>");
		}
		
		sb.append("<br><center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI my_guild\" width=130 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></center>");
		sb.append("</body></html>");
		
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}
	
	private void showAuctionsPage(Npc npc, Player player)
	{
		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		if (guild == null)
		{
			showMainPage(npc, player);
			return;
		}
		
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();
		
		sb.append("<html><title>Encheres</title><body>");
		sb.append("<center><img src=\"L2UI_EPIC.HtmlWnd_PremiumManagerWnd_Store_IMG\" width=256 height=64><br>");
		sb.append("<font color=\"FFAA00\">Encheres de boutiques</font><br>");
		sb.append("<table width=270><tr><td bgcolor=\"3D2B1F\" height=1></td></tr></table></center><br>");
		sb.append("<font color=\"808080\">Enchere min. :</font> <font color=\"FFD700\">").append(MerchantGuildManager.MIN_BID_LINGOTS).append(" Lingot</font> <font color=\"808080\">du tresor</font><br>");
		sb.append("<font color=\"808080\">Licences de 15 jours. Taxe visible sur le prix des acheteurs (5 a 50%).</font><br><br>");
		
		// Prochain tick d'encheres
		final long secsNextTick = MerchantGuildManager.getInstance().getSecondsUntilNextTick();
		final long minsNextTick = secsNextTick / 60;
		final long secsRem = secsNextTick % 60;
		sb.append("<font color=\"606060\">Prochain traitement dans : ").append(minsNextTick).append("m ").append(secsRem).append("s</font><br><br>");
		
		sb.append("<table width=280>");
		sb.append("<tr>");
		sb.append("<td bgcolor=\"1A1A1A\" width=120><font color=\"B09878\">Boutique</font></td>");
		sb.append("<td bgcolor=\"1A1A1A\" width=40><font color=\"B09878\">Taxe</font></td>");
		sb.append("<td bgcolor=\"1A1A1A\" width=70><font color=\"B09878\">Etat</font></td>");
		sb.append("<td bgcolor=\"1A1A1A\"></td></tr>");
		
		int shopIdx = 0;
		for (Map.Entry<String, Integer> entry : MerchantGuildManager.LICENSABLE_SHOPS.entrySet())
		{
			final String shopKey = entry.getKey();
			final int npcId = entry.getValue();
			MerchantLicense activeLic = null;
			String ownerName = "";
			
			for (MerchantGuild g : MerchantGuildManager.getInstance().getAllGuilds())
			{
				for (MerchantLicense lic : g.getLicenses())
				{
					if (lic.getShopKey().equals(shopKey) && !lic.isExpired())
					{
						activeLic = lic;
						ownerName = g.getName();
						break;
					}
				}
				if (activeLic != null)
				{
					break;
				}
			}
			
			final double margin = MerchantGuildManager.getInstance().getMarginRateForNpc(npcId);
			final long highestBidAdena = MerchantGuildManager.getInstance().getHighestBidForShop(shopKey);
			final long highestBidLingots = highestBidAdena / MerchantGuildManager.GOLD_BAR_VALUE;
			final long myBidAdena = MerchantGuildManager.getInstance().getGuildBidForShop(guild.getId(), shopKey);
			final long myBidLingots = myBidAdena / MerchantGuildManager.GOLD_BAR_VALUE;
			
			sb.append("<tr>");
			sb.append("<td>").append(sanitize(shopKey)).append("</td>");
			sb.append("<td>").append((int) (margin * 100)).append("%</td>");
			
			if (activeLic != null)
			{
				final long daysLeft = activeLic.getTimeRemainingMs() / (24 * 60 * 60 * 1000L);
				final long hoursLeft = (activeLic.getTimeRemainingMs() % (24 * 60 * 60 * 1000L)) / (60 * 60 * 1000L);
				sb.append("<td><font color=\"FF8800\">").append(sanitize(ownerName)).append("</font><br>");
				sb.append("<font color=\"606060\">").append(daysLeft).append("j ").append(hoursLeft).append("h</font></td>");
				sb.append("<td>");
				if (highestBidLingots > 0)
				{
					sb.append("<font color=\"808080\">Bid max:</font> <font color=\"FFD700\">").append(highestBidLingots).append("L</font>");
				}
				if (myBidLingots > 0)
				{
					sb.append("<br><font color=\"606060\">Votre bid:</font> <font color=\"FFAA00\">").append(myBidLingots).append("L</font>");
				}
				else
				{
					sb.append("<br><a action=\"bypass -h Quest CouncilClerkAI bid_form ").append(shopIdx).append("\"><font color=\"808080\">[Pre-bid]</font></a>");
				}
				sb.append("</td>");
			}
			else
			{
				sb.append("<td><font color=\"00AA00\">Libre</font></td>");
				sb.append("<td>");
				if (highestBidLingots > 0)
				{
					sb.append("<font color=\"808080\">Bid max:</font> <font color=\"FFD700\">").append(highestBidLingots).append("L</font><br>");
				}
				sb.append("<a action=\"bypass -h Quest CouncilClerkAI bid_form ").append(shopIdx).append("\"><font color=\"FFAA00\">[Encherir]</font></a>");
				sb.append("</td>");
			}
			sb.append("</tr>");
			shopIdx++;
		}
		sb.append("</table>");
		
		sb.append("<br><center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI my_guild\" width=130 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></center>");
		sb.append("</body></html>");
		
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}
	
	private void showRulesPage(Npc npc, Player player)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();
		
		sb.append("<html><title>Regles - Guildes Marchandes</title><body>");
		sb.append("<center><img src=\"L2UI_EPIC.HtmlWnd_PremiumManagerWnd_Store_IMG\" width=256 height=64><br>");
		sb.append("<font color=\"FFAA00\">Regles du systeme de Guildes</font><br>");
		sb.append("<table width=270><tr><td bgcolor=\"3D2B1F\" height=1></td></tr></table></center><br>");
		
		sb.append("<font color=\"B09878\">Objectif</font><br>");
		sb.append("<font color=\"808080\">La guilde ayant accumule le plus de Lingots</font><br>");
		sb.append("<font color=\"808080\">en 15 jours remporte le chateau de Giran.</font><br><br>");
		
		sb.append("<font color=\"B09878\">Fonctionnement</font><br>");
		sb.append("<font color=\"808080\">1. Fondez une guilde marchande (chef de clan requis).</font><br>");
		sb.append("<font color=\"808080\">2. Encherissez sur des boutiques de Giran.</font><br>");
		sb.append("<font color=\"808080\">3. Votre taxe (5-50%) s ajoute au prix acheteur.</font><br>");
		sb.append("<font color=\"808080\">4. Les taxes s accumulent dans votre tresor.</font><br><br>");
		
		sb.append("<font color=\"B09878\">Monnaie : le Lingot d or (item 3470)</font><br>");
		sb.append("<font color=\"808080\">1 Lingot = 1 000 000 Adenas.</font><br>");
		sb.append("<font color=\"808080\">Deposez des Lingots dans le tresor (onglet Tresor).</font><br><br>");
		
		sb.append("<font color=\"B09878\">Licences de boutiques</font><br>");
		sb.append("<font color=\"808080\">- Duree : 15 jours renouvelables par enchere.</font><br>");
		sb.append("<font color=\"808080\">- Enchere min. : 1 Lingot du tresor de la guilde.</font><br>");
		sb.append("<font color=\"808080\">- Max licences selon le niveau de la guilde :</font><br>");
		sb.append("<font color=\"808080\">  Niv.1 : 2  |  Niv.2 : 5  |  Niv.3 : 10</font><br><br>");
		
		sb.append("<font color=\"B09878\">Niveaux de guilde</font><br>");
		sb.append("<font color=\"808080\">Les niveaux progressent automatiquement selon les</font><br>");
		sb.append("<font color=\"808080\">revenus de commerce cumules (taxes des boutiques</font><br>");
		sb.append("<font color=\"808080\">licenciees + ventes du Marchand Special).</font><br>");
		sb.append("<font color=\"606060\">Les depots de Lingots dans le tresor</font><br>");
		sb.append("<font color=\"606060\">n ont aucun effet sur le niveau.</font><br>");
		sb.append("<font color=\"808080\">Niv.1 : depart   |  Niv.2 : 10M  |  Niv.3 : 50M</font><br>");
		sb.append("<font color=\"808080\">Le Marchand Special (invocable) se debloque au Niv.3.</font><br><br>");
		
		sb.append("<font color=\"B09878\">Rangs des membres</font><br>");
		sb.append("<font color=\"808080\">Apprenti  -  Negociant (invite/promeut)  -  Consul (gere tout)</font><br><br>");
		
		sb.append("<center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI main\" width=130 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></center>");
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
		sb.append("<center><img src=\"L2UI_EPIC.HtmlWnd_PremiumManagerWnd_Store_IMG\" width=256 height=64><br>");
		sb.append("<font color=\"FFAA00\">Classement du cycle</font><br>");
		sb.append("<table width=270><tr><td bgcolor=\"3D2B1F\" height=1></td></tr></table></center><br>");
		sb.append("<font color=\"808080\">La guilde en tete a la cloture du cycle (15 jours) remporte le chateau de Giran.</font><br><br>");
		
		if (ranking.isEmpty())
		{
			sb.append("<center><font color=\"808080\">Aucune guilde enregistree.</font></center>");
		}
		else
		{
			sb.append("<table width=280>");
			sb.append("<tr>");
			sb.append("<td bgcolor=\"1A1A1A\" width=25><font color=\"B09878\">#</font></td>");
			sb.append("<td bgcolor=\"1A1A1A\" width=130><font color=\"B09878\">Guilde</font></td>");
			sb.append("<td bgcolor=\"1A1A1A\" width=40><font color=\"B09878\">Niv.</font></td>");
			sb.append("<td bgcolor=\"1A1A1A\" width=75><font color=\"B09878\">Score</font></td></tr>");
			
			final int max = Math.min(10, ranking.size());
			for (int i = 0; i < max; i++)
			{
				final MerchantGuild g = ranking.get(i);
				final boolean isFirst = (i == 0);
				final long scoreLingots = (long) g.getCycleScore() / MerchantGuildManager.GOLD_BAR_VALUE;
				sb.append("<tr>");
				sb.append("<td><font color=\"").append(isFirst ? "FFAA00" : "AAAAAA").append("\">").append(i + 1).append("</font></td>");
				sb.append("<td>").append(isFirst ? "<font color=\"FFAA00\">" : "").append(sanitize(g.getName())).append(isFirst ? "</font>" : "");
				if (g.getLevel() >= 3)
				{
					sb.append(" <font color=\"606060\">[III]</font>");
				}
				sb.append("</td>");
				sb.append("<td>").append(g.getLevel()).append("</td>");
				sb.append("<td><font color=\"FFD700\">").append(scoreLingots).append(" L</font></td>");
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
		
		sb.append("<html><title>Invitation recue</title><body>");
		sb.append("<center><img src=\"L2UI_EPIC.HtmlWnd_PremiumManagerWnd_Store_IMG\" width=256 height=64><br>");
		sb.append("<font color=\"FFAA00\">Invitation de guilde</font><br>");
		sb.append("<table width=270><tr><td bgcolor=\"3D2B1F\" height=1></td></tr></table></center><br>");
		sb.append("Vous avez ete invite a rejoindre :<br><br>");
		sb.append("<center><font color=\"FFAA00\">").append(sanitize(guild.getName())).append("</font></center><br>");
		
		sb.append("<table width=270 bgcolor=\"111111\">");
		sb.append("<tr><td><font color=\"B09878\">Niveau :</font></td><td>").append(guild.getLevel()).append("</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Membres :</font></td><td>").append(guild.getMemberCount()).append("</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Tresor :</font></td><td>").append(formatCompact(guild.getAdenaTreasury())).append(" A</td></tr>");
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
		if (guild == null)
		{
			showMainPage(npc, player);
			return;
		}
		
		if (!guild.canSpawnSpecialMerchant())
		{
			player.sendMessage("[Guilde] Le Marchand Special requiert le niveau 3.");
			showMyGuildPage(npc, player);
			return;
		}
		
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();
		
		final boolean hasPermit = guild.hasPermit();
		final boolean isActive = (MerchantGuildManager.getInstance().getSpecialMerchantNpc(guild.getId()) != null);
		
		sb.append("<html><title>Marchand Special</title><body>");
		sb.append("<center><img src=\"L2UI_EPIC.HtmlWnd_PremiumManagerWnd_Store_IMG\" width=256 height=64><br>");
		sb.append("<font color=\"FFAA00\">Marchand Special</font><br>");
		sb.append("<table width=270><tr><td bgcolor=\"3D2B1F\" height=1></td></tr></table></center><br>");
		
		// Statut
		sb.append("<table width=270 bgcolor=\"111111\">");
		sb.append("<tr><td width=130><font color=\"B09878\">Permis :</font></td><td>");
		if (hasPermit)
		{
			final String[] specNames = {"Lot 1", "Lot 2", "Lot 3"};
			final int spec = guild.getMerchantSpec();
			sb.append("<font color=\"00AA00\">Actif</font> <font color=\"808080\">(").append(specNames[Math.max(0, Math.min(spec, 2))]).append(")</font>");
		}
		else
		{
			sb.append("<font color=\"FF4444\">Aucun</font>");
		}
		sb.append("</td></tr>");
		
		sb.append("<tr><td><font color=\"B09878\">Marchand :</font></td><td>");
		if (isActive)
		{
			sb.append("<font color=\"00FF00\">Deploye</font>");
		}
		else
		{
			sb.append("<font color=\"808080\">Non deploye</font>");
		}
		sb.append("</td></tr>");
		
		sb.append("<tr><td><font color=\"B09878\">Cout du permis :</font></td><td>").append(formatAdena(MerchantGuildManager.MERCHANT_PERMIT_COST)).append(" A du tresor</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Tresor actuel :</font></td><td>").append(formatAdena(guild.getAdenaTreasury())).append(" A</td></tr>");
		sb.append("</table><br>");
		
		sb.append("<font color=\"808080\">Le Marchand Special peut etre attaque et tue par les joueurs.<br>");
		sb.append("Si tue, le permis est perdu - il faudra en acheter un nouveau.<br>");
		sb.append("Utilisez <font color=\"FFAA00\">.marchand</font> pour l'invoquer/le retirer.</font><br><br>");
		
		sb.append("<center><table width=250>");
		
		if (!hasPermit)
		{
			if (guild.getAdenaTreasury() >= MerchantGuildManager.MERCHANT_PERMIT_COST)
			{
				sb.append("<tr><td align=center><button value=\"Acheter un permis (").append(formatAdena(MerchantGuildManager.MERCHANT_PERMIT_COST)).append(" A)\" action=\"bypass -h Quest CouncilClerkAI buy_permit\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td></tr>");
				sb.append("<tr><td height=2></td></tr>");
			}
			else
			{
				sb.append("<tr><td align=center><font color=\"808080\">Tresor insuffisant pour acheter un permis.</font></td></tr>");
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
		if ((guild == null) || (targetObjId <= 0))
		{
			return;
		}
		
		final MerchantGuildMember target = guild.getMember(targetObjId);
		final MerchantGuildRank rankBefore = (target != null) ? target.getRank() : null;
		
		MerchantGuildManager.getInstance().promoteMember(guild.getId(), targetObjId);
		
		final MerchantGuildRank rankAfter = (target != null) ? target.getRank() : null;
		if (rankBefore != rankAfter)
		{
			player.sendMessage("[Guilde] " + getCharName(targetObjId) + " a ete promu.");
		}
		else
		{
			player.sendMessage("[Guilde] Promotion impossible : un Consul existe deja ou rang maximal atteint.");
		}
		showMembersPage(npc, player);
	}
	
	private void handleDemote(Npc npc, Player player, int targetObjId)
	{
		final MerchantGuild guild = getGuildWithConsulCheck(player);
		if ((guild == null) || (targetObjId <= 0))
		{
			return;
		}
		
		MerchantGuildManager.getInstance().demoteMember(guild.getId(), targetObjId);
		player.sendMessage("[Guilde] " + getCharName(targetObjId) + " a été rétrogradé.");
		showMembersPage(npc, player);
	}
	
	private void handleKick(Npc npc, Player player, int targetObjId)
	{
		final MerchantGuild guild = getGuildWithConsulCheck(player);
		if ((guild == null) || (targetObjId <= 0))
		{
			return;
		}
		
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
		if (guild == null)
		{
			showMainPage(npc, player);
			return;
		}
		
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
		
		if (targetObjId <= 0)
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
		if (guild == null)
		{
			return;
		}
		
		if (amount < MIN_DISTRIBUTE)
		{
			player.sendMessage("[Guilde] Montant invalide.");
			showDistributeForm(npc, player);
			return;
		}
		
		// Collecte uniquement les membres en ligne
		final java.util.List<Player> onlineMembers = new java.util.ArrayList<>();
		for (MerchantGuildMember m : guild.getMembers())
		{
			final Player memberPlayer = World.getInstance().getPlayer(m.getPlayerObjId());
			if (memberPlayer != null)
			{
				onlineMembers.add(memberPlayer);
			}
		}
		
		if (onlineMembers.isEmpty())
		{
			player.sendMessage("[Guilde] Aucun membre en ligne pour recevoir la distribution.");
			showDistributeForm(npc, player);
			return;
		}

		// Ne débiter que ce qui sera effectivement distribué
		final long totalNeeded = amount * onlineMembers.size();
		if (!guild.withdrawFromTreasury(totalNeeded))
		{
			player.sendMessage("[Guilde] Tresor insuffisant (besoin : " + formatCompact(totalNeeded) + " A pour " + onlineMembers.size() + " membres en ligne).");
			showDistributeForm(npc, player);
			return;
		}
		
		MerchantGuildManager.getInstance().saveGuild(guild);
		
		for (Player memberPlayer : onlineMembers)
		{
			memberPlayer.addAdena(ItemProcessType.REWARD, amount, null, true);
			memberPlayer.sendMessage("[Guilde] Distribution : +" + formatCompact(amount) + " A du tresor.");
		}

		player.sendMessage("[Guilde] Distribution effectuee : " + formatCompact(amount) + " A x " + onlineMembers.size() + " membres en ligne.");
		showTreasuryPage(npc, player);
	}
	
	private void showBidForm(Npc npc, Player player, int shopIndex)
	{
		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		if (guild == null)
		{
			showMainPage(npc, player);
			return;
		}
		
		final String shopKey = MerchantGuildManager.getShopKeyByIndex(shopIndex);
		if (shopKey == null)
		{
			showAuctionsPage(npc, player);
			return;
		}
		
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();
		
		final int npcId = MerchantGuildManager.LICENSABLE_SHOPS.get(shopKey);
		final double margin = MerchantGuildManager.getInstance().getMarginRateForNpc(npcId);
		
		final long treasuryLingots = guild.getAdenaTreasury() / MerchantGuildManager.GOLD_BAR_VALUE;
		
		sb.append("<html><title>Enchere</title><body>");
		sb.append("<center><img src=\"L2UI_EPIC.HtmlWnd_PremiumManagerWnd_Store_IMG\" width=256 height=64><br>");
		sb.append("<font color=\"FFAA00\">Enchere de boutique</font><br>");
		sb.append("<table width=270><tr><td bgcolor=\"3D2B1F\" height=1></td></tr></table></center><br>");
		
		sb.append("<table width=270 bgcolor=\"111111\">");
		sb.append("<tr><td width=130><font color=\"B09878\">Boutique :</font></td><td>").append(sanitize(shopKey)).append("</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Taxe initiale :</font></td><td>").append((int) (margin * 100)).append("% (modifiable apres)</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Min. :</font></td><td><font color=\"FFD700\">").append(MerchantGuildManager.MIN_BID_LINGOTS).append(" Lingot</font></td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Tresor :</font></td><td><font color=\"FFD700\">").append(treasuryLingots).append(" Lingot").append(treasuryLingots != 1 ? "s" : "").append("</font></td></tr>");
		sb.append("</table><br>");
		
		sb.append("<font color=\"808080\">Nombre de Lingots a miser (depuis le tresor) :</font><br><br>");
		sb.append("<center><edit var=\"bamount\" width=200>").append(MerchantGuildManager.MIN_BID_LINGOTS).append("</edit></center><br><br>");
		sb.append("<center><table width=250><tr>");
		sb.append("<td align=center><button value=\"Encherir\" action=\"bypass -h Quest CouncilClerkAI bid ").append(shopIndex).append(" $bamount\" width=115 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td>");
		sb.append("<td align=center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI auctions\" width=115 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td>");
		sb.append("</tr></table></center>");
		sb.append("</body></html>");
		
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}
	
	private void handleBid(Npc npc, Player player, int shopIndex, long lingotCount)
	{
		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		if (guild == null)
		{
			showMainPage(npc, player);
			return;
		}
		
		final MerchantGuildMember self = guild.getMember(player.getObjectId());
		if ((self == null) || (self.getRank() == MerchantGuildRank.APPRENTI))
		{
			player.sendMessage("[Guilde] Seuls les Negociants et Consuls peuvent encherir.");
			showAuctionsPage(npc, player);
			return;
		}
		
		final String shopKey = MerchantGuildManager.getShopKeyByIndex(shopIndex);
		if (shopKey == null)
		{
			player.sendMessage("[Guilde] Boutique inconnue.");
			showAuctionsPage(npc, player);
			return;
		}
		
		if (lingotCount < MerchantGuildManager.MIN_BID_LINGOTS)
		{
			player.sendMessage("[Guilde] Enchere minimale : " + MerchantGuildManager.MIN_BID_LINGOTS + " Lingot(s).");
			showBidForm(npc, player, shopIndex);
			return;
		}
		
		final long bidAmount = lingotCount * MerchantGuildManager.GOLD_BAR_VALUE;
		if (bidAmount > guild.getAdenaTreasury())
		{
			final long available = guild.getAdenaTreasury() / MerchantGuildManager.GOLD_BAR_VALUE;
			player.sendMessage("[Guilde] Tresor insuffisant (disponible : " + available + " Lingot(s)).");
			showBidForm(npc, player, shopIndex);
			return;
		}
		
		// Rejet si le plafond de licences est atteint
		if (guild.getActiveLicenseCount() >= guild.getMaxLicenses())
		{
			player.sendMessage("[Guilde] Plafond de licences atteint (" + guild.getMaxLicenses() + " max pour votre niveau). Montez en niveau ou attendez qu'une licence expire.");
			showAuctionsPage(npc, player);
			return;
		}

		// Rejet si l'engagement total dépasse le trésor disponible
		final long existingBids = MerchantGuildManager.getInstance().getTotalPendingBids(guild.getId());
		final long existingOnThisShop = MerchantGuildManager.getInstance().getGuildBidForShop(guild.getId(), shopKey);
		final long totalCommitment = (existingBids - existingOnThisShop) + bidAmount;
		if (totalCommitment > guild.getAdenaTreasury())
		{
			final long manquantL = (totalCommitment - guild.getAdenaTreasury()) / MerchantGuildManager.GOLD_BAR_VALUE;
			final long treasuryL = guild.getAdenaTreasury() / MerchantGuildManager.GOLD_BAR_VALUE;
			player.sendMessage("[Guilde] Enchere refusee : vos bids cumules depasseraient votre tresor (" + treasuryL + " L disponible, manque " + manquantL + " L).");
			showBidForm(npc, player, shopIndex);
			return;
		}
		
		MerchantGuildManager.getInstance().placeBid(guild.getId(), shopKey, bidAmount);
		player.sendMessage("[Guilde] Enchere de " + lingotCount + " Lingot(s) placee pour '" + shopKey + "'.");
		showAuctionsPage(npc, player);
	}
	
	private void handleDepositGold(Npc npc, Player player, int count)
	{
		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		if (guild == null)
		{
			showMainPage(npc, player);
			return;
		}

		if (count <= 0)
		{
			player.sendMessage("[Guilde] Quantite invalide.");
			showDepositGoldForm(npc, player);
			return;
		}

		if (MerchantGuildManager.getInstance().depositGoldBars(guild.getId(), player, count))
		{
			player.sendMessage("[Guilde] Depot de " + count + " Lingot(s) dans le tresor.");
			showTreasuryPage(npc, player);
		}
		else
		{
			showDepositGoldForm(npc, player);
		}
	}

	private void handleWithdrawGold(Npc npc, Player player, int count)
	{
		final MerchantGuild guild = getGuildWithConsulCheck(player);
		if (guild == null)
		{
			return;
		}

		if (count <= 0)
		{
			player.sendMessage("[Guilde] Quantite invalide.");
			showWithdrawGoldForm(npc, player);
			return;
		}

		if (MerchantGuildManager.getInstance().withdrawGoldBars(guild.getId(), player, count))
		{
			player.sendMessage("[Guilde] Retrait de " + count + " Lingot(s) du tresor.");
			showTreasuryPage(npc, player);
		}
		else
		{
			showWithdrawGoldForm(npc, player);
		}
	}
	
	private void handleSetTax(Npc npc, Player player, int licenseId, int tierIndex)
	{
		final MerchantGuild guild = getGuildWithConsulCheck(player);
		if (guild == null)
		{
			return;
		}
		
		if ((tierIndex < 0) || (tierIndex >= MerchantGuildManager.TAX_TIERS.length))
		{
			player.sendMessage("[Guilde] Palier invalide.");
			showLicensesPage(npc, player);
			return;
		}
		
		if (MerchantGuildManager.getInstance().setLicenseTaxTier(guild.getId(), licenseId, tierIndex))
		{
			player.sendMessage("[Guilde] Taxe mise a jour : " + MerchantGuildManager.TAX_TIER_LABELS[tierIndex] + " — effect immediat.");
		}
		else
		{
			player.sendMessage("[Guilde] Impossible de modifier cette licence.");
		}
		showLicensesPage(npc, player);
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
	
	private void showBuyPermitForm(Npc npc, Player player)
	{
		final MerchantGuild guild = getGuildWithConsulCheck(player);
		if (guild == null) return;

		if (!guild.canSpawnSpecialMerchant())
		{
			player.sendMessage("[Guilde] Niveau 3 requis pour le Marchand Special.");
			showMyGuildPage(npc, player);
			return;
		}

		if (guild.hasPermit())
		{
			player.sendMessage("[Guilde] Vous avez deja un permis actif.");
			showSpecialMerchantPage(npc, player);
			return;
		}

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();
		sb.append("<html><title>Specialisation</title><body>");
		sb.append("<center><img src=\"L2UI_EPIC.HtmlWnd_PremiumManagerWnd_Store_IMG\" width=256 height=64><br>");
		sb.append("<font color=\"FFAA00\">Choisir la specialisation</font><br>");
		sb.append("<table width=270><tr><td bgcolor=\"3D2B1F\" height=1></td></tr></table></center><br>");
		sb.append("<font color=\"808080\">Cout du permis : </font><font color=\"FFD700\">").append(formatAdena(MerchantGuildManager.MERCHANT_PERMIT_COST)).append(" A du tresor</font><br><br>");
		sb.append("<font color=\"808080\">Chaque specialisation offre des Forgotten Scrolls et des Blessed SoE differents. Choisissez selon vos besoins :</font><br><br>");
		sb.append("<center><table width=250>");
		sb.append("<tr><td align=center><button value=\"Lot 1\" action=\"bypass -h Quest CouncilClerkAI buy_permit_warrior\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td></tr>");
		sb.append("<tr><td height=2></td></tr>");
		sb.append("<tr><td align=center><button value=\"Lot 2\" action=\"bypass -h Quest CouncilClerkAI buy_permit_rogue\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td></tr>");
		sb.append("<tr><td height=2></td></tr>");
		sb.append("<tr><td align=center><button value=\"Lot 3\" action=\"bypass -h Quest CouncilClerkAI buy_permit_mage\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td></tr>");
		sb.append("<tr><td height=2></td></tr>");
		sb.append("<tr><td align=center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI special_merchant\" width=230 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td></tr>");
		sb.append("</table></center>");
		sb.append("</body></html>");
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	private void handleBuyPermitWithSpec(Npc npc, Player player, int spec)
	{
		final MerchantGuild guild = getGuildWithConsulCheck(player);
		if (guild == null) return;

		if (!guild.canSpawnSpecialMerchant())
		{
			player.sendMessage("[Guilde] Niveau 3 requis pour le Marchand Special.");
			showMyGuildPage(npc, player);
			return;
		}

		if (guild.hasPermit())
		{
			player.sendMessage("[Guilde] Vous avez deja un permis actif.");
			showSpecialMerchantPage(npc, player);
			return;
		}

		if (!MerchantGuildManager.getInstance().buyMerchantPermit(guild.getId()))
		{
			player.sendMessage("[Guilde] Tresor insuffisant. Il faut " + formatAdena(MerchantGuildManager.MERCHANT_PERMIT_COST) + " Adenas.");
			showSpecialMerchantPage(npc, player);
			return;
		}

		guild.setMerchantSpec(spec);
		MerchantGuildManager.getInstance().saveGuild(guild);

		final String[] specNames = {"Lot 1", "Lot 2", "Lot 3"};
		player.sendMessage("[Guilde] Permis achete ! Specialisation : " + specNames[spec] + ". Utilisez .marchand pour l'invoquer.");
		showSpecialMerchantPage(npc, player);
	}
	
	private void handleDespawnSpecial(Npc npc, Player player)
	{
		final MerchantGuild guild = getGuildWithConsulCheck(player);
		if (guild == null)
		{
			return;
		}
		
		MerchantGuildManager.getInstance().despawnSpecialMerchant(guild.getId());
		player.sendMessage("[Guilde] Marchand Special retiré. Le permis est conservé.");
		showSpecialMerchantPage(npc, player);
	}
	
	private void showDisbandConfirm(Npc npc, Player player)
	{
		final MerchantGuild guild = getGuildWithConsulCheck(player);
		if (guild == null) return;

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();
		sb.append("<html><title>Dissolution</title><body>");
		sb.append("<center><img src=\"L2UI_EPIC.HtmlWnd_PremiumManagerWnd_Store_IMG\" width=256 height=64><br>");
		sb.append("<font color=\"FF4444\">Dissolution de la guilde</font><br>");
		sb.append("<table width=270><tr><td bgcolor=\"3D2B1F\" height=1></td></tr></table></center><br>");
		sb.append("<font color=\"FF4444\">ATTENTION : Cette action est irreversible.</font><br><br>");
		sb.append("La dissolution entrainera :<br>");
		sb.append("- La perte de toutes les licences actives<br>");
		sb.append("- La perte du tresor restant<br>");
		sb.append("- L'expulsion de tous les membres<br>");
		sb.append("- La destruction du Marchand Special<br><br>");
		sb.append("Etes-vous certain de vouloir dissoudre <font color=\"FFAA00\">" + sanitize(guild.getName()) + "</font> ?<br><br>");
		sb.append("<center><table width=250><tr>");
		sb.append("<td align=center><button value=\"Confirmer\" action=\"bypass -h Quest CouncilClerkAI do_disband\" width=115 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td>");
		sb.append("<td align=center><button value=\"Annuler\" action=\"bypass -h Quest CouncilClerkAI my_guild\" width=115 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td>");
		sb.append("</tr></table></center>");
		sb.append("</body></html>");
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	private void handleDisband(Npc npc, Player player)
	{
		final MerchantGuild guild = getGuildWithConsulCheck(player);
		if (guild == null) return;

		final String guildName = guild.getName();
		MerchantGuildManager.getInstance().disbandGuild(guild.getId());
		player.sendMessage("[Guilde] La guilde '" + guildName + "' a ete dissoute.");
		showMainPage(npc, player);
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
		if (online != null)
		{
			return online.getName();
		}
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
			case 1:
				return "[I] Guilde Novice";
			case 2:
				return "[II] Guilde Etablie";
			case 3:
				return "[III] Guilde Marchande Majeure";
			default:
				return "Niveau " + level;
		}
	}
	
	private static String getRankColor(MerchantGuildRank rank)
	{
		switch (rank)
		{
			case CONSUL:
				return "FFAA00";
			case NEGOCIANT:
				return "88AAFF";
			default:
				return "AAAAAA";
		}
	}
	
	private static String sanitize(String text)
	{
		if (text == null)
		{
			return "";
		}
		return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
	}
	
	private static String formatAdena(long amount)
	{
		return NumberFormat.getInstance(Locale.FRENCH).format(amount);
	}

	/**
	 * Affichage compact des grands montants : évite les dépassements de colonnes HTML.
	 * Ex : 5 745 589 → "5.7 M" | 12 000 000 → "12.0 M" | 900 000 → "900 k" | 500 → "500"
	 */
	private static String formatCompact(long amount)
	{
		if (amount >= 1_000_000_000L)
		{
			return String.format("%.1f Md", amount / 1_000_000_000.0);
		}
		if (amount >= 1_000_000L)
		{
			return String.format("%.1f M", amount / 1_000_000.0);
		}
		if (amount >= 1_000L)
		{
			return String.format("%.0f k", amount / 1_000.0);
		}
		return String.valueOf(amount);
	}
	
	private static int safeParseInt(String s, int def)
	{
		try
		{
			return Integer.parseInt(s);
		}
		catch (Exception e)
		{
			return def;
		}
	}
	
	private static long safeParseLong(String s, long def)
	{
		try
		{
			return Long.parseLong(s);
		}
		catch (Exception e)
		{
			return def;
		}
	}
	
	public static void main(String[] args)
	{
		new CouncilClerkAI();
	}
}
