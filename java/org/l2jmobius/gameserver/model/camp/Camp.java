package org.l2jmobius.gameserver.model.camp;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;

import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.commons.util.Rnd;
import org.l2jmobius.gameserver.data.xml.NpcData;
import org.l2jmobius.gameserver.model.Location;
import org.l2jmobius.gameserver.model.Spawn;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Attackable;
import org.l2jmobius.gameserver.model.actor.Creature;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.actor.templates.NpcTemplate;
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.model.item.instance.Item;
import org.l2jmobius.gameserver.network.enums.ChatType;
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;

/**
 * Système de campement de survie pour Elmoreden
 * @author Harda (réécrit avec CreatureSay + système de respawn + gestion intelligente des mobs + scaling niveau)
 */
public class Camp
{
	// Gestionnaire centralisé des camps par joueur
	private static final Map<Integer, Camp> PLAYER_CAMPS = new ConcurrentHashMap<>();
	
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
	}; // Tier 1-4
	private static final int[] WOLF_IDS =
	{
		900215,
		900225,
		900235,
		900205
	}; // Tier 1-4
	private static final int[] GHOST_IDS =
	{
		900213,
		900223,
		900233,
		900203
	}; // Tier 1-4
	
	// Paramètres du camp
	private static final int CAMP_EFFECT_RANGE = 250;
	private static final int MAX_RANGE_FROM_CAMP = 300;
	private static final double HP_REGEN_RATE = 1.15; // +15%
	private static final double MP_REGEN_RATE = 1.15; // +15%
	
	// Durées (en millisecondes)
	private static final long FIRE_DURATION = 45 * 60 * 1000; // 45 minutes
	private static final long TENT_DURATION = 90 * 60 * 1000; // 90 minutes
	private static final long ATTACK_CHECK_INTERVAL = 10 * 60 * 1000; // 5 minutes
	private static final int ATTACK_CHANCE = 10; // 10%
	
	// Paramètres de gestion des mobs
	private static final long MOB_IDLE_DESPAWN_TIME = 5 * 60 * 1000; // 10 minutes sans combat
	private static final int MOB_MAX_DISTANCE = 3000; // Distance max avant que le mob abandonne
	private static final long MOB_CLEANUP_CHECK_INTERVAL = 60 * 1000; // Vérification toutes les minutes
	private static final long MOB_DESPAWN_DELAY = 10 * 60 * 1000; // Despawn auto après 10 minutes
	
	// Paramètres de respawn
	private static final int RESPAWN_OFFSET_RANGE = 150; // Distance aléatoire autour de la tente
	private static final long RESPAWN_COOLDOWN = 30 * 60 * 1000; // 30 minutes entre deux respawns
	
	// État du camp
	private CampStatus _status = CampStatus.EMPTY;
	private final List<Npc> _npcs = new ArrayList<>();
	private final List<Attackable> _spawnedMobs = new ArrayList<>();
	private Player _owner;
	private ScheduledFuture<?> _expirationTask;
	private ScheduledFuture<?> _regenTask;
	private ScheduledFuture<?> _attackCheckTask;
	private ScheduledFuture<?> _mobCleanupTask;
	private long _creationTime;
	private boolean _isActive = false;
	private long _lastRespawnTime = 0;
	
	/**
	 * Récupère ou crée le camp d'un joueur
	 * @param player
	 * @return
	 */
	public static Camp getPlayerCamp(Player player)
	{
		return PLAYER_CAMPS.computeIfAbsent(player.getObjectId(), k -> new Camp());
	}
	
	/**
	 * Supprime le camp d'un joueur (appelé à la déconnexion)
	 * @param player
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
		for (Camp camp : PLAYER_CAMPS.values())
		{
			camp.forceCleanupMobs();
			camp.cleanup();
		}
		PLAYER_CAMPS.clear();
	}
	
	/**
	 * Fait évoluer le campement à l'étape suivante
	 * @param player
	 */
	public void evolve(Player player)
	{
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
					
					spawnNpc(FIRE_NPC_ID, player.getLocation());
					broadcastCampMessage("Un feu s'allume. Une douce chaleur se répand autour du camp.");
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
	 * Démarre les mécaniques du camp (regen + attaques + nettoyage mobs)
	 * @param duration
	 */
	private void startCampMechanics(long duration)
	{
		_isActive = true;
		
		_regenTask = ThreadPool.scheduleAtFixedRate(this::applyCampRegen, 0, 3000);
		_attackCheckTask = ThreadPool.scheduleAtFixedRate(this::checkForAttack, ATTACK_CHECK_INTERVAL, ATTACK_CHECK_INTERVAL);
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
		
		if (_regenTask != null)
		{
			_regenTask.cancel(false);
			_regenTask = null;
		}
		
		if (_attackCheckTask != null)
		{
			_attackCheckTask.cancel(false);
			_attackCheckTask = null;
		}
		
		if (_mobCleanupTask != null)
		{
			_mobCleanupTask.cancel(false);
			_mobCleanupTask = null;
		}
		
		if (_expirationTask != null)
		{
			_expirationTask.cancel(false);
			_expirationTask = null;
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
		
		Npc fireNpc = null;
		for (Npc npc : _npcs)
		{
			if ((npc != null) && (npc.getId() == FIRE_NPC_ID))
			{
				fireNpc = npc;
				break;
			}
		}
		
		if (fireNpc == null)
		{
			return;
		}
		
		for (Player player : World.getInstance().getVisibleObjectsInRange(fireNpc, Player.class, CAMP_EFFECT_RANGE))
		{
			final double hpRegen = player.getMaxHp() * 0.01 * HP_REGEN_RATE;
			final double newHp = Math.min(player.getMaxHp(), player.getCurrentHp() + hpRegen);
			player.setCurrentHp(newHp);
			
			final double mpRegen = player.getMaxMp() * 0.01 * MP_REGEN_RATE;
			final double newMp = Math.min(player.getMaxMp(), player.getCurrentMp() + mpRegen);
			player.setCurrentMp(newMp);
		}
	}
	
	/**
	 * Vérifie et déclenche potentiellement une attaque
	 */
	private void checkForAttack()
	{
		if (!_isActive || _npcs.isEmpty())
		{
			return;
		}
		
		if (Rnd.get(100) < ATTACK_CHANCE)
		{
			spawnAttackingMobs();
		}
	}
	
	/**
	 * Détermine le niveau de difficulté des mobs en fonction du niveau du joueur
	 * @param playerLevel
	 * @return
	 */
	private int getMobTierForLevel(int playerLevel)
	{
		if (playerLevel <= 20)
		{
			return 0; // Tier 1: niveau 15-20
		}
		else if (playerLevel <= 40)
		{
			return 1; // Tier 2: niveau 30-40
		}
		else if (playerLevel <= 60)
		{
			return 2; // Tier 3: niveau 50-60
		}
		else
		{
			return 3; // Tier 4: niveau 70+
		}
	}
	
	/**
	 * Fait apparaître des mobs hostiles adaptés au niveau du joueur UTILISE addSpawn() pour un spawn correct
	 */
	private void spawnAttackingMobs()
	{
		if (_npcs.isEmpty() || (_owner == null))
		{
			return;
		}
		
		final Npc campCenter = _npcs.get(0);
		final int mobTier = getMobTierForLevel(_owner.getLevel());
		
		// Choisir un type de mob aléatoire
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
		
		// Nombre de mobs adapté au niveau (2-6 selon le tier)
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
				// UTILISER addSpawn() - méthode correcte de Mobius
				final Npc spawnedNpc = addSpawn(mobId, x, y, z, heading, false, MOB_DESPAWN_DELAY);
				
				if ((spawnedNpc != null) && (spawnedNpc instanceof Attackable))
				{
					final Attackable mob = (Attackable) spawnedNpc;
					
					// Configurer le mob
					mob.setCurrentHp(mob.getMaxHp());
					mob.setCurrentMp(mob.getMaxMp());
					mob.setRunning();
					mob.setImmobilized(false);
					
					// Ajouter à la liste de tracking
					_spawnedMobs.add(mob);
					
					// Forcer l'aggro sur le propriétaire du camp
					if (_owner.isOnline())
					{
						final double distance = mob.calculateDistance2D(_owner);
						if (distance < 1000)
						{
							mob.addDamageHate(_owner, 0, 999);
							mob.getAI().setIntention(org.l2jmobius.gameserver.ai.Intention.ATTACK, _owner);
						}
					}
					else
					{
						// Chercher un autre joueur proche
						for (Player nearbyPlayer : World.getInstance().getVisibleObjectsInRange(mob, Player.class, 800))
						{
							mob.addDamageHate(nearbyPlayer, 0, 999);
							mob.getAI().setIntention(org.l2jmobius.gameserver.ai.Intention.ATTACK, nearbyPlayer);
							break;
						}
					}
					
					// Planifier le check d'inactivité
					scheduleIdleMobCheck(mob);
				}
			}
			catch (Exception e)
			{
				System.err.println("Camp: Erreur spawn mob - " + e.getMessage());
				e.printStackTrace();
			}
		}
	}
	
	/**
	 * Spawn un NPC/monstre dans le monde Méthode utilisée par le système Event de Mobius
	 * @param npcId
	 * @param x
	 * @param y
	 * @param z
	 * @param heading
	 * @param randomOffset
	 * @param despawnDelay
	 * @return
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
			
			// Créer le spawn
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
			spawn.setRespawnDelay(0); // Pas de respawn automatique
			
			// Faire spawn le NPC
			final Npc npc = spawn.doSpawn(false);
			
			if (npc != null)
			{
				// Programmer le despawn si nécessaire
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
	 * @param mob
	 */
	private void scheduleIdleMobCheck(Attackable mob)
	{
		ThreadPool.schedule(() ->
		{
			if ((mob != null) && !mob.isDead() && !mob.isInCombat())
			{
				mob.deleteMe();
				_spawnedMobs.remove(mob);
			}
		}, MOB_IDLE_DESPAWN_TIME);
	}
	
	/**
	 * Nettoyage intelligent des mobs : retire ceux qui sont morts, trop loin, ou inactifs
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
				continue;
			}
			
			if (mob.calculateDistance2D(campLocation.getX(), campLocation.getY(), campLocation.getZ()) > MOB_MAX_DISTANCE)
			{
				mob.deleteMe();
				mobsToRemove.add(mob);
				continue;
			}
		}
		
		_spawnedMobs.removeAll(mobsToRemove);
	}
	
	/**
	 * Récupère le centre du camp
	 * @return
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
	 * @return
	 */
	public boolean canRespawnAt()
	{
		return _isActive && (_status == CampStatus.TENT_SETUP);
	}
	
	/**
	 * Récupère la position de respawn au camp
	 * @return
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
		
		Npc tentNpc = null;
		for (Npc npc : _npcs)
		{
			if ((npc != null) && (npc.getId() == TENT_NPC_ID))
			{
				tentNpc = npc;
				break;
			}
		}
		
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
	 * @param message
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
	 * @param player
	 * @param message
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
	 * @param player
	 * @param itemId
	 * @param amount
	 * @return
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
	 * @param npcId
	 * @param location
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
	 * Nettoie complètement le camp
	 */
	public void cleanup()
	{
		stopCampMechanics();
		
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
	}
	
	/**
	 * Force le nettoyage de tous les mobs (appelé au shutdown du serveur)
	 */
	public void forceCleanupMobs()
	{
		final List<Attackable> mobsToRemove = new ArrayList<>(_spawnedMobs);
		for (Attackable mob : mobsToRemove)
		{
			if ((mob != null) && !mob.isDead())
			{
				mob.deleteMe();
			}
		}
		_spawnedMobs.clear();
	}
	
	/**
	 * Permet à un joueur de détruire le camp Ajoute du karma si c'est un camp ennemi
	 * @param attacker
	 * @return
	 */
	public boolean destroy(Player attacker)
	{
		if (_status == CampStatus.EMPTY)
		{
			sendPersonalMessage(attacker, "Il n'y a aucun campement ici.");
			return false;
		}
		
		// Si c'est son propre camp, pas de karma
		if ((_owner != null) && (_owner == attacker))
		{
			broadcastCampMessage(attacker.getName() + " démonte son campement.");
			cleanup();
			return true;
		}
		
		// Si c'est le camp d'un autre joueur, ajouter du karma
		if ((_owner != null) && (_owner != attacker))
		{
			// Ajouter du karma (action hostile)
			final int karmaGain = 100; // Ajustable selon tes besoins
			attacker.setKarma(attacker.getKarma() + karmaGain);
			
			// Notifier les deux joueurs
			attacker.sendMessage("Vous avez gagné " + karmaGain + " points de karma pour avoir détruit un campement.");
			
			if (_owner.isOnline())
			{
				_owner.sendMessage(attacker.getName() + " a détruit votre campement !");
			}
		}
		
		broadcastCampMessage(attacker.getName() + " détruit le campement !");
		cleanup();
		return true;
	}
	
	/**
	 * Démarre la destruction progressive du camp par un attaquant
	 * @param attacker Le joueur qui attaque le camp
	 * @return true si la destruction a commencé
	 */
	public boolean startDestruction(Player attacker)
	{
		if (_status == CampStatus.EMPTY)
		{
			sendPersonalMessage(attacker, "Il n'y a aucun campement ici.");
			return false;
		}
		
		// Si c'est son propre camp, destruction immédiate
		if ((_owner != null) && (_owner == attacker))
		{
			broadcastCampMessage(attacker.getName() + " démonte son campement.");
			cleanup();
			return true;
		}
		
		// Si c'est le camp d'un autre joueur, destruction progressive
		if ((_owner != null) && (_owner != attacker))
		{
			// Notifier les joueurs
			attacker.sendMessage("Vous commencez à détruire le campement. Ne bougez pas pendant 10 secondes !");
			
			if (_owner.isOnline())
			{
				_owner.sendMessage("Attention" + attacker.getName() + " attaque votre campement !");
			}
			
			broadcastCampMessage(attacker.getName() + " commence à saccager le campement !");
			
			// Sauvegarder la position initiale
			final int startX = attacker.getX();
			final int startY = attacker.getY();
			final int startZ = attacker.getZ();
			
			// Planifier la destruction après 10 secondes
			ThreadPool.schedule(() ->
			{
				// Vérifier que l'attaquant n'a pas bougé
				if (attacker.calculateDistance3D(startX, startY, startZ) > 100)
				{
					attacker.sendMessage("Vous avez bougé ! La destruction du campement a été annulée.");
					if ((_owner != null) && _owner.isOnline())
					{
						_owner.sendMessage("L'attaquant a abandonné !");
					}
					return;
				}
				
				// Vérifier que l'attaquant n'est pas mort
				if (attacker.isDead())
				{
					if ((_owner != null) && _owner.isOnline())
					{
						_owner.sendMessage("Vous avez repoussé l'attaquant !");
					}
					return;
				}
				
				// Vérifier que l'attaquant n'est pas trop loin
				if ((_npcs.isEmpty() || (attacker.calculateDistance2D(_npcs.get(0)) > 150)))
				{
					attacker.sendMessage("Vous êtes trop loin du campement !");
					return;
				}
				
				// Destruction réussie
				final int karmaGain = 500;
				attacker.setKarma(attacker.getKarma() + karmaGain);
				
				attacker.sendMessage("Vous avez détruit le campement ! +" + karmaGain + " karma.");
				
				if (_owner.isOnline())
				{
					_owner.sendMessage("Malheur" + attacker.getName() + " a détruit votre campement !");
				}
				
				broadcastCampMessage(attacker.getName() + " a rasé le campement !");
				cleanup();
				
			}, 10000); // 10 secondes
			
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