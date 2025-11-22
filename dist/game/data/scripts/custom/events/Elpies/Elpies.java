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
 * 
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR
 * IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */
package custom.events.Elpies;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import org.w3c.dom.Document;
import org.w3c.dom.Node;

import org.l2jmobius.Config;
import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.commons.time.SchedulingPattern;
import org.l2jmobius.commons.time.TimeUtil;
import org.l2jmobius.commons.util.IXmlReader;
import org.l2jmobius.gameserver.model.StatSet;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.actor.instance.EventMonster;
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.model.quest.Event;
import org.l2jmobius.gameserver.model.skill.AbnormalVisualEffect;
import org.l2jmobius.gameserver.util.Broadcast;

public class Elpies extends Event
{
	// NPC IDs
	private static final int ELPY = 900100;
	private static final int BOSS = 900099;
	
	// Event configuration
	private static final int REINFORCEMENT_INTERVAL = 120000; // 2 minutes
	private static final int REINFORCEMENT_AMOUNT = 5;
	private static final int BOSS_SPAWN_THRESHOLD = 15;
	private static final int MAX_REINFORCEMENTS = 2;
	private static final int SCATTER_RADIUS_SQUARED = 100000000; // 10000^2 pour éviter sqrt()
	private static final int MIN_SCATTER_ATTEMPTS = 5;
	private static final int MAX_SCATTER_ATTEMPTS = 20;
	
	// Boss regeneration
	private static final int BOSS_REGEN_DELAY = 8000;
	private static final int BOSS_REGEN_PERCENT = 30;
	private volatile ScheduledFuture<?> _bossRegenTask = null;
	
	// Anti-AOE system
	private static final int STUN_THRESHOLD = 8;
	private static final int KILL_RESET_TIME = 10000;
	
	// Event settings
	private static final int ELPY_AMOUNT = 15;
	private static final int EVENT_DURATION_MINUTES = 12;
	
	// Drop tables
	private static final int[][] DROPLIST_CONSUMABLES =
	{
		// { 1540, 80, 1, 2 }, // Quick Healing Potion
		// { 728, 60, 1, 2 }, // Mana Potion
		// { 5575, 30, 100, 400 }, // Ancient Adena
		{
			947,
			5,
			0,
			1
		}, // Enchant B Weapon
		{
			948,
			5,
			1,
			1
		}, // Enchant B armor
		{
			22025,
			15,
			5,
			10
		}, // Powerful Healing Potion
		{
			6622,
			10,
			1,
			1
		}, // Giant's Codex
		{
			20034,
			5,
			1,
			1
		}, // Revita Pop
		{
			20004,
			1,
			1,
			1
		}, // Energy Ginseng
		{
			20004,
			0,
			1,
			1
		} // Energy Ginseng
	};
	
	private static final int[][] DROPLIST_CRYSTALS =
	{
		// { 1458, 80, 50, 100 }, // Crystal D-Grade
		// { 1459, 60, 40, 80 }, // Crystal C-Grade
		// { 1460, 40, 20, 50 }, // Crystal B-Grade
		// { 1461, 30, 5, 40 }, // Crystal A-Grade
		{
			1462,
			5,
			5,
			20
		} // Crystal S-Grade
	};
	
	private static final int[][] DROPLIST_GEMSTONES =
	{
		{
			2132,
			18,
			1,
			4
		}, // Gemstone B
		{
			2133,
			15,
			1,
			3
		}, // Gemstone A
		{
			2134,
			2,
			1,
			1
		} // Gemstone S
	};
	
	private static final int[][] BOSS_DROPLIST_SPECIAL =
	{
		{
			729,
			50,
			2,
			3
		}, // Enchant A Weapon
		{
			730,
			50,
			2,
			3
		}, // Enchant A Armor
		{
			1462,
			15,
			15,
			30
		}, // Crystal S-Grade
		{
			5575,
			100,
			1000,
			22000
		}, // Ancient Adena
		{
			6569,
			15,
			1,
			1
		}, // Blessed Enchant A Weapon
		{
			6570,
			15,
			1,
			1
		}, // Blessed Enchant A Armor
		{
			4042,
			50,
			8,
			20
		},
		{
			5550,
			50,
			8,
			10
		},
		{
			4044,
			50,
			8,
			15
		},
		{
			1888,
			50,
			8,
			15
		},
		{
			1887,
			50,
			6,
			20
		},
		{
			1890,
			50,
			4,
			20
		},
		{
			1540,
			80,
			1,
			2
		}, // Quick Healing Potion
		{
			728,
			60,
			1,
			2
		}, // Mana Potion
		{
			947,
			5,
			0,
			1
		}, // Enchant B Weapon
		{
			948,
			5,
			1,
			1
		} // Enchant B armor
	};
	private final Map<Integer, Map<Integer, Long>> _bossParticipants = new ConcurrentHashMap<>();
	
	// Event state variables
	private volatile boolean _eventActive = false;
	private volatile ScheduledFuture<?> _eventTask = null;
	private volatile ScheduledFuture<?> _reinforcementTask = null;
	private final Set<Npc> _elpies = ConcurrentHashMap.newKeySet();
	private volatile boolean _bossSpawned = false;
	private volatile int _pillardsKilled = 0;
	private volatile int _reinforcementCount = 0;
	private volatile EventLocation _spawnLocation;
	
	// Thread-safe kill tracking
	private final Map<Integer, KillTracker> _playerKillTrackers = new ConcurrentHashMap<>();
	private final ReentrantReadWriteLock _eventLock = new ReentrantReadWriteLock();
	
	// Thread-safe kill tracker class
	private static class KillTracker
	{
		private volatile int killCount = 0;
		private volatile long lastKillTime = 0;
		private volatile ScheduledFuture<?> resetTask = null;
		private final Object lock = new Object();
		
		public void addKill()
		{
			synchronized (lock)
			{
				killCount++;
				
				// Cancel previous reset task
				if ((resetTask != null) && !resetTask.isDone())
				{
					resetTask.cancel(false);
				}
			}
		}
		
		public int getKillCount()
		{
			synchronized (lock)
			{
				return killCount;
			}
		}
		
		public void reset()
		{
			synchronized (lock)
			{
				killCount = 0;
				lastKillTime = 0;
				if ((resetTask != null) && !resetTask.isDone())
				{
					resetTask.cancel(false);
					resetTask = null;
				}
			}
		}
		
		public void setResetTask(ScheduledFuture<?> task)
		{
			synchronized (lock)
			{
				this.resetTask = task;
			}
		}
	}
	
	private Elpies()
	{
		addSpawnId(ELPY);
		addSpawnId(BOSS);
		addKillId(ELPY);
		addKillId(BOSS);
		addAttackId(BOSS);
		
		loadConfig();
	}
	
	private void loadConfig()
	{
		new IXmlReader()
		{
			@Override
			public void load()
			{
				try
				{
					parseDatapackFile("data/scripts/custom/events/Elpies/config.xml");
				}
				catch (Exception e)
				{
					LOGGER.warning("Elpies: Could not load config file: " + e.getMessage());
				}
			}
			
			@Override
			public void parseDocument(Document doc, File f)
			{
				final AtomicInteger count = new AtomicInteger(0);
				forEach(doc, "event", eventNode ->
				{
					final StatSet att = new StatSet(parseAttributes(eventNode));
					final String name = att.getString("name");
					for (Node node = doc.getDocumentElement().getFirstChild(); node != null; node = node.getNextSibling())
					{
						switch (node.getNodeName())
						{
							case "schedule":
							{
								final StatSet attributes = new StatSet(parseAttributes(node));
								final String pattern = attributes.getString("pattern");
								if ((pattern != null) && !pattern.isEmpty())
								{
									try
									{
										final SchedulingPattern schedulingPattern = new SchedulingPattern(pattern);
										final StatSet params = new StatSet();
										params.set("Name", name);
										params.set("SchedulingPattern", pattern);
										// Ajoute un délai aléatoire entre 0 et 120 minutes
										int randomDelayMinutes = getRandom(0, 120);
										long randomDelayMillis = randomDelayMinutes * 60000L;
										
										final long delay = schedulingPattern.getDelayToNextFromNow() + randomDelayMillis;
										getTimers().addTimer("Schedule" + count.incrementAndGet(), params, delay + 5000, null, null);
										
										LOGGER.info("Event " + name + " scheduled at " + TimeUtil.getDateTimeString(System.currentTimeMillis() + delay) + " (+" + randomDelayMinutes + " min aléatoires)");
									}
									catch (Exception e)
									{
										LOGGER.warning("Elpies: Invalid scheduling pattern: " + pattern);
									}
								}
								break;
							}
						}
					}
				});
			}
		}.load();
	}
	
	@Override
	public void onTimerEvent(String event, StatSet params, Npc npc, Player player)
	{
		if (event.startsWith("Schedule"))
		{
			eventStart(null);
			final String pattern = params.getString("SchedulingPattern");
			if (pattern != null)
			{
				try
				{
					final SchedulingPattern schedulingPattern = new SchedulingPattern(pattern);
					final long delay = schedulingPattern.getDelayToNextFromNow();
					getTimers().addTimer(event, params, delay + 5000, null, null);
					LOGGER.info("Event " + params.getString("Name") + " scheduled at " + TimeUtil.getDateTimeString(System.currentTimeMillis() + delay));
				}
				catch (Exception e)
				{
					LOGGER.warning("Elpies: Error rescheduling event: " + e.getMessage());
				}
			}
		}
	}
	
	@Override
	public boolean eventBypass(Player player, String bypass)
	{
		return false;
	}
	
	@Override
	public boolean eventStart(Player eventMaker)
	{
		_eventLock.writeLock().lock();
		try
		{
			if (_eventActive)
			{
				return false;
			}
			
			// Validation
			if (!Config.CUSTOM_NPC_DATA)
			{
				LOGGER.info(getName() + ": Event can't be started because custom NPC table is disabled!");
				if (eventMaker != null)
				{
					eventMaker.sendMessage("Event " + getName() + " can't be started because custom NPC table is disabled!");
				}
				return false;
			}
			
			if ((ELPY_AMOUNT <= 0) || (EVENT_DURATION_MINUTES <= 0))
			{
				LOGGER.warning("Elpies: Invalid configuration - ELPY_AMOUNT or EVENT_DURATION_MINUTES <= 0");
				return false;
			}
			
			// Initialize event
			resetEventState();
			_spawnLocation = getRandomEntry(EventLocation.values());
			long despawnDelay = EVENT_DURATION_MINUTES * 60000L;
			
			// Spawn initial wave
			if (!spawnScatteredElpies(ELPY_AMOUNT, despawnDelay))
			{
				LOGGER.warning("Elpies: Failed to spawn initial wave");
				return false;
			}
			
			_eventActive = true;
			
			// Start reinforcement timer
			_reinforcementTask = ThreadPool.scheduleAtFixedRate(this::spawnReinforcements, REINFORCEMENT_INTERVAL, REINFORCEMENT_INTERVAL);
			
			// Broadcast messages
			broadcastEventStart();
			
			// Schedule event end
			_eventTask = ThreadPool.schedule(() ->
			{
				Broadcast.toAllOnlinePlayers("Les pillards s'enfuient !");
				eventStop();
			}, despawnDelay);
			
			return true;
		}
		finally
		{
			_eventLock.writeLock().unlock();
		}
	}
	
	private void resetEventState()
	{
		_pillardsKilled = 0;
		_reinforcementCount = 0;
		_bossSpawned = false;
		_elpies.clear();
		_bossParticipants.clear(); // Ajouter cette ligne
		cleanupKillTrackers();
	}
	
	private void cleanupKillTrackers()
	{
		for (KillTracker tracker : _playerKillTrackers.values())
		{
			if (tracker != null)
			{
				tracker.reset();
			}
		}
		_playerKillTrackers.clear();
	}
	
	private void broadcastEventStart()
	{
		Broadcast.toAllOnlinePlayers("Des pillards attaquent !");
		Broadcast.toAllOnlinePlayers("*Les villageois cedent a la panique et fuient !");
		Broadcast.toAllOnlinePlayers("Les pillards ont passes les portes de " + _spawnLocation.getName());
		Broadcast.toAllOnlinePlayers("Vous avez " + EVENT_DURATION_MINUTES + " minutes pour aider les habitants !");
	}
	
	private boolean spawnScatteredElpies(int amount, long despawnDelay)
	{
		List<int[]> usedPositions = new ArrayList<>();
		int successfulSpawns = 0;
		
		for (int i = 0; i < amount; i++)
		{
			int[] position = findValidSpawnPosition(usedPositions);
			if (position != null)
			{
				Npc spawned = addSpawn(ELPY, position[0], position[1], _spawnLocation.getZ(), getRandom(360), true, despawnDelay);
				if (spawned != null)
				{
					_elpies.add(spawned);
					usedPositions.add(position);
					successfulSpawns++;
				}
			}
		}
		
		LOGGER.info("Elpies: Successfully spawned " + successfulSpawns + "/" + amount + " creatures");
		return successfulSpawns > 0;
	}
	
	private int[] findValidSpawnPosition(List<int[]> usedPositions)
	{
		for (int attempts = 0; attempts < MAX_SCATTER_ATTEMPTS; attempts++)
		{
			int x = _spawnLocation.getRandomX();
			int y = _spawnLocation.getRandomY();
			
			if ((attempts < MIN_SCATTER_ATTEMPTS) || isPositionValid(x, y, usedPositions))
			{
				return new int[]
				{
					x,
					y
				};
			}
		}
		return null;
	}
	
	private boolean isPositionValid(int x, int y, List<int[]> usedPositions)
	{
		for (int[] pos : usedPositions)
		{
			long distanceSquared = ((long) (x - pos[0]) * (x - pos[0])) + ((long) (y - pos[1]) * (y - pos[1]));
			if (distanceSquared < SCATTER_RADIUS_SQUARED)
			{
				return false;
			}
		}
		return true;
	}
	
	private void spawnReinforcements()
	{
		_eventLock.readLock().lock();
		try
		{
			if (!_eventActive || (_reinforcementCount >= MAX_REINFORCEMENTS))
			{
				return;
			}
		}
		finally
		{
			_eventLock.readLock().unlock();
		}
		
		if (spawnScatteredElpies(REINFORCEMENT_AMOUNT, EVENT_DURATION_MINUTES * 60000L))
		{
			_reinforcementCount++;
			Broadcast.toAllOnlinePlayers("Les pillards ont des renforts !!!");
		}
	}
	
	private void applyStunEffect(Player player)
	{
		try
		{
			// Arrêter les actions en cours
			player.stopMove(null);
			player.abortAttack();
			player.abortCast();
			
			// Appliquer l'état "stunned" mécaniquement et visuellement
			player.startStunning();
			player.disableAllSkills();
			player.startAbnormalVisualEffect(true, AbnormalVisualEffect.STUN);
			
			player.sendMessage("Vous avez été étourdi pour avoir tué trop de pillards d'un coup ! Évitez les AOE massives !");
			Broadcast.toAllOnlinePlayers(player.getName() + " est fatigué par le combat !");
			
			// Retirer l'effet après 10 secondes
			ThreadPool.schedule(() ->
			{
				if ((player != null) && player.isOnline())
				{
					player.stopStunning(true); // ← important !
					player.enableAllSkills();
					player.stopAbnormalVisualEffect(true, AbnormalVisualEffect.STUN);
					player.sendMessage("L'étourdissement se dissipe.");
				}
			}, 10000);
		}
		catch (Exception e)
		{
			LOGGER.warning("Elpies: Error applying manual stun effect: " + e.getMessage());
		}
	}
	
	@Override
	public boolean eventStop()
	{
		_eventLock.writeLock().lock();
		try
		{
			if (!_eventActive)
			{
				return false;
			}
			
			_eventActive = false;
			
			// Cancel all scheduled tasks
			cancelScheduledTasks();
			
			// Cleanup kill trackers
			cleanupKillTrackers();
			
			// Remove all NPCs
			cleanupNpcs();
			
			// Broadcast end messages
			broadcastEventEnd();
			
			// Reset state
			resetEventState();
			
			return true;
		}
		finally
		{
			_eventLock.writeLock().unlock();
		}
	}
	
	private void cancelScheduledTasks()
	{
		if (_eventTask != null)
		{
			_eventTask.cancel(false);
			_eventTask = null;
		}
		if (_reinforcementTask != null)
		{
			_reinforcementTask.cancel(false);
			_reinforcementTask = null;
		}
		if (_bossRegenTask != null)
		{
			_bossRegenTask.cancel(false);
			_bossRegenTask = null;
		}
	}
	
	private void cleanupNpcs()
	{
		for (Npc npc : _elpies)
		{
			if ((npc != null) && !npc.isDead())
			{
				npc.deleteMe();
			}
		}
		_elpies.clear();
	}
	
	private void broadcastEventEnd()
	{
		int totalExpectedKills = ELPY_AMOUNT + (_reinforcementCount * REINFORCEMENT_AMOUNT);
		
		if (_pillardsKilled >= totalExpectedKills)
		{
			Broadcast.toAllOnlinePlayers("Victoire totale !");
			Broadcast.toAllOnlinePlayers("Les pillards baignent dans leur sang ! C'est un massacre !");
		}
		else if (_pillardsKilled >= BOSS_SPAWN_THRESHOLD)
		{
			Broadcast.toAllOnlinePlayers("Victoire partielle !");
			Broadcast.toAllOnlinePlayers("Mais les villageois sont saufs grace a vous !");
		}
		else
		{
			Broadcast.toAllOnlinePlayers("Les pillards ont reussi a fuir avec leur butin !");
			Broadcast.toAllOnlinePlayers("Mais les villageois sont saufs grace a vous !");
		}
	}
	
	@Override
	public void onAttack(Npc npc, Player attacker, int damage, boolean isSummon)
	{
		if ((npc.getId() == BOSS) && _eventActive && (attacker != null))
		{
			// Tracker les participants et leurs dégâts au boss
			_bossParticipants.computeIfAbsent(npc.getObjectId(), k -> new ConcurrentHashMap<>()).merge(attacker.getObjectId(), (long) damage, Long::sum);
			
			// Cancel current regen task
			if (_bossRegenTask != null)
			{
				_bossRegenTask.cancel(false);
				_bossRegenTask = null;
			}
			
			// Start new regen timer
			startBossRegenTimer(npc);
		}
		return;
	}
	
	private void startBossRegenTimer(Npc boss)
	{
		_bossRegenTask = ThreadPool.schedule(() ->
		{
			if ((boss != null) && !boss.isDead() && _eventActive)
			{
				int regenAmount = (int) ((boss.getMaxHp() * BOSS_REGEN_PERCENT) / 100.0);
				double newHp = Math.min(boss.getCurrentHp() + regenAmount, boss.getMaxHp());
				boss.setCurrentHp(newHp);
				Broadcast.toAllOnlinePlayers("Le chef des pillards reprend des forces !");
			}
		}, BOSS_REGEN_DELAY);
	}
	
	@Override
	public void onKill(Npc npc, Player killer, boolean isSummon)
	{
		if ((npc == null) || (killer == null))
		{
			return;
		}
		_eventLock.readLock().lock();
		try
		{
			if (!_eventActive)
			{
				return;
			}
		}
		finally
		{
			_eventLock.readLock().unlock();
		}
		
		_elpies.remove(npc);
		_pillardsKilled++;
		
		// Handle anti-AOE system for regular mobs
		if (npc.getId() == ELPY)
		{
			handleAntiAoeSystem(killer);
			handleNormalMobDrop(npc, killer);
		}
		else if (npc.getId() == BOSS)
		{
			handleBossKill(npc, killer);
		}
		
		// Check for boss spawn
		if (!_bossSpawned && (_pillardsKilled >= BOSS_SPAWN_THRESHOLD))
		{
			spawnBoss();
		}
		
		// Check for event completion
		ThreadPool.schedule(this::checkEventCompletion, 1000);
		
		return;
	}
	
	private void handleAntiAoeSystem(Player killer)
	{
		if (killer == null)
		{
			return;
		}
		
		int killerId = killer.getObjectId();
		KillTracker tracker = _playerKillTrackers.computeIfAbsent(killerId, k -> new KillTracker());
		
		tracker.addKill();
		
		if (tracker.getKillCount() >= STUN_THRESHOLD)
		{
			applyStunEffect(killer);
			tracker.reset();
			_playerKillTrackers.remove(killerId);
		}
		else
		{
			// Schedule single reset task per tracker
			ScheduledFuture<?> resetTask = ThreadPool.schedule(() ->
			{
				KillTracker t = _playerKillTrackers.remove(killerId);
				if (t != null)
				{
					t.reset();
				}
			}, KILL_RESET_TIME);
			
			tracker.setResetTask(resetTask);
		}
	}
	
	private void handleNormalMobDrop(Npc npc, Player killer)
	{
		// Commenté pour utiliser les drops XML à la place
		dropItemImproved(npc, killer, DROPLIST_CONSUMABLES, true);
		dropItemImproved(npc, killer, DROPLIST_CRYSTALS, true);
		dropItemImproved(npc, killer, DROPLIST_GEMSTONES, true);
	}
	
	private void distributeSpecialDrops(Npc npc, Map<Player, Long> damageMap)
	{
		if (damageMap.isEmpty())
		{
			return;
		}
		
		// Total des dégâts infligés
		long totalDamage = damageMap.values().stream().mapToLong(Long::longValue).sum();
		
		for (int[] item : BOSS_DROPLIST_SPECIAL)
		{
			int itemId = item[0];
			int chance = item[1];
			int minAmount = item[2];
			int maxAmount = item[3];
			
			// Vérifier si le drop a lieu selon le taux de chance
			if (getRandom(100) < chance)
			{
				int amount = getRandom(minAmount, maxAmount + 1);
				
				// Tirage pondéré par les dégâts
				double r = (getRandom(1000000) / 1000000.0) * totalDamage;
				double cumulative = 0;
				
				for (Map.Entry<Player, Long> entry : damageMap.entrySet())
				{
					cumulative += entry.getValue();
					if (r <= cumulative)
					{
						Player winner = entry.getKey();
						try
						{
							winner.addItem(ItemProcessType.LOOT, itemId, amount, npc, true);
							winner.sendMessage("Vous avez recu : " + amount + " item(s) speciaux du boss !");
							
							// Annoncer le drop au groupe
							Broadcast.toAllOnlinePlayers(winner.getName() + " a recu une partie du butin du Chef des Pillards !");
						}
						catch (Exception e)
						{
							LOGGER.warning("Elpies: Error giving boss drop to player: " + e.getMessage());
						}
						break;
					}
				}
			}
		}
	}
	
	// Version simplifiée de handleBossKill utilisant le tracking
	private void handleBossKill(Npc npc, Player killer)
	{
		// Cancel boss regen task
		if (_bossRegenTask != null)
		{
			_bossRegenTask.cancel(false);
			_bossRegenTask = null;
		}
		
		// Broadcast victory
		Broadcast.toAllOnlinePlayers("Victoire ! Le chef des pillards a été vaincu !");
		Broadcast.toAllOnlinePlayers(killer.getName() + " a porte le coup fatal au chef des brigands !");
		
		// Drop normal pour le killer
		handleNormalMobDrop(npc, killer);
		
		// Récupérer les participants depuis notre tracker
		Map<Integer, Long> participantDamages = _bossParticipants.get(npc.getObjectId());
		Map<Player, Long> damageMap = new HashMap<>();
		
		if ((participantDamages != null) && !participantDamages.isEmpty())
		{
			// Convertir les IDs en objets Player
			for (Map.Entry<Integer, Long> entry : participantDamages.entrySet())
			{
				Player participant = getPlayerById(entry.getKey());
				if ((participant != null) && participant.isOnline())
				{
					damageMap.put(participant, entry.getValue());
				}
			}
		}
		
		// Si aucun participant tracké, utiliser le killer
		if (damageMap.isEmpty() && (killer != null))
		{
			damageMap.put(killer, 1000L);
		}
		
		// Nettoyer le tracker pour ce boss
		_bossParticipants.remove(npc.getObjectId());
		
		// Debug: afficher les participants et leurs dégâts
		if (!damageMap.isEmpty())
		{
			StringBuilder participants = new StringBuilder("Participants au combat: ");
			for (Map.Entry<Player, Long> entry : damageMap.entrySet())
			{
				participants.append(entry.getKey().getName()).append(" (").append(entry.getValue()).append(" dégâts), ");
			}
			LOGGER.info("Elpies Boss Kill - " + participants.toString());
		}
		
		// Répartition équitable des drops spéciaux
		distributeSpecialDrops(npc, damageMap);
	}
	
	// Méthode helper pour récupérer un joueur par ID
	private Player getPlayerById(int objectId)
	{
		try
		{
			return org.l2jmobius.gameserver.model.World.getInstance().getPlayer(objectId);
		}
		catch (Exception e)
		{
			return null;
		}
	}
	
	private void spawnBoss()
	{
		_bossSpawned = true;
		
		Broadcast.toAllOnlinePlayers("Les brigands appellent leur chef a la rescousse !");
		Broadcast.toAllOnlinePlayers("Le chef des pillards va vous massacrer !");
		
		Npc boss = addSpawn(BOSS, _spawnLocation.getRandomX(), _spawnLocation.getRandomY(), _spawnLocation.getZ(), getRandom(360), true, EVENT_DURATION_MINUTES * 60000L);
		
		if (boss != null)
		{
			_elpies.add(boss);
		}
		else
		{
			LOGGER.warning("Elpies: Failed to spawn boss!");
			_bossSpawned = false;
		}
	}
	
	private void checkEventCompletion()
	{
		_eventLock.readLock().lock();
		try
		{
			if (_eventActive && isEventComplete())
			{
				// Schedule with proper locking
				ThreadPool.schedule(() ->
				{
					try
					{
						eventStop();
					}
					catch (Exception e)
					{
						LOGGER.warning("Elpies: Error during event completion: " + e.getMessage());
					}
				}, 2000);
			}
		}
		finally
		{
			_eventLock.readLock().unlock();
		}
	}
	
	private boolean isEventComplete()
	{
		// Event is complete if no NPCs are left AND no more reinforcements are coming
		return _elpies.isEmpty() && (_reinforcementCount >= MAX_REINFORCEMENTS);
	}
	
	@Override
	public void onSpawn(Npc npc)
	{
		if (npc instanceof EventMonster)
		{
			((EventMonster) npc).eventSetDropOnGround(true);
			((EventMonster) npc).eventSetBlockOffensiveSkills(false);
		}
		return;
	}
	
	private enum EventLocation
	{
		
		// GLUDIN("Gludin", -84040, -81420, 150257, 151175, -3125),
		// HV("Hunters Village", 116094, 117141, 75776, 77072, -2700);
		FLORAN("Floran", 16530, 18641, 169394, 170965, -3488);
		
		private final String _name;
		private final int _minX;
		private final int _maxX;
		private final int _minY;
		private final int _maxY;
		private final int _z;
		
		EventLocation(String name, int minX, int maxX, int minY, int maxY, int z)
		{
			_name = name;
			_minX = minX;
			_maxX = maxX;
			_minY = minY;
			_maxY = maxY;
			_z = z;
		}
		
		public String getName()
		{
			return _name;
		}
		
		public int getRandomX()
		{
			return getRandom(_minX, _maxX);
		}
		
		public int getRandomY()
		{
			return getRandom(_minY, _maxY);
		}
		
		public int getZ()
		{
			return _z;
		}
	}
	
	private void dropItemImproved(Npc mob, Player player, int[][] droplist, boolean directToInventory)
	{
		for (int[] drop : droplist)
		{
			if (drop.length < 4)
			{
				continue;
			}
			
			final int chance = getRandom(100);
			
			if (chance < drop[1])
			{
				final int amount = getRandom(drop[2], drop[3] + 1); // +1 car getRandom est exclusif
				if (amount > 0)
				{
					try
					{
						if (directToInventory)
						{
							player.addItem(ItemProcessType.LOOT, drop[0], amount, mob, true);
						}
						else
						{
							mob.dropItem(player, drop[0], amount);
						}
					}
					catch (Exception e)
					{
						LOGGER.warning("Elpies: Error dropping item " + drop[0] + ": " + e.getMessage());
					}
				}
			}
		}
	}
	
	public static void main(String[] args)
	{
		new Elpies();
	}
}