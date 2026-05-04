package ai.others.Companion;

import java.util.Map;

import org.l2jmobius.gameserver.managers.CompanionManager;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.companions.CompanionHolder;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;

import ai.AbstractNpcAI;

/**
 * IA du NPC compagnon personnel.
 * Gère l'interface HTML : background, tenue, renommage.
 * NPC ID : 90201
 * @author Elmoreden II Staff
 */
public class CompanionNpcAI extends AbstractNpcAI
{
	public static final int COMPANION_NPC_ID = CompanionManager.COMPANION_NPC_ID;
	private static final int MAX_BG_LENGTH = 300;
	private static final int MAX_NAME_LENGTH = 20;
	private static final int MIN_NAME_LENGTH = 2;

	// Tenues prédéfinies : {rhand, lhand, chest, legs, feet, gloves, head}
	private static final int[][] OUTFITS =
	{
		{ 0, 0, 0, 0, 0, 0, 0 },               // Sans tenue
		{ 53, 0, 354, 381, 0, 0, 2413 },        // Voyageur (Chain + dague)
		{ 131, 0, 358, 2380, 5734, 5718, 2416 }, // Garde (Blue Wolf Heavy + épée)
		{ 2373, 0, 2398, 2403, 5736, 5720, 2416 }, // Mage (Blue Wolf Robe + bâton)
		{ 0, 0, 3422, 3429, 3436, 3443, 0 },    // Noble
	};

	private static final String[] OUTFIT_NAMES =
	{
		"Sans tenue", "Voyageur", "Garde", "Mage", "Noble"
	};

	private CompanionNpcAI()
	{
		addStartNpc(COMPANION_NPC_ID);
		addTalkId(COMPANION_NPC_ID);
		addFirstTalkId(COMPANION_NPC_ID);
	}

	@Override
	public String onFirstTalk(Npc npc, Player player)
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
		else if (event.equals("edit_bg"))
		{
			if (isOwner(npc, player))
			{
				showBackgroundEdit(npc, player);
			}
			else
			{
				player.sendMessage("Seul le propriétaire peut modifier le background.");
			}
		}
		else if (event.startsWith("setbg "))
		{
			if (isOwner(npc, player))
			{
				handleSetBackground(npc, player, event.substring(6).trim());
			}
		}
		else if (event.equals("outfit"))
		{
			if (isOwner(npc, player))
			{
				showOutfitPage(npc, player);
			}
			else
			{
				player.sendMessage("Seul le propriétaire peut changer la tenue.");
			}
		}
		else if (event.startsWith("wearoutfit_"))
		{
			if (isOwner(npc, player))
			{
				handleWearOutfit(npc, player, safeParseInt(event.substring(11), -1));
			}
		}
		else if (event.equals("rename"))
		{
			if (isOwner(npc, player))
			{
				showRenamePage(npc, player);
			}
			else
			{
				player.sendMessage("Seul le propriétaire peut renommer ce compagnon.");
			}
		}
		else if (event.startsWith("doRename "))
		{
			if (isOwner(npc, player))
			{
				handleRename(npc, player, event.substring(9).trim());
			}
		}

		return null;
	}

	// =========================================================================
	// Pages HTML
	// =========================================================================

	private void showMainPage(Npc npc, Player player)
	{
		final int ownerObjId = getOwnerObjId(npc);
		final CompanionHolder holder = ownerObjId > 0 ? CompanionManager.getInstance().getHolder(ownerObjId) : null;
		final boolean isOwner = isOwner(npc, player);

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>").append(npc.getName()).append("</title><body>");
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">").append(npc.getName()).append("</font><br>");
		sb.append("<img src=\"L2UI.SquareWhite\" width=260 height=1></center><br>");

		if (holder != null && !holder.getBackground().isEmpty())
		{
			sb.append("<font color=\"C5C5C5\">").append(sanitize(holder.getBackground())).append("</font><br><br>");
		}
		else
		{
			sb.append("<center><font color=\"808080\">Aucune histoire rédigée pour le moment.</font></center><br><br>");
		}

		sb.append("<center>");
		if (isOwner)
		{
			sb.append("<table width=260 border=0><tr>");
			sb.append("<td><button value=\"Background\" action=\"bypass -h Quest CompanionNpcAI edit_bg\" width=80 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>");
			sb.append("<td><button value=\"Tenue\" action=\"bypass -h Quest CompanionNpcAI outfit\" width=80 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>");
			sb.append("<td><button value=\"Renommer\" action=\"bypass -h Quest CompanionNpcAI rename\" width=80 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>");
			sb.append("</tr></table><br>");
		}
		sb.append("<button value=\"Fermer\" action=\"bypass -h npc_").append(npc.getObjectId()).append("_Close\" width=90 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\">");
		sb.append("</center></body></html>");

		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	private void showBackgroundEdit(Npc npc, Player player)
	{
		final int ownerObjId = getOwnerObjId(npc);
		final CompanionHolder holder = CompanionManager.getInstance().getHolder(ownerObjId);
		final String current = (holder != null) ? holder.getBackground() : "";

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>Background</title><body>");
		sb.append("<center><font color=\"LEVEL\">Histoire du compagnon</font><br>");
		sb.append("<img src=\"L2UI.SquareWhite\" width=260 height=1></center><br>");
		sb.append("<font color=\"B09878\">Récit (max ").append(MAX_BG_LENGTH).append(" car.) :</font><br>");
		sb.append("<multiedit var=\"bg_text\" width=260 height=80>").append(sanitize(current)).append("</multiedit><br>");
		sb.append("<font size=\"10\" color=\"808080\">Visible par tous les joueurs qui cliquent sur l'esclave.</font><br><br>");
		sb.append("<center><table width=240 border=0><tr>");
		sb.append("<td><button value=\"Sauvegarder\" action=\"bypass -h Quest CompanionNpcAI setbg $bg_text\" width=110 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>");
		sb.append("<td><button value=\"Annuler\" action=\"bypass -h Quest CompanionNpcAI main\" width=90 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>");
		sb.append("</tr></table></center></body></html>");

		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	private void showOutfitPage(Npc npc, Player player)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>Tenue</title><body>");
		sb.append("<center><font color=\"LEVEL\">Choisir une tenue</font><br>");
		sb.append("<img src=\"L2UI.SquareWhite\" width=260 height=1></center><br>");

		for (int i = 0; i < OUTFIT_NAMES.length; i++)
		{
			sb.append("<center><button value=\"").append(OUTFIT_NAMES[i]).append("\" action=\"bypass -h Quest CompanionNpcAI wearoutfit_").append(i).append("\" width=180 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></center><br1>");
		}

		sb.append("<br><center><button value=\"Retour\" action=\"bypass -h Quest CompanionNpcAI main\" width=90 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></center>");
		sb.append("</body></html>");

		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	private void showRenamePage(Npc npc, Player player)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>Renommer</title><body>");
		sb.append("<center><font color=\"LEVEL\">Renommer le compagnon</font><br>");
		sb.append("<img src=\"L2UI.SquareWhite\" width=260 height=1></center><br>");
		sb.append("<font color=\"B09878\">Nouveau nom (").append(MIN_NAME_LENGTH).append("-").append(MAX_NAME_LENGTH).append(" car., lettres et espaces) :</font><br>");
		sb.append("<multiedit var=\"new_name\" width=180 height=20>").append(sanitize(npc.getName())).append("</multiedit><br><br>");
		sb.append("<center><table width=240 border=0><tr>");
		sb.append("<td><button value=\"Valider\" action=\"bypass -h Quest CompanionNpcAI doRename $new_name\" width=100 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>");
		sb.append("<td><button value=\"Annuler\" action=\"bypass -h Quest CompanionNpcAI main\" width=90 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>");
		sb.append("</tr></table></center></body></html>");

		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	// =========================================================================
	// Handlers d'action
	// =========================================================================

	private void handleSetBackground(Npc npc, Player player, String bg)
	{
		if (bg.length() > MAX_BG_LENGTH)
		{
			player.sendMessage("Background trop long. Maximum " + MAX_BG_LENGTH + " caractères.");
			showBackgroundEdit(npc, player);
			return;
		}

		final int ownerObjId = getOwnerObjId(npc);
		final CompanionHolder holder = CompanionManager.getInstance().getHolder(ownerObjId);
		if (holder == null)
		{
			return;
		}

		holder.setBackground(bg);
		holder.saveToDb();
		CompanionManager.getInstance().refreshLLMProfile(ownerObjId);
		player.sendMessage("Background mis à jour.");
		showMainPage(npc, player);
	}

	private void handleWearOutfit(Npc npc, Player player, int idx)
	{
		if (idx < 0 || idx >= OUTFITS.length)
		{
			return;
		}

		final int ownerObjId = getOwnerObjId(npc);
		final CompanionHolder holder = CompanionManager.getInstance().getHolder(ownerObjId);
		if (holder == null)
		{
			return;
		}

		final int[] outfit = OUTFITS[idx];
		holder.setEquipment(outfit[0], outfit[1], outfit[2], outfit[3], outfit[4], outfit[5], outfit[6]);
		CompanionManager.getInstance().updateAppearance(ownerObjId, holder);
		player.sendMessage("Tenue changée : " + OUTFIT_NAMES[idx]);
		showMainPage(npc, player);
	}

	private void handleRename(Npc npc, Player player, String newName)
	{
		if (newName.length() < MIN_NAME_LENGTH || newName.length() > MAX_NAME_LENGTH)
		{
			player.sendMessage("Le nom doit contenir entre " + MIN_NAME_LENGTH + " et " + MAX_NAME_LENGTH + " caractères.");
			showRenamePage(npc, player);
			return;
		}

		if (!newName.matches("[a-zA-ZÀ-ÿ ]+"))
		{
			player.sendMessage("Seuls les lettres et espaces sont autorisés.");
			showRenamePage(npc, player);
			return;
		}

		final int ownerObjId = getOwnerObjId(npc);
		final CompanionHolder holder = CompanionManager.getInstance().getHolder(ownerObjId);
		if (holder == null)
		{
			return;
		}

		holder.setCompanionName(newName);
		holder.saveToDb();
		npc.setName(newName);
		CompanionManager.getInstance().refreshLLMProfile(ownerObjId);
		CompanionManager.getInstance().updateAppearance(ownerObjId, holder);
		player.sendMessage("Votre compagnon s'appelle désormais " + newName + ".");
		showMainPage(npc, player);
	}

	// =========================================================================
	// Helpers
	// =========================================================================

	private int getOwnerObjId(Npc npc)
	{
		for (Map.Entry<Integer, Npc> entry : CompanionManager.getInstance().getActiveCompanionsMap().entrySet())
		{
			if (entry.getValue().getObjectId() == npc.getObjectId())
			{
				return entry.getKey();
			}
		}
		return -1;
	}

	private boolean isOwner(Npc npc, Player player)
	{
		return getOwnerObjId(npc) == player.getObjectId();
	}

	private static String sanitize(String text)
	{
		if (text == null)
		{
			return "";
		}
		return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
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
		new CompanionNpcAI();
	}
}
