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
import org.l2jmobius.gameserver.model.merchantguild.MerchantSpecialItem;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;

import ai.AbstractNpcAI;

/**
 * IA du Greffier du Conseil des Guildes Marchandes.
 * Gère toute l'interface HTML : création, gestion des membres, trésor,
 * licences, enchères, classement, marchand spécial.
 * NPC ID : 90212
 * @author Elmoreden II Staff
 */
public class CouncilClerkAI extends AbstractNpcAI
{
	public static final int COUNCIL_CLERK_NPC_ID = 90212;

	/** Coût de création d'une guilde en adenas. */
	private static final long GUILD_CREATION_COST = 1_000_000L;

	/** Enchère minimale pour une licence. */
	private static final long MIN_BID = 100_000L;

	/** Montant de distribution minimum. */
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
		if (event.equals("main"))
		{
			showMainPage(npc, player);
		}
		else if (event.equals("create_guild"))
		{
			showCreateGuildForm(npc, player);
		}
		else if (event.startsWith("create_guild_confirm "))
		{
			handleCreateGuild(npc, player, event.substring(21).trim());
		}
		else if (event.equals("my_guild"))
		{
			showMyGuildPage(npc, player);
		}
		else if (event.equals("members"))
		{
			showMembersPage(npc, player);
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
		else if (event.equals("invite_form"))
		{
			showInviteForm(npc, player);
		}
		else if (event.startsWith("invite "))
		{
			handleInvite(npc, player, event.substring(7).trim());
		}
		else if (event.equals("treasury"))
		{
			showTreasuryPage(npc, player);
		}
		else if (event.startsWith("distribute "))
		{
			handleDistribute(npc, player, safeParseLong(event.substring(11).trim(), 0L));
		}
		else if (event.equals("licenses"))
		{
			showLicensesPage(npc, player);
		}
		else if (event.equals("auctions"))
		{
			showAuctionsPage(npc, player);
		}
		else if (event.startsWith("bid "))
		{
			// format: "bid <shopKey> <amount>"
			final String[] parts = event.substring(4).trim().split(" ", 2);
			if (parts.length == 2)
			{
				handleBid(npc, player, parts[0], safeParseLong(parts[1], 0L));
			}
		}
		else if (event.equals("ranking"))
		{
			showRankingPage(npc, player);
		}
		else if (event.equals("invitation"))
		{
			showInvitationPage(npc, player);
		}
		else if (event.equals("accept_invite"))
		{
			handleAcceptInvite(npc, player);
		}
		else if (event.equals("refuse_invite"))
		{
			handleRefuseInvite(npc, player);
		}
		else if (event.equals("special_merchant"))
		{
			showSpecialMerchantPage(npc, player);
		}
		else if (event.equals("spawn_special"))
		{
			// Spawne à la position actuelle du joueur
			handleSpawnSpecial(npc, player, player.getX(), player.getY(), player.getZ());
		}
		else if (event.equals("despawn_special"))
		{
			handleDespawnSpecial(npc, player);
		}
		else if (event.startsWith("add_special_item "))
		{
			// format: "add_special_item <itemId> <price> <count>"
			final String[] parts = event.substring(17).trim().split(" ", 3);
			if (parts.length == 3)
			{
				handleAddSpecialItem(npc, player,
					safeParseInt(parts[0], -1),
					safeParseLong(parts[1], 0L),
					safeParseInt(parts[2], -1));
			}
		}
		else if (event.startsWith("remove_special_item "))
		{
			handleRemoveSpecialItem(npc, player, safeParseInt(event.substring(20).trim(), -1));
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
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32></center>");
		sb.append("<br>");
		sb.append("<center><font color=\"B09878\">Greffier du Conseil des Guildes</font></center>");
		sb.append("<br>");
		sb.append("Le Conseil enregistre. Le Conseil compte. Le Conseil se souvient.<br>");
		sb.append("-- Que souhaitez-vous déclarer ?<br>");
		sb.append("<br>");

		sb.append("<center><table width=240>");

		// Invitation en attente
		if (pending != null)
		{
			sb.append("<tr><td align=center>");
			sb.append("<button value=\"Invitation en attente\" action=\"bypass -h Quest CouncilClerkAI invitation\" width=220 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			sb.append("</td></tr>");
		}

		if (guild != null)
		{
			// Membre d'une guilde
			sb.append("<tr><td align=center>");
			sb.append("<button value=\"Ma Guilde\" action=\"bypass -h Quest CouncilClerkAI my_guild\" width=200 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			sb.append("</td></tr>");

			sb.append("<tr><td align=center>");
			sb.append("<button value=\"Licences actives\" action=\"bypass -h Quest CouncilClerkAI licenses\" width=200 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			sb.append("</td></tr>");

			sb.append("<tr><td align=center>");
			sb.append("<button value=\"Enchères de boutiques\" action=\"bypass -h Quest CouncilClerkAI auctions\" width=200 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			sb.append("</td></tr>");
		}
		else if (pending == null)
		{
			// Pas de guilde, pas d'invitation → proposer création
			sb.append("<tr><td align=center>");
			sb.append("<button value=\"Fonder une Guilde Marchande\" action=\"bypass -h Quest CouncilClerkAI create_guild\" width=220 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			sb.append("</td></tr>");
		}

		// Classement toujours visible
		sb.append("<tr><td align=center>");
		sb.append("<button value=\"Classement des Guildes\" action=\"bypass -h Quest CouncilClerkAI ranking\" width=200 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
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
		// Vérifications préalables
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
		sb.append("<img src=\"L2UI.SquareGray\" width=260 height=1></center>");
		sb.append("<br>");
		sb.append("<font color=\"B09878\">Choisissez le nom de votre guilde :</font>");
		sb.append("<br><br>");
		sb.append("<center><edit var=\"gname\" width=200></edit></center>");
		sb.append("<br>");
		sb.append("<center><font color=\"808080\">Coût de fondation : ").append(formatAdena(GUILD_CREATION_COST)).append(" Adenas</font></center>");
		sb.append("<br><br>");
		sb.append("<center><table width=240>");
		sb.append("<tr>");
		sb.append("<td align=center>");
		sb.append("<button value=\"Fonder\" action=\"bypass -h Quest CouncilClerkAI create_guild_confirm $gname\" width=110 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</td>");
		sb.append("<td align=center>");
		sb.append("<button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI main\" width=110 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</td>");
		sb.append("</tr>");
		sb.append("</table></center>");
		sb.append("</body></html>");

		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	private void showMyGuildPage(Npc npc, Player player)
	{
		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		if (guild == null)
		{
			player.sendMessage("[Guilde] Vous n'êtes dans aucune guilde marchande.");
			showMainPage(npc, player);
			return;
		}

		final MerchantGuildMember member = guild.getMember(player.getObjectId());
		final boolean isConsulOrNego = (member != null) && (member.getRank() != MerchantGuildRank.APPRENTI);

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>Ma Guilde</title><body>");
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">").append(sanitize(guild.getName())).append("</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=260 height=1></center>");
		sb.append("<br>");

		// Infos guilde
		sb.append("<table width=270 bgcolor=111111>");
		sb.append("<tr><td><font color=\"B09878\">Niveau :</font></td><td>").append(guild.getLevel()).append("</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Trésor :</font></td><td>").append(formatAdena(guild.getAdenaTreasury())).append(" Adenas</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Licences :</font></td><td>").append(guild.getActiveLicenseCount()).append(" / ").append(guild.getMaxLicenses()).append("</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Score cycle :</font></td><td>").append(formatAdena((long) guild.getCycleScore())).append("</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Votre rang :</font></td><td>").append(member != null ? member.getRank().getName() : "Inconnu").append("</td></tr>");
		sb.append("</table>");
		sb.append("<br>");

		sb.append("<center><table width=240>");

		sb.append("<tr><td align=center>");
		sb.append("<button value=\"Membres\" action=\"bypass -h Quest CouncilClerkAI members\" width=200 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</td></tr>");

		if (isConsulOrNego)
		{
			sb.append("<tr><td align=center>");
			sb.append("<button value=\"Inviter un joueur\" action=\"bypass -h Quest CouncilClerkAI invite_form\" width=200 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			sb.append("</td></tr>");
		}

		sb.append("<tr><td align=center>");
		sb.append("<button value=\"Trésor\" action=\"bypass -h Quest CouncilClerkAI treasury\" width=200 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</td></tr>");

		sb.append("<tr><td align=center>");
		sb.append("<button value=\"Mes Licences\" action=\"bypass -h Quest CouncilClerkAI licenses\" width=200 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</td></tr>");

		if (guild.canSpawnSpecialMerchant() && isConsulOrNego)
		{
			sb.append("<tr><td align=center>");
			sb.append("<button value=\"Marchand Spécial\" action=\"bypass -h Quest CouncilClerkAI special_merchant\" width=200 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			sb.append("</td></tr>");
		}

		sb.append("<tr><td align=center>");
		sb.append("<button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI main\" width=200 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</td></tr>");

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

		sb.append("<html><title>Membres</title><body>");
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Membres de la guilde</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=260 height=1></center>");
		sb.append("<br>");

		final List<MerchantGuildMember> members = guild.getMembers();
		if (members.isEmpty())
		{
			sb.append("<center><font color=\"808080\">Aucun membre.</font></center>");
		}
		else
		{
			sb.append("<table width=280>");
			sb.append("<tr><td><font color=\"B09878\">Nom</font></td><td><font color=\"B09878\">Rang</font></td><td></td></tr>");

			for (MerchantGuildMember m : members)
			{
				final String charName = getCharName(m.getPlayerObjId());
				final boolean isSelf = (m.getPlayerObjId() == player.getObjectId());

				sb.append("<tr>");
				sb.append("<td>").append(sanitize(charName)).append("</td>");
				sb.append("<td>").append(m.getRank().getName()).append("</td>");
				sb.append("<td>");

				if (isConsul && !isSelf)
				{
					// Boutons d'action
					if (m.getRank() != MerchantGuildRank.CONSUL)
					{
						sb.append("<a action=\"bypass -h Quest CouncilClerkAI promote ").append(m.getPlayerObjId()).append("\">[+]</a> ");
					}
					if (m.getRank() != MerchantGuildRank.APPRENTI)
					{
						sb.append("<a action=\"bypass -h Quest CouncilClerkAI demote ").append(m.getPlayerObjId()).append("\">[-]</a> ");
					}
					sb.append("<a action=\"bypass -h Quest CouncilClerkAI kick ").append(m.getPlayerObjId()).append("\">[X]</a>");
				}

				sb.append("</td>");
				sb.append("</tr>");
			}

			sb.append("</table>");
		}

		sb.append("<br>");
		sb.append("<center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI my_guild\" width=120 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></center>");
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
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Inviter un joueur</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=260 height=1></center>");
		sb.append("<br>");
		sb.append("<font color=\"B09878\">Nom du joueur à inviter :</font>");
		sb.append("<br><br>");
		sb.append("<center><edit var=\"pname\" width=180></edit></center>");
		sb.append("<br><br>");
		sb.append("<center><table width=240>");
		sb.append("<tr>");
		sb.append("<td align=center>");
		sb.append("<button value=\"Inviter\" action=\"bypass -h Quest CouncilClerkAI invite $pname\" width=110 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</td>");
		sb.append("<td align=center>");
		sb.append("<button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI my_guild\" width=110 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</td>");
		sb.append("</tr>");
		sb.append("</table></center>");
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

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>Trésor</title><body>");
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Trésor de la guilde</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=260 height=1></center>");
		sb.append("<br>");

		sb.append("<table width=270 bgcolor=111111>");
		sb.append("<tr><td><font color=\"B09878\">Trésor actuel :</font></td><td>").append(formatAdena(guild.getAdenaTreasury())).append(" Adenas</td></tr>");
		sb.append("<tr><td><font color=\"B09878\">Membres :</font></td><td>").append(guild.getMemberCount()).append("</td></tr>");
		sb.append("</table>");
		sb.append("<br>");

		if (isConsul && (guild.getMemberCount() > 0))
		{
			final long sharePerMember = guild.getMemberCount() > 0 ? guild.getAdenaTreasury() / guild.getMemberCount() : 0;
			sb.append("<center><font color=\"808080\">Distribution équitable : ").append(formatAdena(sharePerMember)).append(" par membre</font></center>");
			sb.append("<br>");
			sb.append("<center><edit var=\"dist_amount\" width=180>").append(sharePerMember).append("</edit></center>");
			sb.append("<br><br>");
			sb.append("<center><table width=240>");
			sb.append("<tr>");
			sb.append("<td align=center>");
			sb.append("<button value=\"Distribuer\" action=\"bypass -h Quest CouncilClerkAI distribute $dist_amount\" width=110 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			sb.append("</td>");
			sb.append("<td align=center>");
			sb.append("<button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI my_guild\" width=110 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			sb.append("</td>");
			sb.append("</tr>");
			sb.append("</table></center>");
		}
		else
		{
			sb.append("<center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI my_guild\" width=120 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></center>");
		}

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

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>Licences</title><body>");
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Licences actives</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=260 height=1></center>");
		sb.append("<br>");

		final List<MerchantLicense> licenses = guild.getLicenses();
		boolean hasActive = false;

		sb.append("<table width=280>");
		sb.append("<tr>");
		sb.append("<td><font color=\"B09878\">Boutique</font></td>");
		sb.append("<td><font color=\"B09878\">Marge</font></td>");
		sb.append("<td><font color=\"B09878\">Revenus</font></td>");
		sb.append("</tr>");

		for (MerchantLicense lic : licenses)
		{
			if (lic.isExpired())
			{
				continue;
			}

			hasActive = true;
			sb.append("<tr>");
			sb.append("<td>").append(sanitize(lic.getShopKey())).append("</td>");
			sb.append("<td>").append((int) (lic.getMarginRate() * 100)).append("%</td>");
			sb.append("<td>").append(formatAdena(lic.getAdenaGenerated())).append("</td>");
			sb.append("</tr>");
		}

		sb.append("</table>");

		if (!hasActive)
		{
			sb.append("<center><font color=\"808080\">Aucune licence active pour l'instant.</font></center>");
		}

		sb.append("<br>");
		sb.append("<center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI my_guild\" width=120 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></center>");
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

		sb.append("<html><title>Enchères</title><body>");
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Enchères de boutiques</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=260 height=1></center>");
		sb.append("<br>");
		sb.append("<font color=\"808080\">Enchère minimale : ").append(formatAdena(MIN_BID)).append(" Adenas</font><br>");
		sb.append("<br>");

		sb.append("<table width=280>");
		sb.append("<tr>");
		sb.append("<td><font color=\"B09878\">Boutique</font></td>");
		sb.append("<td><font color=\"B09878\">Position</font></td>");
		sb.append("<td></td>");
		sb.append("</tr>");

		for (Map.Entry<String, int[]> entry : MerchantGuildManager.LICENSABLE_SHOPS.entrySet())
		{
			final String shopKey = entry.getKey();
			// Vérifie si une licence non expirée est déjà attribuée
			boolean alreadyOwned = false;
			for (MerchantGuild g : MerchantGuildManager.getInstance().getAllGuilds())
			{
				for (MerchantLicense lic : g.getLicenses())
				{
					if (lic.getShopKey().equals(shopKey) && !lic.isExpired())
					{
						alreadyOwned = true;
						break;
					}
				}
				if (alreadyOwned)
				{
					break;
				}
			}

			sb.append("<tr>");
			sb.append("<td>").append(sanitize(shopKey)).append("</td>");
			sb.append("<td>").append(alreadyOwned ? "<font color=\"808080\">Occupée</font>" : "<font color=\"00AA00\">Libre</font>").append("</td>");
			sb.append("<td>");
			if (!alreadyOwned)
			{
				sb.append("<a action=\"bypass -h Quest CouncilClerkAI bid ").append(shopKey).append(" ").append(MIN_BID).append("\">Enchérir</a>");
			}
			sb.append("</td>");
			sb.append("</tr>");
		}

		sb.append("</table>");
		sb.append("<br>");
		sb.append("<center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI my_guild\" width=120 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></center>");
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
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Classement des Guildes</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=260 height=1></center>");
		sb.append("<br>");

		if (ranking.isEmpty())
		{
			sb.append("<center><font color=\"808080\">Aucune guilde enregistrée pour ce cycle.</font></center>");
		}
		else
		{
			sb.append("<table width=280>");
			sb.append("<tr>");
			sb.append("<td width=25><font color=\"B09878\">#</font></td>");
			sb.append("<td><font color=\"B09878\">Guilde</font></td>");
			sb.append("<td><font color=\"B09878\">Score</font></td>");
			sb.append("<td><font color=\"B09878\">Niv.</font></td>");
			sb.append("</tr>");

			final int max = Math.min(10, ranking.size());
			for (int i = 0; i < max; i++)
			{
				final MerchantGuild g = ranking.get(i);
				sb.append("<tr>");
				sb.append("<td>").append(i + 1).append("</td>");
				sb.append("<td>").append(sanitize(g.getName()));
				if (g.getLevel() >= 5)
				{
					sb.append(" <font color=\"FFAA00\">→ Prétendant au Château de Giran</font>");
				}
				sb.append("</td>");
				sb.append("<td>").append(formatAdena((long) g.getCycleScore())).append("</td>");
				sb.append("<td>").append(g.getLevel()).append("</td>");
				sb.append("</tr>");
			}

			sb.append("</table>");
		}

		sb.append("<br>");
		sb.append("<center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI main\" width=120 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></center>");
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

		sb.append("<html><title>Invitation</title><body>");
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Invitation reçue</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=260 height=1></center>");
		sb.append("<br>");
		sb.append("Vous avez été invité à rejoindre la guilde marchande :<br>");
		sb.append("<br>");
		sb.append("<center><font color=\"FFAA00\">").append(sanitize(guild.getName())).append("</font></center>");
		sb.append("<br>");
		sb.append("<center><font color=\"808080\">Niveau ").append(guild.getLevel()).append(" — ").append(guild.getMemberCount()).append(" membre(s)</font></center>");
		sb.append("<br><br>");
		sb.append("<center><table width=240>");
		sb.append("<tr>");
		sb.append("<td align=center>");
		sb.append("<button value=\"Accepter\" action=\"bypass -h Quest CouncilClerkAI accept_invite\" width=110 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</td>");
		sb.append("<td align=center>");
		sb.append("<button value=\"Refuser\" action=\"bypass -h Quest CouncilClerkAI refuse_invite\" width=110 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</td>");
		sb.append("</tr>");
		sb.append("</table></center>");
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
			player.sendMessage("[Guilde] Le Marchand Spécial nécessite le niveau 4.");
			showMyGuildPage(npc, player);
			return;
		}

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>Marchand Spécial</title><body>");
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Marchand Spécial</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=260 height=1></center>");
		sb.append("<br>");

		sb.append("<center><table width=240>");

		sb.append("<tr><td align=center>");
		sb.append("<button value=\"Invoquer ici\" action=\"bypass -h Quest CouncilClerkAI spawn_special\" width=200 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</td></tr>");

		sb.append("<tr><td align=center>");
		sb.append("<button value=\"Retirer le marchand\" action=\"bypass -h Quest CouncilClerkAI despawn_special\" width=200 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</td></tr>");

		sb.append("</table></center>");
		sb.append("<br>");

		// Liste des items actuels
		final List<MerchantSpecialItem> items = guild.getSpecialItems();
		if (!items.isEmpty())
		{
			sb.append("<font color=\"B09878\">Articles en vente :</font><br>");
			sb.append("<table width=280>");
			sb.append("<tr><td><font color=\"B09878\">Item ID</font></td><td><font color=\"B09878\">Prix</font></td><td><font color=\"B09878\">Stock</font></td><td></td></tr>");
			for (MerchantSpecialItem si : items)
			{
				sb.append("<tr>");
				sb.append("<td>").append(si.getItemId()).append("</td>");
				sb.append("<td>").append(formatAdena(si.getPrice())).append("</td>");
				sb.append("<td>").append(si.isUnlimited() ? "Illimité" : String.valueOf(si.getCount())).append("</td>");
				sb.append("<td><a action=\"bypass -h Quest CouncilClerkAI remove_special_item ").append(si.getItemId()).append("\">[Retirer]</a></td>");
				sb.append("</tr>");
			}
			sb.append("</table>");
			sb.append("<br>");
		}

		// Formulaire ajout item
		sb.append("<font color=\"B09878\">Ajouter un article :</font><br>");
		sb.append("<table width=270>");
		sb.append("<tr><td>Item ID :</td><td><edit var=\"sitem_id\" width=80></edit></td></tr>");
		sb.append("<tr><td>Prix :</td><td><edit var=\"sitem_price\" width=80></edit></td></tr>");
		sb.append("<tr><td>Stock (-1=∞) :</td><td><edit var=\"sitem_count\" width=80>-1</edit></td></tr>");
		sb.append("</table>");
		sb.append("<center><button value=\"Ajouter\" action=\"bypass -h Quest CouncilClerkAI add_special_item $sitem_id $sitem_price $sitem_count\" width=120 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></center>");
		sb.append("<br>");

		sb.append("<center><button value=\"Retour\" action=\"bypass -h Quest CouncilClerkAI my_guild\" width=120 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></center>");
		sb.append("</body></html>");

		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	// =========================================================================
	// Actions
	// =========================================================================

	private void handleCreateGuild(Npc npc, Player player, String name)
	{
		if ((name == null) || name.isEmpty())
		{
			player.sendMessage("[Guilde] Nom invalide.");
			showCreateGuildForm(npc, player);
			return;
		}

		if (name.length() < 2 || name.length() > 32)
		{
			player.sendMessage("[Guilde] Le nom doit contenir entre 2 et 32 caractères.");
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
		if (guild == null)
		{
			return;
		}

		if (targetObjId < 0)
		{
			return;
		}

		MerchantGuildManager.getInstance().promoteMember(guild.getId(), targetObjId);
		final String name = getCharName(targetObjId);
		player.sendMessage("[Guilde] " + name + " a été promu.");
		showMembersPage(npc, player);
	}

	private void handleDemote(Npc npc, Player player, int targetObjId)
	{
		final MerchantGuild guild = getGuildWithConsulCheck(player);
		if (guild == null)
		{
			return;
		}

		if (targetObjId < 0)
		{
			return;
		}

		MerchantGuildManager.getInstance().demoteMember(guild.getId(), targetObjId);
		final String name = getCharName(targetObjId);
		player.sendMessage("[Guilde] " + name + " a été rétrogradé.");
		showMembersPage(npc, player);
	}

	private void handleKick(Npc npc, Player player, int targetObjId)
	{
		final MerchantGuild guild = getGuildWithConsulCheck(player);
		if (guild == null)
		{
			return;
		}

		if (targetObjId < 0)
		{
			return;
		}

		// Empêche l'auto-expulsion du consul
		if (targetObjId == player.getObjectId())
		{
			player.sendMessage("[Guilde] Vous ne pouvez pas vous expulser vous-même.");
			showMembersPage(npc, player);
			return;
		}

		MerchantGuildManager.getInstance().kickMember(guild.getId(), targetObjId);
		final String name = getCharName(targetObjId);
		player.sendMessage("[Guilde] " + name + " a été expulsé de la guilde.");

		// Notifie le joueur expulsé s'il est en ligne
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

		// Cherche le joueur en ligne d'abord
		Player target = World.getInstance().getPlayer(targetName);
		int targetObjId = -1;

		if (target != null)
		{
			targetObjId = target.getObjectId();
		}
		else
		{
			// Cherche hors ligne via CharInfoTable
			targetObjId = CharInfoTable.getInstance().getIdByName(targetName);
		}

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
		player.sendMessage("[Guilde] Invitation envoyée à " + targetName + ".");

		if (target != null)
		{
			target.sendMessage("[Guilde] Vous avez été invité à rejoindre la guilde '" + guild.getName() + "'. Parlez au Greffier du Conseil pour accepter.");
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
			player.sendMessage("[Guilde] Fonds insuffisants dans le trésor (besoin : " + formatAdena(totalNeeded) + " Adenas).");
			showTreasuryPage(npc, player);
			return;
		}

		MerchantGuildManager.getInstance().saveGuild(guild);

		// Distribue à chaque membre en ligne
		int distributed = 0;
		for (MerchantGuildMember m : guild.getMembers())
		{
			final Player memberPlayer = World.getInstance().getPlayer(m.getPlayerObjId());
			if (memberPlayer != null)
			{
				memberPlayer.addAdena(ItemProcessType.REWARD, amount, null, true);
				memberPlayer.sendMessage("[Guilde] Vous avez reçu " + formatAdena(amount) + " Adenas du trésor de la guilde.");
				distributed++;
			}
		}

		player.sendMessage("[Guilde] Distribution effectuée pour " + distributed + " membre(s) en ligne.");
		showTreasuryPage(npc, player);
	}

	private void handleBid(Npc npc, Player player, String shopKey, long bidAmount)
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
		else
		{
			player.sendMessage("[Guilde] Aucune invitation à refuser.");
		}

		showMainPage(npc, player);
	}

	private void handleSpawnSpecial(Npc npc, Player player, int x, int y, int z)
	{
		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		if (guild == null)
		{
			showMainPage(npc, player);
			return;
		}

		if (!guild.canSpawnSpecialMerchant())
		{
			player.sendMessage("[Guilde] Niveau 4 requis pour invoquer le Marchand Spécial.");
			showMyGuildPage(npc, player);
			return;
		}

		MerchantGuildManager.getInstance().spawnSpecialMerchant(guild.getId(), x, y, z, player.getHeading());
		player.sendMessage("[Guilde] Marchand Spécial invoqué à votre position.");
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
		player.sendMessage("[Guilde] Marchand Spécial retiré.");
		showSpecialMerchantPage(npc, player);
	}

	private void handleAddSpecialItem(Npc npc, Player player, int itemId, long price, int count)
	{
		final MerchantGuild guild = getGuildWithConsulCheck(player);
		if (guild == null)
		{
			return;
		}

		if (itemId < 0)
		{
			player.sendMessage("[Guilde] ID d'item invalide.");
			showSpecialMerchantPage(npc, player);
			return;
		}

		if (price < 1)
		{
			player.sendMessage("[Guilde] Prix invalide (minimum 1 Adena).");
			showSpecialMerchantPage(npc, player);
			return;
		}

		MerchantGuildManager.getInstance().addSpecialItem(guild.getId(), itemId, price, count);
		player.sendMessage("[Guilde] Article (ID " + itemId + ") ajouté à la liste du Marchand Spécial.");
		showSpecialMerchantPage(npc, player);
	}

	private void handleRemoveSpecialItem(Npc npc, Player player, int itemId)
	{
		final MerchantGuild guild = getGuildWithConsulCheck(player);
		if (guild == null)
		{
			return;
		}

		if (itemId < 0)
		{
			showSpecialMerchantPage(npc, player);
			return;
		}

		MerchantGuildManager.getInstance().removeSpecialItem(guild.getId(), itemId);
		player.sendMessage("[Guilde] Article (ID " + itemId + ") retiré.");
		showSpecialMerchantPage(npc, player);
	}

	// =========================================================================
	// Helpers
	// =========================================================================

	/**
	 * Récupère la guilde du joueur et vérifie qu'il est Consul.
	 * Affiche un message et retourne null si ce n'est pas le cas.
	 */
	private MerchantGuild getGuildWithConsulCheck(Player player)
	{
		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		if (guild == null)
		{
			player.sendMessage("[Guilde] Vous n'êtes dans aucune guilde marchande.");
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

	/**
	 * Retourne le nom d'un personnage par son objectId.
	 * Cherche d'abord en ligne, sinon dans la table de noms.
	 */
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

	private static String sanitize(String text)
	{
		if (text == null)
		{
			return "";
		}

		return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	private static String formatAdena(long amount)
	{
		return NumberFormat.getInstance(Locale.FRENCH).format(amount);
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
