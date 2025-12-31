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
 */
package custom.Transmog;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.l2jmobius.Config;
import org.l2jmobius.commons.database.DatabaseFactory;
import org.l2jmobius.gameserver.cache.HtmCache;
import org.l2jmobius.gameserver.data.xml.ItemData;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.events.Containers;
import org.l2jmobius.gameserver.model.events.EventType;
import org.l2jmobius.gameserver.model.events.holders.actor.player.OnPlayerLogin;
import org.l2jmobius.gameserver.model.events.holders.actor.player.OnPlayerLogout;
import org.l2jmobius.gameserver.model.events.holders.actor.player.inventory.OnPlayerItemAdd;
import org.l2jmobius.gameserver.model.events.listeners.ConsumerEventListener;
import org.l2jmobius.gameserver.model.item.EtcItem;
import org.l2jmobius.gameserver.model.item.ItemTemplate;
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.model.item.instance.Item;
import org.l2jmobius.gameserver.network.SystemMessageId;
import org.l2jmobius.gameserver.network.enums.ChatType;
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;

import ai.AbstractNpcAI;

/**
 * Système de Transmog v2.6.0 - Presets + Toggle Cape + Second NPC
 * @author Mobius
 */
public class Transmog extends AbstractNpcAI
{
	private static final Logger LOGGER = Logger.getLogger(Transmog.class.getName());
	
	// Configuration NPCs
	private static final int NPC_ELANDRA = 900009; // Elandra (ancien NPC)
	private static final int NPC_MALLE = 900010; // Malle (nouveau NPC coffre)
	private static final int ITEMS_PER_PAGE = 8; // 8 items par page (2x4)
	
	// Cache des transmogs : playerObjectId -> bodypart -> Set<itemId>
	private static final Map<Integer, Map<Integer, Set<Integer>>> PLAYER_TRANSMOGS = new ConcurrentHashMap<>();
	
	// Cache des favoris : playerObjectId -> Set<itemId>
	private static final Map<Integer, Set<Integer>> PLAYER_FAVORITES = new ConcurrentHashMap<>();
	
	// Cache des presets : playerObjectId -> presetName -> Map<slot, transmogId>
	private static final Map<Integer, Map<String, Map<String, Integer>>> PLAYER_PRESETS = new ConcurrentHashMap<>();
	
	// Requetes SQL
	private static final String LOAD_SQL = "SELECT itemId FROM character_transmogs WHERE owner=? ORDER BY itemId ASC";
	private static final String SAVE_SQL = "REPLACE INTO character_transmogs (owner,itemId) VALUES (?,?)";
	private static final String LOAD_FAVORITES_SQL = "SELECT itemId FROM character_transmog_favorites WHERE owner=?";
	private static final String SAVE_FAVORITE_SQL = "REPLACE INTO character_transmog_favorites (owner,itemId) VALUES (?,?)";
	private static final String DELETE_FAVORITE_SQL = "DELETE FROM character_transmog_favorites WHERE owner=? AND itemId=?";
	private static final String LOAD_PRESETS_SQL = "SELECT presetName, slot, transmogId FROM character_transmog_presets WHERE owner=?";
	private static final String SAVE_PRESET_SQL = "REPLACE INTO character_transmog_presets (owner, presetName, slot, transmogId) VALUES (?,?,?,?)";
	private static final String DELETE_PRESET_SQL = "DELETE FROM character_transmog_presets WHERE owner=? AND presetName=?";
	
	public Transmog()
	{
		addStartNpc(NPC_ELANDRA, NPC_MALLE);
		addTalkId(NPC_ELANDRA, NPC_MALLE);
		addFirstTalkId(NPC_ELANDRA, NPC_MALLE);
		
		if (Config.ENABLE_TRANSMOG)
		{
			Containers.Players().addListener(new ConsumerEventListener(Containers.Players(), EventType.ON_PLAYER_ITEM_ADD, (OnPlayerItemAdd event) -> onPlayerItemAdd(event), this));
			Containers.Players().addListener(new ConsumerEventListener(Containers.Players(), EventType.ON_PLAYER_LOGIN, (OnPlayerLogin event) -> onPlayerLogin(event), this));
			Containers.Players().addListener(new ConsumerEventListener(Containers.Players(), EventType.ON_PLAYER_LOGOUT, (OnPlayerLogout event) -> onPlayerLogout(event), this));
		}
	}
	
	@Override
	public String onFirstTalk(Npc npc, Player player)
	{
		// NPC Elandra ou Malle, même HTML
		if ((npc.getId() == NPC_ELANDRA) || (npc.getId() == NPC_MALLE))
		{
			return "900009.html";
		}
		return null;
	}
	
	@Override
	public String onEvent(String event, Npc npc, Player player)
	{
		// Menu principal
		if (event.equals("menu"))
		{
			return "900009-01.html";
		}
		
		// Gestion des favoris
		if (event.equals("favorites"))
		{
			return displayFavorites(player, 0);
		}
		
		if (event.startsWith("favorites!"))
		{
			final int page = Integer.parseInt(event.split("!")[1]);
			return displayFavorites(player, page);
		}
		
		// Format: "set!SLOT!PAGE!TRANSMOG_ID" - Appliquer transmog
		if (event.startsWith("set!"))
		{
			final String[] split = event.split("!");
			final String slot = split[1];
			final int page = Integer.parseInt(split[2]);
			final int transmogId = Integer.parseInt(split[3]);
			return handleSetTransmog(slot, page, transmogId, player);
		}
		
		// Format: "rem!SLOT!PAGE" - Retirer transmog
		if (event.startsWith("rem!"))
		{
			final String[] split = event.split("!");
			final String slot = split[1];
			final int page = Integer.parseInt(split[2]);
			return handleRemoveTransmog(slot, page, player);
		}
		
		// Format: "remall" - Dissiper TOUTES les transmogs
		if (event.equals("remall"))
		{
			return handleRemoveAll(player);
		}
		
		// Format: "presets" - Afficher menu presets
		if (event.equals("presets"))
		{
			return displayPresets(player);
		}
		
		// Format: "savepreset!NAME" - Sauvegarder preset
		if (event.startsWith("savepreset!"))
		{
			final String presetName = event.substring(11); // Après "savepreset!"
			return handleSavePreset(presetName, player);
		}
		
		// Format: "loadpreset!NAME" - Charger preset
		if (event.startsWith("loadpreset!"))
		{
			final String presetName = event.substring(11);
			return handleLoadPreset(presetName, player);
		}
		
		// Format: "deletepreset!NAME" - Supprimer preset
		if (event.startsWith("deletepreset!"))
		{
			final String presetName = event.substring(13);
			return handleDeletePreset(presetName, player);
		}
		
		// Format: "fav!SLOT!PAGE!TRANSMOG_ID" - Toggle favori
		if (event.startsWith("fav!"))
		{
			final String[] split = event.split("!");
			final String slot = split[1];
			final int page = Integer.parseInt(split[2]);
			final int transmogId = Integer.parseInt(split[3]);
			return handleToggleFavorite(slot, page, transmogId, player);
		}
		
		// Format: "SLOT!PAGE" - Afficher liste transmogs
		if (event.contains("!"))
		{
			final String[] split = event.split("!");
			final String slot = split[0];
			final int page = Integer.parseInt(split[1]);
			return displayTransmogList(slot, page, player);
		}
		
		// Format: "SLOT" - Afficher liste transmogs (page 1)
		if (isValidSlot(event))
		{
			return displayTransmogList(event, 0, player);
		}
		
		return null;
	}
	
	/**
	 * MÉTHODE CRITIQUE : Applique une transmog (basée sur script Mobius fonctionnel)
	 */
	private String handleSetTransmog(String slot, int page, int transmogId, Player player)
	{
		if (!isValidSlot(slot))
		{
			player.sendMessage("Slot invalide.");
			return "900009-01.html";
		}
		
		final int bodypart = getBodypart(slot);
		
		// Vérifier que le joueur possède cette apparence
		final Map<Integer, Set<Integer>> playerTransmogs = PLAYER_TRANSMOGS.getOrDefault(player.getObjectId(), Collections.emptyMap());
		final Set<Integer> itemIds = playerTransmogs.getOrDefault(bodypart, Collections.emptySet());
		
		if (!itemIds.contains(transmogId))
		{
			player.sendMessage("Tu ne possèdes pas cette apparence.");
			return displayTransmogList(slot, page, player);
		}
		
		// Vérifier le coût
		if (Config.TRANSMOG_APPLY_COST > 0)
		{
			if (player.getAdena() < Config.TRANSMOG_APPLY_COST)
			{
				player.sendPacket(SystemMessageId.YOU_DO_NOT_HAVE_ENOUGH_ADENA);
				return displayTransmogList(slot, page, player);
			}
			player.reduceAdena(ItemProcessType.FEE, Config.TRANSMOG_APPLY_COST, player, true);
		}
		
		final ItemTemplate transmogTemplate = ItemData.getInstance().getTemplate(transmogId);
		boolean applied = false;
		
		// GESTION SPÉCIALE FULL_ARMOR : Applique sur CHEST + LEGS uniquement
		// Les bottes sont EXCLUES pour éviter les conflits de texture/son
		if (bodypart == ItemTemplate.SLOT_FULL_ARMOR)
		{
			// Appliquer sur plastron
			applied |= applyTransmogToSlot(player, ItemTemplate.SLOT_CHEST, transmogId);
			
			// Appliquer sur jambières
			applied |= applyTransmogToSlot(player, ItemTemplate.SLOT_LEGS, transmogId);
			
			// IMPORTANT : Retirer transmog des bottes si présent (évite superposition)
			removeTransmogFromSlot(player, ItemTemplate.SLOT_FEET);
			
			if (applied)
			{
				player.sendMessage("Illusion appliquée : " + (transmogTemplate != null ? transmogTemplate.getName() : "Item #" + transmogId) + " (plastron + jambières)");
			}
		}
		// GESTION SPÉCIALE ALLDRESS : Applique sur CHEST + LEGS + GLOVES uniquement
		// Les bottes sont EXCLUES pour éviter le bug du son des bottes
		else if (bodypart == ItemTemplate.SLOT_ALLDRESS)
		{
			// Appliquer sur plastron
			applied |= applyTransmogToSlot(player, ItemTemplate.SLOT_CHEST, transmogId);
			
			// Appliquer sur jambières
			applied |= applyTransmogToSlot(player, ItemTemplate.SLOT_LEGS, transmogId);
			
			// Appliquer sur gants
			applied |= applyTransmogToSlot(player, ItemTemplate.SLOT_GLOVES, transmogId);
			
			// IMPORTANT : Retirer transmog des bottes si présent (évite le bug du son)
			removeTransmogFromSlot(player, ItemTemplate.SLOT_FEET);
			
			if (applied)
			{
				player.sendMessage("Illusion appliquée : " + (transmogTemplate != null ? transmogTemplate.getName() : "Item #" + transmogId) + " (plastron + jambières + gants, bottes exclues)");
			}
		}
		// SLOT NORMAL (incluant FEET si sélectionné individuellement)
		else
		{
			final Item item = player.getInventory().unEquipItemInBodySlot(bodypart);
			if (item == null)
			{
				player.sendMessage("Aucun item équipé dans ce slot.");
				return displayTransmogList(slot, page, player);
			}
			
			// APPLIQUER LA TRANSMOG
			item.setTransmogId(transmogId);
			
			// RÉÉQUIPER (crucial pour le refresh visuel)
			player.getInventory().equipItem(item);
			player.broadcastUserInfo();
			
			applied = true;
			player.sendMessage("Illusion appliquée : " + (transmogTemplate != null ? transmogTemplate.getName() : "Item #" + transmogId));
		}
		
		if (!applied)
		{
			player.sendMessage("Tu ne portes rien aux emplacements concernés.");
		}
		
		return displayTransmogList(slot, page, player);
	}
	
	/**
	 * Applique une transmog sur un slot spécifique (pour ALLDRESS/FULL_ARMOR)
	 */
	private boolean applyTransmogToSlot(Player player, int bodypart, int transmogId)
	{
		final Item item = player.getInventory().unEquipItemInBodySlot(bodypart);
		if (item != null)
		{
			item.setTransmogId(transmogId);
			player.getInventory().equipItem(item);
			player.broadcastUserInfo();
			return true;
		}
		return false;
	}
	
	/**
	 * Retire la transmog d'un slot spécifique (pour cleanup ALLDRESS/FULL_ARMOR)
	 */
	private void removeTransmogFromSlot(Player player, int bodypart)
	{
		final Item item = player.getInventory().unEquipItemInBodySlot(bodypart);
		if ((item != null) && (item.getTransmogId() > 0))
		{
			item.removeTransmog();
			player.getInventory().equipItem(item);
			player.broadcastUserInfo();
		}
		else if (item != null)
		{
			// Rééquiper même si pas de transmog (rollback)
			player.getInventory().equipItem(item);
		}
	}
	
	/**
	 * Retire une transmog
	 */
	private String handleRemoveTransmog(String slot, int page, Player player)
	{
		if (!isValidSlot(slot))
		{
			return "900009-01.html";
		}
		
		final int bodypart = getBodypart(slot);
		
		// DÉSÉQUIPER l'item
		final Item item = player.getInventory().unEquipItemInBodySlot(bodypart);
		if (item == null)
		{
			player.sendMessage("Aucun item équipé dans ce slot.");
			return displayTransmogList(slot, page, player);
		}
		
		final int transmogId = item.getTransmogId();
		if (transmogId <= 0)
		{
			player.getInventory().equipItem(item);
			player.sendMessage("Aucune illusion active sur cet item.");
			return displayTransmogList(slot, page, player);
		}
		
		// Vérifier le coût
		if (Config.TRANSMOG_REMOVE_COST > 0)
		{
			if (player.getAdena() < Config.TRANSMOG_REMOVE_COST)
			{
				player.getInventory().equipItem(item);
				player.sendPacket(SystemMessageId.YOU_DO_NOT_HAVE_ENOUGH_ADENA);
				return displayTransmogList(slot, page, player);
			}
			player.reduceAdena(ItemProcessType.FEE, Config.TRANSMOG_REMOVE_COST, player, true);
		}
		
		// RETIRER LA TRANSMOG
		item.removeTransmog();
		
		// RÉÉQUIPER
		player.getInventory().equipItem(item);
		player.broadcastUserInfo();
		
		final ItemTemplate transmogTemplate = ItemData.getInstance().getTemplate(transmogId);
		player.sendMessage("Illusion retirée : " + (transmogTemplate != null ? transmogTemplate.getName() : "Item #" + transmogId));
		
		return displayTransmogList(slot, page, player);
	}
	
	/**
	 * Dissipe TOUTES les transmogs du joueur
	 */
	private String handleRemoveAll(Player player)
	{
		// Vérifier le coût
		if (Config.TRANSMOG_REMOVE_COST > 0)
		{
			if (player.getAdena() < Config.TRANSMOG_REMOVE_COST)
			{
				player.sendPacket(SystemMessageId.YOU_DO_NOT_HAVE_ENOUGH_ADENA);
				return "900009-01.html";
			}
		}
		
		int removedCount = 0;
		
		// Parcourir TOUS les slots d'équipement
		final int[] allSlots =
		{
			ItemTemplate.SLOT_R_HAND,
			ItemTemplate.SLOT_L_HAND,
			ItemTemplate.SLOT_CHEST,
			ItemTemplate.SLOT_LEGS,
			ItemTemplate.SLOT_FEET,
			ItemTemplate.SLOT_GLOVES,
			ItemTemplate.SLOT_HEAD,
			ItemTemplate.SLOT_BACK,
			ItemTemplate.SLOT_HAIR,
			ItemTemplate.SLOT_HAIR2
		};
		
		for (int bodypart : allSlots)
		{
			final Item item = player.getInventory().unEquipItemInBodySlot(bodypart);
			if (item != null)
			{
				if (item.getTransmogId() > 0)
				{
					item.removeTransmog();
					removedCount++;
				}
				// Toujours rééquiper
				player.getInventory().equipItem(item);
			}
		}
		
		if (removedCount > 0)
		{
			// Déduire le coût
			if (Config.TRANSMOG_REMOVE_COST > 0)
			{
				player.reduceAdena(ItemProcessType.FEE, Config.TRANSMOG_REMOVE_COST, player, true);
			}
			
			// Forcer le refresh complet
			player.broadcastUserInfo();
			
			player.sendMessage("Toutes les illusions ont été dissipées (" + removedCount + " transmog(s) retirée(s)).");
		}
		else
		{
			player.sendMessage("Aucune illusion à dissiper.");
		}
		
		return "900009-01.html";
	}
	
	/**
	 * Toggle favori
	 */
	private String handleToggleFavorite(String slot, int page, int transmogId, Player player)
	{
		final Set<Integer> favorites = PLAYER_FAVORITES.computeIfAbsent(player.getObjectId(), k -> new LinkedHashSet<>());
		
		if (favorites.contains(transmogId))
		{
			favorites.remove(transmogId);
			player.sendMessage("Retiré des favoris.");
		}
		else
		{
			favorites.add(transmogId);
			player.sendMessage("Ajouté aux favoris !");
		}
		
		return displayTransmogList(slot, page, player);
	}
	
	/**
	 * Affiche la liste des transmogs pour un slot
	 */
	private String displayTransmogList(String slot, int page, Player player)
	{
		if (!isValidSlot(slot))
		{
			return "900009-01.html";
		}
		
		final int bodypart = getBodypart(slot);
		final Map<Integer, Set<Integer>> playerTransmogs = PLAYER_TRANSMOGS.getOrDefault(player.getObjectId(), Collections.emptyMap());
		final Set<Integer> transmogIds = playerTransmogs.getOrDefault(bodypart, Collections.emptySet());
		
		if (transmogIds.isEmpty())
		{
			return "900009-02.html";
		}
		
		return buildTransmogPage(slot, new ArrayList<>(transmogIds), player, page);
	}
	
	/**
	 * Construit la page HTML avec les transmogs
	 */
	private String buildTransmogPage(String slot, List<Integer> transmogIds, Player player, int page)
	{
		String html = HtmCache.getInstance().getHtm(player, "data/scripts/custom/Transmog/html/900009-03.html");
		if (html == null)
		{
			LOGGER.warning("HTML introuvable: 900009-03.html");
			return "900009-01.html";
		}
		
		final int totalItems = transmogIds.size();
		final int totalPages = (int) Math.ceil((double) totalItems / ITEMS_PER_PAGE);
		final int startIndex = page * ITEMS_PER_PAGE;
		final int endIndex = Math.min(startIndex + ITEMS_PER_PAGE, totalItems);
		
		// Titre
		html = html.replace("%title%", getSlotDisplayName(slot));
		
		// Items (8 emplacements)
		for (int i = 1; i <= 8; i++)
		{
			final int itemIndex = startIndex + (i - 1);
			if (itemIndex < endIndex)
			{
				final int transmogId = transmogIds.get(itemIndex);
				final ItemTemplate template = ItemData.getInstance().getTemplate(transmogId);
				
				if (template != null)
				{
					final boolean isFavorite = isFavorite(player.getObjectId(), transmogId);
					html = html.replace("%" + i + "%", buildItemCell(slot, transmogId, template, page, isFavorite));
				}
				else
				{
					html = html.replace("%" + i + "%", "<br>");
				}
			}
			else
			{
				html = html.replace("%" + i + "%", "<br>");
			}
		}
		
		// Navigation
		if (page > 0)
		{
			html = html.replace("%previous%", "<button value=\"Page Précédente\" action=\"bypass -h Quest Transmog " + slot + "!" + (page - 1) + "\" width=200 height=26 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		}
		else
		{
			html = html.replace("%previous%", "<br>");
		}
		
		if (page < (totalPages - 1))
		{
			html = html.replace("%next%", "<button value=\"Page Suivante\" action=\"bypass -h Quest Transmog " + slot + "!" + (page + 1) + "\" width=200 height=26 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		}
		else
		{
			html = html.replace("%next%", "<br>");
		}
		
		// Bouton retirer
		html = html.replace("%remove%", "<button value=\"Dissiper ce Slot\" action=\"bypass -h Quest Transmog rem!" + slot + "!" + page + "\" width=200 height=26 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		
		return html;
	}
	
	/**
	 * Construit une cellule d'item
	 */
	private String buildItemCell(String slot, int transmogId, ItemTemplate template, int page, boolean isFavorite)
	{
		final StringBuilder sb = new StringBuilder();
		
		// Conteneur avec fond colore si favori
		final String bgColor = isFavorite ? "3a2a1a" : "2a2a2a";
		sb.append("<table width=140 cellpadding=3 cellspacing=0 bgcolor=\"").append(bgColor).append("\">");
		
		// Ligne 1 : Icone + Nom
		sb.append("<tr>");
		sb.append("<td width=30 height=30 align=center>");
		sb.append("<button action=\"bypass -h Quest Transmog set!").append(slot).append("!").append(page).append("!").append(transmogId).append("\" ");
		sb.append("width=30 height=30 back=\"").append(template.getIcon()).append("\" fore=\"").append(template.getIcon()).append("\">");
		sb.append("</td>");
		sb.append("<td width=105 align=left valign=top>");
		
		// Nom avec couleur
		final String gradeColor = getGradeColor(template);
		sb.append("<font color=\"").append(gradeColor).append("\">").append(template.getName()).append("</font>");
		
		// Indicateur favori
		if (isFavorite)
		{
			sb.append("<br><font color=\"FFCC00\" size=10>[FAV]</font>");
		}
		
		sb.append("</td>");
		sb.append("</tr>");
		
		// Ligne 2 : Boutons
		sb.append("<tr>");
		sb.append("<td colspan=2 align=center height=25>");
		
		// Bouton Appliquer
		sb.append("<button value=\"Appliquer\" action=\"bypass -h Quest Transmog set!").append(slot).append("!").append(page).append("!").append(transmogId).append("\" ");
		sb.append("width=68 height=20 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		
		// Bouton Favori
		final String favText = isFavorite ? "Retirer" : "Favoris";
		sb.append("<button value=\"").append(favText).append("\" ");
		sb.append("action=\"bypass -h Quest Transmog fav!").append(slot).append("!").append(page).append("!").append(transmogId).append("\" ");
		sb.append("width=68 height=20 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		
		sb.append("</td>");
		sb.append("</tr>");
		sb.append("</table>");
		
		return sb.toString();
	}
	
	/**
	 * Affiche les favoris
	 */
	private String displayFavorites(Player player, int page)
	{
		final Set<Integer> favorites = PLAYER_FAVORITES.get(player.getObjectId());
		if ((favorites == null) || favorites.isEmpty())
		{
			player.sendMessage("Tu n'as aucun favori.");
			return "900009-01.html";
		}
		
		// TODO: Créer page HTML dédiée favoris
		return buildTransmogPage("FAVORITES", new ArrayList<>(favorites), player, page);
	}
	
	/**
	 * Affiche le menu des presets (5 slots fixes)
	 */
	private String displayPresets(Player player)
	{
		final Map<String, Map<String, Integer>> presets = PLAYER_PRESETS.get(player.getObjectId());
		
		final StringBuilder html = new StringBuilder();
		html.append("<html><head><title>Presets de Tenues</title></head><body>");
		html.append("<center>");
		html.append("<br><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		html.append("<font color=\"LEVEL\">[*] MES TENUES [*]</font><br1>");
		html.append("<img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		
		// Afficher les 5 slots de presets
		html.append("<table width=280>");
		for (int i = 1; i <= 5; i++)
		{
			final String slotName = "Slot " + i;
			final String presetKey = "preset" + i;
			final boolean hasPreset = (presets != null) && presets.containsKey(presetKey);
			
			html.append("<tr>");
			html.append("<td width=80 align=left>");
			
			if (hasPreset)
			{
				html.append("<font color=\"LEVEL\">").append(slotName).append("</font>");
			}
			else
			{
				html.append("<font color=\"808080\">").append(slotName).append("</font>");
			}
			
			html.append("</td>");
			html.append("<td width=70>");
			
			// Bouton Sauvegarder (toujours disponible)
			html.append("<button value=\"Sauvegarder\" ");
			html.append("action=\"bypass -h Quest Transmog savepreset!").append(presetKey).append("\" ");
			html.append("width=100 height=22 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			
			html.append("</td>");
			html.append("<td width=70>");
			
			if (hasPreset)
			{
				// Bouton Charger
				html.append("<button value=\"Charger\" ");
				html.append("action=\"bypass -h Quest Transmog loadpreset!").append(presetKey).append("\" ");
				html.append("width=100 height=22 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			}
			else
			{
				html.append("<font color=\"808080\">Vide</font>");
			}
			
			html.append("</td>");
			html.append("<td width=30>");
			
			if (hasPreset)
			{
				// Bouton Supprimer
				html.append("<button value=\"X\" ");
				html.append("action=\"bypass -h Quest Transmog deletepreset!").append(presetKey).append("\" ");
				html.append("width=30 height=22 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			}
			
			html.append("</td>");
			html.append("</tr>");
		}
		html.append("</table><br>");
		
		html.append("<br><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		html.append("<font color=\"B09878\">Cliquez 'Sauvegarder' pour enregistrer<br>votre tenue actuelle dans un slot.</font><br1>");
		html.append("<br><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		html.append("<button value=\"Retour au Menu\" action=\"bypass -h Quest Transmog menu\" width=200 height=26 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		html.append("</center></body></html>");
		
		return html.toString();
	}
	
	/**
	 * Sauvegarde un preset (slots fixes: preset1 à preset5)
	 */
	private String handleSavePreset(String presetName, Player player)
	{
		// Vérifier format preset1 à preset5
		if ((presetName == null) || !presetName.matches("preset[1-5]"))
		{
			player.sendMessage("Erreur: slot de preset invalide.");
			return displayPresets(player);
		}
		
		// Sauvegarder les transmogs actuelles
		final Map<String, Integer> preset = new HashMap<>();
		final int[] slots =
		{
			ItemTemplate.SLOT_R_HAND,
			ItemTemplate.SLOT_L_HAND,
			ItemTemplate.SLOT_CHEST,
			ItemTemplate.SLOT_LEGS,
			ItemTemplate.SLOT_FEET,
			ItemTemplate.SLOT_GLOVES,
			ItemTemplate.SLOT_HEAD,
			ItemTemplate.SLOT_BACK,
			ItemTemplate.SLOT_HAIR,
			ItemTemplate.SLOT_HAIR2
		};
		
		int savedCount = 0;
		for (int bodypart : slots)
		{
			final Item item = player.getInventory().unEquipItemInBodySlot(bodypart);
			if (item != null)
			{
				if (item.getTransmogId() > 0)
				{
					preset.put(getSlotName(bodypart), item.getTransmogId());
					savedCount++;
				}
				// Toujours rééquiper
				player.getInventory().equipItem(item);
			}
		}
		
		if (savedCount == 0)
		{
			player.sendMessage("Aucune transmog active à sauvegarder.");
			return displayPresets(player);
		}
		
		// Sauvegarder dans le cache
		final Map<String, Map<String, Integer>> playerPresets = PLAYER_PRESETS.computeIfAbsent(player.getObjectId(), k -> new ConcurrentHashMap<>());
		playerPresets.put(presetName, preset);
		
		// Message avec nom user-friendly
		final String slotNumber = presetName.replace("preset", "");
		player.sendMessage("Tenue sauvegardée dans Slot " + slotNumber + " (" + savedCount + " transmog(s)).");
		return displayPresets(player);
	}
	
	/**
	 * Charge un preset
	 */
	private String handleLoadPreset(String presetName, Player player)
	{
		final Map<String, Map<String, Integer>> playerPresets = PLAYER_PRESETS.get(player.getObjectId());
		if ((playerPresets == null) || !playerPresets.containsKey(presetName))
		{
			player.sendMessage("Preset '" + presetName + "' introuvable.");
			return displayPresets(player);
		}
		
		final Map<String, Integer> preset = playerPresets.get(presetName);
		int appliedCount = 0;
		
		for (Map.Entry<String, Integer> entry : preset.entrySet())
		{
			final int bodypart = getBodypartFromName(entry.getKey());
			final int transmogId = entry.getValue();
			
			if (applyTransmogToSlot(player, bodypart, transmogId))
			{
				appliedCount++;
			}
		}
		
		player.sendMessage("Preset '" + presetName + "' chargé (" + appliedCount + " transmog(s) appliquée(s)).");
		return "900009-01.html";
	}
	
	/**
	 * Supprime un preset
	 */
	private String handleDeletePreset(String presetName, Player player)
	{
		final Map<String, Map<String, Integer>> playerPresets = PLAYER_PRESETS.get(player.getObjectId());
		if ((playerPresets != null) && playerPresets.containsKey(presetName))
		{
			playerPresets.remove(presetName);
			player.sendMessage("Preset '" + presetName + "' supprimé.");
		}
		
		return displayPresets(player);
	}
	
	// ==================== EVENT HANDLERS ====================
	
	private void onPlayerItemAdd(OnPlayerItemAdd event)
	{
		final ItemTemplate itemTemplate = event.getItem().getTemplate();
		if ((itemTemplate instanceof EtcItem) || itemTemplate.isForNpc())
		{
			return;
		}
		
		final Integer bodypart = itemTemplate.getBodyPart();
		if ((bodypart < ItemTemplate.SLOT_R_HAND) || (bodypart > ItemTemplate.SLOT_HAIRALL))
		{
			return;
		}
		
		if (Config.TRANSMOG_BANNED_ITEM_IDS.contains(itemTemplate.getId()))
		{
			return;
		}
		
		final Player player = event.getPlayer();
		final Integer playerObjectId = player.getObjectId();
		final Map<Integer, Set<Integer>> playerTransmogs = PLAYER_TRANSMOGS.computeIfAbsent(playerObjectId, k -> new ConcurrentHashMap<>());
		
		boolean newAppearanceAdded = false;
		for (int slot : getIndividualSlots(bodypart))
		{
			final Set<Integer> itemIds = playerTransmogs.computeIfAbsent(slot, k -> new LinkedHashSet<>());
			if (itemIds.add(itemTemplate.getDisplayId()))
			{
				newAppearanceAdded = true;
			}
		}
		
		if (newAppearanceAdded)
		{
			player.sendPacket(new CreatureSay(null, ChatType.WHISPER, "[Elandra]", "Nouvelle apparence scellée : " + itemTemplate.getName()));
		}
	}
	
	private void onPlayerLogin(OnPlayerLogin event)
	{
		final Player player = event.getPlayer();
		final String owner = Config.TRANSMOG_SHARE_ACCOUNT ? player.getAccountName() : String.valueOf(player.getObjectId());
		
		loadPlayerTransmogs(owner, player.getObjectId());
		loadPlayerFavorites(owner, player.getObjectId());
		loadPlayerPresets(owner, player.getObjectId());
	}
	
	private void onPlayerLogout(OnPlayerLogout event)
	{
		final Player player = event.getPlayer();
		final String owner = Config.TRANSMOG_SHARE_ACCOUNT ? player.getAccountName() : String.valueOf(player.getObjectId());
		final Integer playerObjectId = player.getObjectId();
		
		savePlayerTransmogs(owner, playerObjectId);
		savePlayerFavorites(owner, playerObjectId);
		savePlayerPresets(owner, playerObjectId);
		
		PLAYER_TRANSMOGS.remove(playerObjectId);
		PLAYER_FAVORITES.remove(playerObjectId);
		PLAYER_PRESETS.remove(playerObjectId);
	}
	
	// ==================== DATABASE ====================
	
	private void loadPlayerTransmogs(String owner, int playerObjectId)
	{
		final Map<Integer, Set<Integer>> playerTransmogs = new HashMap<>();
		
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(LOAD_SQL))
		{
			ps.setString(1, owner);
			try (ResultSet rs = ps.executeQuery())
			{
				while (rs.next())
				{
					final int itemId = rs.getInt("itemId");
					final ItemTemplate template = ItemData.getInstance().getTemplate(itemId);
					if (template != null)
					{
						for (int slot : getIndividualSlots(template.getBodyPart()))
						{
							playerTransmogs.computeIfAbsent(slot, k -> new LinkedHashSet<>()).add(itemId);
						}
					}
				}
			}
		}
		catch (SQLException e)
		{
			LOGGER.log(Level.WARNING, "Erreur chargement transmogs: " + e.getMessage(), e);
		}
		
		if (!playerTransmogs.isEmpty())
		{
			PLAYER_TRANSMOGS.put(playerObjectId, playerTransmogs);
		}
	}
	
	private void loadPlayerFavorites(String owner, int playerObjectId)
	{
		final Set<Integer> favorites = new LinkedHashSet<>();
		
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(LOAD_FAVORITES_SQL))
		{
			ps.setString(1, owner);
			try (ResultSet rs = ps.executeQuery())
			{
				while (rs.next())
				{
					favorites.add(rs.getInt("itemId"));
				}
			}
		}
		catch (SQLException e)
		{
			LOGGER.log(Level.WARNING, "Erreur chargement favoris: " + e.getMessage(), e);
		}
		
		if (!favorites.isEmpty())
		{
			PLAYER_FAVORITES.put(playerObjectId, favorites);
		}
	}
	
	private void savePlayerTransmogs(String owner, int playerObjectId)
	{
		final Map<Integer, Set<Integer>> playerTransmogs = PLAYER_TRANSMOGS.get(playerObjectId);
		if ((playerTransmogs == null) || playerTransmogs.isEmpty())
		{
			return;
		}
		
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(SAVE_SQL))
		{
			for (Set<Integer> itemIds : playerTransmogs.values())
			{
				for (int itemId : itemIds)
				{
					ps.setString(1, owner);
					ps.setInt(2, itemId);
					ps.addBatch();
				}
			}
			ps.executeBatch();
		}
		catch (SQLException e)
		{
			LOGGER.log(Level.WARNING, "Erreur sauvegarde transmogs: " + e.getMessage(), e);
		}
	}
	
	private void savePlayerFavorites(String owner, int playerObjectId)
	{
		final Set<Integer> favorites = PLAYER_FAVORITES.get(playerObjectId);
		if ((favorites == null) || favorites.isEmpty())
		{
			return;
		}
		
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(SAVE_FAVORITE_SQL))
		{
			for (int itemId : favorites)
			{
				ps.setString(1, owner);
				ps.setInt(2, itemId);
				ps.addBatch();
			}
			ps.executeBatch();
		}
		catch (SQLException e)
		{
			LOGGER.log(Level.WARNING, "Erreur sauvegarde favoris: " + e.getMessage(), e);
		}
	}
	
	private void loadPlayerPresets(String owner, int playerObjectId)
	{
		final Map<String, Map<String, Integer>> presets = new HashMap<>();
		
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(LOAD_PRESETS_SQL))
		{
			ps.setString(1, owner);
			try (ResultSet rs = ps.executeQuery())
			{
				while (rs.next())
				{
					final String presetName = rs.getString("presetName");
					final String slot = rs.getString("slot");
					final int transmogId = rs.getInt("transmogId");
					
					presets.computeIfAbsent(presetName, k -> new HashMap<>()).put(slot, transmogId);
				}
			}
		}
		catch (SQLException e)
		{
			LOGGER.log(Level.WARNING, "Erreur chargement presets: " + e.getMessage(), e);
		}
		
		if (!presets.isEmpty())
		{
			PLAYER_PRESETS.put(playerObjectId, new ConcurrentHashMap<>(presets));
		}
	}
	
	private void savePlayerPresets(String owner, int playerObjectId)
	{
		final Map<String, Map<String, Integer>> presets = PLAYER_PRESETS.get(playerObjectId);
		if ((presets == null) || presets.isEmpty())
		{
			return;
		}
		
		try (Connection con = DatabaseFactory.getConnection())
		{
			// Supprimer les anciens presets
			try (PreparedStatement ps = con.prepareStatement(DELETE_PRESET_SQL))
			{
				for (String presetName : presets.keySet())
				{
					ps.setString(1, owner);
					ps.setString(2, presetName);
					ps.addBatch();
				}
				ps.executeBatch();
			}
			
			// Sauvegarder les nouveaux
			try (PreparedStatement ps = con.prepareStatement(SAVE_PRESET_SQL))
			{
				for (Map.Entry<String, Map<String, Integer>> presetEntry : presets.entrySet())
				{
					final String presetName = presetEntry.getKey();
					for (Map.Entry<String, Integer> slotEntry : presetEntry.getValue().entrySet())
					{
						ps.setString(1, owner);
						ps.setString(2, presetName);
						ps.setString(3, slotEntry.getKey());
						ps.setInt(4, slotEntry.getValue());
						ps.addBatch();
					}
				}
				ps.executeBatch();
			}
		}
		catch (SQLException e)
		{
			LOGGER.log(Level.WARNING, "Erreur sauvegarde presets: " + e.getMessage(), e);
		}
	}
	
	// ==================== HELPER METHODS ====================
	
	private boolean isFavorite(int playerObjectId, int itemId)
	{
		final Set<Integer> favorites = PLAYER_FAVORITES.get(playerObjectId);
		return (favorites != null) && favorites.contains(itemId);
	}
	
	private int getBodypart(String event)
	{
		switch (event)
		{
			case "R_HAND":
				return ItemTemplate.SLOT_R_HAND;
			case "L_HAND":
				return ItemTemplate.SLOT_L_HAND;
			case "GLOVES":
				return ItemTemplate.SLOT_GLOVES;
			case "CHEST":
				return ItemTemplate.SLOT_CHEST;
			case "LEGS":
				return ItemTemplate.SLOT_LEGS;
			case "FEET":
				return ItemTemplate.SLOT_FEET;
			case "BACK":
				return ItemTemplate.SLOT_BACK;
			case "LR_HAND":
				return ItemTemplate.SLOT_LR_HAND;
			case "FULL_ARMOR":
				return ItemTemplate.SLOT_FULL_ARMOR;
			case "ALLDRESS":
				return ItemTemplate.SLOT_ALLDRESS;
			case "HAIRALL":
				return ItemTemplate.SLOT_HAIRALL;
			case "HAIR2":
				return ItemTemplate.SLOT_HAIR2;
			case "HAIR":
				return ItemTemplate.SLOT_HAIR;
			default:
				return ItemTemplate.SLOT_NONE;
		}
	}
	
	private boolean isValidSlot(String slot)
	{
		return getBodypart(slot) != ItemTemplate.SLOT_NONE;
	}
	
	private String getSlotDisplayName(String slot)
	{
		switch (slot)
		{
			case "R_HAND":
				return "Main Droite";
			case "L_HAND":
				return "Main Gauche";
			case "GLOVES":
				return "Gants";
			case "CHEST":
				return "Plastron";
			case "LEGS":
				return "Jambières";
			case "FEET":
				return "Bottes";
			case "BACK":
				return "Cape";
			case "LR_HAND":
				return "Arme 2-Mains";
			case "FULL_ARMOR":
				return "Armure Complète";
			case "ALLDRESS":
				return "Costume Complet";
			case "HAIRALL":
				return "Tous Cheveux";
			case "HAIR2":
				return "Cheveux 2";
			case "HAIR":
				return "Cheveux";
			case "FAVORITES":
				return "★ Favoris ★";
			default:
				return slot;
		}
	}
	
	private String getGradeColor(ItemTemplate template)
	{
		if (template == null)
		{
			return "B09878";
		}
		
		switch (template.getCrystalType())
		{
			case NONE:
				return "CCCCCC";
			case D:
				return "76D7C4";
			case C:
				return "58D68D";
			case B:
				return "5DADE2";
			case A:
				return "C39BD3";
			case S:
				return "F4D03F";
			case S80:
			case S84:
				return "EB984E";
			default:
				return "B09878";
		}
	}
	
	private List<Integer> getIndividualSlots(int bodypart)
	{
		final List<Integer> slots = new ArrayList<>();
		
		if ((bodypart & ItemTemplate.SLOT_R_HAND) != 0)
		{
			slots.add(ItemTemplate.SLOT_R_HAND);
		}
		if ((bodypart & ItemTemplate.SLOT_L_HAND) != 0)
		{
			slots.add(ItemTemplate.SLOT_L_HAND);
		}
		if ((bodypart & ItemTemplate.SLOT_GLOVES) != 0)
		{
			slots.add(ItemTemplate.SLOT_GLOVES);
		}
		if ((bodypart & ItemTemplate.SLOT_CHEST) != 0)
		{
			slots.add(ItemTemplate.SLOT_CHEST);
		}
		if ((bodypart & ItemTemplate.SLOT_LEGS) != 0)
		{
			slots.add(ItemTemplate.SLOT_LEGS);
		}
		if ((bodypart & ItemTemplate.SLOT_FEET) != 0)
		{
			slots.add(ItemTemplate.SLOT_FEET);
		}
		if ((bodypart & ItemTemplate.SLOT_BACK) != 0)
		{
			slots.add(ItemTemplate.SLOT_BACK);
		}
		if ((bodypart & ItemTemplate.SLOT_LR_HAND) != 0)
		{
			slots.add(ItemTemplate.SLOT_LR_HAND);
		}
		if ((bodypart & ItemTemplate.SLOT_FULL_ARMOR) != 0)
		{
			slots.add(ItemTemplate.SLOT_FULL_ARMOR);
		}
		if ((bodypart & ItemTemplate.SLOT_ALLDRESS) != 0)
		{
			slots.add(ItemTemplate.SLOT_ALLDRESS);
		}
		if ((bodypart & ItemTemplate.SLOT_HAIR) != 0)
		{
			slots.add(ItemTemplate.SLOT_HAIR);
		}
		if ((bodypart & ItemTemplate.SLOT_HAIR2) != 0)
		{
			slots.add(ItemTemplate.SLOT_HAIR2);
		}
		if ((bodypart & ItemTemplate.SLOT_HAIRALL) != 0)
		{
			slots.add(ItemTemplate.SLOT_HAIRALL);
		}
		
		return slots;
	}
	
	/**
	 * Convertit un bodypart en nom de slot
	 */
	private String getSlotName(int bodypart)
	{
		switch (bodypart)
		{
			case ItemTemplate.SLOT_R_HAND:
				return "R_HAND";
			case ItemTemplate.SLOT_L_HAND:
				return "L_HAND";
			case ItemTemplate.SLOT_CHEST:
				return "CHEST";
			case ItemTemplate.SLOT_LEGS:
				return "LEGS";
			case ItemTemplate.SLOT_FEET:
				return "FEET";
			case ItemTemplate.SLOT_GLOVES:
				return "GLOVES";
			case ItemTemplate.SLOT_HEAD:
				return "HEAD";
			case ItemTemplate.SLOT_BACK:
				return "BACK";
			case ItemTemplate.SLOT_HAIR:
				return "HAIR";
			case ItemTemplate.SLOT_HAIR2:
				return "HAIR2";
			default:
				return "UNKNOWN";
		}
	}
	
	/**
	 * Convertit un nom de slot en bodypart
	 */
	private int getBodypartFromName(String slotName)
	{
		switch (slotName)
		{
			case "R_HAND":
				return ItemTemplate.SLOT_R_HAND;
			case "L_HAND":
				return ItemTemplate.SLOT_L_HAND;
			case "CHEST":
				return ItemTemplate.SLOT_CHEST;
			case "LEGS":
				return ItemTemplate.SLOT_LEGS;
			case "FEET":
				return ItemTemplate.SLOT_FEET;
			case "GLOVES":
				return ItemTemplate.SLOT_GLOVES;
			case "HEAD":
				return ItemTemplate.SLOT_HEAD;
			case "BACK":
				return ItemTemplate.SLOT_BACK;
			case "HAIR":
				return ItemTemplate.SLOT_HAIR;
			case "HAIR2":
				return ItemTemplate.SLOT_HAIR2;
			default:
				return ItemTemplate.SLOT_NONE;
		}
	}
	
	public static void main(String[] args)
	{
		new Transmog();
	}
}
