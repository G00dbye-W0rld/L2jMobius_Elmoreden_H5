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
 * @author Harda (réécrit avec CreatureSay + système de respawn + gestion intelligente des mobs)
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
	
	// Configuration des mobs d'attaque
	private static final int BRIGAND_ID = 900204;
	private static final int WOLF_ID = 900205;
	private static final int GHOST_ID = 900203;
	
	// Paramètres du camp
	private static final int CAMP_EFFECT_RANGE = 250;
	private static final int MAX_RANGE_FROM_CAMP = 300;
	private static final double HP_REGEN_RATE = 1.10; // +10%
	private static final double MP_REGEN_RATE = 1.10; // +10%
	
	// Durées (en millisecondes)
	private static final long FIRE_DURATION = 45 * 60 * 1000; // 45 minutes
	private static final long TENT_DURATION = 90 * 60 * 1000; // 90 minutes
	private static final long ATTACK_CHECK_INTERVAL = 5 * 60 * 1000; // 5 minutes
	private static final int ATTACK_CHANCE = 25; // 15%
	
	// Paramètres de gestion des mobs (Option 3)
	private static final long MOB_IDLE_DESPAWN_TIME = 10 * 60 * 1000; // 10 minutes sans combat
	private static final int MOB_MAX_DISTANCE = 3000; // Distance max avant que le mob abandonne
	private static final long MOB_CLEANUP_CHECK_INTERVAL = 60 * 1000; // Vérification toutes les minutes
	
	// Paramètres de respawn
	private static final int RESPAWN_OFFSET_RANGE = 100; // Distance aléatoire autour de la tente
	private static final long RESPAWN_COOLDOWN = 30 * 60 * 1000; // 30 minutes entre deux respawns
	
	// État du camp
	private CampStatus _status = CampStatus.EMPTY;
	private final List<Npc> _npcs = new ArrayList<>();
	private final List<Attackable> _spawnedMobs = new ArrayList<>(); // Track des mobs pour nettoyage intelligent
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
					// Vérifier les ressources
					if (!checkAndConsumeItem(player, WOOD_ITEM_ID, WOOD_AMOUNT))
					{
						sendPersonalMessage(player, "Vous avez besoin de " + WOOD_AMOUNT + " morceaux de bois (stem) pour établir un campement.");
						return;
					}
					
					// Messages RP
					broadcastCampMessage(player.getName() + " ramasse du bois pour faire un feu.");
					sendPersonalMessage(player, "Vous disposez le bois sec au sol. Utilisez à nouveau .camp pour allumer le feu.");
					_status = CampStatus.WOOD_PLACED;
					_creationTime = System.currentTimeMillis();
					break;
				}
				case WOOD_PLACED:
				{
					// Vérifier les ressources
					if (!checkAndConsumeItem(player, FLINT_ITEM_ID, 1))
					{
						sendPersonalMessage(player, "Vous avez besoin de charbon (charcoal) pour allumer le feu.");
						return;
					}
					
					spawnNpc(FIRE_NPC_ID, player.getLocation());
					broadcastCampMessage("Un feu s'allume. Une douce chaleur se répand autour du camp.");
					_status = CampStatus.FIRE_LIT;
					
					// Activation des mécaniques
					startCampMechanics(FIRE_DURATION);
					break;
				}
				case FIRE_LIT:
				{
					// Vérifier les ressources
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
					
					// Extension de la durée
					stopCampMechanics();
					startCampMechanics(TENT_DURATION);
					break;
				}
				case TENT_SETUP:
				{
					// Démontage complet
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
		
		// Régénération toutes les 3 secondes
		_regenTask = ThreadPool.scheduleAtFixedRate(this::applyCampRegen, 0, 3000);
		
		// Vérification d'attaque toutes les 5 minutes
		_attackCheckTask = ThreadPool.scheduleAtFixedRate(this::checkForAttack, ATTACK_CHECK_INTERVAL, ATTACK_CHECK_INTERVAL);
		
		// Nettoyage intelligent des mobs toutes les minutes
		_mobCleanupTask = ThreadPool.scheduleAtFixedRate(this::cleanupIdleMobs, MOB_CLEANUP_CHECK_INTERVAL, MOB_CLEANUP_CHECK_INTERVAL);
		
		// Expiration du camp
		_expirationTask = ThreadPool.schedule(this::expireCamp, duration);
		
		// Message d'avertissement 5 minutes avant expiration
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
		
		// Trouver le feu (source de régénération)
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
		
		// Appliquer la regen à tous les joueurs dans la zone
		for (Player player : World.getInstance().getVisibleObjectsInRange(fireNpc, Player.class, CAMP_EFFECT_RANGE))
		{
			// Régénération HP
			final double hpRegen = player.getMaxHp() * 0.01 * HP_REGEN_RATE;
			final double newHp = Math.min(player.getMaxHp(), player.getCurrentHp() + hpRegen);
			player.setCurrentHp(newHp);
			
			// Régénération MP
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
		
		// 15% de chance d'attaque
		if (Rnd.get(100) < ATTACK_CHANCE)
		{
			spawnAttackingMobs();
		}
	}
	
	/**
	 * Fait apparaître des mobs hostiles avec gestion intelligente
	 */
	private void spawnAttackingMobs()
	{
		if (_npcs.isEmpty())
		{
			return;
		}
		
		final Npc campCenter = _npcs.get(0);
		
		// Choisir un type de mob aléatoire
		final int mobId;
		final String mobType;
		switch (Rnd.get(3))
		{
			case 0:
				mobId = BRIGAND_ID;
				mobType = "Des brigands";
				break;
			case 1:
				mobId = WOLF_ID;
				mobType = "Des loups affamés";
				break;
			default:
				mobId = GHOST_ID;
				mobType = "Des créatures spectrales";
				break;
		}
		
		// Avertissement
		broadcastCampMessage(mobType + " surgissent des ténèbres et attaquent le campement !");
		
		// Spawner 2-4 mobs autour du camp
		final int mobCount = Rnd.get(3, 6);
		for (int i = 0; i < mobCount; i++)
		{
			final int radius = Rnd.get(200, 400);
			final double angle = (Rnd.get(360) * Math.PI) / 180;
			final int x = campCenter.getX() + (int) (radius * Math.cos(angle));
			final int y = campCenter.getY() + (int) (radius * Math.sin(angle));
			final int z = campCenter.getZ();
			
			final NpcTemplate template = NpcData.getInstance().getTemplate(mobId);
			if (template != null)
			{
				final Attackable mob = new Attackable(template);
				mob.setSpawn(null);
				mob.setHeading(mob.calculateHeadingTo(campCenter));
				mob.spawnMe(x, y, z);
				
				// IMPORTANT: Initialiser correctement le mob comme un monstre hostile
				mob.setCurrentHp(mob.getMaxHp());
				mob.setCurrentMp(mob.getMaxMp());
				mob.setImmobilized(false);
				mob.setRunning();
				
				// Ajouter à la liste de tracking
				_spawnedMobs.add(mob);
				
				// Attaquer le propriétaire en priorité
				if ((_owner != null) && _owner.isOnline() && (mob.calculateDistance2D(_owner) < 1000))
				{
					mob.addDamageHate(_owner, 0, 999);
					mob.getAI().setIntention(org.l2jmobius.gameserver.ai.Intention.ATTACK, _owner);
				}
				else
				{
					// Si le propriétaire n'est pas là, chercher un autre joueur
					for (Player nearbyPlayer : World.getInstance().getVisibleObjectsInRange(mob, Player.class, 800))
					{
						mob.addDamageHate(nearbyPlayer, 0, 999);
						mob.getAI().setIntention(org.l2jmobius.gameserver.ai.Intention.ATTACK, nearbyPlayer);
						break;
					}
				}
				
				// Planifier un despawn automatique après un délai si le mob devient inactif
				scheduleIdleMobCheck(mob);
			}
		}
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
				// Le mob n'est plus en combat après 10 minutes, il abandonne
				mob.deleteMe();
				_spawnedMobs.remove(mob);
			}
		}, MOB_IDLE_DESPAWN_TIME);
	}
	
	/**
	 * Nettoyage intelligent des mobs : retire ceux qui sont morts, trop loin, ou inactifs Cette méthode est appelée périodiquement et ne force PAS la suppression des mobs actifs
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
			
			// Retirer les mobs morts
			if (mob.isDead())
			{
				mobsToRemove.add(mob);
				continue;
			}
			
			// Retirer les mobs trop éloignés (ils ont abandonné la poursuite)
			if (mob.calculateDistance2D(campLocation.getX(), campLocation.getY(), campLocation.getZ()) > MOB_MAX_DISTANCE)
			{
				mob.deleteMe();
				mobsToRemove.add(mob);
				continue;
			}
			
			// Les mobs en combat ou avec une cible restent actifs
			// Ils ne sont pas supprimés automatiquement
		}
		
		// Nettoyer la liste
		_spawnedMobs.removeAll(mobsToRemove);
	}
	
	/**
	 * Récupère le centre du camp (premier NPC ou owner)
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
	 * @return true si la tente est montée
	 */
	public boolean canRespawnAt()
	{
		return _isActive && (_status == CampStatus.TENT_SETUP);
	}
	
	/**
	 * Récupère la position de respawn au camp
	 * @return Location pour le respawn, ou null si impossible
	 */
	public Location getRespawnLocation()
	{
		if (!canRespawnAt())
		{
			return null;
		}
		
		// Vérifier le cooldown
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
		
		// Trouver la tente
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
		
		// Générer une position aléatoire près de la tente
		final int offsetX = Rnd.get(-RESPAWN_OFFSET_RANGE, RESPAWN_OFFSET_RANGE);
		final int offsetY = Rnd.get(-RESPAWN_OFFSET_RANGE, RESPAWN_OFFSET_RANGE);
		
		final Location respawnLoc = new Location(tentNpc.getX() + offsetX, tentNpc.getY() + offsetY, tentNpc.getZ(), tentNpc.getHeading());
		
		// Enregistrer le temps de respawn
		_lastRespawnTime = currentTime;
		
		// Message RP
		broadcastCampMessage("Une âme réintègre le campement...");
		
		return respawnLoc;
	}
	
	/**
	 * Envoie un message à tous les joueurs proches du camp (utilise CreatureSay + ChatType.NPC_GENERAL)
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
			source = _npcs.get(0); // Un NPC est un Creature → OK
			sourceName = source.getName();
		}
		else
		{
			source = _owner; // Player → OK aussi
			sourceName = _owner.getName();
		}
		
		// CORRECT Constructor Mobius custom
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
	 * Envoie un message personnel (CreatureSay) au joueur
	 */
	private void sendPersonalMessage(Player player, String message)
	{
		if (player == null)
		{
			return;
		}
		
		// Ici aussi, signature correcte :
		// (Creature activeChar, ChatType type, String senderName, String text)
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
	 * Spawne un NPC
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
	 * Nettoie complètement le camp NOTE: Les mobs d'attaque ne sont PAS forcément supprimés ici (Option 3) Ils continuent d'exister jusqu'à ce qu'ils soient tués, s'éloignent, ou deviennent inactifs
	 */
	public void cleanup()
	{
		stopCampMechanics();
		
		// Supprimer tous les NPCs du camp (feu, tente)
		final List<Npc> npcsToRemove = new ArrayList<>(_npcs);
		for (Npc npc : npcsToRemove)
		{
			if (npc != null)
			{
				npc.deleteMe();
			}
		}
		_npcs.clear();
		
		// OPTION 3: Les mobs spawned restent actifs même après cleanup du camp
		// Ils seront gérés par cleanupIdleMobs() s'ils deviennent inactifs ou s'éloignent
		// OU ils mourront naturellement en combat
		
		// Pour le shutdown serveur, on force quand même le nettoyage
		if (!_spawnedMobs.isEmpty())
		{
			// Note: cette partie sera appelée uniquement au shutdown via cleanupAllCamps()
			// En gameplay normal, les mobs persistent après démontage
		}
		
		// Reset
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
	 * Permet à un joueur de voler/détruire le camp
	 * @param player
	 * @return
	 */
	public boolean destroy(Player player)
	{
		if (_status == CampStatus.EMPTY)
		{
			sendPersonalMessage(player, "Il n'y a aucun campement ici.");
			return false;
		}
		
		broadcastCampMessage(player.getName() + " détruit le campement !");
		cleanup();
		return true;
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