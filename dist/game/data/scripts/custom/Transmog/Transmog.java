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
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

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
import org.l2jmobius.gameserver.model.events.holders.actor.player.inventory.OnPlayerItemDrop;
import org.l2jmobius.gameserver.model.events.holders.actor.player.inventory.OnPlayerItemTransfer;
import org.l2jmobius.gameserver.model.events.listeners.ConsumerEventListener;
import org.l2jmobius.gameserver.model.item.EtcItem;
import org.l2jmobius.gameserver.model.item.ItemTemplate;
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.model.item.instance.Item;
import org.l2jmobius.gameserver.model.itemcontainer.Inventory;
import org.l2jmobius.gameserver.network.SystemMessageId;
import org.l2jmobius.gameserver.network.enums.ChatType;
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;
import org.l2jmobius.gameserver.util.HtmlUtil;

import ai.AbstractNpcAI;

/**
 * Système de Transmog amélioré
 * @author Mobius (amélioré)
 */
public class Transmog extends AbstractNpcAI
{
	private static final int NPC = 900009;
	private static final Map<Integer, Map<Integer, Set<Integer>>> PLAYER_TRANSMOGS = new ConcurrentHashMap<>();
	private static final Map<Integer, Set<Integer>> PLAYER_FAVORITES = new ConcurrentHashMap<>();
	private static final String LOAD_SQL = "SELECT itemId FROM character_transmogs WHERE owner=? ORDER BY itemId ASC;";
	private static final String SAVE_SQL = "REPLACE INTO character_transmogs (owner,itemId) VALUE (?,?)";
	private static final String LOAD_FAVORITES_SQL = "SELECT itemId FROM character_transmog_favorites WHERE owner=?;";
	private static final String SAVE_FAVORITE_SQL = "REPLACE INTO character_transmog_favorites (owner,itemId) VALUE (?,?)";
	private static final String DELETE_FAVORITE_SQL = "DELETE FROM character_transmog_favorites WHERE owner=? AND itemId=?";
	
	private Transmog()
	{
		addStartNpc(NPC);
		addTalkId(NPC);
		addFirstTalkId(NPC);
		
		if (Config.ENABLE_TRANSMOG)
		{
			Containers.Players().addListener(new ConsumerEventListener(Containers.Players(), EventType.ON_PLAYER_ITEM_ADD, (OnPlayerItemAdd event) -> onPlayerItemAdd(event), this));
			Containers.Players().addListener(new ConsumerEventListener(Containers.Players(), EventType.ON_PLAYER_LOGIN, (OnPlayerLogin event) -> onPlayerLogin(event), this));
			Containers.Players().addListener(new ConsumerEventListener(Containers.Players(), EventType.ON_PLAYER_LOGOUT, (OnPlayerLogout event) -> onPlayerLogout(event), this));
			Containers.Players().addListener(new ConsumerEventListener(Containers.Players(), EventType.ON_PLAYER_ITEM_DROP, (OnPlayerItemDrop event) -> onPlayerItemDrop(event), this));
			Containers.Players().addListener(new ConsumerEventListener(Containers.Players(), EventType.ON_PLAYER_ITEM_TRANSFER, (OnPlayerItemTransfer event) -> onPlayerItemTransfer(event), this));
		}
	}
	
	@Override
	public String onEvent(String event, Npc npc, Player player)
	{
		if (event.equals("menu"))
		{
			return "900009-01.html";
		}
		else if (event.startsWith("rem"))
		{
			// Retirer TOUTES les transmogs équipées
			int removedCount = 0;
			
			// Vérifier le coût AVANT de parcourir
			if (Config.TRANSMOG_REMOVE_COST > 0)
			{
				if (player.getAdena() < Config.TRANSMOG_REMOVE_COST)
				{
					player.sendPacket(SystemMessageId.YOU_DO_NOT_HAVE_ENOUGH_ADENA);
					return "900009-01.html";
				}
			}
			
			// Parcourir tous les slots d'équipement et retirer les transmogs
			for (Item item : player.getInventory().getItems())
			{
				if (item.isEquipped() && (item.getTransmogId() > 0))
				{
					item.removeTransmog();
					removedCount++;
				}
			}
			
			if (removedCount > 0)
			{
				if (Config.TRANSMOG_REMOVE_COST > 0)
				{
					player.reduceAdena(ItemProcessType.FEE, Config.TRANSMOG_REMOVE_COST, player, true);
				}
				
				// Forcer la mise à jour complète de l'inventaire
				player.getInventory().reloadEquippedItems();
				player.broadcastUserInfo();
				player.sendMessage("Toutes les illusions ont été dissipées (" + removedCount + " transmog(s) retirée(s)).");
			}
			else
			{
				player.sendMessage("Aucune illusion à dissiper.");
			}
			
			return "900009-01.html";
		}
		else if (event.equals("remall"))
		{
			// Version alternative : bouton "Tout enlever" depuis le menu principal
			int removedCount = 0;
			
			if (Config.TRANSMOG_REMOVE_COST > 0)
			{
				if (player.getAdena() < Config.TRANSMOG_REMOVE_COST)
				{
					player.sendPacket(SystemMessageId.YOU_DO_NOT_HAVE_ENOUGH_ADENA);
					return "900009-01.html";
				}
			}
			
			// Parcourir tous les slots d'équipement et retirer les transmogs
			for (Item item : player.getInventory().getItems())
			{
				if (item.isEquipped() && (item.getTransmogId() > 0))
				{
					item.removeTransmog();
					removedCount++;
				}
			}
			
			if (removedCount > 0)
			{
				if (Config.TRANSMOG_REMOVE_COST > 0)
				{
					player.reduceAdena(ItemProcessType.FEE, Config.TRANSMOG_REMOVE_COST, player, true);
				}
				
				// Forcer la mise à jour complète de l'inventaire
				player.getInventory().reloadEquippedItems();
				player.broadcastUserInfo();
				player.sendMessage("Toutes les illusions ont été dissipées (" + removedCount + " transmog(s) retirée(s)).");
			}
			else
			{
				player.sendMessage("Aucune illusion à dissiper.");
			}
			
			return "900009-01.html";
		}
		else if (event.startsWith("preview"))
		{
			final String[] split = event.split("!");
			final String slot = split[1];
			final String page = split[2];
			final int transmogId = Integer.parseInt(split[3]);
			
			if (isValidSlot(slot))
			{
				final Item item = player.getInventory().unEquipItemInBodySlot(getBodypart(slot));
				if (item != null)
				{
					final int oldTransmogId = item.getTransmogId();
					item.setTransmogId(transmogId);
					player.getInventory().equipItem(item);
					player.broadcastInfo();
					player.sendMessage("Prévisualisation pendant 5 secondes...");
					
					// Restaurer après 5 secondes
					getTimers().addTimer("restore_transmog_" + player.getObjectId(), 5000, e ->
					{
						final Item currentItem = player.getInventory().unEquipItemInBodySlot(getBodypart(slot));
						if (currentItem != null)
						{
							currentItem.setTransmogId(oldTransmogId);
							player.getInventory().equipItem(currentItem);
							player.broadcastInfo();
							player.sendMessage("Prévisualisation terminée.");
						}
					});
				}
			}
			onEvent(slot + "!" + page, npc, player);
		}
		else if (event.startsWith("set"))
		{
			final String[] split = event.split("!");
			final String slot = split[1];
			final String page = split[2];
			final int transmogId = Integer.parseInt(split[3]);
			
			if (isValidSlot(slot))
			{
				final Integer bodypart = getBodypart(slot);
				final ItemTemplate transmogTemplate = ItemData.getInstance().getTemplate(transmogId);
				
				if (transmogTemplate == null)
				{
					player.sendMessage("Apparence introuvable.");
					onEvent(slot + "!" + page, npc, player);
					return null;
				}
				
				final Map<Integer, Set<Integer>> playerTransmogs = PLAYER_TRANSMOGS.getOrDefault(player.getObjectId(), Collections.emptyMap());
				final Set<Integer> itemIds = playerTransmogs.getOrDefault(bodypart, Collections.emptySet());
				
				if (!itemIds.contains(transmogId))
				{
					player.sendMessage("Tu ne possèdes pas cette apparence.");
					onEvent(slot + "!" + page, npc, player);
					return null;
				}
				
				if (Config.TRANSMOG_APPLY_COST > 0)
				{
					if (player.getAdena() < Config.TRANSMOG_APPLY_COST)
					{
						player.sendPacket(SystemMessageId.YOU_DO_NOT_HAVE_ENOUGH_ADENA);
						onEvent(slot + "!" + page, npc, player);
						return null;
					}
					player.reduceAdena(ItemProcessType.FEE, Config.TRANSMOG_APPLY_COST, player, true);
				}
				
				boolean applied = false;
				
				// FULL_ARMOR : chest + legs uniquement (PAS les bottes)
				if (bodypart == ItemTemplate.SLOT_FULL_ARMOR)
				{
					applied |= applyTransmogToSlot(player, ItemTemplate.SLOT_CHEST, transmogId);
					applied |= applyTransmogToSlot(player, ItemTemplate.SLOT_LEGS, transmogId);
					
					// Retirer transmog des bottes pour éviter conflit
					final Item boots = player.getInventory().getPaperdollItem(Inventory.PAPERDOLL_FEET);
					if (boots != null)
					{
						boots.removeTransmog();
					}
				}
				// ALLDRESS : chest + legs + gloves UNIQUEMENT
				// Les bottes gardent leur apparence originale (pas de transmog) pour éviter superposition
				else if (bodypart == ItemTemplate.SLOT_ALLDRESS)
				{
					applied |= applyTransmogToSlot(player, ItemTemplate.SLOT_CHEST, transmogId);
					applied |= applyTransmogToSlot(player, ItemTemplate.SLOT_LEGS, transmogId);
					applied |= applyTransmogToSlot(player, ItemTemplate.SLOT_GLOVES, transmogId);
					
					// IMPORTANT : S'assurer que les bottes n'ont AUCUNE transmog
					final Item boots = player.getInventory().getPaperdollItem(Inventory.PAPERDOLL_FEET);
					if ((boots != null) && (boots.getTransmogId() > 0))
					{
						boots.removeTransmog();
					}
				}
				else
				{
					// Slot normal (incluant FEET si sélectionné individuellement)
					applied = applyTransmogToSlot(player, bodypart, transmogId);
				}
				
				if (applied)
				{
					// Message personnalisé selon le type de transmog
					if (bodypart == ItemTemplate.SLOT_ALLDRESS)
					{
						player.sendMessage("L'illusion se tisse : " + transmogTemplate.getName() + " (les bottes conservent leur apparence d'origine).");
					}
					else
					{
						player.sendMessage("L'illusion se tisse, ton équipement ressemble à présent à " + transmogTemplate.getName() + ".");
					}
					
					// CRUCIAL : forcer la synchronisation complète
					player.getInventory().reloadEquippedItems();
					player.broadcastUserInfo();
				}
				else
				{
					player.sendMessage("Tu ne portes rien aux emplacements concernés.");
				}
			}
			onEvent(slot + "!" + page, npc, player);
		}
		else
		{
			final String[] split = event.split("!");
			final String slot = split[0];
			final int page = split.length > 1 ? Integer.parseInt(split[1]) : 1;
			
			final Map<Integer, Set<Integer>> playerTransmogs = PLAYER_TRANSMOGS.getOrDefault(player.getObjectId(), Collections.emptyMap());
			final Set<Integer> itemIds = playerTransmogs.getOrDefault(getBodypart(slot), Collections.emptySet());
			
			if (itemIds.isEmpty())
			{
				return "900009-02.html";
			}
			
			// Convertir en liste triée par ID (ordre croissant)
			final List<Integer> sortedItemIds = new ArrayList<>(itemIds);
			Collections.sort(sortedItemIds);
			
			int total = 0;
			int counter = 0;
			final int ITEMS_PER_PAGE = 8;
			final int pages = (int) Math.ceil((double) sortedItemIds.size() / ITEMS_PER_PAGE);
			final int maxItem = page * ITEMS_PER_PAGE;
			final int minItem = maxItem - ITEMS_PER_PAGE;
			String content = HtmCache.getInstance().getHtm(player, "data/scripts/custom/Transmog/900009-03.html");
			
			final Set<Integer> favorites = PLAYER_FAVORITES.getOrDefault(player.getObjectId(), Collections.emptySet());
			
			for (Integer itemId : sortedItemIds)
			{
				final ItemTemplate itemTemplate = ItemData.getInstance().getTemplate(itemId);
				if (itemTemplate != null)
				{
					total++;
					if ((total < minItem) || (total > maxItem))
					{
						continue;
					}
					
					counter++;
					final String itemName = itemTemplate.getName();
					
					String itemHtml = "<center><img src=\"" + itemTemplate.getIcon() + "\" width=32 height=32><br>";
					itemHtml += "<a action=\"bypass Quest Transmog set!" + slot + "!" + page + "!" + itemTemplate.getDisplayId() + "\">" + itemName + "</a><br1>";
					itemHtml += "<a action=\"bypass Quest Transmog preview!" + slot + "!" + page + "!" + itemTemplate.getDisplayId() + "\">Essayer</a>";
					itemHtml += "</center>";
					
					content = content.replace("%" + counter + "%", itemHtml);
				}
			}
			
			for (int i = 1; i <= 8; i++)
			{
				content = content.replace("%" + i + "%", "");
			}
			
			content = content.replace("%title%", "Transmog (" + page + " / " + pages + ")");
			content = content.replace("%previous%", "<a action=\"bypass Quest Transmog " + slot + "!" + Math.max(1, (page - 1)) + "\">Précédent</a>");
			content = content.replace("%next%", "<a action=\"bypass Quest Transmog " + slot + "!" + Math.min(pages, (page + 1)) + "\">Suivant</a>");
			content = content.replace("%remove%", "<a action=\"bypass Quest Transmog rem!" + slot + "!" + page + "\">Enlever Transmog</a>");
			
			HtmlUtil.sendCBHtml(player, content);
		}
		
		return super.onEvent(event, npc, player);
	}
	
	/**
	 * Applique une transmog sur un slot spécifique
	 * @param player le joueur
	 * @param bodypart le slot où appliquer
	 * @param transmogId l'ID de la transmog à appliquer
	 * @return true si la transmog a été appliquée, false sinon
	 */
	private boolean applyTransmogToSlot(Player player, int bodypart, int transmogId)
	{
		final Item item = player.getInventory().unEquipItemInBodySlot(bodypart);
		if (item != null)
		{
			item.setTransmogId(transmogId);
			player.getInventory().equipItem(item);
			return true;
		}
		return false;
	}
	
	private Set<Integer> getIndividualSlots(int bodypart)
	{
		final Set<Integer> slots = new LinkedHashSet<>();
		
		if ((bodypart & ItemTemplate.SLOT_ALLDRESS) != 0)
		{
			slots.add(ItemTemplate.SLOT_ALLDRESS);
			return slots;
		}
		
		if ((bodypart & ItemTemplate.SLOT_FULL_ARMOR) != 0)
		{
			slots.add(ItemTemplate.SLOT_FULL_ARMOR);
			return slots;
		}
		
		if ((bodypart & ItemTemplate.SLOT_R_HAND) != 0)
		{
			slots.add(ItemTemplate.SLOT_R_HAND);
		}
		if ((bodypart & ItemTemplate.SLOT_L_HAND) != 0)
		{
			slots.add(ItemTemplate.SLOT_L_HAND);
		}
		if ((bodypart & ItemTemplate.SLOT_LR_HAND) != 0)
		{
			slots.add(ItemTemplate.SLOT_LR_HAND);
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
		if ((bodypart & ItemTemplate.SLOT_HEAD) != 0)
		{
			slots.add(ItemTemplate.SLOT_HEAD);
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
		
		if (slots.isEmpty())
		{
			slots.add(bodypart);
		}
		
		return slots;
	}
	
	public void onPlayerItemAdd(OnPlayerItemAdd event)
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
		final Map<Integer, Set<Integer>> playerTransmogs = PLAYER_TRANSMOGS.getOrDefault(playerObjectId, new HashMap<>());
		
		boolean newAppearanceAdded = false;
		
		for (int slot : getIndividualSlots(bodypart))
		{
			final Set<Integer> itemIds = playerTransmogs.getOrDefault(slot, new LinkedHashSet<>());
			if (itemIds.add(itemTemplate.getDisplayId()))
			{
				playerTransmogs.putIfAbsent(slot, itemIds);
				newAppearanceAdded = true;
			}
		}
		
		if (newAppearanceAdded)
		{
			PLAYER_TRANSMOGS.putIfAbsent(playerObjectId, playerTransmogs);
			player.sendPacket(new CreatureSay(null, ChatType.WHISPER, "[Grimoire d'illusions]", "Une nouvelle apparence vient d'être scellée. " + itemTemplate.getName() + " a été ajouté dans ton grimoire d'illusions."));
		}
	}
	
	/**
	 * Retire automatiquement la transmog quand un item est dropé
	 */
	private void onPlayerItemDrop(OnPlayerItemDrop event)
	{
		final Item item = event.getItem();
		if (item.getTransmogId() > 0)
		{
			item.removeTransmog();
		}
	}
	
	/**
	 * Retire automatiquement la transmog quand un item est échangé
	 */
	private void onPlayerItemTransfer(OnPlayerItemTransfer event)
	{
		final Item item = event.getItem();
		if (item.getTransmogId() > 0)
		{
			item.removeTransmog();
		}
	}
	
	private void onPlayerLogin(OnPlayerLogin event)
	{
		final Player player = event.getPlayer();
		final String owner = Config.TRANSMOG_SHARE_ACCOUNT ? player.getAccountName() : String.valueOf(player.getObjectId());
		final Map<Integer, Set<Integer>> playerTransmogs = new HashMap<>();
		final Set<Integer> favorites = new LinkedHashSet<>();
		
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement statement = con.prepareStatement(LOAD_SQL))
		{
			statement.setString(1, owner);
			try (ResultSet result = statement.executeQuery())
			{
				while (result.next())
				{
					final int itemId = result.getInt(1);
					final ItemTemplate itemTemplate = ItemData.getInstance().getTemplate(itemId);
					if (itemTemplate != null)
					{
						
						for (int slot : getIndividualSlots(itemTemplate.getBodyPart()))
						{
							final Set<Integer> itemIds = playerTransmogs.getOrDefault(slot, new LinkedHashSet<>());
							itemIds.add(itemId);
							playerTransmogs.putIfAbsent(slot, itemIds);
						}
					}
				}
			}
		}
		catch (SQLException e)
		{
			LOGGER.warning("Problem loading Transmog: " + e.getMessage());
		}
		
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement statement = con.prepareStatement(LOAD_FAVORITES_SQL))
		{
			statement.setString(1, owner);
			try (ResultSet result = statement.executeQuery())
			{
				while (result.next())
				{
					favorites.add(result.getInt(1));
				}
			}
		}
		catch (SQLException e)
		{
			LOGGER.warning("Problem loading favorites: " + e.getMessage());
		}
		
		if (!playerTransmogs.isEmpty())
		{
			PLAYER_TRANSMOGS.put(player.getObjectId(), playerTransmogs);
		}
		if (!favorites.isEmpty())
		{
			PLAYER_FAVORITES.put(player.getObjectId(), favorites);
		}
	}
	
	private void onPlayerLogout(OnPlayerLogout event)
	{
		final Player player = event.getPlayer();
		final Integer playerObjectId = player.getObjectId();
		final String owner = Config.TRANSMOG_SHARE_ACCOUNT ? player.getAccountName() : String.valueOf(player.getObjectId());
		
		final Set<Integer> allTransmogs = new HashSet<>();
		for (Set<Integer> itemIds : PLAYER_TRANSMOGS.getOrDefault(playerObjectId, Collections.emptyMap()).values())
		{
			allTransmogs.addAll(itemIds);
		}
		
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement statement = con.prepareStatement(SAVE_SQL))
		{
			for (int itemId : allTransmogs)
			{
				statement.setString(1, owner);
				statement.setInt(2, itemId);
				statement.addBatch();
			}
			statement.executeBatch();
		}
		catch (SQLException e)
		{
			LOGGER.warning("Problem saving Transmog: " + e.getMessage());
		}
		
		final Set<Integer> favorites = PLAYER_FAVORITES.getOrDefault(playerObjectId, Collections.emptySet());
		if (!favorites.isEmpty())
		{
			try (Connection con = DatabaseFactory.getConnection();
				PreparedStatement statement = con.prepareStatement(SAVE_FAVORITE_SQL))
			{
				for (int itemId : favorites)
				{
					statement.setString(1, owner);
					statement.setInt(2, itemId);
					statement.addBatch();
				}
				statement.executeBatch();
			}
			catch (SQLException e)
			{
				LOGGER.warning("Problem saving favorites: " + e.getMessage());
			}
		}
		
		PLAYER_TRANSMOGS.remove(playerObjectId);
		PLAYER_FAVORITES.remove(playerObjectId);
	}
	
	private Integer getBodypart(String event)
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
				return -1;
		}
	}
	
	private boolean isValidSlot(String slot)
	{
		switch (slot)
		{
			case "R_HAND":
			case "L_HAND":
			case "GLOVES":
			case "CHEST":
			case "LEGS":
			case "FEET":
			case "BACK":
			case "LR_HAND":
			case "FULL_ARMOR":
			case "ALLDRESS":
			case "HAIRALL":
			case "HAIR2":
			case "HAIR":
				return true;
			default:
				return false;
		}
	}
	
	public static void main(String[] args)
	{
		new Transmog();
	}
}