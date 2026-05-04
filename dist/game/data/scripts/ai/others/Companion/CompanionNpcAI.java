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
 * Gère l'interface HTML : background, tenue (corps + arme), renommage.
 * NPC ID : 90201
 * @author Elmoreden II Staff
 */
public class CompanionNpcAI extends AbstractNpcAI
{
	public static final int COMPANION_NPC_ID = CompanionManager.COMPANION_NPC_ID;
	private static final int MAX_BG_LENGTH = 300;
	private static final int MAX_NAME_LENGTH = 20;
	private static final int MIN_NAME_LENGTH = 2;

	/**
	 * Tenues corps : {chest, legs, feet, gloves, head}
	 * Pour les costumes alldress (IDs 32xxx) : chest = costumeId, rest = 0.
	 * Pour les armures standards : valeurs normales.
	 */
	private static final int[][] BODY_OUTFITS =
	{
		{ 0, 0, 0, 0, 0 },                         // Sans équipement
		{ 354, 381, 0, 0, 0 },                      // Voyageur (cuir léger)
		{ 2375, 2380, 5734, 5718, 0 },              // Garde légère (Blue Wolf Light)
		{ 358, 2380, 5734, 5718, 2416 },            // Garde lourde (Blue Wolf Heavy)
		{ 2398, 2403, 5736, 5720, 0 },              // Mage (Blue Wolf Robe)
		{ 3422, 3429, 3436, 3443, 0 },              // Noble
		{ 32001, 0, 0, 0, 0 },                      // Costume : Mystique
		{ 32010, 0, 0, 0, 0 },                      // Costume : Sombre
		{ 32020, 0, 0, 0, 0 },                      // Costume : Lumière
		{ 32030, 0, 0, 0, 0 },                      // Costume : Combat
		{ 32050, 0, 0, 0, 0 },                      // Costume : Élémentaire
		{ 32070, 0, 0, 0, 0 },                      // Costume : Antique
		{ 32100, 0, 0, 0, 0 },                      // Costume : Royal
		{ 32124, 0, 0, 0, 0 },                      // Costume : Spécial
	};

	private static final String[] BODY_NAMES =
	{
		"Sans équipement",
		"Voyageur",
		"Garde légère",
		"Garde lourde",
		"Mage",
		"Noble",
		"Costume Mystique",
		"Costume Sombre",
		"Costume Lumière",
		"Costume Combat",
		"Costume Élémentaire",
		"Costume Antique",
		"Costume Royal",
		"Costume Spécial",
	};

	/**
	 * Armes : {rhand, lhand}
	 */
	private static final int[][] WEAPONS =
	{
		{ 0, 0 },      // Sans arme
		{ 49, 0 },     // Épée longue
		{ 53, 0 },     // Dague
		{ 131, 0 },    // Lance
		{ 222, 0 },    // Arc court
		{ 2373, 0 },   // Bâton magique
		{ 2369, 0 },   // Épée à deux mains
		{ 57, 57 },    // Double dagues
		{ 0, 2409 },   // Bouclier + poing
	};

	private static final String[] WEAPON_NAMES =
	{
		"Sans arme",
		"Épée longue",
		"Dague",
		"Lance",
		"Arc court",
		"Bâton magique",
		"Épée bâtarde",
		"Double dagues",
		"Bouclier",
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
		else if (event.equals("weapons"))
		{
			if (isOwner(npc, player))
			{
				showWeaponPage(npc, player);
			}
			else
			{
				player.sendMessage("Seul le propriétaire peut changer les armes.");
			}
		}
		else if (event.startsWith("wearbody_"))
		{
			if (isOwner(npc, player))
			{
				handleWearBody(npc, player, safeParseInt(event.substring(9), -1));
			}
		}
		else if (event.startsWith("wearweapon_"))
		{
			if (isOwner(npc, player))
			{
				handleWearWeapon(npc, player, safeParseInt(event.substring(11), -1));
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

		sb.append("<html><title>Tenue — Corps</title><body>");
		sb.append("<center><font color=\"LEVEL\">Choisir une tenue</font><br>");
		sb.append("<img src=\"L2UI.SquareWhite\" width=260 height=1></center><br>");

		// Corps (armures + costumes)
		sb.append("<font color=\"B09878\">Corps :</font><br>");
		for (int i = 0; i < BODY_NAMES.length; i++)
		{
			sb.append("<center><button value=\"").append(BODY_NAMES[i])
				.append("\" action=\"bypass -h Quest CompanionNpcAI wearbody_").append(i)
				.append("\" width=200 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></center><br1>");
		}

		sb.append("<br><font color=\"B09878\">Armes :</font><br>");
		sb.append("<center><button value=\"Choisir une arme\" action=\"bypass -h Quest CompanionNpcAI weapons\" width=200 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></center><br>");

		sb.append("<br><center><button value=\"Retour\" action=\"bypass -h Quest CompanionNpcAI main\" width=90 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></center>");
		sb.append("</body></html>");

		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	private void showWeaponPage(Npc npc, Player player)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>Tenue — Arme</title><body>");
		sb.append("<center><font color=\"LEVEL\">Choisir une arme</font><br>");
		sb.append("<img src=\"L2UI.SquareWhite\" width=260 height=1></center><br>");

		for (int i = 0; i < WEAPON_NAMES.length; i++)
		{
			sb.append("<center><button value=\"").append(WEAPON_NAMES[i])
				.append("\" action=\"bypass -h Quest CompanionNpcAI wearweapon_").append(i)
				.append("\" width=200 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></center><br1>");
		}

		sb.append("<br><center><button value=\"Retour\" action=\"bypass -h Quest CompanionNpcAI outfit\" width=90 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></center>");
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

	private void handleWearBody(Npc npc, Player player, int idx)
	{
		if (idx < 0 || idx >= BODY_OUTFITS.length)
		{
			return;
		}

		final int ownerObjId = getOwnerObjId(npc);
		final CompanionHolder holder = CompanionManager.getInstance().getHolder(ownerObjId);
		if (holder == null)
		{
			return;
		}

		final int[] body = BODY_OUTFITS[idx];
		// Conserver les armes actuelles, changer seulement le corps
		holder.setEquipment(holder.getEquipRHand(), holder.getEquipLHand(), body[0], body[1], body[2], body[3], body[4]);
		CompanionManager.getInstance().updateAppearance(ownerObjId, holder);
		player.sendMessage("Tenue changée : " + BODY_NAMES[idx]);
		showOutfitPage(npc, player);
	}

	private void handleWearWeapon(Npc npc, Player player, int idx)
	{
		if (idx < 0 || idx >= WEAPONS.length)
		{
			return;
		}

		final int ownerObjId = getOwnerObjId(npc);
		final CompanionHolder holder = CompanionManager.getInstance().getHolder(ownerObjId);
		if (holder == null)
		{
			return;
		}

		final int[] weapon = WEAPONS[idx];
		// Conserver le corps actuel, changer seulement les armes
		holder.setEquipment(weapon[0], weapon[1], holder.getEquipChest(), holder.getEquipLegs(), holder.getEquipFeet(), holder.getEquipGloves(), holder.getEquipHead());
		CompanionManager.getInstance().updateAppearance(ownerObjId, holder);
		player.sendMessage("Arme changée : " + WEAPON_NAMES[idx]);
		showWeaponPage(npc, player);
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
