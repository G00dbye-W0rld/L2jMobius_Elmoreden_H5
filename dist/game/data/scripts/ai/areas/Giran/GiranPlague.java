package ai.areas.Giran;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

import org.l2jmobius.gameserver.data.xml.SkillData;
import org.l2jmobius.gameserver.managers.ZoneManager;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.item.instance.Item;
import org.l2jmobius.gameserver.model.itemcontainer.Inventory;
import org.l2jmobius.gameserver.model.skill.Skill;
import org.l2jmobius.gameserver.model.skill.enums.SkillFinishType;
import org.l2jmobius.gameserver.model.zone.type.ScriptZone;
import org.l2jmobius.gameserver.network.enums.ChatType;
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;

import ai.AbstractNpcAI;

/**
 * VERSION PROGRESSIVE v3.0 - La maladie empire avec le temps Basée sur le lore : "Ce mal ne se jette pas sur sa victime. Il s'installe." NOUVEAUTÉ v3.0 : Support de l'Antidote (item d'inventaire non consommable)
 * @author Harda
 * @version 3.0 - Ajout de l'antidote comme protection alternative
 */
public class GiranPlague extends AbstractNpcAI
{
	private static final Logger LOGGER = Logger.getLogger(GiranPlague.class.getName());
	
	// Zone IDs
	private static final int[] GIRAN_ZONE_IDS =
	{
		40000,
		40001,
		40002,
		40003,
		40004,
		40005,
		40006,
		40007,
		40008,
		40009,
		40010
	};
	
	// Items de protection
	private static final int RUTHLESS_TRIBE_MASK = 46667; // Masque équipable (HAIR/HAIR2)
	private static final int ANTIDOTE_ITEM = 46669; // Antidote dans l'inventaire (non consommable)
	
	// Skills
	private static final int PLAGUE_POISON_SKILL = 4036;
	private static final int PLAGUE_POISON_LEVEL = 3;
	private static final int PLAGUE_DOT_SKILL = 4088;
	private static final int PLAGUE_DOT_LEVEL = 3;
	
	// Timings
	private static final int CHECK_INTERVAL = 10000;
	private static final int DAMAGE_INTERVAL = 30000;
	
	// Stades de la maladie (en millisecondes dans la zone)
	private static final long STAGE_1_TIME = 0; // Immédiat - Premiers signes
	private static final long STAGE_2_TIME = 60000; // 1 minute - Essoufflement
	private static final long STAGE_3_TIME = 120000; // 2 minutes - Affaiblissement
	private static final long STAGE_4_TIME = 300000; // 5 minutes - Pustules
	
	// Cooldown pour message de protection (5 minutes)
	private static final long PROTECTION_MESSAGE_COOLDOWN = 600000;
	
	// Données des joueurs
	private static class PlagueData
	{
		long entryTime;
		int currentStage;
		long lastDamage;
		boolean hasSeenEntryMessage;
		
		PlagueData()
		{
			this.entryTime = System.currentTimeMillis();
			this.currentStage = 0;
			this.lastDamage = System.currentTimeMillis();
			this.hasSeenEntryMessage = false;
		}
	}
	
	private final Map<Integer, PlagueData> _plagueData = new HashMap<>();
	private final Set<ScriptZone> _plagueZones = new HashSet<>();
	
	// Tracking des joueurs protégés pour éviter spam
	private final Map<Integer, Long> _lastProtectionMessage = new HashMap<>();
	
	// Messages par stade (1 message unique par stade)
	private static final String[] STAGE_MESSAGES =
	{
		"", // Stage 0 - pas de message
		"Une toux sèche vous prend à la gorge...", // Stage 1 - Premiers signes
		"Votre respiration devient difficile, comme si l'air était trop lourd...", // Stage 2
		"Vos membres s'alourdissent. La fatigue vous gagne...", // Stage 3
		"Des plaques froides apparaissent sur votre peau. La peste vous ronge..." // Stage 4
	};
	
	// Messages d'entrée dans la zone
	private static final String ENTRY_MESSAGE = "Les miasmes pestilentiels de Giran vous enveloppent...";
	
	// Messages de protection (selon le type de protection)
	private static final String PROTECTION_MASK_MESSAGE = "Votre masque vous protège de la pestilence.";
	private static final String PROTECTION_ANTIDOTE_MESSAGE = "L'antidote dans votre sang neutralise les miasmes pestilentiels.";
	private static final String PROTECTION_BOTH_MESSAGE = "Votre masque et l'antidote vous offrent une protection totale contre la peste.";
	
	// Dégâts par stade
	private static final int[] STAGE_DAMAGE =
	{
		0, // Stage 0
		10, // Stage 1 - Léger
		20, // Stage 2 - Modéré
		40, // Stage 3 - Important
		60 // Stage 4 - Critique
	};
	
	private GiranPlague()
	{
		LOGGER.info("GiranPlague (Progressive v3.0): Initialisation...");
		LOGGER.info("GiranPlague: Protection - Masque ID: " + RUTHLESS_TRIBE_MASK + " | Antidote ID: " + ANTIDOTE_ITEM);
		initializeZones();
		startQuestTimer("CheckPlayers", CHECK_INTERVAL, null, null, true);
		startQuestTimer("ProcessPlague", DAMAGE_INTERVAL, null, null, true);
		LOGGER.info("GiranPlague (Progressive v3.0): " + _plagueZones.size() + " zones actives");
	}
	
	private void initializeZones()
	{
		for (int zoneId : GIRAN_ZONE_IDS)
		{
			final ScriptZone zone = ZoneManager.getInstance().getZoneById(zoneId, ScriptZone.class);
			if (zone != null)
			{
				_plagueZones.add(zone);
				LOGGER.fine("Zone " + zoneId + " ajoutée aux zones de peste");
			}
			else
			{
				LOGGER.warning("Zone " + zoneId + " non trouvée !");
			}
		}
	}
	
	@Override
	public String onEvent(String event, Npc npc, Player player)
	{
		switch (event)
		{
			case "CheckPlayers":
				checkPlayerZones();
				break;
			case "ProcessPlague":
				processPlagueEffects();
				break;
		}
		return null;
	}
	
	private void checkPlayerZones()
	{
		for (Player player : World.getInstance().getPlayers())
		{
			if ((player == null) || !player.isOnline())
			{
				continue;
			}
			
			final int playerId = player.getObjectId();
			final boolean hadData = _plagueData.containsKey(playerId);
			final boolean isInZone = isPlayerInPlagueZone(player);
			
			if (!hadData && isInZone)
			{
				onPlayerEnterZone(player);
			}
			else if (hadData && !isInZone)
			{
				onPlayerExitZone(player);
			}
			else if (hadData && isInZone)
			{
				updatePlagueStage(player);
			}
		}
	}
	
	private void onPlayerEnterZone(Player player)
	{
		final int playerId = player.getObjectId();
		
		// Vérifier si protégé
		if (isPlayerProtected(player))
		{
			// Message de protection avec cooldown pour éviter spam
			sendProtectionMessageWithCooldown(player);
			return;
		}
		
		// Créer les données de peste
		final PlagueData data = new PlagueData();
		_plagueData.put(playerId, data);
		
		// Message initial d'entrée
		sendMessage(player, ENTRY_MESSAGE);
		data.hasSeenEntryMessage = true;
		
		// Appliquer effets de base
		applyPlagueEffects(player);
	}
	
	private void onPlayerExitZone(Player player)
	{
		final int playerId = player.getObjectId();
		
		// Nettoyer les données
		removePlagueEffects(player);
		_plagueData.remove(playerId);
		_lastProtectionMessage.remove(playerId);
		
		// Message de sortie
		sendMessage(player, "L'air frais soulage vos poumons. Les effets de la peste s'estompent...");
	}
	
	private void updatePlagueStage(Player player)
	{
		final int playerId = player.getObjectId();
		final PlagueData data = _plagueData.get(playerId);
		
		if (data == null)
		{
			return;
		}
		
		// Vérifier si le joueur a acquis une protection pendant qu'il était dans la zone
		if (isPlayerProtected(player))
		{
			// Retirer les effets SILENCIEUSEMENT (pas de message de sortie)
			removePlagueEffects(player);
			_plagueData.remove(playerId);
			
			// Message de protection avec cooldown
			sendProtectionMessageWithCooldown(player);
			return;
		}
		
		final long timeInZone = System.currentTimeMillis() - data.entryTime;
		final int newStage = calculateStage(timeInZone);
		
		// Si changement de stade
		if (newStage > data.currentStage)
		{
			data.currentStage = newStage;
			
			// Message unique lors du passage au nouveau stade
			if ((newStage > 0) && (newStage < STAGE_MESSAGES.length))
			{
				sendMessage(player, STAGE_MESSAGES[newStage]);
			}
		}
	}
	
	private int calculateStage(long timeInZone)
	{
		if (timeInZone >= STAGE_4_TIME)
		{
			return 4;
		}
		if (timeInZone >= STAGE_3_TIME)
		{
			return 3;
		}
		if (timeInZone >= STAGE_2_TIME)
		{
			return 2;
		}
		if (timeInZone >= STAGE_1_TIME)
		{
			return 1;
		}
		return 0;
	}
	
	private void processPlagueEffects()
	{
		final long currentTime = System.currentTimeMillis();
		final Set<Integer> toRemove = new HashSet<>();
		
		for (Map.Entry<Integer, PlagueData> entry : _plagueData.entrySet())
		{
			final int playerId = entry.getKey();
			final PlagueData data = entry.getValue();
			final Player player = World.getInstance().getPlayer(playerId);
			
			if ((player == null) || !player.isOnline() || !isPlayerInPlagueZone(player))
			{
				toRemove.add(playerId);
				continue;
			}
			
			if (isPlayerProtected(player))
			{
				toRemove.add(playerId);
				continue;
			}
			
			// Appliquer dégâts selon le stade
			if ((currentTime - data.lastDamage) >= DAMAGE_INTERVAL)
			{
				final int damage = STAGE_DAMAGE[Math.min(data.currentStage, STAGE_DAMAGE.length - 1)];
				if ((damage > 0) && (player.getCurrentHp() > 1))
				{
					final double safeDamage = Math.min(damage, player.getCurrentHp() - 1);
					player.reduceCurrentHp(safeDamage, player, null);
				}
				
				// Réappliquer effets si nécessaire
				if (!player.isAffectedBySkill(PLAGUE_POISON_SKILL))
				{
					applyPlagueEffects(player);
				}
				
				data.lastDamage = currentTime;
			}
		}
		
		// Nettoyer les joueurs qui ont quitté
		toRemove.forEach(id ->
		{
			final Player p = World.getInstance().getPlayer(id);
			if (p != null)
			{
				removePlagueEffects(p);
			}
			_plagueData.remove(id);
		});
	}
	
	private boolean isPlayerInPlagueZone(Player player)
	{
		return _plagueZones.stream().anyMatch(zone -> zone.isCharacterInZone(player));
	}
	
	/**
	 * Vérifie si le joueur est protégé contre la peste Protection possible par : 1. Masque équipé (HAIR ou HAIR2) 2. Antidote dans l'inventaire (non consommable)
	 * @param player Le joueur à vérifier
	 * @return true si protégé, false sinon
	 */
	private boolean isPlayerProtected(Player player)
	{
		// Vérifier le masque (équipé)
		final boolean hasMask = hasMaskEquipped(player);
		
		// Vérifier l'antidote (dans l'inventaire)
		final boolean hasAntidote = hasAntidoteInInventory(player);
		
		return hasMask || hasAntidote;
	}
	
	/**
	 * Vérifie si le joueur a le masque équipé
	 */
	private boolean hasMaskEquipped(Player player)
	{
		final Item hairItem1 = player.getInventory().getPaperdollItem(Inventory.PAPERDOLL_HAIR);
		final Item hairItem2 = player.getInventory().getPaperdollItem(Inventory.PAPERDOLL_HAIR2);
		
		return ((hairItem1 != null) && (hairItem1.getId() == RUTHLESS_TRIBE_MASK)) || ((hairItem2 != null) && (hairItem2.getId() == RUTHLESS_TRIBE_MASK));
	}
	
	/**
	 * Vérifie si le joueur a l'antidote dans son inventaire L'antidote n'est PAS consommé, il suffit de l'avoir dans l'inventaire
	 */
	private boolean hasAntidoteInInventory(Player player)
	{
		return player.getInventory().getInventoryItemCount(ANTIDOTE_ITEM, -1) > 0;
	}
	
	/**
	 * Détermine le type de protection du joueur 0 = Aucune protection 1 = Masque seulement 2 = Antidote seulement 3 = Les deux
	 */
	private int getProtectionType(Player player)
	{
		final boolean hasMask = hasMaskEquipped(player);
		final boolean hasAntidote = hasAntidoteInInventory(player);
		
		if (hasMask && hasAntidote)
		{
			return 3; // Les deux
		}
		else if (hasMask)
		{
			return 1; // Masque seulement
		}
		else if (hasAntidote)
		{
			return 2; // Antidote seulement
		}
		else
		{
			return 0; // Aucune protection
		}
	}
	
	private void applyPlagueEffects(Player player)
	{
		final Skill poisonSkill = SkillData.getInstance().getSkill(PLAGUE_POISON_SKILL, PLAGUE_POISON_LEVEL);
		final Skill dotSkill = SkillData.getInstance().getSkill(PLAGUE_DOT_SKILL, PLAGUE_DOT_LEVEL);
		
		if (poisonSkill != null)
		{
			poisonSkill.applyEffects(player, player);
		}
		else
		{
			LOGGER.warning("Skill Plague Poison (ID: " + PLAGUE_POISON_SKILL + ") non trouvé !");
		}
		
		if (dotSkill != null)
		{
			dotSkill.applyEffects(player, player);
		}
		else
		{
			LOGGER.warning("Skill Plague DOT (ID: " + PLAGUE_DOT_SKILL + ") non trouvé !");
		}
	}
	
	private void removePlagueEffects(Player player)
	{
		player.stopSkillEffects(SkillFinishType.REMOVED, PLAGUE_POISON_SKILL);
		player.stopSkillEffects(SkillFinishType.REMOVED, PLAGUE_DOT_SKILL);
	}
	
	/**
	 * Envoie le message de protection avec un cooldown de 5 minutes pour éviter de spammer le joueur protégé Le message varie selon le type de protection
	 */
	private void sendProtectionMessageWithCooldown(Player player)
	{
		final int playerId = player.getObjectId();
		final long currentTime = System.currentTimeMillis();
		final Long lastMessage = _lastProtectionMessage.get(playerId);
		
		// Vérifier le cooldown
		if ((lastMessage == null) || ((currentTime - lastMessage) >= PROTECTION_MESSAGE_COOLDOWN))
		{
			// Déterminer le message selon le type de protection
			final int protectionType = getProtectionType(player);
			String message;
			
			switch (protectionType)
			{
				case 1: // Masque seulement
					message = PROTECTION_MASK_MESSAGE;
					break;
				case 2: // Antidote seulement
					message = PROTECTION_ANTIDOTE_MESSAGE;
					break;
				case 3: // Les deux
					message = PROTECTION_BOTH_MESSAGE;
					break;
				default: // Aucune protection (ne devrait pas arriver)
					return;
			}
			
			sendMessage(player, message);
			_lastProtectionMessage.put(playerId, currentTime);
		}
		// Sinon, ne rien envoyer (évite le spam)
	}
	
	private void sendMessage(Player player, String message)
	{
		player.sendPacket(new CreatureSay(null, ChatType.WHISPER, "[Peste de Giran]", message));
	}
	
	public static void main(String[] args)
	{
		new GiranPlague();
	}
}