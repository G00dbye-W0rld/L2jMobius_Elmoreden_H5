package custom.events.DangerRoad;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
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
import org.l2jmobius.commons.util.Rnd;
import org.l2jmobius.gameserver.model.StatSet;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.actor.instance.EventMonster;
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.model.quest.Event;
import org.l2jmobius.gameserver.util.Broadcast;

public class DangerRoad extends Event
{
	// Monster IDs par zone de niveau
	private static final int[] BANDITS_15_25 =
	{
		900011
	
	}; // Bandits simples
	private static final int[] BRIGANDS_25_42 =
	{
		900012
	}; // Brigands organisés
	private static final int[] ORC_HORDES_40_60 =
	{
		900013
	
	}; // Hordes d'orcs
	private static final int[] ORC_WARRIORS_50_70 =
	{
		900014
	
	}; // Orcs guerriers
	private static final int[] SPECTRES_60_80 =
	{
		900015
	}; // Spectres puissants
	
	// Reinforcement monsters (plus forts)
	private static final int[] ELITE_BANDITS_15_25 =
	{
		900021
	};
	private static final int[] ELITE_BRIGANDS_25_42 =
	{
		900022
	};
	private static final int[] ELITE_ORCS_40_60 =
	{
		900023
	};
	private static final int[] ELITE_ORC_WARRIORS_50_70 =
	{
		900024
	};
	private static final int[] ELITE_SPECTRES_60_80 =
	{
		900025
	};
	
	// Event configuration
	private static final int REINFORCEMENT_DELAY = 200000; // 10 minutes après le spawn initial
	private static final int INITIAL_SPAWN_AMOUNT = 10; // Monstres initiaux par zone
	private static final int REINFORCEMENT_AMOUNT = 6; // Renforts par zone
	private static final int EVENT_DURATION_MINUTES = 10;
	private static final int SCATTER_RADIUS_SQUARED = 40000000; // 6300^2 pour éviter sqrt()
	private static final int MIN_SCATTER_ATTEMPTS = 3;
	private static final int MAX_SCATTER_ATTEMPTS = 15;
	
	// Drop tables par niveau (sans matériaux)
	private static final int[][] DROPLIST_15_25 =
	{
		{
			1458,
			60,
			30,
			80
		}, // Crystal D-Grade
		{
			5575,
			40,
			500,
			2000
		}, // Ancient Adena
		{
			1540,
			50,
			3,
			8
		}, // Quick Healing Potion
		{
			728,
			45,
			2,
			6
		} // Mana Potion
	};
	
	private static final int[][] DROPLIST_25_42 =
	{
		{
			1459,
			55,
			25,
			70
		}, // Crystal C-Grade
		{
			1458,
			30,
			15,
			40
		}, // Crystal D-Grade
		{
			5575,
			50,
			1000,
			5000
		}, // Ancient Adena
		{
			1060,
			40,
			3,
			8
		}, // Lesser Healing Potion
		{
			728,
			35,
			3,
			7
		} // Mana Potion
	};
	
	private static final int[][] DROPLIST_40_60 =
	{
		{
			1460,
			50,
			20,
			60
		}, // Crystal B-Grade
		{
			1459,
			35,
			20,
			50
		}, // Crystal C-Grade
		{
			5575,
			55,
			3000,
			10000
		}, // Ancient Adena
		{
			1061,
			45,
			2,
			6
		}, // Healing Potion
		{
			728,
			40,
			4,
			10
		}, // Mana Potion
		{
			2132,
			8,
			1,
			2
		} // Gemstone B
	};
	
	private static final int[][] DROPLIST_50_70 =
	{
		{
			1461,
			45,
			15,
			50
		}, // Crystal A-Grade
		{
			1460,
			40,
			15,
			45
		}, // Crystal B-Grade
		{
			5575,
			60,
			5000,
			15000
		}, // Ancient Adena
		{
			1062,
			50,
			2,
			5
		}, // Haste Potion
		{
			728,
			45,
			5,
			12
		}, // Mana Potion
		{
			2133,
			12,
			1,
			2
		}, // Gemstone A
		{
			947,
			3,
			1,
			1
		} // Enchant Weapon B
	};
	
	private static final int[][] DROPLIST_60_80 =
	{
		{
			1462,
			40,
			10,
			40
		}, // Crystal S-Grade
		{
			1461,
			45,
			10,
			35
		}, // Crystal A-Grade
		{
			5575,
			65,
			10000,
			25000
		}, // Ancient Adena
		{
			22025,
			55,
			3,
			8
		}, // Powerful Healing Potion
		{
			6622,
			20,
			1,
			1
		}, // Giant's Codex
		{
			2134,
			15,
			1,
			1
		}, // Gemstone S
		{
			729,
			5,
			1,
			1
		}, // Enchant Weapon A
		{
			730,
			5,
			1,
			1
		} // Enchant Armor A
	};
	
	// Reinforcement drops (meilleurs que les normaux)
	private static final int[][] REINFORCEMENT_DROPLIST_15_25 =
	{
		{
			1458,
			80,
			50,
			120
		}, // Plus de Crystal D
		{
			5575,
			60,
			1000,
			3500
		}, // Plus d'Ancient Adena
		{
			947,
			5,
			1,
			1
		}, // Chance d'Enchant B Weapon
		{
			1540,
			70,
			5,
			12
		} // Plus de potions
	};
	
	private static final int[][] REINFORCEMENT_DROPLIST_25_42 =
	{
		{
			1459,
			75,
			40,
			100
		},
		{
			5575,
			65,
			2000,
			7000
		},
		{
			947,
			8,
			1,
			1
		},
		{
			948,
			8,
			1,
			1
		}, // Enchant B Armor
		{
			1060,
			60,
			4,
			10
		}
	};
	
	private static final int[][] REINFORCEMENT_DROPLIST_40_60 =
	{
		{
			1460,
			70,
			30,
			80
		},
		{
			5575,
			70,
			5000,
			15000
		},
		{
			729,
			3,
			1,
			1
		}, // Enchant A Weapon
		{
			730,
			3,
			1,
			1
		}, // Enchant A Armor
		{
			2132,
			15,
			1,
			3
		},
		{
			1061,
			65,
			3,
			8
		}
	};
	
	private static final int[][] REINFORCEMENT_DROPLIST_50_70 =
	{
		{
			1461,
			65,
			25,
			70
		},
		{
			5575,
			75,
			8000,
			20000
		},
		{
			729,
			5,
			1,
			1
		},
		{
			730,
			5,
			1,
			1
		},
		{
			6569,
			2,
			1,
			1
		}, // Blessed Enchant A Weapon
		{
			2133,
			20,
			1,
			3
		}
	};
	
	private static final int[][] REINFORCEMENT_DROPLIST_60_80 =
	{
		{
			1462,
			60,
			20,
			60
		},
		{
			5575,
			80,
			15000,
			35000
		},
		{
			729,
			8,
			1,
			2
		},
		{
			730,
			8,
			1,
			2
		},
		{
			6569,
			4,
			1,
			1
		},
		{
			6570,
			4,
			1,
			1
		}, // Blessed Enchant A Armor
		{
			2134,
			25,
			1,
			2
		}
	};
	
	// Event state variables
	private volatile boolean _eventActive = false;
	private volatile ScheduledFuture<?> _eventTask = null;
	private volatile ScheduledFuture<?> _reinforcementTask = null;
	private final Set<Npc> _spawnedMobs = ConcurrentHashMap.newKeySet();
	private volatile boolean _reinforcementSpawned = false;
	// NOUVELLE VARIABLE : Zone active courante
	private volatile DangerZone _activeZone = null;
	
	private final ReentrantReadWriteLock _eventLock = new ReentrantReadWriteLock();
	
	// Zone definitions
	private enum DangerZone
	{
		NEWBIE_ROAD("les sentiers du sud de Gludin", -68465, -69165, 177615, 178603, -3696, 15, 25, BANDITS_15_25, ELITE_BANDITS_15_25, DROPLIST_15_25, REINFORCEMENT_DROPLIST_15_25),
		GLUDIN_PASS("les chemins de Gludio", -6584, -5784, 129288, 130320, -3696, 25, 42, BRIGANDS_25_42, ELITE_BRIGANDS_25_42, DROPLIST_25_42, REINFORCEMENT_DROPLIST_25_42),
		DION_HIGHLANDS("les collines sauvages de Dion", 27255, 28206, 145064, 145681, -2896, 40, 60, ORC_HORDES_40_60, ELITE_ORCS_40_60, DROPLIST_40_60, REINFORCEMENT_DROPLIST_40_60),
		GIRAN_PLAINS("les vastes plaines du port de Giran", 46124, 48097, 182840, 184398, -3544, 50, 70, ORC_WARRIORS_50_70, ELITE_ORC_WARRIORS_50_70, DROPLIST_50_70, REINFORCEMENT_DROPLIST_50_70),
		OREN_WASTELAND("les forêts obscures d'Oren", 75749, 77088, 32812, 33687, -3520, 60, 80, SPECTRES_60_80, ELITE_SPECTRES_60_80, DROPLIST_60_80, REINFORCEMENT_DROPLIST_60_80);
		
		private final String name;
		private final int minX, maxX, minY, maxY, z;
		private final int minLevel, maxLevel;
		private final int[] normalMobs, eliteMobs;
		private final int[][] normalDrops, eliteDrops;
		
		DangerZone(String name, int minX, int maxX, int minY, int maxY, int z, int minLevel, int maxLevel, int[] normalMobs, int[] eliteMobs, int[][] normalDrops, int[][] eliteDrops)
		{
			this.name = name;
			this.minX = minX;
			this.maxX = maxX;
			this.minY = minY;
			this.maxY = maxY;
			this.z = z;
			this.minLevel = minLevel;
			this.maxLevel = maxLevel;
			this.normalMobs = normalMobs;
			this.eliteMobs = eliteMobs;
			this.normalDrops = normalDrops;
			this.eliteDrops = eliteDrops;
		}
		
		public String getName()
		{
			return name;
		}
		
		public int getRandomX()
		{
			return getRandom(minX, maxX);
		}
		
		public int getRandomY()
		{
			return getRandom(minY, maxY);
		}
		
		public int getZ()
		{
			return z;
		}
		
		public int getMinLevel()
		{
			return minLevel;
		}
		
		public int getMaxLevel()
		{
			return maxLevel;
		}
		
		public int[] getNormalMobs()
		{
			return normalMobs;
		}
		
		public int[] getEliteMobs()
		{
			return eliteMobs;
		}
		
		public int[][] getNormalDrops()
		{
			return normalDrops;
		}
		
		public int[][] getEliteDrops()
		{
			return eliteDrops;
		}
	}
	
	private DangerRoad()
	{
		// Register tous les monstres pour les events
		registerAllMobIds();
		loadConfig();
	}
	
	private void registerAllMobIds()
	{
		for (DangerZone zone : DangerZone.values())
		{
			for (int mobId : zone.getNormalMobs())
			{
				addSpawnId(mobId);
				addKillId(mobId);
			}
			for (int mobId : zone.getEliteMobs())
			{
				addSpawnId(mobId);
				addKillId(mobId);
			}
		}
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
										final long delay = schedulingPattern.getDelayToNextFromNow();
										getTimers().addTimer("Schedule" + count.incrementAndGet(), params, delay + 5000, null, null);
										LOGGER.info("Event " + name + " scheduled at " + TimeUtil.getDateTimeString(System.currentTimeMillis() + delay));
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
			onEventStart();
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
			
			// Initialize event
			resetEventState();
			long despawnDelay = EVENT_DURATION_MINUTES * 60000L;
			
			// MODIFICATION PRINCIPALE : Sélection aléatoire d'UNE SEULE zone
			DangerZone[] zones = DangerZone.values();
			_activeZone = zones[getRandom(zones.length)];
			
			// Spawn initial wave UNIQUEMENT dans la zone sélectionnée
			int totalSpawned = spawnMobsInZone(_activeZone, false, despawnDelay);
			
			if (totalSpawned == 0)
			{
				LOGGER.warning("Elpies: Failed to spawn any mobs in " + _activeZone.getName());
				return false;
			}
			
			_eventActive = true;
			
			// Start reinforcement timer (une seule vague de renforts)
			_reinforcementTask = ThreadPool.schedule(this::spawnReinforcements, REINFORCEMENT_DELAY);
			
			// Broadcast messages
			broadcastEventStart();
			
			// Schedule event end
			_eventTask = ThreadPool.schedule(() ->
			{
				Broadcast.toAllOnlinePlayers("Les ombres se retirent... Les chemins retrouvent leur quietude.");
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
		_spawnedMobs.clear();
		_reinforcementSpawned = false;
		_activeZone = null; // Reset de la zone active
	}
	
	private void broadcastEventStart()
	{
		Broadcast.toAllOnlinePlayers("*** Par les Dieux ! Les routes d'Elmoreden sont en peril ! ***");
		Broadcast.toAllOnlinePlayers("Des hordes de brigands et de creatures malfaisantes surgissent !");
		// Message spécifique à la zone active
		Broadcast.toAllOnlinePlayers("La menace se concentre sur " + _activeZone.getName() + " ! (niveau " + _activeZone.getMinLevel() + "-" + _activeZone.getMaxLevel() + ")");
		Broadcast.toAllOnlinePlayers("Nobles aventuriers, votre courage est requis pour purger ces chemins maudits !");
		Broadcast.toAllOnlinePlayers("Que la bravoure guide vos lames durant ces " + EVENT_DURATION_MINUTES + " minutes d'epreuve !");
	}
	
	private int spawnMobsInZone(DangerZone zone, boolean isReinforcement, long despawnDelay)
	{
		int amount = isReinforcement ? REINFORCEMENT_AMOUNT : INITIAL_SPAWN_AMOUNT;
		int[] mobIds = isReinforcement ? zone.getEliteMobs() : zone.getNormalMobs();
		List<int[]> usedPositions = new ArrayList<>();
		int successfulSpawns = 0;
		
		if (isReinforcement)
		{
			Broadcast.toAllOnlinePlayers("Des creatures d'elite emergent dans " + zone.getName() + " ! Prenez garde, braves guerriers !");
		}
		
		for (int i = 0; i < amount; i++)
		{
			int[] position = findValidSpawnPosition(zone, usedPositions);
			if (position != null)
			{
				int mobId = getRandomEntry(mobIds);
				Npc spawned = addSpawn(mobId, position[0], position[1], zone.getZ(), getRandom(360), true, despawnDelay);
				if (spawned != null)
				{
					_spawnedMobs.add(spawned);
					usedPositions.add(position);
					successfulSpawns++;
				}
			}
		}
		
		LOGGER.info("Elpies: Spawned " + successfulSpawns + "/" + amount + " mobs in " + zone.getName());
		return successfulSpawns;
	}
	
	private int[] findValidSpawnPosition(DangerZone zone, List<int[]> usedPositions)
	{
		for (int attempts = 0; attempts < MAX_SCATTER_ATTEMPTS; attempts++)
		{
			int x = zone.getRandomX();
			int y = zone.getRandomY();
			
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
			if (!_eventActive || _reinforcementSpawned || (_activeZone == null))
			{
				return;
			}
		}
		finally
		{
			_eventLock.readLock().unlock();
		}
		
		_reinforcementSpawned = true;
		Broadcast.toAllOnlinePlayers("Des champions repondent a l'appel de leurs freres d'armes !");
		Broadcast.toAllOnlinePlayers("Preparez-vous, car ces adversaires sont bien plus redoutables !");
		
		// MODIFICATION : Spawn reinforcements UNIQUEMENT dans la zone active
		spawnMobsInZone(_activeZone, true, (EVENT_DURATION_MINUTES * 60000L) / 2); // Duree reduite pour les renforts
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
			
			// Remove all NPCs
			cleanupNpcs();
			
			// Broadcast end message
			Broadcast.toAllOnlinePlayers("Les marchands peuvent reprendre les routes d'Elmoreden en toute serenite !");
			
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
	}
	
	private void cleanupNpcs()
	{
		for (Npc npc : _spawnedMobs)
		{
			if ((npc != null) && !npc.isDead())
			{
				npc.deleteMe();
			}
		}
		_spawnedMobs.clear();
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
		
		_spawnedMobs.remove(npc);
		
		// Handle drops
		handleMobDrop(npc, killer);
		
		return;
	}
	
	private void handleMobDrop(Npc npc, Player killer)
	{
		// Determiner la zone et si c'est un mob elite
		DangerZone zone = findZoneByMobId(npc.getId());
		if (zone == null)
		{
			return;
		}
		
		boolean isElite = isEliteMob(npc.getId(), zone);
		int[][] dropTable = isElite ? zone.getEliteDrops() : zone.getNormalDrops();
		
		// Drop des items
		dropItems(npc, killer, dropTable);
		
		// Message special pour les elites
		if (isElite)
		{
			killer.sendMessage("Vous avez terrasse un champion !");
		}
	}
	
	private DangerZone findZoneByMobId(int mobId)
	{
		for (DangerZone zone : DangerZone.values())
		{
			// Check normal mobs
			for (int normalMobId : zone.getNormalMobs())
			{
				if (normalMobId == mobId)
				{
					return zone;
				}
			}
			// Check elite mobs
			for (int eliteMobId : zone.getEliteMobs())
			{
				if (eliteMobId == mobId)
				{
					return zone;
				}
			}
		}
		return null;
	}
	
	private boolean isEliteMob(int mobId, DangerZone zone)
	{
		for (int eliteMobId : zone.getEliteMobs())
		{
			if (eliteMobId == mobId)
			{
				return true;
			}
		}
		return false;
	}
	
	private void dropItems(Npc npc, Player player, int[][] dropTable)
	{
		for (int[] drop : dropTable)
		{
			if (drop.length < 4)
			{
				continue;
			}
			
			final int itemId = drop[0];
			final int chance = drop[1];
			final int minAmount = drop[2];
			final int maxAmount = drop[3];
			
			if (getRandom(100) < chance)
			{
				final int amount = getRandom(minAmount, maxAmount + 1);
				if (amount > 0)
				{
					try
					{
						player.addItem(ItemProcessType.LOOT, itemId, amount, npc, true);
					}
					catch (Exception e)
					{
						LOGGER.warning("Elpies: Error dropping item " + itemId + ": " + e.getMessage());
					}
				}
			}
		}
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
	
	public static void main(String[] args)
	{
		new DangerRoad();
	}
	
	private void startDangerRoad()
	{
		try
		{
			eventStart(null);
		}
		catch (Exception e)
		{
			LOGGER.warning(getName() + ": Failed to start DangerRoad event -> " + e.getMessage());
			e.printStackTrace();
		}
	}
	
	public void onEventStart()
	{
		// 25 % de chances de démarrer l’événement
		if (Rnd.get(100) < 25)
		{
			LOGGER.info(getName() + ": Random chance succeeded (starting event).");
			startDangerRoad();
		}
		else
		{
			LOGGER.info(getName() + ": Random chance failed (event will not start this time).");
		}
	}
}