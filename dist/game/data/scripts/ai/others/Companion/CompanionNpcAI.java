package ai.others.Companion;

import java.util.Map;

import org.l2jmobius.gameserver.managers.CompanionManager;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.companions.CompanionHolder;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;

import ai.AbstractNpcAI;

/**
 * IA du NPC compagnon personnel. Gère l'interface HTML : background, tenue (corps + arme), renommage. NPC ID : 90201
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
	 */
	private static final int[][] BODY_OUTFITS =
	{
		{
			0,
			0,
			0,
			0,
			0
		},
		{
			51103,
			51106,
			51112,
			51109,
			0
		},
		{
			51004,
			51007,
			51013,
			51010,
			0
		},
		{
			358,
			2380,
			5734,
			5718,
			2416
		},
		{
			45577,
			45580,
			45585,
			45583,
			0
		},
		{
			32800,
			0,
			0,
			0,
			0
		},
		{
			32001,
			0,
			0,
			0,
			0
		},
		{
			32004,
			0,
			0,
			0,
			0
		},
		{
			32052,
			0,
			0,
			0,
			0
		},
		{
			32070,
			0,
			0,
			0,
			0
		},
		{
			32082,
			0,
			0,
			0,
			0
		},
		{
			32084,
			0,
			0,
			0,
			0
		},
		{
			32073,
			0,
			0,
			0,
			0
		},
		{
			32094,
			0,
			0,
			0,
			0
		},
	};
	
	private static final String[] BODY_NAMES =
	{
		"Sous vêtement",
		"Voyageur",
		"Faunus - Light",
		"Blue Wolf - Heavy",
		"Elegia - Robe",
		"Costume Prince",
		"Costume Noël",
		"Costume Serviteur",
		"Costume Mercenaire",
		"Costume Barbare",
		"Costume Akamanah",
		"Costume Zariche",
		"Costume Royal",
		"Costume Pirate",
	};
	
	/**
	 * Armes : {rhand, lhand}
	 */
	private static final int[][] WEAPONS =
	{
		{
			0,
			0
		},
		{
			51296,
			0
		},
		{
			45506,
			0
		},
		{
			45510,
			0
		},
		{
			51300,
			0
		},
		{
			51303,
			0
		},
		{
			51295,
			0
		},
		{
			51294,
			0
		},
		{
			51302,
			45408
		},
	};
	
	private static final String[] WEAPON_NAMES =
	{
		"Sans arme",
		"Épée longue",
		"Dague",
		"Lance",
		"Arc",
		"Bâton magique",
		"Double épées",
		"Double dagues",
		"Epée + Bouclier",
	};
	
	/**
	 * Accessoires cheveux : {itemId, sexRequired} — sexRequired : -1=tous, 0=homme, 1=femme
	 */
	private static final int[][] HAIR_ACCESSORIES =
	{
		{
			0,
			-1
		}, // Aucun
		{
			6845,
			-1
		}, // Cache-oeil de Pirate
		{
			6846,
			-1
		}, // Monocle
		{
			32107,
			-1
		}, // Bandana Pirata
		{
			32101,
			-1
		}, // Chapeau de Barbe Noire
		{
			32071,
			-1
		}, // Heaume Barbare
		{
			32083,
			-1
		}, // Heaume Akamanah
		{
			32085,
			-1
		}, // Heaume Zariche
		{
			6844,
			1
		}, // Épingle à cheveux (femme uniquement)
	};
	
	private static final String[] HAIR_NAMES =
	{
		"Aucun",
		"Cache-oeil de Pirate",
		"Monocle",
		"Bandana Pirata",
		"Chapeau de Barbe Noire",
		"Heaume Barbare",
		"Heaume Akamanah",
		"Heaume Zariche",
		"Épingle à cheveux ♀",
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
		else if (event.equals("accessories"))
		{
			if (isOwner(npc, player))
			{
				showAccessoriesPage(npc, player);
			}
			else
			{
				player.sendMessage("Seul le propriétaire peut changer les accessoires.");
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
		else if (event.startsWith("wearaccessory_"))
		{
			if (isOwner(npc, player))
			{
				handleWearAccessory(npc, player, safeParseInt(event.substring(14), -1));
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
	// HTML
	// =========================================================================
	
	private void showMainPage(Npc npc, Player player)
	{
		final int ownerObjId = getOwnerObjId(npc);
		final CompanionHolder holder = ownerObjId > 0 ? CompanionManager.getInstance().getHolder(ownerObjId) : null;
		final boolean isOwner = isOwner(npc, player);
		
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();
		
		sb.append("<html><title>").append(npc.getName()).append("</title><body>");
		
		sb.append("<center>");
		sb.append("<img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		
		sb.append("<table>");
		sb.append("<tr>");
		sb.append("<td align=center>");
		sb.append("<font color=\"LEVEL\" >").append(npc.getName()).append("</font>");
		sb.append("</td>");
		sb.append("</tr>");
		sb.append("</table>");
		
		sb.append("<img src=\"L2UI.SquareGray\" width=260 height=1>");
		sb.append("</center>");
		
		sb.append("<br>");
		
		if ((holder != null) && !holder.getBackground().isEmpty())
		{
			sb.append("<table width=270 bgcolor=111111>");
			sb.append("<tr>");
			sb.append("<td>");
			sb.append("<font color=\"C5C5C5\">");
			sb.append(sanitize(holder.getBackground()));
			sb.append("</font>");
			sb.append("</td>");
			sb.append("</tr>");
			sb.append("</table>");
		}
		else
		{
			sb.append("<center>");
			sb.append("<font color=\"808080\">");
			sb.append("Aucune histoire rédigée pour le moment.");
			sb.append("</font>");
			sb.append("</center>");
		}
		
		sb.append("<br>");
		
		if (isOwner)
		{
			sb.append("<center>");
			
			sb.append("<table width=240>");
			
			sb.append("<tr>");
			sb.append("<td align=center>");
			sb.append("<button value=\"Histoire\" action=\"bypass -h Quest CompanionNpcAI edit_bg\" width=180 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			sb.append("</td>");
			sb.append("</tr>");
			
			sb.append("<tr>");
			sb.append("<td align=center>");
			sb.append("<button value=\"Tenue & Armement\" action=\"bypass -h Quest CompanionNpcAI outfit\" width=180 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			sb.append("</td>");
			sb.append("</tr>");
			
			sb.append("<tr>");
			sb.append("<td align=center>");
			sb.append("<button value=\"Renommer\" action=\"bypass -h Quest CompanionNpcAI rename\" width=180 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			sb.append("</td>");
			sb.append("</tr>");
			
			sb.append("</table>");
			
			sb.append("</center>");
		}
		
		sb.append("<br>");
		
		sb.append("<center>");
		sb.append("<img src=\"L2UI_CH3.herotower_deco\" width=256 height=32>");
		sb.append("</center>");
		
		sb.append("</body></html>");
		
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
		
		sb.append("<html><title>Histoire</title><body>");
		
		sb.append("<center>");
		sb.append("<img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Histoire du compagnon</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=260 height=1>");
		sb.append("</center>");
		
		sb.append("<br>");
		
		sb.append("<font color=\"B09878\">");
		sb.append("Rédigez l'histoire de votre compagnon.");
		sb.append("</font>");
		
		sb.append("<br><br>");
		
		sb.append("<center>");
		sb.append("<multiedit var=\"bg_text\" width=260 height=90>");
		sb.append(sanitize(current));
		sb.append("</multiedit>");
		sb.append("</center>");
		
		sb.append("<br>");
		
		sb.append("<center>");
		sb.append("<font color=\"808080\">");
		sb.append("Maximum ").append(MAX_BG_LENGTH).append(" caractères.");
		sb.append("</font>");
		sb.append("</center>");
		
		sb.append("<br><br>");
		
		sb.append("<center>");
		sb.append("<table width=240>");
		
		sb.append("<tr>");
		
		sb.append("<td align=center>");
		sb.append("<button value=\"Sauvegarder\" action=\"bypass -h Quest CompanionNpcAI setbg $bg_text\" width=110 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</td>");
		
		sb.append("<td align=center>");
		sb.append("<button value=\"Retour\" action=\"bypass -h Quest CompanionNpcAI main\" width=110 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</td>");
		
		sb.append("</tr>");
		sb.append("</table>");
		sb.append("</center>");
		
		sb.append("</body></html>");
		
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}
	
	private void showOutfitPage(Npc npc, Player player)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();
		
		sb.append("<html><title>Tenue</title><body>");
		
		sb.append("<center>");
		sb.append("<img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Tenue du compagnon</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=260 height=1>");
		sb.append("</center>");
		
		sb.append("<br>");
		
		sb.append("<center>");
		sb.append("<table width=240>");
		
		for (int i = 0; i < BODY_NAMES.length; i++)
		{
			sb.append("<tr>");
			sb.append("<td align=center>");
			sb.append("<button value=\"");
			sb.append(BODY_NAMES[i]);
			sb.append("\" action=\"bypass -h Quest CompanionNpcAI wearbody_");
			sb.append(i);
			sb.append("\" width=200 height=26 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			sb.append("</td>");
			sb.append("</tr>");
		}
		
		sb.append("</table>");
		sb.append("</center>");
		
		sb.append("<br>");
		
		sb.append("<center>");
		sb.append("<table width=240>");
		
		sb.append("<tr>");
		sb.append("<td align=center>");
		sb.append("<button value=\"Choisir une arme\" action=\"bypass -h Quest CompanionNpcAI weapons\" width=200 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</td>");
		sb.append("</tr>");
		
		sb.append("<tr>");
		sb.append("<td align=center>");
		sb.append("<button value=\"Accessoires\" action=\"bypass -h Quest CompanionNpcAI accessories\" width=200 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</td>");
		sb.append("</tr>");
		
		sb.append("</table>");
		sb.append("</center>");
		
		sb.append("<br><br>");
		
		sb.append("<center>");
		sb.append("<button value=\"Retour\" action=\"bypass -h Quest CompanionNpcAI main\" width=120 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</center>");
		
		sb.append("</body></html>");
		
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}
	
	private void showAccessoriesPage(Npc npc, Player player)
	{
		final int ownerObjId = getOwnerObjId(npc);
		final CompanionHolder holder = CompanionManager.getInstance().getHolder(ownerObjId);
		final int companionSex = (holder != null) ? holder.getSex() : -1;
		
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();
		
		sb.append("<html><title>Accessoires</title><body>");
		
		sb.append("<center>");
		sb.append("<img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Accessoire du compagnon</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=260 height=1>");
		sb.append("</center>");
		
		sb.append("<br>");
		
		sb.append("<center>");
		sb.append("<table width=240>");
		
		for (int i = 0; i < HAIR_NAMES.length; i++)
		{
			final int sexRequired = HAIR_ACCESSORIES[i][1];
			// Masquer les accessoires réservés à un sexe si le compagnon est de l'autre sexe
			if ((sexRequired != -1) && (companionSex != -1) && (sexRequired != companionSex))
			{
				continue;
			}
			
			sb.append("<tr>");
			sb.append("<td align=center>");
			sb.append("<button value=\"");
			sb.append(HAIR_NAMES[i]);
			sb.append("\" action=\"bypass -h Quest CompanionNpcAI wearaccessory_");
			sb.append(i);
			sb.append("\" width=200 height=26 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			sb.append("</td>");
			sb.append("</tr>");
		}
		
		sb.append("</table>");
		sb.append("</center>");
		
		sb.append("<br><br>");
		
		sb.append("<center>");
		sb.append("<button value=\"Retour\" action=\"bypass -h Quest CompanionNpcAI outfit\" width=120 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</center>");
		
		sb.append("</body></html>");
		
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}
	
	private void showWeaponPage(Npc npc, Player player)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();
		
		sb.append("<html><title>Armes</title><body>");
		
		sb.append("<center>");
		sb.append("<img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Armement du compagnon</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=260 height=1>");
		sb.append("</center>");
		
		sb.append("<br>");
		
		sb.append("<center>");
		sb.append("<table width=240>");
		
		for (int i = 0; i < WEAPON_NAMES.length; i++)
		{
			sb.append("<tr>");
			sb.append("<td align=center>");
			sb.append("<button value=\"");
			sb.append(WEAPON_NAMES[i]);
			sb.append("\" action=\"bypass -h Quest CompanionNpcAI wearweapon_");
			sb.append(i);
			sb.append("\" width=200 height=26 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			sb.append("</td>");
			sb.append("</tr>");
		}
		
		sb.append("</table>");
		sb.append("</center>");
		
		sb.append("<br><br>");
		
		sb.append("<center>");
		sb.append("<button value=\"Retour\" action=\"bypass -h Quest CompanionNpcAI outfit\" width=120 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</center>");
		
		sb.append("</body></html>");
		
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}
	
	private void showRenamePage(Npc npc, Player player)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();
		
		sb.append("<html><title>Renommer</title><body>");
		
		sb.append("<center>");
		sb.append("<img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Renommer le compagnon</font><br>");
		sb.append("<img src=\"L2UI.SquareGray\" width=260 height=1>");
		sb.append("</center>");
		
		sb.append("<br>");
		
		sb.append("<font color=\"B09878\">");
		sb.append("Nouveau nom :");
		sb.append("</font>");
		
		sb.append("<br><br>");
		
		sb.append("<center>");
		sb.append("<edit var=\"new_name\" width=180>");
		sb.append(sanitize(npc.getName()));
		sb.append("</edit>");
		sb.append("</center>");
		
		sb.append("<br>");
		
		sb.append("<center>");
		sb.append("<font color=\"808080\">");
		sb.append(MIN_NAME_LENGTH).append(" à ").append(MAX_NAME_LENGTH).append(" caractères.");
		sb.append("</font>");
		sb.append("</center>");
		
		sb.append("<br><br>");
		
		sb.append("<center>");
		sb.append("<table width=240>");
		
		sb.append("<tr>");
		
		sb.append("<td align=center>");
		sb.append("<button value=\"Valider\" action=\"bypass -h Quest CompanionNpcAI doRename $new_name\" width=110 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</td>");
		
		sb.append("<td align=center>");
		sb.append("<button value=\"Retour\" action=\"bypass -h Quest CompanionNpcAI main\" width=110 height=28 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		sb.append("</td>");
		
		sb.append("</tr>");
		sb.append("</table>");
		sb.append("</center>");
		
		sb.append("</body></html>");
		
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}
	
	// =========================================================================
	// Actions
	// =========================================================================
	
	private void handleSetBackground(Npc npc, Player player, String bg)
	{
		if (bg.length() > MAX_BG_LENGTH)
		{
			player.sendMessage("Background trop long.");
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
		if ((idx < 0) || (idx >= BODY_OUTFITS.length))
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
		
		holder.setEquipment(holder.getEquipRHand(), holder.getEquipLHand(), body[0], body[1], body[2], body[3], body[4]);
		
		CompanionManager.getInstance().updateAppearance(ownerObjId, holder);
		
		player.sendMessage("Tenue changée : " + BODY_NAMES[idx]);
		
		showOutfitPage(npc, player);
	}
	
	private void handleWearWeapon(Npc npc, Player player, int idx)
	{
		if ((idx < 0) || (idx >= WEAPONS.length))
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
		
		holder.setEquipment(weapon[0], weapon[1], holder.getEquipChest(), holder.getEquipLegs(), holder.getEquipFeet(), holder.getEquipGloves(), holder.getEquipHead());
		
		CompanionManager.getInstance().updateAppearance(ownerObjId, holder);
		
		player.sendMessage("Arme changée : " + WEAPON_NAMES[idx]);
		
		showWeaponPage(npc, player);
	}
	
	private void handleWearAccessory(Npc npc, Player player, int idx)
	{
		if ((idx < 0) || (idx >= HAIR_ACCESSORIES.length))
		{
			return;
		}
		
		final int ownerObjId = getOwnerObjId(npc);
		final CompanionHolder holder = CompanionManager.getInstance().getHolder(ownerObjId);
		
		if (holder == null)
		{
			return;
		}
		
		// Vérifier la contrainte de sexe (double sécurité côté serveur)
		final int sexRequired = HAIR_ACCESSORIES[idx][1];
		if ((sexRequired != -1) && (holder.getSex() != sexRequired))
		{
			player.sendMessage("Cet accessoire n'est pas disponible pour ce compagnon.");
			showAccessoriesPage(npc, player);
			return;
		}
		
		holder.setEquipHair(HAIR_ACCESSORIES[idx][0]);
		
		CompanionManager.getInstance().updateAppearance(ownerObjId, holder);
		
		player.sendMessage("Accessoire changé : " + HAIR_NAMES[idx]);
		
		showAccessoriesPage(npc, player);
	}
	
	private void handleRename(Npc npc, Player player, String newName)
	{
		if ((newName.length() < MIN_NAME_LENGTH) || (newName.length() > MAX_NAME_LENGTH))
		{
			player.sendMessage("Nom invalide.");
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
