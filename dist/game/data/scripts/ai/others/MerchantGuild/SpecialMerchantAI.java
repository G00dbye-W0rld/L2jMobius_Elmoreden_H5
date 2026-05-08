package ai.others.MerchantGuild;

import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;

import org.l2jmobius.gameserver.managers.MerchantGuildManager;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.merchantguild.MerchantGuild;
import org.l2jmobius.gameserver.model.merchantguild.MerchantSpecialItem;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;

import ai.AbstractNpcAI;

/**
 * IA du Marchand Spécial de guilde marchande.
 * Affiche et vend les items configurés par la guilde propriétaire.
 * La guilde associée est retrouvée via {@code npc.getScriptValue()} (= guildId).
 * NPC ID : 90211
 * @author Elmoreden II Staff
 */
public class SpecialMerchantAI extends AbstractNpcAI
{
	public static final int SPECIAL_MERCHANT_NPC_ID = MerchantGuildManager.SPECIAL_MERCHANT_TEMPLATE_ID;

	private SpecialMerchantAI()
	{
		addStartNpc(SPECIAL_MERCHANT_NPC_ID);
		addTalkId(SPECIAL_MERCHANT_NPC_ID);
		addFirstTalkId(SPECIAL_MERCHANT_NPC_ID);
	}

	@Override
	public String onFirstTalk(Npc npc, Player player)
	{
		showShopPage(npc, player);
		return null;
	}

	@Override
	public String onTalk(Npc npc, Player player)
	{
		showShopPage(npc, player);
		return null;
	}

	@Override
	public String onEvent(String event, Npc npc, Player player)
	{
		if (event.startsWith("buy_"))
		{
			// format : "buy_<itemId>_<count>"
			final String[] parts = event.substring(4).split("_", 2);
			if (parts.length == 2)
			{
				final int itemId = safeParseInt(parts[0], -1);
				final int count = safeParseInt(parts[1], 1);
				handleBuy(npc, player, itemId, count);
			}
		}

		return null;
	}

	// =========================================================================
	// Pages HTML
	// =========================================================================

	private void showShopPage(Npc npc, Player player)
	{
		final int guildId = npc.getScriptValue();
		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildById(guildId);

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		final String guildName = (guild != null) ? guild.getName() : "Guilde inconnue";

		sb.append("<html><title>").append(sanitize(guildName)).append("</title><body>");
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32></center>");
		sb.append("<br>");
		sb.append("<center><font color=\"B09878\">Marchand de ").append(sanitize(guildName)).append("</font></center>");
		sb.append("<br>");

		if (guild == null)
		{
			sb.append("<center><font color=\"808080\">Ce marchand n'est plus actif.</font></center>");
			sb.append("</body></html>");
			html.setHtml(sb.toString());
			player.sendPacket(html);
			return;
		}

		final List<MerchantSpecialItem> items = guild.getSpecialItems();

		if (items.isEmpty())
		{
			sb.append("<center><font color=\"808080\">Aucun article disponible pour le moment.</font></center>");
		}
		else
		{
			sb.append("<table width=280>");
			sb.append("<tr>");
			sb.append("<td width=60><font color=\"B09878\">Item ID</font></td>");
			sb.append("<td><font color=\"B09878\">Prix</font></td>");
			sb.append("<td><font color=\"B09878\">Stock</font></td>");
			sb.append("<td></td>");
			sb.append("</tr>");

			for (MerchantSpecialItem si : items)
			{
				final String stockDisplay = si.isUnlimited() ? "∞" : String.valueOf(si.getCount());
				final boolean available = si.isUnlimited() || (si.getCount() > 0);

				sb.append("<tr>");
				sb.append("<td>").append(si.getItemId()).append("</td>");
				sb.append("<td>").append(formatAdena(si.getPrice())).append(" A</td>");
				sb.append("<td>").append(stockDisplay).append("</td>");
				sb.append("<td>");

				if (available)
				{
					sb.append("<a action=\"bypass -h Quest SpecialMerchantAI buy_").append(si.getItemId()).append("_1\">Acheter</a>");
				}
				else
				{
					sb.append("<font color=\"808080\">Épuisé</font>");
				}

				sb.append("</td>");
				sb.append("</tr>");
			}

			sb.append("</table>");
		}

		sb.append("<br>");
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32></center>");
		sb.append("</body></html>");

		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	// =========================================================================
	// Actions
	// =========================================================================

	private void handleBuy(Npc npc, Player player, int itemId, int count)
	{
		if ((itemId < 0) || (count < 1))
		{
			return;
		}

		MerchantGuildManager.getInstance().onSpecialMerchantBuy(npc, player, itemId, count);

		// Rafraîchit la boutique après l'achat
		showShopPage(npc, player);
	}

	// =========================================================================
	// Helpers
	// =========================================================================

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

	public static void main(String[] args)
	{
		new SpecialMerchantAI();
	}
}
