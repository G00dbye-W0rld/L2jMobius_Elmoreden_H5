package ai.others.Companion;

import java.util.Map;

import org.l2jmobius.gameserver.managers.CompanionManager;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.companions.CompanionHolder;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;

import ai.AbstractNpcAI;

public class CompanionNpcAI extends AbstractNpcAI
{
	public static final int COMPANION_NPC_ID = CompanionManager.COMPANION_NPC_ID;
	
	private static final int MAX_BG_LENGTH = 300;
	private static final int MAX_NAME_LENGTH = 20;
	private static final int MIN_NAME_LENGTH = 2;
	
	// Tenues
	private static final int[][] OUTFITS =
	{
		{
			0,
			0,
			0,
			0,
			0,
			0,
			0
		},
		{
			53,
			0,
			354,
			381,
			0,
			0,
			2413
		},
		{
			131,
			0,
			358,
			2380,
			5734,
			5718,
			2416
		},
		{
			2373,
			0,
			2398,
			2403,
			5736,
			5720,
			2416
		},
		{
			0,
			0,
			3422,
			3429,
			3436,
			3443,
			0
		},
	};
	
	private static final String[] OUTFIT_NAMES =
	{
		"Sans tenue",
		"Voyageur",
		"Garde",
		"Mage",
		"Noble"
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
		switch (event)
		{
			case "main":
				showMainPage(npc, player);
				break;
			
			case "edit_bg":
				if (isOwner(npc, player))
				{
					showBackgroundEdit(npc, player);
				}
				else
				{
					player.sendMessage("Seul le propriétaire peut modifier.");
				}
				break;
			
			case "outfit":
				if (isOwner(npc, player))
				{
					showOutfitPage(npc, player);
				}
				break;
			
			case "rename":
				if (isOwner(npc, player))
				{
					showRenamePage(npc, player);
				}
				break;
			
			default:
				if (event.startsWith("setbg "))
				{
					handleSetBackground(npc, player, event.substring(6));
				}
				else if (event.startsWith("wearoutfit_"))
				{
					handleWearOutfit(npc, player, safeParseInt(event.substring(11), -1));
				}
				else if (event.startsWith("doRename "))
				{
					handleRename(npc, player, event.substring(9));
				}
		}
		return null;
	}
	
	// =========================================================
	// MAIN PAGE
	// =========================================================
	private void showMainPage(Npc npc, Player player)
	{
		final int ownerId = getOwnerObjId(npc);
		final CompanionHolder holder = CompanionManager.getInstance().getHolder(ownerId);
		final boolean isOwner = isOwner(npc, player);
		
		StringBuilder sb = new StringBuilder();
		
		sb.append("<html><body><center>");
		sb.append("<img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">" + npc.getName() + "</font><br1>");
		sb.append("<font color=\"999999\">Compagnon lié</font><br>");
		sb.append("<img src=\"L2UI.SquareWhite\" width=260 height=1><br><br>");
		
		if ((holder != null) && !holder.getBackground().isEmpty())
		{
			sb.append("<font color=\"C5C5C5\">" + sanitize(holder.getBackground()) + "</font><br><br>");
		}
		else
		{
			sb.append("<font color=\"808080\">Aucune histoire définie.</font><br><br>");
		}
		
		if (isOwner)
		{
			sb.append("<table>");
			
			sb.append(btn("Écrire une histoire", "edit_bg"));
			sb.append(btn("Changer la tenue", "outfit"));
			sb.append(btn("Renommer", "rename"));
			
			sb.append("</table><br>");
		}
		
		sb.append("<font color=\"999999\">════════════════════════</font><br>");
		sb.append("<font color=\"999999\">\"Lié par contrat.\"</font><br><br>");
		
		sb.append("<button value=\"Fermer\" action=\"bypass -h npc_" + npc.getObjectId() + "_Close\" width=90 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		
		sb.append("</center></body></html>");
		
		sendHtml(player, npc, sb);
	}
	
	// =========================================================
	// BACKGROUND
	// =========================================================
	private void showBackgroundEdit(Npc npc, Player player)
	{
		final CompanionHolder holder = CompanionManager.getInstance().getHolder(getOwnerObjId(npc));
		final String current = (holder != null) ? holder.getBackground() : "";
		
		StringBuilder sb = new StringBuilder();
		
		sb.append("<html><body><center>");
		sb.append("<font color=\"LEVEL\">Histoire du compagnon</font><br>");
		sb.append("<img src=\"L2UI.SquareWhite\" width=260 height=1><br><br>");
		
		sb.append("<multiedit var=\"bg_text\" width=260 height=80>");
		sb.append(sanitize(current));
		sb.append("</multiedit><br>");
		
		sb.append("<font color=\"808080\">Max " + MAX_BG_LENGTH + " caractères</font><br><br>");
		
		sb.append("<button value=\"Sauvegarder\" action=\"bypass -h Quest CompanionNpcAI setbg $bg_text\" width=140 height=30 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"><br>");
		sb.append("<button value=\"Retour\" action=\"bypass -h Quest CompanionNpcAI main\" width=140 height=30 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		
		sb.append("</center></body></html>");
		
		sendHtml(player, npc, sb);
	}
	
	// =========================================================
	// OUTFIT
	// =========================================================
	private void showOutfitPage(Npc npc, Player player)
	{
		StringBuilder sb = new StringBuilder();
		
		sb.append("<html><body><center>");
		sb.append("<font color=\"LEVEL\">Tenue du compagnon</font><br>");
		sb.append("<img src=\"L2UI.SquareWhite\" width=260 height=1><br><br>");
		
		for (int i = 0; i < OUTFIT_NAMES.length; i++)
		{
			sb.append(btn(OUTFIT_NAMES[i], "wearoutfit_" + i));
		}
		
		sb.append("<br><button value=\"Retour\" action=\"bypass -h Quest CompanionNpcAI main\" width=120 height=30 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		
		sb.append("</center></body></html>");
		
		sendHtml(player, npc, sb);
	}
	
	// =========================================================
	// RENAME
	// =========================================================
	private void showRenamePage(Npc npc, Player player)
	{
		StringBuilder sb = new StringBuilder();
		
		sb.append("<html><body><center>");
		sb.append("<font color=\"LEVEL\">Renommer</font><br>");
		sb.append("<img src=\"L2UI.SquareWhite\" width=260 height=1><br><br>");
		
		sb.append("<multiedit var=\"new_name\" width=180 height=20>");
		sb.append(sanitize(npc.getName()));
		sb.append("</multiedit><br>");
		
		sb.append("<font color=\"808080\">" + MIN_NAME_LENGTH + "-" + MAX_NAME_LENGTH + " caractères</font><br><br>");
		
		sb.append("<button value=\"Valider\" action=\"bypass -h Quest CompanionNpcAI doRename $new_name\" width=120 height=30 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"><br>");
		sb.append("<button value=\"Retour\" action=\"bypass -h Quest CompanionNpcAI main\" width=120 height=30 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		
		sb.append("</center></body></html>");
		
		sendHtml(player, npc, sb);
	}
	
	// =========================================================
	// HANDLERS
	// =========================================================
	private void handleSetBackground(Npc npc, Player player, String bg)
	{
		if (bg.length() > MAX_BG_LENGTH)
		{
			player.sendMessage("Trop long.");
			return;
		}
		
		final CompanionHolder holder = CompanionManager.getInstance().getHolder(getOwnerObjId(npc));
		holder.setBackground(bg);
		holder.saveToDb();
		
		showMainPage(npc, player);
	}
	
	private void handleWearOutfit(Npc npc, Player player, int idx)
	{
		if ((idx < 0) || (idx >= OUTFITS.length))
		{
			return;
		}
		
		final CompanionHolder holder = CompanionManager.getInstance().getHolder(getOwnerObjId(npc));
		
		int[] o = OUTFITS[idx];
		holder.setEquipment(o[0], o[1], o[2], o[3], o[4], o[5], o[6]);
		CompanionManager.getInstance().updateAppearance(getOwnerObjId(npc), holder);
		
		showMainPage(npc, player);
	}
	
	private void handleRename(Npc npc, Player player, String name)
	{
		if ((name.length() < MIN_NAME_LENGTH) || (name.length() > MAX_NAME_LENGTH))
		{
			return;
		}
		
		final CompanionHolder holder = CompanionManager.getInstance().getHolder(getOwnerObjId(npc));
		
		holder.setCompanionName(name);
		holder.saveToDb();
		
		npc.setName(name);
		
		showMainPage(npc, player);
	}
	
	// =========================================================
	// UTILS
	// =========================================================
	private void sendHtml(Player player, Npc npc, StringBuilder sb)
	{
		NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}
	
	private String btn(String name, String action)
	{
		return "<tr><td><button value=\"" + name + "\" action=\"bypass -h Quest CompanionNpcAI " + action + "\" width=180 height=30 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td></tr>";
	}
	
	private int getOwnerObjId(Npc npc)
	{
		for (Map.Entry<Integer, Npc> e : CompanionManager.getInstance().getActiveCompanionsMap().entrySet())
		{
			if (e.getValue().getObjectId() == npc.getObjectId())
			{
				return e.getKey();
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