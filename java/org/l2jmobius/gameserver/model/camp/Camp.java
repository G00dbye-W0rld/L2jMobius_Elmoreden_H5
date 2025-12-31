package org.l2jmobius.gameserver.model.camp;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledFuture;

import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.commons.util.Rnd;
import org.l2jmobius.gameserver.ai.Intention;
import org.l2jmobius.gameserver.data.xml.NpcData;
import org.l2jmobius.gameserver.model.Location;
import org.l2jmobius.gameserver.model.Spawn;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Attackable;
import org.l2jmobius.gameserver.model.actor.Creature;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.actor.templates.NpcTemplate;
import org.l2jmobius.gameserver.model.events.EventType;
import org.l2jmobius.gameserver.model.events.holders.actor.creature.OnCreatureDeath;
import org.l2jmobius.gameserver.model.events.listeners.ConsumerEventListener;
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.model.item.instance.Item;
import org.l2jmobius.gameserver.network.enums.ChatType;
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;

/**
 * Système de campement de survie pour Elmoreden
 * @author Harda (v2.1 - Guard NPC + Attack warnings + Tunable attack frequency + Merchant cleanup fix)
 */
public class Camp
{
	// Gestionnaire centralisé des camps par joueur
	private static final Map<Integer, Camp> PLAYER_CAMPS = new ConcurrentHashMap<>();
	
	// Task de nettoyage automatique des camps inactifs
	private static ScheduledFuture<?> _globalCleanupTask;
	
	// Status du campement
	private enum CampStatus
	{
		EMPTY,
		WOOD_PLACED,
		FIRE_LIT,
		TENT_SETUP
	}
	
	// Configuration des NPCs
	private static final int FIRE_NPC_ID = 900201;
	private static final int TENT_NPC_ID = 900202;
	private static final int MERCHANT_NPC_ID = 900206; // NPC marchand itinérant
	private static final int GUARD_NPC_ID = 900010; // NPC garde/protecteur du camp
	
	// Configuration des items requis
	private static final int WOOD_ITEM_ID = 1864;
	private static final int WOOD_AMOUNT = 5;
	private static final int FLINT_ITEM_ID = 1871;
	private static final int CLOTH_ITEM_ID = 1867;
	
	// Configuration des mobs d'attaque (4 tiers par type)
	private static final int[] BRIGAND_IDS =
	{
		900214,
		900224,
		900234,
		900204
	};
	private static final int[] WOLF_IDS =
	{
		900215,
		900225,
		900235,
		900205
	};
	private static final int[] GHOST_IDS =
	{
		900213,
		900223,
		900233,
		900203
	};
	
	// Configuration des boss rares (1 par tier)
	private static final int[] RARE_BOSS_IDS =
	{
		900216,
		900226,
		900236,
		900246
	};
	
	// Paramètres du camp
	private static final int CAMP_EFFECT_RANGE = 250;
	private static final int MAX_RANGE_FROM_CAMP = 300;
	private static final double HP_REGEN_RATE = 1.15; // +15%
	private static final double MP_REGEN_RATE = 1.15; // +15%
	private static final int GUARD_SPAWN_RADIUS = 100; // Distance du spawn du garde
	
	// ═══════════════════════════════════════════════════════════════
	// CONFIGURATION DES ATTAQUES - FACILEMENT MODIFIABLE
	// ═══════════════════════════════════════════════════════════════
	private static final long ATTACK_CHECK_INTERVAL = 10 * 60 * 1000; // Interval entre chaque vérification (10 min)
	private static final long ATTACK_WARNING_TIME = 2 * 60 * 1000; // Avertissement 2 min avant (NE PAS MODIFIER)
	private static final int ATTACK_CHANCE = 10; // 10% de chance d'attaque normale à chaque check
	private static final int STORM_CHANCE = 15; // 15% de chance de tempête
	private static final int RARE_BOSS_CHANCE = 5; // 5% de chance de boss rare
	// Total des chances = 30% qu'il se passe quelque chose, 70% rien
	// ═══════════════════════════════════════════════════════════════
	
	// Paramètres de gestion des mobs
	private static final long MOB_IDLE_DESPAWN_TIME = 5 * 60 * 1000; // 5 minutes sans combat
	private static final int MOB_MAX_DISTANCE = 3000; // Distance max avant abandon
	private static final long MOB_CLEANUP_CHECK_INTERVAL = 60 * 1000; // Check toutes les minutes
	private static final long MOB_DESPAWN_DELAY = 10 * 60 * 1000; // Despawn auto après 10 minutes
	
	// Paramètres du marchand
	private static final long MERCHANT_SPAWN_DELAY = 2 * 60 * 1000; // 2 minutes après attaque
	private static final long MERCHANT_DURATION = 10 * 60 * 1000; // 10 minutes de présence
	
	// Paramètres de respawn
	private static final int RESPAWN_OFFSET_RANGE = 150;
	private static final long RESPAWN_COOLDOWN = 30 * 60 * 1000; // 30 minutes
	
	// Durées principales
	private static final long FIRE_DURATION = 45 * 60 * 1000; // 45 minutes
	private static final long TENT_DURATION = 90 * 60 * 1000; // 90 minutes
	
	// Paramètres de nettoyage automatique
	private static final long INACTIVE_CAMP_CLEANUP_TIME = 2 * 60 * 60 * 1000; // 2 heures
	private static final long CLEANUP_CHECK_INTERVAL = 30 * 60 * 1000; // Check toutes les 30 min
	
	// État du camp
	private CampStatus _status = CampStatus.EMPTY;
	private final List<Npc> _npcs = new ArrayList<>();
	private final List<Attackable> _spawnedMobs = new CopyOnWriteArrayList<>();
	private final Map<Integer, Spawn> _mobSpawns = new ConcurrentHashMap<>();
	private Player _owner;
	private ScheduledFuture<?> _expirationTask;
	private ScheduledFuture<?> _regenTask;
	private ScheduledFuture<?> _attackCheckTask;
	private ScheduledFuture<?> _mobCleanupTask;
	private ScheduledFuture<?> _merchantDespawnTask;
	private ScheduledFuture<?> _attackWarningTask; // NOUVEAU: Task pour l'avertissement
	private Npc _merchantNpc;
	private Npc _guardNpc; // NOUVEAU: Référence au garde
	private long _creationTime;
	private long _lastActivityTime = System.currentTimeMillis();
	private boolean _isActive = false;
	private long _lastRespawnTime = 0;
	private long _lastAttackTime = 0;
	private boolean _stormActive = false;
	private boolean _attackWarningGiven = false; // NOUVEAU: Pour éviter spam avertissements
	
	/**
	 * Initialise le système de nettoyage global
	 */
	public static void initialize()
	{
		if (_globalCleanupTask == null)
		{
			_globalCleanupTask = ThreadPool.scheduleAtFixedRate(Camp::cleanupInactiveCamps, CLEANUP_CHECK_INTERVAL, CLEANUP_CHECK_INTERVAL);
		}
	}
	
	/**
	 * Nettoie les camps inactifs depuis trop longtemps
	 */
	private static void cleanupInactiveCamps()
	{
		final long currentTime = System.currentTimeMillis();
		final List<Integer> campsToRemove = new ArrayList<>();
		
		for (Map.Entry<Integer, Camp> entry : PLAYER_CAMPS.entrySet())
		{
			final Camp camp = entry.getValue();
			if (!camp._isActive && ((currentTime - camp._lastActivityTime) > INACTIVE_CAMP_CLEANUP_TIME))
			{
				campsToRemove.add(entry.getKey());
			}
		}
		
		for (Integer playerId : campsToRemove)
		{
			final Camp camp = PLAYER_CAMPS.remove(playerId);
			if (camp != null)
			{
				camp.cleanup();
			}
		}
	}
	
	/**
	 * Récupère ou crée le camp d'un joueur
	 */
	public static Camp getPlayerCamp(Player player)
	{
		return PLAYER_CAMPS.computeIfAbsent(player.getObjectId(), k -> new Camp());
	}
	
	/**
	 * Supprime le camp d'un joueur (appelé à la déconnexion)
	 */
	public static void removePlayerCamp(Player player)
	{
		final Camp camp = PLAYER_CAMPS.remove(player.getObjectId());
		if (camp != null)
		{
			camp.cleanup();
		}
	}
	
	/**
	 * Nettoie tous les camps (appelé au shutdown du serveur)
	 */
	public static void cleanupAllCamps()
	{
		if (_globalCleanupTask != null)
		{
			_globalCleanupTask.cancel(false);
			_globalCleanupTask = null;
		}
		
		for (Camp camp : PLAYER_CAMPS.values())
		{
			camp.forceCleanupMobs();
			camp.cleanup();
		}
		PLAYER_CAMPS.clear();
	}
	
	/**
	 * Fait évoluer le campement à l'étape suivante
	 */
	public void evolve(Player player)
	{
		updateActivity();
		
		// Initialisation du propriétaire
		if ((_owner == null) && (_status == CampStatus.EMPTY))
		{
			_owner = player;
		}
		
		// Vérification de distance (sauf pour la création initiale)
		if (!_npcs.isEmpty() && (player.calculateDistance2D(_npcs.get(0)) > MAX_RANGE_FROM_CAMP))
		{
			sendPersonalMessage(player, "Vous êtes trop loin du campement.");
			return;
		}
		
		try
		{
			switch (_status)
			{
				case EMPTY:
				{
					if (!checkAndConsumeItem(player, WOOD_ITEM_ID, WOOD_AMOUNT))
					{
						sendPersonalMessage(player, "Vous avez besoin de " + WOOD_AMOUNT + " morceaux de bois (stem) pour établir un campement.");
						return;
					}
					
					broadcastCampMessage(player.getName() + " ramasse du bois pour faire un feu.");
					sendPersonalMessage(player, "Vous disposez le bois sec au sol. Utilisez à nouveau .camp pour allumer le feu.");
					_status = CampStatus.WOOD_PLACED;
					_creationTime = System.currentTimeMillis();
					break;
				}
				case WOOD_PLACED:
				{
					if (!checkAndConsumeItem(player, FLINT_ITEM_ID, 1))
					{
						sendPersonalMessage(player, "Vous avez besoin de charbon (charcoal) pour allumer le feu.");
						return;
					}
					
					// Spawn du feu
					spawnNpc(FIRE_NPC_ID, player.getLocation());
					
					// NOUVEAU: Spawn du garde à distance 100
					spawnGuardNpc(player);
					
					broadcastCampMessage("Un feu s'allume. Une douce chaleur se répand autour du camp.");
					sendPersonalMessage(player, "Vous posez vos affaires près du feu.");
					
					_status = CampStatus.FIRE_LIT;
					startCampMechanics(FIRE_DURATION);
					break;
				}
				case FIRE_LIT:
				{
					if (!checkAndConsumeItem(player, CLOTH_ITEM_ID, 1))
					{
						sendPersonalMessage(player, "Vous avez besoin de toile ou de peau (animal skin) pour monter une tente.");
						return;
					}
					
					final int heading = player.calculateHeadingTo(_npcs.get(0));
					spawnNpc(TENT_NPC_ID, player.getLocation(), heading);
					broadcastCampMessage(player.getName() + " monte une tente pour s'abriter. Le camp est complet.");
					sendPersonalMessage(player, "Vous pouvez maintenant ressusciter à votre campement en cas de mort.");
					_status = CampStatus.TENT_SETUP;
					
					stopCampMechanics();
					startCampMechanics(TENT_DURATION);
					break;
				}
				case TENT_SETUP:
				{
					broadcastCampMessage(player.getName() + " démonte le campement.");
					cleanup();
					break;
				}
			}
		}
		catch (Exception e)
		{
			sendPersonalMessage(player, "Erreur lors de l'évolution du campement.");
			e.printStackTrace();
		}
	}
	
	/**
	 * NOUVEAU: Spawn le NPC garde autour du camp
	 */
	private void spawnGuardNpc(Player player)
	{
		if (_guardNpc != null)
		{
			return; // Déjà spawné
		}
		
		final Npc campCenter = _npcs.isEmpty() ? null : _npcs.get(0);
		if (campCenter == null)
		{
			return;
		}
		
		// Position aléatoire à distance GUARD_SPAWN_RADIUS
		final int radius = GUARD_SPAWN_RADIUS;
		final double angle = (Rnd.get(360) * Math.PI) / 180;
		final int x = campCenter.getX() + (int) (radius * Math.cos(angle));
		final int y = campCenter.getY() + (int) (radius * Math.sin(angle));
		final int z = campCenter.getZ();
		final int heading = Rnd.get(360);
		
		try
		{
			final NpcTemplate template = NpcData.getInstance().getTemplate(GUARD_NPC_ID);
			if (template == null)
			{
				System.err.println("Camp: Template null pour NPC garde ID " + GUARD_NPC_ID);
				return;
			}
			
			final Npc guard = new Npc(template);
			guard.setSpawn(null);
			guard.setHeading(heading);
			guard.spawnMe(x, y, z);
			
			_guardNpc = guard;
			_npcs.add(guard);
		}
		catch (Exception e)
		{
			System.err.println("Camp: Erreur spawn garde - " + e.getMessage());
			e.printStackTrace();
		}
	}
	
	/**
	 * Met à jour le timestamp d'activité
	 */
	private void updateActivity()
	{
		_lastActivityTime = System.currentTimeMillis();
	}
	
	/**
	 * Démarre les mécaniques du camp
	 */
	private void startCampMechanics(long duration)
	{
		_isActive = true;
		updateActivity();
		
		_regenTask = ThreadPool.scheduleAtFixedRate(this::applyCampRegen, 0, 3000);
		_attackCheckTask = ThreadPool.scheduleAtFixedRate(this::checkForEvent, ATTACK_CHECK_INTERVAL, ATTACK_CHECK_INTERVAL);
		_mobCleanupTask = ThreadPool.scheduleAtFixedRate(this::cleanupIdleMobs, MOB_CLEANUP_CHECK_INTERVAL, MOB_CLEANUP_CHECK_INTERVAL);
		_expirationTask = ThreadPool.schedule(this::expireCamp, duration);
		
		if (duration > (5 * 60 * 1000))
		{
			ThreadPool.schedule(() ->
			{
				if ((_owner != null) && _owner.isOnline())
				{
					sendPersonalMessage(_owner, "Le feu commence à faiblir...");
				}
			}, duration - (5 * 60 * 1000));
		}
	}
	
	/**
	 * Arrête toutes les mécaniques du camp
	 */
	private void stopCampMechanics()
	{
		_isActive = false;
		
		cancelTask(_regenTask);
		_regenTask = null;
		
		cancelTask(_attackCheckTask);
		_attackCheckTask = null;
		
		cancelTask(_mobCleanupTask);
		_mobCleanupTask = null;
		
		cancelTask(_expirationTask);
		_expirationTask = null;
		
		// NOUVEAU: Annuler l'avertissement d'attaque s'il existe
		cancelTask(_attackWarningTask);
		_attackWarningTask = null;
		_attackWarningGiven = false;
	}
	
	/**
	 * Annule une tâche de manière sécurisée
	 */
	private void cancelTask(ScheduledFuture<?> task)
	{
		if (task != null)
		{
			task.cancel(false);
		}
	}
	
	/**
	 * Applique la régénération aux joueurs dans la zone
	 */
	private void applyCampRegen()
	{
		if (!_isActive || _npcs.isEmpty())
		{
			return;
		}
		
		final Npc fireNpc = getNpcById(FIRE_NPC_ID);
		if (fireNpc == null)
		{
			return;
		}
		
		final double stormBonus = _stormActive ? 0.05 : 0.0;
		
		for (Player player : World.getInstance().getVisibleObjectsInRange(fireNpc, Player.class, CAMP_EFFECT_RANGE))
		{
			final double hpRegen = player.getMaxHp() * 0.01 * (HP_REGEN_RATE + stormBonus);
			final double newHp = Math.min(player.getMaxHp(), player.getCurrentHp() + hpRegen);
			player.setCurrentHp(newHp);
			
			final double mpRegen = player.getMaxMp() * 0.01 * (MP_REGEN_RATE + stormBonus);
			final double newMp = Math.min(player.getMaxMp(), player.getCurrentMp() + mpRegen);
			player.setCurrentMp(newMp);
		}
	}
	
	/**
	 * Récupère un NPC par son ID
	 */
	private Npc getNpcById(int npcId)
	{
		for (Npc npc : _npcs)
		{
			if ((npc != null) && (npc.getId() == npcId))
			{
				return npc;
			}
		}
		return null;
	}
	
	/**
	 * AMÉLIORÉ: Vérifie et déclenche un événement aléatoire Avec avertissement 2 minutes avant l'attaque
	 */
	private void checkForEvent()
	{
		if (!_isActive || _npcs.isEmpty())
		{
			return;
		}
		
		updateActivity();
		
		// Réinitialiser le flag d'avertissement
		_attackWarningGiven = false;
		
		final int roll = Rnd.get(100);
		
		if (roll < RARE_BOSS_CHANCE)
		{
			// Boss rare - Avertissement puis spawn
			scheduleAttackWithWarning("Une présence maléfique se rapproche...", this::spawnRareBoss);
		}
		else if (roll < (RARE_BOSS_CHANCE + STORM_CHANCE))
		{
			// Tempête - Pas d'avertissement, c'est météo
			triggerStorm();
		}
		else if (roll < (RARE_BOSS_CHANCE + STORM_CHANCE + ATTACK_CHANCE))
		{
			// Attaque normale - Avertissement puis spawn
			scheduleAttackWithWarning("Quelque chose bouge dans les buissons, vous semblez avoir entendu un bruit.", this::spawnAttackingMobs);
		}
		// Sinon rien ne se passe (70% du temps)
	}
	
	/**
	 * NOUVEAU: Planifie un avertissement suivi d'une attaque
	 */
	private void scheduleAttackWithWarning(String warningMessage, Runnable attackAction)
	{
		if (_attackWarningGiven)
		{
			return; // Éviter le spam
		}
		
		_attackWarningGiven = true;
		
		// Envoyer l'avertissement immédiatement
		if ((_owner != null) && _owner.isOnline())
		{
			sendBattlefieldMessage(_owner, warningMessage);
		}
		
		// Programmer l'attaque réelle après ATTACK_WARNING_TIME (2 minutes)
		_attackWarningTask = ThreadPool.schedule(() ->
		{
			if (_isActive && (_owner != null))
			{
				attackAction.run();
			}
			_attackWarningTask = null;
		}, ATTACK_WARNING_TIME);
	}
	
	/**
	 * NOUVEAU: Envoie un message en mode Battlefield (comme les autres messages du système)
	 */
	private void sendBattlefieldMessage(Player player, String message)
	{
		if (player == null)
		{
			return;
		}
		
		final CreatureSay packet = new CreatureSay(player, ChatType.BATTLEFIELD, "[Campement]", message);
		player.sendPacket(packet);
	}
	
	/**
	 * Déclenche une tempête
	 */
	private void triggerStorm()
	{
		if (_stormActive)
		{
			return;
		}
		
		_stormActive = true;
		broadcastCampMessage("Le vent se lève... Une tempête s'approche !");
		
		if ((_owner != null) && _owner.isOnline())
		{
			sendPersonalMessage(_owner, "La tempête menace d'éteindre le feu ! Approchez vous du feu pour le protéger.");
		}
		
		final long stormDuration = 5 * 60 * 1000;
		
		ThreadPool.schedule(() ->
		{
			final Npc fireNpc = getNpcById(FIRE_NPC_ID);
			boolean fireSaved = false;
			
			if ((fireNpc != null) && (_owner != null) && _owner.isOnline())
			{
				final double distance = _owner.calculateDistance2D(fireNpc);
				if (distance < CAMP_EFFECT_RANGE)
				{
					fireSaved = true;
					broadcastCampMessage("La tempête se calme. Le feu continue de brûler grâce aux soins de " + _owner.getName() + ".");
				}
			}
			
			if (!fireSaved && (_status == CampStatus.FIRE_LIT))
			{
				broadcastCampMessage("La tempête a éteint le feu ! Le campement est détruit.");
				cleanup();
			}
			else if (!fireSaved && (_status == CampStatus.TENT_SETUP))
			{
				broadcastCampMessage("La tempête a malmené le campement mais la tente a tenu bon.");
				if (_expirationTask != null)
				{
					_expirationTask.cancel(false);
					_expirationTask = ThreadPool.schedule(this::expireCamp, 10 * 60 * 1000);
				}
			}
			
			_stormActive = false;
			
		}, stormDuration);
	}
	
	/**
	 * Détermine le niveau de difficulté des mobs
	 */
	private int getMobTierForLevel(int playerLevel)
	{
		if (playerLevel <= 20)
		{
			return 0;
		}
		else if (playerLevel <= 40)
		{
			return 1;
		}
		else if (playerLevel <= 60)
		{
			return 2;
		}
		else
		{
			return 3;
		}
	}
	
	/**
	 * Fait apparaître un boss rare
	 */
	private void spawnRareBoss()
	{
		if (_npcs.isEmpty() || (_owner == null))
		{
			return;
		}
		
		final Npc campCenter = _npcs.get(0);
		final int mobTier = getMobTierForLevel(_owner.getLevel());
		final int bossId = RARE_BOSS_IDS[mobTier];
		
		broadcastCampMessage("Une présence maléfique émane des ténèbres... Un boss rare apparaît !");
		
		final int radius = Rnd.get(250, 350);
		final double angle = (Rnd.get(360) * Math.PI) / 180;
		final int x = campCenter.getX() + (int) (radius * Math.cos(angle));
		final int y = campCenter.getY() + (int) (radius * Math.sin(angle));
		final int z = campCenter.getZ();
		final int heading = Rnd.get(360);
		
		try
		{
			final Npc spawnedNpc = addSpawn(bossId, x, y, z, heading, false, 15 * 60 * 1000);
			
			if ((spawnedNpc != null) && (spawnedNpc instanceof Attackable))
			{
				final Attackable boss = (Attackable) spawnedNpc;
				
				boss.setCurrentHp(boss.getMaxHp());
				boss.setCurrentMp(boss.getMaxMp());
				boss.setRunning();
				boss.setImmobilized(false);
				
				_spawnedMobs.add(boss);
				registerMobDeathListener(boss);
				
				if ((_owner != null) && _owner.isOnline())
				{
					boss.addDamageHate(_owner, 0, 999);
					boss.getAI().setIntention(Intention.ATTACK, _owner);
				}
				
				scheduleIdleMobCheck(boss);
			}
		}
		catch (Exception e)
		{
			System.err.println("Camp: Erreur spawn boss rare - " + e.getMessage());
			e.printStackTrace();
		}
		
		_lastAttackTime = System.currentTimeMillis();
	}
	
	/**
	 * Fait apparaître des mobs hostiles
	 */
	private void spawnAttackingMobs()
	{
		if (_npcs.isEmpty() || (_owner == null))
		{
			return;
		}
		
		final Npc campCenter = _npcs.get(0);
		final int mobTier = getMobTierForLevel(_owner.getLevel());
		
		final int mobId;
		final String mobType;
		switch (Rnd.get(3))
		{
			case 0:
				mobId = BRIGAND_IDS[mobTier];
				mobType = "Des brigands";
				break;
			case 1:
				mobId = WOLF_IDS[mobTier];
				mobType = "Des loups affamés";
				break;
			default:
				mobId = GHOST_IDS[mobTier];
				mobType = "Des créatures spectrales";
				break;
		}
		
		broadcastCampMessage(mobType + " surgissent des ténèbres et attaquent le campement !");
		
		final int baseMobCount = 2 + mobTier;
		final int mobCount = Rnd.get(baseMobCount, baseMobCount + 2);
		
		for (int i = 0; i < mobCount; i++)
		{
			final int radius = Rnd.get(200, 400);
			final double angle = (Rnd.get(360) * Math.PI) / 180;
			final int x = campCenter.getX() + (int) (radius * Math.cos(angle));
			final int y = campCenter.getY() + (int) (radius * Math.sin(angle));
			final int z = campCenter.getZ();
			final int heading = Rnd.get(360);
			
			try
			{
				final Npc spawnedNpc = addSpawn(mobId, x, y, z, heading, false, MOB_DESPAWN_DELAY);
				
				if ((spawnedNpc != null) && (spawnedNpc instanceof Attackable))
				{
					final Attackable mob = (Attackable) spawnedNpc;
					
					mob.setCurrentHp(mob.getMaxHp());
					mob.setCurrentMp(mob.getMaxMp());
					mob.setRunning();
					mob.setImmobilized(false);
					
					_spawnedMobs.add(mob);
					registerMobDeathListener(mob);
					
					if ((_owner != null) && _owner.isOnline())
					{
						final double distance = mob.calculateDistance2D(_owner);
						if (distance < 1000)
						{
							mob.addDamageHate(_owner, 0, 999);
							mob.getAI().setIntention(Intention.ATTACK, _owner);
						}
					}
					else
					{
						for (Player nearbyPlayer : World.getInstance().getVisibleObjectsInRange(mob, Player.class, 800))
						{
							mob.addDamageHate(nearbyPlayer, 0, 999);
							mob.getAI().setIntention(Intention.ATTACK, nearbyPlayer);
							break;
						}
					}
					
					scheduleIdleMobCheck(mob);
				}
			}
			catch (Exception e)
			{
				System.err.println("Camp: Erreur spawn mob - " + e.getMessage());
				e.printStackTrace();
			}
		}
		
		_lastAttackTime = System.currentTimeMillis();
		scheduleMerchantSpawn();
	}
	
	/**
	 * Enregistre un listener pour la mort d'un mob
	 */
	private void registerMobDeathListener(Attackable mob)
	{
		mob.addListener(new ConsumerEventListener(mob, EventType.ON_CREATURE_DEATH, (OnCreatureDeath event) ->
		{
			if (event.getTarget() == mob)
			{
				_spawnedMobs.remove(mob);
				
				final Spawn spawn = _mobSpawns.remove(mob.getObjectId());
				if (spawn != null)
				{
					spawn.stopRespawn();
				}
				
				mob.removeListenerIf(EventType.ON_CREATURE_DEATH, listener -> listener.getOwner() == mob);
			}
		}, mob));
	}
	
	/**
	 * Planifie le spawn du marchand itinérant
	 */
	private void scheduleMerchantSpawn()
	{
		if ((_merchantNpc != null) || (_merchantDespawnTask != null))
		{
			return;
		}
		
		ThreadPool.schedule(() ->
		{
			if (!_isActive || _npcs.isEmpty())
			{
				return;
			}
			
			spawnMerchant();
			
		}, MERCHANT_SPAWN_DELAY);
	}
	
	/**
	 * Fait apparaître le marchand itinérant
	 */
	private void spawnMerchant()
	{
		if (_merchantNpc != null)
		{
			return;
		}
		
		final Npc campCenter = _npcs.isEmpty() ? null : _npcs.get(0);
		if (campCenter == null)
		{
			return;
		}
		
		final int radius = Rnd.get(150, 200);
		final double angle = (Rnd.get(360) * Math.PI) / 180;
		final int x = campCenter.getX() + (int) (radius * Math.cos(angle));
		final int y = campCenter.getY() + (int) (radius * Math.sin(angle));
		final int z = campCenter.getZ();
		final int heading = Rnd.get(360);
		
		try
		{
			final Npc spawnedNpc = addSpawn(MERCHANT_NPC_ID, x, y, z, heading, false, MERCHANT_DURATION);
			
			if (spawnedNpc == null)
			{
				System.err.println("Camp: Échec du spawn du marchand (ID: " + MERCHANT_NPC_ID + ")");
				return;
			}
			
			_merchantNpc = spawnedNpc;
			
			broadcastCampMessage("Un marchand itinérant arrive au campement, attiré par l'agitation récente...");
			
			_merchantDespawnTask = ThreadPool.schedule(() ->
			{
				if ((_merchantNpc != null) && !_merchantNpc.isDead())
				{
					broadcastCampMessage("Le marchand itinérant repart sur les routes...");
				}
				_merchantNpc = null;
				_merchantDespawnTask = null; // IMPORTANT: réinitialiser la référence
			}, MERCHANT_DURATION - 1000);
			
		}
		catch (Exception e)
		{
			System.err.println("Camp: Erreur spawn marchand - " + e.getMessage());
			e.printStackTrace();
		}
	}
	
	/**
	 * Spawn un NPC/monstre dans le monde
	 */
	private Npc addSpawn(int npcId, int x, int y, int z, int heading, boolean randomOffset, long despawnDelay)
	{
		try
		{
			final NpcTemplate template = NpcData.getInstance().getTemplate(npcId);
			
			if (template == null)
			{
				System.err.println("Camp: Template null pour NPC ID " + npcId);
				return null;
			}
			
			final Spawn spawn = new Spawn(template);
			
			if (randomOffset)
			{
				spawn.setXYZ(x + Rnd.get(-50, 50), y + Rnd.get(-50, 50), z);
			}
			else
			{
				spawn.setXYZ(x, y, z);
			}
			
			spawn.setHeading(heading);
			spawn.setAmount(1);
			spawn.setRespawnDelay(0);
			
			final Npc npc = spawn.doSpawn(false);
			
			if (npc != null)
			{
				if (npc instanceof Attackable)
				{
					_mobSpawns.put(npc.getObjectId(), spawn);
				}
				
				if (despawnDelay > 0)
				{
					ThreadPool.schedule(() ->
					{
						if ((npc != null) && !npc.isDead())
						{
							npc.deleteMe();
							if (npc instanceof Attackable)
							{
								_spawnedMobs.remove(npc);
								final Spawn s = _mobSpawns.remove(npc.getObjectId());
								if (s != null)
								{
									s.stopRespawn();
								}
							}
						}
					}, despawnDelay);
				}
				
				return npc;
			}
		}
		catch (Exception e)
		{
			System.err.println("Camp: Erreur dans addSpawn() - " + e.getMessage());
			e.printStackTrace();
		}
		
		return null;
	}
	
	/**
	 * Planifie une vérification pour despawn un mob inactif
	 */
	private void scheduleIdleMobCheck(Attackable mob)
	{
		ThreadPool.schedule(() ->
		{
			if ((mob != null) && !mob.isDead() && !mob.isInCombat())
			{
				mob.deleteMe();
				_spawnedMobs.remove(mob);
				final Spawn spawn = _mobSpawns.remove(mob.getObjectId());
				if (spawn != null)
				{
					spawn.stopRespawn();
				}
			}
		}, MOB_IDLE_DESPAWN_TIME);
	}
	
	/**
	 * Nettoyage intelligent des mobs
	 */
	private void cleanupIdleMobs()
	{
		if (_spawnedMobs.isEmpty())
		{
			return;
		}
		
		final List<Attackable> mobsToRemove = new ArrayList<>();
		final Location campLocation = getCampCenter();
		
		if (campLocation == null)
		{
			return;
		}
		
		for (Attackable mob : _spawnedMobs)
		{
			if (mob == null)
			{
				mobsToRemove.add(mob);
				continue;
			}
			
			if (mob.isDead())
			{
				mobsToRemove.add(mob);
				final Spawn spawn = _mobSpawns.remove(mob.getObjectId());
				if (spawn != null)
				{
					spawn.stopRespawn();
				}
				continue;
			}
			
			if (mob.calculateDistance2D(campLocation.getX(), campLocation.getY(), campLocation.getZ()) > MOB_MAX_DISTANCE)
			{
				mob.deleteMe();
				mobsToRemove.add(mob);
				final Spawn spawn = _mobSpawns.remove(mob.getObjectId());
				if (spawn != null)
				{
					spawn.stopRespawn();
				}
				continue;
			}
		}
		
		_spawnedMobs.removeAll(mobsToRemove);
	}
	
	/**
	 * Récupère le centre du camp
	 */
	private Location getCampCenter()
	{
		if (!_npcs.isEmpty() && (_npcs.get(0) != null))
		{
			final Npc npc = _npcs.get(0);
			return new Location(npc.getX(), npc.getY(), npc.getZ());
		}
		else if (_owner != null)
		{
			return _owner.getLocation();
		}
		return null;
	}
	
	/**
	 * Expire le camp naturellement
	 */
	private void expireCamp()
	{
		final String message = (_status == CampStatus.FIRE_LIT) ? "Le feu s'éteint lentement. Les braises rougeoient une dernière fois." : "Le soleil se lève. Le campement a rempli son office.";
		
		broadcastCampMessage(message);
		stopCampMechanics();
		cleanup();
	}
	
	/**
	 * Vérifie si le joueur peut respawn au camp
	 */
	public boolean canRespawnAt()
	{
		return _isActive && (_status == CampStatus.TENT_SETUP);
	}
	
	/**
	 * Récupère la position de respawn au camp
	 */
	public Location getRespawnLocation()
	{
		if (!canRespawnAt())
		{
			return null;
		}
		
		final long currentTime = System.currentTimeMillis();
		if ((currentTime - _lastRespawnTime) < RESPAWN_COOLDOWN)
		{
			final long remainingTime = (RESPAWN_COOLDOWN - (currentTime - _lastRespawnTime)) / 1000;
			if (_owner != null)
			{
				sendPersonalMessage(_owner, "Le campement doit récupérer avant un nouveau respawn (" + remainingTime + "s restantes).");
			}
			return null;
		}
		
		final Npc tentNpc = getNpcById(TENT_NPC_ID);
		if (tentNpc == null)
		{
			return null;
		}
		
		final int offsetX = Rnd.get(-RESPAWN_OFFSET_RANGE, RESPAWN_OFFSET_RANGE);
		final int offsetY = Rnd.get(-RESPAWN_OFFSET_RANGE, RESPAWN_OFFSET_RANGE);
		
		final Location respawnLoc = new Location(tentNpc.getX() + offsetX, tentNpc.getY() + offsetY, tentNpc.getZ(), tentNpc.getHeading());
		
		_lastRespawnTime = currentTime;
		broadcastCampMessage("Une âme réintègre le campement...");
		
		return respawnLoc;
	}
	
	/**
	 * Envoie un message à tous les joueurs proches du camp
	 */
	private void broadcastCampMessage(String message)
	{
		if (_npcs.isEmpty() && (_owner == null))
		{
			return;
		}
		
		final Creature source;
		final String sourceName;
		
		if (!_npcs.isEmpty() && (_npcs.get(0) != null))
		{
			source = _npcs.get(0);
			sourceName = source.getName();
		}
		else
		{
			source = _owner;
			sourceName = _owner.getName();
		}
		
		final CreatureSay packet = new CreatureSay(source, ChatType.GENERAL, sourceName, message);
		
		final Creature campCenterForRange = !_npcs.isEmpty() ? _npcs.get(0) : _owner;
		if (campCenterForRange == null)
		{
			return;
		}
		
		for (Player player : World.getInstance().getVisibleObjectsInRange(campCenterForRange, Player.class, CAMP_EFFECT_RANGE * 2))
		{
			player.sendPacket(packet);
		}
	}
	
	/**
	 * Envoie un message personnel au joueur
	 */
	private void sendPersonalMessage(Player player, String message)
	{
		if (player == null)
		{
			return;
		}
		
		final CreatureSay packet = new CreatureSay(player, ChatType.BATTLEFIELD, player.getName(), message);
		player.sendPacket(packet);
	}
	
	/**
	 * Vérifie et consomme un item
	 */
	private boolean checkAndConsumeItem(Player player, int itemId, long amount)
	{
		final Item item = player.getInventory().getItemByItemId(itemId);
		if ((item == null) || (item.getCount() < amount))
		{
			return false;
		}
		
		return player.destroyItemByItemId(ItemProcessType.DESTROY, itemId, amount, null, true);
	}
	
	/**
	 * Spawne un NPC de décor (feu, tente)
	 */
	private void spawnNpc(int npcId, Location location)
	{
		spawnNpc(npcId, location.getX(), location.getY(), location.getZ(), location.getHeading());
	}
	
	private void spawnNpc(int npcId, Location location, int heading)
	{
		spawnNpc(npcId, location.getX(), location.getY(), location.getZ(), heading);
	}
	
	private void spawnNpc(int npcId, int x, int y, int z, int heading)
	{
		final NpcTemplate template = NpcData.getInstance().getTemplate(npcId);
		if (template == null)
		{
			return;
		}
		
		final Npc npc = new Npc(template);
		npc.setSpawn(null);
		npc.setHeading(heading);
		npc.spawnMe(x, y, z);
		
		_npcs.add(npc);
	}
	
	/**
	 * AMÉLIORÉ: Nettoie complètement le camp (avec cleanup marchand)
	 */
	public void cleanup()
	{
		stopCampMechanics();
		
		// AMÉLIORATION: Nettoyer le marchand de manière plus robuste
		if (_merchantDespawnTask != null)
		{
			_merchantDespawnTask.cancel(false);
			_merchantDespawnTask = null;
		}
		
		if (_merchantNpc != null)
		{
			if (!_merchantNpc.isDead())
			{
				_merchantNpc.deleteMe();
			}
			_merchantNpc = null;
		}
		
		// Nettoyer le garde
		if (_guardNpc != null)
		{
			if (!_guardNpc.isDead())
			{
				_guardNpc.deleteMe();
			}
			_guardNpc = null;
		}
		
		// Nettoyer les NPCs
		final List<Npc> npcsToRemove = new ArrayList<>(_npcs);
		for (Npc npc : npcsToRemove)
		{
			if (npc != null)
			{
				npc.deleteMe();
			}
		}
		_npcs.clear();
		
		_status = CampStatus.EMPTY;
		_owner = null;
		_creationTime = 0;
		_lastRespawnTime = 0;
		_stormActive = false;
		_attackWarningGiven = false;
		updateActivity();
	}
	
	/**
	 * Force le nettoyage de tous les mobs
	 */
	public void forceCleanupMobs()
	{
		final List<Attackable> mobsToRemove = new ArrayList<>(_spawnedMobs);
		for (Attackable mob : mobsToRemove)
		{
			if ((mob != null) && !mob.isDead())
			{
				mob.deleteMe();
				final Spawn spawn = _mobSpawns.remove(mob.getObjectId());
				if (spawn != null)
				{
					spawn.stopRespawn();
				}
			}
		}
		_spawnedMobs.clear();
		_mobSpawns.clear();
	}
	
	/**
	 * Démarre la destruction progressive du camp
	 */
	public boolean startDestruction(Player attacker)
	{
		if (_status == CampStatus.EMPTY)
		{
			sendPersonalMessage(attacker, "Il n'y a aucun campement ici.");
			return false;
		}
		
		if (_npcs.isEmpty())
		{
			sendPersonalMessage(attacker, "Le campement est en cours de démontage.");
			return false;
		}
		
		if ((_owner != null) && (_owner == attacker))
		{
			broadcastCampMessage(attacker.getName() + " démonte son campement.");
			cleanup();
			return true;
		}
		
		if ((_owner != null) && (_owner != attacker))
		{
			final int karmaGain = (_owner.isOnline()) ? 100 : 50;
			
			attacker.sendMessage("Vous commencez à détruire le campement. Ne bougez pas pendant 10 secondes !");
			attacker.sendMessage("Vous gagnerez " + karmaGain + " points de karma.");
			
			if ((_owner != null) && _owner.isOnline())
			{
				_owner.sendMessage("[ALERTE] " + attacker.getName() + " attaque votre campement !");
			}
			
			broadcastCampMessage(attacker.getName() + " commence à saccager le campement !");
			
			final int startX = attacker.getX();
			final int startY = attacker.getY();
			final int startZ = attacker.getZ();
			final int movementTolerance = 200;
			
			for (int i = 1; i <= 3; i++)
			{
				final int secondsElapsed = i * 3;
				final long delay = i * 3000L;
				
				ThreadPool.schedule(() ->
				{
					if (!attacker.isDead() && (attacker.calculateDistance3D(startX, startY, startZ) <= movementTolerance))
					{
						attacker.sendMessage("Destruction en cours... (" + secondsElapsed + "s / 10s)");
					}
				}, delay);
			}
			
			ThreadPool.schedule(() ->
			{
				if (attacker.calculateDistance3D(startX, startY, startZ) > movementTolerance)
				{
					attacker.sendMessage("Vous avez trop bougé ! La destruction du campement a été annulée.");
					if ((_owner != null) && _owner.isOnline())
					{
						_owner.sendMessage("L'attaquant a abandonné !");
					}
					return;
				}
				
				if (attacker.isDead())
				{
					if ((_owner != null) && _owner.isOnline())
					{
						_owner.sendMessage("Vous avez repoussé l'attaquant !");
					}
					return;
				}
				
				if (_npcs.isEmpty())
				{
					attacker.sendMessage("Le campement a déjà été détruit.");
					return;
				}
				
				final Npc campNpc = _npcs.get(0);
				if (attacker.calculateDistance2D(campNpc) > 250)
				{
					attacker.sendMessage("Vous êtes trop loin du campement !");
					return;
				}
				
				attacker.setKarma(attacker.getKarma() + karmaGain);
				attacker.sendMessage("Vous avez détruit le campement ! +" + karmaGain + " karma.");
				
				if ((_owner != null) && _owner.isOnline())
				{
					_owner.sendMessage("[ALERTE] " + attacker.getName() + " a détruit votre campement !");
				}
				
				broadcastCampMessage(attacker.getName() + " a rasé le campement !");
				cleanup();
				
			}, 10000);
			
			return true;
		}
		
		return false;
	}
	
	// Getters
	public Player getOwner()
	{
		return _owner;
	}
	
	public boolean isActive()
	{
		return _isActive;
	}
	
	public CampStatus getStatus()
	{
		return _status;
	}
}