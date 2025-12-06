package ai.areas.Giran;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

import org.l2jmobius.commons.threads.ThreadPool;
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
 * Giran Plague AI - La peste noire frappe la ville de Giran Les joueurs subissent empoisonnement et dégâts continus Protection possible via le masque Ruthless Tribe Mask (20022)
 * @author Harda
 */
public class GiranPlague extends AbstractNpcAI
{
	private static final Logger LOGGER = Logger.getLogger(GiranPlague.class.getName());
	
	// Zone IDs de Giran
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
	
	// ID du masque de protection
	private static final int RUTHLESS_TRIBE_MASK = 46667;
	
	// Skills de la peste
	private static final int PLAGUE_POISON_SKILL = 4036;
	private static final int PLAGUE_POISON_LEVEL = 8;
	private static final int PLAGUE_DOT_SKILL = 4088;
	private static final int PLAGUE_DOT_LEVEL = 8;
	
	// Timing
	private static final int PLAGUE_DAMAGE_INTERVAL = 10000; // 10 secondes
	private static final int PLAGUE_DAMAGE_AMOUNT = 40;
	private static final int POISON_MESSAGE_DELAY = 1000; // 1 seconde
	
	// Stockage des joueurs affectés
	private final Map<Integer, Set<String>> _playerMessages = new HashMap<>();
	private final Map<Integer, Long> _lastDamageTime = new HashMap<>();
	private final Set<Integer> _poisonedPlayers = new HashSet<>();
	private final Set<ScriptZone> _plagueZones = new HashSet<>();
	
	// Messages
	private static final String[] ENTRY_MESSAGES =
	{
		"L'air putride de Giran vous prend à la gorge...",
		"Une odeur de mort et de maladie envahit vos narines...",
		"Les miasmes de la peste vous entourent..."
	};
	
	private static final String[] POISON_MESSAGES =
	{
		"Vous sentez le poison courir dans vos veines...",
		"Votre corps s'affaiblit sous l'effet de la maladie...",
		"La peste ronge votre organisme..."
	};
	
	private static final String[] PROTECTED_MESSAGES =
	{
		"Votre masque vous protège des miasmes pestilentiels...",
		"L'air filtré par votre masque vous sauve de la contagion...",
		"Grâce à votre protection, vous résistez à la peste..."
	};
	
	private static final String[] EXIT_MESSAGES =
	{
		"L'air frais vous redonne des forces...",
		"Vous quittez enfin cette atmosphère malsaine...",
		"Les effets de la peste s'estompent lentement..."
	};
	
	private GiranPlague()
	{
		LOGGER.info("GiranPlague: Initialisation du script...");
		
		// Récupérer les zones et démarrer la surveillance
		initializeZones();
		
		// Timer principal pour les effets
		startQuestTimer("PlagueEffect", PLAGUE_DAMAGE_INTERVAL, null, null, true);
		
		// Timer de surveillance des joueurs
		startQuestTimer("CheckPlayers", 2000, null, null, true);
		
		LOGGER.info("GiranPlague: Script initialisé avec " + _plagueZones.size() + " zones");
	}
	
	private void initializeZones()
	{
		for (int zoneId : GIRAN_ZONE_IDS)
		{
			final ScriptZone zone = ZoneManager.getInstance().getZoneById(zoneId, ScriptZone.class);
			if (zone != null)
			{
				_plagueZones.add(zone);
				LOGGER.info("GiranPlague: Zone " + zoneId + " trouvée et ajoutée");
			}
			else
			{
				LOGGER.warning("GiranPlague: Zone " + zoneId + " non trouvée!");
			}
		}
	}
	
	@Override
	public String onEvent(String event, Npc npc, Player player)
	{
		switch (event)
		{
			case "PlagueEffect":
				processPlagueEffects();
				break;
			
			case "CheckPlayers":
				checkPlayerZones();
				break;
			
			default:
				if (event.startsWith("PoisonMessage_"))
				{
					handlePoisonMessage(event);
				}
				break;
		}
		return null;
	}
	
	private void checkPlayerZones()
	{
		// Parcourir tous les joueurs connectés
		for (Player player : World.getInstance().getPlayers())
		{
			if ((player == null) || !player.isOnline())
			{
				continue;
			}
			
			final int playerId = player.getObjectId();
			final boolean wasInZone = _lastDamageTime.containsKey(playerId);
			final boolean isInZone = isPlayerInPlagueZone(player);
			
			// Joueur entre dans la zone
			if (!wasInZone && isInZone)
			{
				onPlayerEnterZone(player);
			}
			// Joueur quitte la zone
			else if (wasInZone && !isInZone)
			{
				onPlayerExitZone(player);
			}
		}
	}
	
	private void onPlayerEnterZone(Player player)
	{
		final int playerId = player.getObjectId();
		
		// Vérifier protection
		if (isPlayerProtected(player))
		{
			sendRandomMessage(player, PROTECTED_MESSAGES, "PROTECTION");
			return;
		}
		
		// Appliquer effets
		applyPlagueEffects(player);
		sendRandomMessage(player, ENTRY_MESSAGES, "ENTRY");
		
		// Initialiser timers
		_lastDamageTime.put(playerId, System.currentTimeMillis());
		
		// Programmer message empoisonnement
		ThreadPool.schedule(() ->
		{
			final Player p = World.getInstance().getPlayer(playerId);
			if ((p != null) && p.isOnline() && isPlayerInPlagueZone(p) && !isPlayerProtected(p))
			{
				sendPoisonMessage(p);
				_poisonedPlayers.add(playerId);
			}
		}, POISON_MESSAGE_DELAY);
	}
	
	private void onPlayerExitZone(Player player)
	{
		final int playerId = player.getObjectId();
		
		// Nettoyer
		removePlagueEffects(player);
		_lastDamageTime.remove(playerId);
		_playerMessages.remove(playerId);
		_poisonedPlayers.remove(playerId);
		
		sendRandomMessage(player, EXIT_MESSAGES, "EXIT");
	}
	
	private void processPlagueEffects()
	{
		final long currentTime = System.currentTimeMillis();
		final Set<Integer> toRemove = new HashSet<>();
		
		for (Map.Entry<Integer, Long> entry : _lastDamageTime.entrySet())
		{
			final int playerId = entry.getKey();
			final long lastDamage = entry.getValue();
			
			if ((currentTime - lastDamage) >= PLAGUE_DAMAGE_INTERVAL)
			{
				final Player player = World.getInstance().getPlayer(playerId);
				
				if ((player != null) && player.isOnline() && isPlayerInPlagueZone(player))
				{
					if (!isPlayerProtected(player))
					{
						// Dégâts
						player.reduceCurrentHp(PLAGUE_DAMAGE_AMOUNT, player, null);
						
						// Réappliquer effets si nécessaire
						if (!player.isAffectedBySkill(PLAGUE_POISON_SKILL))
						{
							applyPlagueEffects(player);
						}
						
						_lastDamageTime.put(playerId, currentTime);
					}
					else
					{
						toRemove.add(playerId);
					}
				}
				else
				{
					toRemove.add(playerId);
				}
			}
		}
		
		// Nettoyer
		for (int playerId : toRemove)
		{
			_lastDamageTime.remove(playerId);
			_playerMessages.remove(playerId);
			_poisonedPlayers.remove(playerId);
		}
	}
	
	private void handlePoisonMessage(String event)
	{
		try
		{
			final int playerId = Integer.parseInt(event.substring("PoisonMessage_".length()));
			final Player player = World.getInstance().getPlayer(playerId);
			
			if ((player != null) && player.isOnline() && isPlayerInPlagueZone(player) && !isPlayerProtected(player))
			{
				sendPoisonMessage(player);
				_poisonedPlayers.add(playerId);
			}
		}
		catch (NumberFormatException e)
		{
			LOGGER.warning("GiranPlague: Erreur parsing ID: " + e.getMessage());
		}
	}
	
	private boolean isPlayerInPlagueZone(Player player)
	{
		for (ScriptZone zone : _plagueZones)
		{
			if (zone.isCharacterInZone(player))
			{
				return true;
			}
		}
		return false;
	}
	
	private boolean isPlayerProtected(Player player)
	{
		final Item hairItem1 = player.getInventory().getPaperdollItem(Inventory.PAPERDOLL_HAIR);
		final Item hairItem2 = player.getInventory().getPaperdollItem(Inventory.PAPERDOLL_HAIR2);
		
		return ((hairItem1 != null) && (hairItem1.getId() == RUTHLESS_TRIBE_MASK)) || ((hairItem2 != null) && (hairItem2.getId() == RUTHLESS_TRIBE_MASK));
	}
	
	private void applyPlagueEffects(Player player)
	{
		final Skill poisonSkill = SkillData.getInstance().getSkill(PLAGUE_POISON_SKILL, PLAGUE_POISON_LEVEL);
		final Skill dotSkill = SkillData.getInstance().getSkill(PLAGUE_DOT_SKILL, PLAGUE_DOT_LEVEL);
		
		if (poisonSkill != null)
		{
			poisonSkill.applyEffects(player, player);
		}
		
		if (dotSkill != null)
		{
			dotSkill.applyEffects(player, player);
		}
	}
	
	private void removePlagueEffects(Player player)
	{
		player.stopSkillEffects(SkillFinishType.REMOVED, PLAGUE_POISON_SKILL);
		player.stopSkillEffects(SkillFinishType.REMOVED, PLAGUE_DOT_SKILL);
	}
	
	private void sendPoisonMessage(Player player)
	{
		final String message = POISON_MESSAGES[getRandom(POISON_MESSAGES.length)];
		player.sendPacket(new CreatureSay(null, ChatType.WHISPER, "[Peste de Giran]", message));
	}
	
	private void sendRandomMessage(Player player, String[] messages, String messageType)
	{
		final int playerId = player.getObjectId();
		final Set<String> playerMsgSet = _playerMessages.computeIfAbsent(playerId, k -> new HashSet<>());
		
		final String message = messages[getRandom(messages.length)];
		final String messageKey = messageType + "_" + message.hashCode();
		
		if (playerMsgSet.add(messageKey))
		{
			player.sendPacket(new CreatureSay(null, ChatType.WHISPER, "[Peste de Giran]", message));
			
			if (playerMsgSet.size() > 20)
			{
				playerMsgSet.clear();
			}
		}
	}
	
	public static void main(String[] args)
	{
		new GiranPlague();
	}
}