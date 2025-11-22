package ai.areas.Schuttgart;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.gameserver.managers.PunishmentManager;
import org.l2jmobius.gameserver.managers.ZoneManager;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.item.instance.Item;
import org.l2jmobius.gameserver.model.itemcontainer.Inventory;
import org.l2jmobius.gameserver.model.punishment.PunishmentAffect;
import org.l2jmobius.gameserver.model.punishment.PunishmentTask;
import org.l2jmobius.gameserver.model.punishment.PunishmentType;
import org.l2jmobius.gameserver.model.zone.type.JailZone;
import org.l2jmobius.gameserver.model.zone.type.ScriptZone;
import org.l2jmobius.gameserver.network.enums.ChatType;
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;
import org.l2jmobius.gameserver.network.serverpackets.MagicSkillUse;
import org.l2jmobius.gameserver.util.LocationUtil;

import ai.AbstractNpcAI;

/**
 * Schuttgart Martial Law AI - Loi martiale dans la cité-prison du Nord Ambiance : Prison glacée sous le regard de Freya, la Reine des Glaces Tout joueur portant une arme sera arrêté par les gardes du Conseil Pénitentiaire
 * @author Harda
 */
public class SchuttgartMartialLaw extends AbstractNpcAI
{
	private static final Logger LOGGER = Logger.getLogger(SchuttgartMartialLaw.class.getName());
	
	// Zone IDs de Schuttgart (à adapter selon votre configuration)
	private static final int[] SCHUTTGART_ZONE_IDS =
	{
		
		50001, // Place du Conseil
	
	};
	
	// NPC ID - Garde du Conseil Pénitentiaire (à adapter selon votre NPC)
	private static final int GUARD_ID = 900051; // Sentinelle de Schuttgart
	
	// Configuration
	private static final int CHECK_INTERVAL = 5000; // Vérification toutes les 5 secondes
	private static final int WARNING_DELAY = 10000; // Délai avant arrestation (10 secondes)
	private static final int JAIL_TIME = 300; // Temps de prison en secondes (5 minutes)
	private static final int GRACE_PERIOD = 10000; // Période de grâce à l'entrée (10 secondes)
	private static final int GUARD_DESPAWN_DELAY = 60000; // Gardes disparaissent après 60 secondes
	
	// Stockage
	private final Set<ScriptZone> _martialZones = new HashSet<>();
	private final Map<Integer, Long> _playerEntryTime = new HashMap<>();
	private final Map<Integer, Boolean> _playerWarned = new HashMap<>();
	private final Set<Integer> _playersInZone = new HashSet<>();
	private final Map<Integer, Npc> _spawnedGuards = new HashMap<>();
	
	// Messages d'entrée - Ambiance glaciale et oppressante
	private static final String[] ENTRY_MESSAGES =
	{
		"Le froid mordant de Schuttgart vous saisit. Des gardes scrutent chaque mouvement.",
		"Vous entrez dans la cité-prison du Nord. Le port d'arme est interdit sous peine d'emprisonnement.",
		"Un vent glacial souffle entre les murailles. Des silhouettes armées patrouillent en silence.",
		"Bienvenue à Schuttgart, la prison éternelle. Ici, seuls les geôliers portent les armes.",
		"Les pavés de marbre noir sont couverts de givre. L'autorité du Conseil Pénitentiaire règne ici."
	};
	
	// Messages d'avertissement - Menace directe
	private static final String[] WARNING_MESSAGES =
	{
		"HALTE! Déposez votre arme immédiatement! C'est un ordre du Conseil Pénitentiaire!",
		"Un garde hurle : 'Arme au sol, maintenant! Ou vous rejoindrez les forçats!'",
		"Des sentinelles vous encerclent : 'Baissez votre arme, criminel! Dernier avertissement!'",
		"ALERTE! Port d'arme illégal! Les gardes se rapprochent, mains sur leurs épées!"
	};
	
	// Messages d'arrestation - Violence et désespoir
	private static final String[] ARREST_MESSAGES =
	{
		"Des gardes surgissent et vous plaquent violemment au sol! Vous êtes traîné vers les cachots!",
		"Un garde nain vous frappe à la nuque. Tout devient noir. Vous vous réveillez en cellule...",
		"Vous êtes enchaîné et jeté dans une charrette. Direction : le Gel Éternel.",
		"Les geôliers vous maîtrisent sans pitié. 'Un de plus pour les mines...' Vous êtes emprisonné!",
		"Trop tard. Des mains de fer vous saisissent. Bienvenue parmi les condamnés de Schuttgart."
	};
	
	// Messages de sortie
	private static final String[] EXIT_MESSAGES =
	{
		"Vous quittez l'emprise glacée de Schuttgart. L'air devient plus respirable.",
		"Les regards des gardes s'éloignent. Vous pouvez à nouveau porter vos armes.",
		"Le froid s'atténue légèrement. Vous êtes hors du périmètre carcéral.",
		"Les murailles de la cité-prison disparaissent derrière vous. Vous êtes libre... pour l'instant."
	};
	
	// Messages d'ambiance - Lore et atmosphère
	private static final String[] AMBIENT_COLD =
	{
		"Un vent glacial balaie les rues. On dit que c'est le souffle de Freya...",
		"La neige tombe sans fin. Les anciens racontent qu'elle est tombée depuis la malédiction.",
		"Le froid pénètre jusqu'aux os. Cette ville était autrefois prospère, avant l'hiver éternel.",
		"Des cristaux de glace se forment sur les murs. Les Nains disent que la Reine des Glaces veille."
	};
	
	private static final String[] AMBIENT_PRISON =
	{
		"Des chaînes cliquètent au loin. Un convoi de prisonniers traverse la place...",
		"Un garde crie : 'Cellule 47, extraction dans dix minutes! Préparez les forçats!'",
		"Le bruit sourd d'un marteau résonne. Les forges servent désormais d'arènes de sang.",
		"Un prisonnier enchaîné passe près de vous, le regard vide. Il murmure : 'Personne ne s'échappe...'",
		"Des geôliers patrouillent en silence. Leurs bottes crissent sur le givre."
	};
	
	private static final String[] AMBIENT_FREYA =
	{
		"Un symbole étrange brille faiblement sur un mur glacé... On dirait un flocon de neige.",
		"Vous entendez un murmure dans le vent : '...Elle attend... dans les profondeurs...'",
		"Un mendiant vous saisit le bras : 'N'allez jamais au Gel Éternel! Elle y dort!'",
		"Les gardes murmurent nerveusement : 'Encore des disparitions cette nuit... Le dernier niveau...'",
		"Un frisson vous parcourt. L'air semble vibrer d'une présence ancienne et glaciale."
	};
	
	private static final String[] AMBIENT_DESPAIR =
	{
		"Un cri déchirant résonne depuis les souterrains. Puis le silence retombe.",
		"Des corbeaux noirs perchés sur les toits vous observent fixement.",
		"Le Conseil Pénitentiaire a placardé une nouvelle affiche : 'DISCIPLINE - OBÉISSANCE - SURVIE'",
		"Un orc décharné tend la main : 'De la nourriture... S'il vous plaît... Avant qu'ils me reprennent...'",
		"L'odeur de la peur et du désespoir imprègne chaque pierre de cette cité maudite."
	};
	
	// Phrases des gardes lors de l'arrestation
	private static final String[] GUARD_SHOUTS =
	{
		"Au nom du Conseil Pénitentiaire, vous êtes en état d'arrestation!",
		"Encore un rebelle! Emmenez-le aux cachots!",
		"Tu croyais défier nos lois? Bienvenue en enfer!",
		"Un de plus pour les mines du Gel Éternel...",
		"Résistance inutile! Les chaînes t'attendent!"
	};
	
	private SchuttgartMartialLaw()
	{
		LOGGER.info("SchuttgartMartialLaw: Initialisation du régime carcéral...");
		
		initializeZones();
		
		// Timers
		startQuestTimer("CheckWeapons", CHECK_INTERVAL, null, null, true);
		startQuestTimer("CheckPlayerZones", 2000, null, null, true);
		startQuestTimer("AmbientCold", 600000, null, null, true); // Toutes les 10 minutes
		startQuestTimer("AmbientPrison", 300000, null, null, true); // Toutes les 5 minutes
		startQuestTimer("AmbientFreya", 1200000, null, null, true); // Toutes les 20 minutes
		startQuestTimer("AmbientDespair", 600000, null, null, true); // Toutes les 10 min
		startQuestTimer("Cleanup", 60000, null, null, true); // nettoyage toutes les 60 secondes
		
		LOGGER.info("SchuttgartMartialLaw: Conseil Pénitentiaire actif sur " + _martialZones.size() + " zones");
	}
	
	private void initializeZones()
	{
		for (int zoneId : SCHUTTGART_ZONE_IDS)
		{
			final ScriptZone zone = ZoneManager.getInstance().getZoneById(zoneId, ScriptZone.class);
			if (zone != null)
			{
				_martialZones.add(zone);
				LOGGER.info("SchuttgartMartialLaw: Zone " + zoneId + " sous surveillance");
			}
			else
			{
				LOGGER.warning("SchuttgartMartialLaw: Zone " + zoneId + " introuvable!");
			}
		}
	}
	
	@Override
	public String onEvent(String event, Npc npc, Player player)
	{
		switch (event)
		{
			case "CheckWeapons":
				checkAllPlayersWeapons();
				break;
			
			case "CheckPlayerZones":
				monitorPlayerZones();
				break;
			
			case "AmbientCold":
				broadcastAmbientMessages(AMBIENT_COLD);
				break;
			
			case "AmbientPrison":
				broadcastAmbientMessages(AMBIENT_PRISON);
				break;
			
			case "AmbientFreya":
				broadcastAmbientMessages(AMBIENT_FREYA);
				break;
			
			case "AmbientDespair":
				broadcastAmbientMessages(AMBIENT_DESPAIR);
				break;
			
			default:
				if (event.startsWith("DespawnGuard_"))
				{
					handleGuardDespawn(event);
				}
				break;
			case "Cleanup":
			{
				// Retirer les joueurs déconnectés ou sortis de zone
				_playersInZone.removeIf(id -> World.getInstance().getPlayer(id) == null);
				_playerEntryTime.keySet().removeIf(id -> !_playersInZone.contains(id));
				_playerWarned.keySet().removeIf(id -> !_playersInZone.contains(id));
				_spawnedGuards.keySet().removeIf(id -> !_playersInZone.contains(id));
				break;
			}
		}
		return null;
	}
	
	private void monitorPlayerZones()
	{
		for (Player player : World.getInstance().getPlayers())
		{
			if (player.isGM() || player.isInvisible() || player.isInOlympiadMode() || player.inObserverMode())
			{
				continue;
			}
			
			if ((player == null) || !player.isOnline() || player.isGM())
			{
				continue;
			}
			
			final int playerId = player.getObjectId();
			final boolean wasInZone = _playersInZone.contains(playerId);
			final boolean isInZone = isPlayerInMartialZone(player);
			
			if (!wasInZone && isInZone)
			{
				onPlayerEnterZone(player);
			}
			else if (wasInZone && !isInZone)
			{
				onPlayerExitZone(player);
			}
		}
	}
	
	private void onPlayerEnterZone(Player player)
	{
		final int playerId = player.getObjectId();
		
		_playersInZone.add(playerId);
		_playerEntryTime.put(playerId, System.currentTimeMillis());
		_playerWarned.put(playerId, false);
		
		// Message d'entrée dramatique
		sendColoredMessage(player, ENTRY_MESSAGES[getRandom(ENTRY_MESSAGES.length)], ChatType.BATTLEFIELD);
		
		// Vérification après période de grâce
		ThreadPool.schedule(() ->
		{
			final Player p = World.getInstance().getPlayer(playerId);
			if ((p != null) && p.isOnline() && isPlayerInMartialZone(p))
			{
				checkPlayerWeapon(p, true);
			}
		}, GRACE_PERIOD);
	}
	
	private void onPlayerExitZone(Player player)
	{
		final int playerId = player.getObjectId();
		
		_playersInZone.remove(playerId);
		_playerEntryTime.remove(playerId);
		_playerWarned.remove(playerId);
		
		// Despawn garde si présent
		final Npc guard = _spawnedGuards.remove(playerId);
		if ((guard != null) && !guard.isDead())
		{
			guard.deleteMe();
		}
		
		sendColoredMessage(player, EXIT_MESSAGES[getRandom(EXIT_MESSAGES.length)], ChatType.GENERAL);
	}
	
	private void checkAllPlayersWeapons()
	{
		for (int playerId : new HashSet<>(_playersInZone))
		{
			final Player player = World.getInstance().getPlayer(playerId);
			if (player.isGM() || player.isInvisible() || player.isInOlympiadMode() || player.inObserverMode())
			{
				continue;
			}
			
			if ((player == null) || !player.isOnline() || player.isGM())
			{
				_playersInZone.remove(playerId);
				continue;
			}
			
			if (isPlayerInMartialZone(player))
			{
				checkPlayerWeapon(player, false);
			}
		}
	}
	
	private void checkPlayerWeapon(Player player, boolean isFirstCheck)
	{
		final int playerId = player.getObjectId();
		
		// Vérifier période de grâce
		final Long entryTime = _playerEntryTime.get(playerId);
		if ((entryTime != null) && ((System.currentTimeMillis() - entryTime) < GRACE_PERIOD))
		{
			return;
		}
		
		// Vérifier arme équipée
		if (hasWeaponEquipped(player))
		{
			final Boolean warned = _playerWarned.get(playerId);
			
			if ((warned == null) || !warned)
			{
				// Spawn garde + avertissement
				spawnGuardNearPlayer(player);
				sendWarning(player);
				_playerWarned.put(playerId, true);
				
				// Arrestation programmée
				ThreadPool.schedule(() ->
				{
					final Player p = World.getInstance().getPlayer(playerId);
					if ((p != null) && p.isOnline() && isPlayerInMartialZone(p) && hasWeaponEquipped(p))
					{
						arrestPlayer(p);
					}
				}, WARNING_DELAY);
			}
		}
		else
		{
			_playerWarned.put(playerId, false);
		}
	}
	
	private void spawnGuardNearPlayer(Player player)
	{
		final int playerId = player.getObjectId();
		
		// Despawn ancien garde si présent
		final Npc oldGuard = _spawnedGuards.get(playerId);
		if ((oldGuard != null) && !oldGuard.isDead())
		{
			oldGuard.deleteMe();
		}
		
		// Choisir type de garde aléatoire
		final int guardId = GUARD_ID;
		
		// Position proche du joueur (2-3 mètres)
		final int distance = 150 + getRandom(100); // 150-250 unités
		final double angle = Math.random() * 2 * Math.PI;
		final int x = player.getX() + (int) (distance * Math.cos(angle));
		final int y = player.getY() + (int) (distance * Math.sin(angle));
		final int z = player.getZ();
		
		// Spawn le garde
		final Npc guard = addSpawn(guardId, x, y, z, 0, false, GUARD_DESPAWN_DELAY, true);
		
		if (guard != null)
		{
			_spawnedGuards.put(playerId, guard);
			
			// Le garde regarde le joueur
			guard.setHeading(LocationUtil.calculateHeadingFrom(guard, player));
			guard.broadcastInfo();
			
			// Animation d'aggro (optionnel)
			guard.setRunning();
			
			// Le garde crie
			ThreadPool.schedule(() ->
			{
				if ((guard != null) && !guard.isDead())
				{
					final String shout = GUARD_SHOUTS[getRandom(GUARD_SHOUTS.length)];
					guard.broadcastPacket(new CreatureSay(guard, ChatType.NPC_SHOUT, guard.getName(), shout));
				}
			}, 500);
			
			LOGGER.info("SchuttgartMartialLaw: Garde spawné près de " + player.getName());
		}
	}
	
	private boolean hasWeaponEquipped(Player player)
	{
		final Item rightHand = player.getInventory().getPaperdollItem(Inventory.PAPERDOLL_RHAND);
		final Item leftHand = player.getInventory().getPaperdollItem(Inventory.PAPERDOLL_LHAND);
		
		if ((rightHand != null) && rightHand.isWeapon())
		{
			return true;
		}
		
		if ((leftHand != null) && leftHand.isWeapon())
		{
			return true;
		}
		
		return false;
	}
	
	private void sendWarning(Player player)
	{
		final String message = WARNING_MESSAGES[getRandom(WARNING_MESSAGES.length)];
		player.sendPacket(new CreatureSay(null, ChatType.CRITICAL_ANNOUNCE, "[CONSEIL PÉNITENTIAIRE]", message));
		
		// Effet visuel d'alerte (skill rouge)
		player.broadcastPacket(new MagicSkillUse(player, player, 5104, 1, 1000, 0));
		
		LOGGER.info("SchuttgartMartialLaw: Avertissement à " + player.getName());
	}
	
	private void arrestPlayer(Player player)
	{
		if (player.isGM())
		{
			return;
		}
		
		// Message d'arrestation
		final String arrestMsg = ARREST_MESSAGES[getRandom(ARREST_MESSAGES.length)];
		player.sendPacket(new CreatureSay(null, ChatType.CRITICAL_ANNOUNCE, "[ARRESTATION]", arrestMsg));
		
		// Le garde exécute l'arrestation
		final Npc guard = _spawnedGuards.get(player.getObjectId());
		if ((guard != null) && !guard.isDead())
		{
			// Animation de stun
			player.broadcastPacket(new MagicSkillUse(guard, player, 4068, 12, 1000, 0));
			
			ThreadPool.schedule(() ->
			{
				if (!guard.isDead())
				{
					guard.deleteMe();
				}
			}, 2000);
		}
		
		// Log détaillé
		final String logMessage = "Schuttgart Martial Law: " + player.getName() + " [Lvl " + player.getLevel() + "] arrested for weapon violation in prison city";
		LOGGER.warning(logMessage);
		
		// Emprisonnement
		final long jailTime = System.currentTimeMillis() + (JAIL_TIME * 1000L);
		PunishmentManager.getInstance().startPunishment(new PunishmentTask(player.getObjectId(), PunishmentAffect.CHARACTER, PunishmentType.JAIL, jailTime, "Port d'arme illégal en zone carcérale (Schuttgart - Conseil Pénitentiaire)", getClass().getSimpleName()));
		
		// Téléportation différée
		ThreadPool.schedule(() ->
		{
			final Player p = World.getInstance().getPlayer(player.getObjectId());
			if ((p != null) && p.isOnline())
			{
				p.teleToLocation(JailZone.getLocationIn(), true);
				p.sendMessage("═══════════════════════════════════════");
				p.sendMessage("CONDAMNATION DU CONSEIL PÉNITENTIAIRE");
				p.sendMessage("Durée : " + (JAIL_TIME / 60) + " minutes");
				p.sendMessage("Motif : Port d'arme en zone interdite");
				p.sendMessage("Que le froid de Schuttgart vous glace l'âme.");
				p.sendMessage("═══════════════════════════════════════");
			}
		}, 2000);
		
		// Nettoyage
		_playersInZone.remove(player.getObjectId());
		_playerEntryTime.remove(player.getObjectId());
		_playerWarned.remove(player.getObjectId());
		_spawnedGuards.remove(player.getObjectId());
	}
	
	private void broadcastAmbientMessages(String[] messages)
	{
		// Sélectionner un message aléatoire
		final String message = messages[getRandom(messages.length)];
		
		// Envoyer à 30% des joueurs dans la zone (pour éviter le spam)
		for (int playerId : new HashSet<>(_playersInZone))
		{
			if (getRandom(100) < 30) // 30% de chance
			{
				final Player player = World.getInstance().getPlayer(playerId);
				if ((player != null) && player.isOnline())
				{
					player.sendPacket(new CreatureSay(null, ChatType.WHISPER, "[Schuttgart]", message));
				}
			}
		}
	}
	
	private boolean isPlayerInMartialZone(Player player)
	{
		for (ScriptZone zone : _martialZones)
		{
			if (zone.isCharacterInZone(player))
			{
				return true;
			}
		}
		return false;
	}
	
	private void sendColoredMessage(Player player, String message, ChatType type)
	{
		player.sendPacket(new CreatureSay(null, type, "[Schuttgart]", message));
	}
	
	private void handleGuardDespawn(String event)
	{
		try
		{
			final int playerId = Integer.parseInt(event.substring("DespawnGuard_".length()));
			final Npc guard = _spawnedGuards.remove(playerId);
			
			if ((guard != null) && !guard.isDead())
			{
				guard.deleteMe();
			}
		}
		catch (NumberFormatException e)
		{
			LOGGER.warning("SchuttgartMartialLaw: Erreur despawn garde: " + e.getMessage());
		}
	}
	
	public static void main(String[] args)
	{
		new SchuttgartMartialLaw();
	}
}