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
package custom.events.ForgeShakes;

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
import org.l2jmobius.gameserver.data.xml.SkillData;
import org.l2jmobius.gameserver.managers.ZoneManager;
import org.l2jmobius.gameserver.model.StatSet;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.actor.instance.EventMonster;
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.model.quest.Event;
import org.l2jmobius.gameserver.model.skill.Skill;
import org.l2jmobius.gameserver.model.skill.enums.SkillFinishType;
import org.l2jmobius.gameserver.model.zone.type.ScriptZone;
import org.l2jmobius.gameserver.network.enums.ChatType;
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;
import org.l2jmobius.gameserver.network.serverpackets.Earthquake;
import org.l2jmobius.gameserver.util.Broadcast;

/**
 * Les Secousses de la Forge des Dieux<br>
 * La terre gronde, des créatures de feu envahissent Goddard<br>
 * Système de debuff en cas d'échec
 * @author Harda
 */
public class ForgeShakes extends Event
{
	// NPC IDs - À ADAPTER
	private static final int FIRE_CREATURE_1 = 900200; // Lava Hound
	private static final int FIRE_CREATURE_2 = 900201; // Magma Elemental
	private static final int FIRE_CREATURE_3 = 900202; // Flame Golem
	private static final int AVATAR_FURNACE = 900203; // Avatar Boss
	
	// Zone configuration
	private static final String GODDARD_ZONE_NAME = "forge_shakes_goddard";
	private ScriptZone _goddardZone = null;
	
	// Event configuration
	private static final int WAVE_1_AMOUNT = 20;
	private static final int WAVE_2_AMOUNT = 30;
	private static final int WAVE_INTERVAL_MINUTES = 5;
	private static final int EVENT_DURATION_MINUTES = 25;
	private static final int MIN_PLAYER_LEVEL = 40;
	
	// Boss mechanics
	private static final int BOSS_REGEN_DELAY = 10000;
	private static final int BOSS_REGEN_PERCENT = 25;
	private volatile ScheduledFuture<?> _bossRegenTask = null;
	
	// Debuff system (en cas d'échec)
	private static final int HEAT_DEBUFF_SKILL_ID = 1083; // Surrender To Fire
	private static final int HEAT_DEBUFF_LEVEL = 10;
	private static final int HEAT_DOT_SKILL_ID = 4104; // Flame
	private static final int HEAT_DOT_LEVEL = 10;
	private static final int DEBUFF_DURATION_MS = 15 * 60000; // 15 minutes
	private static final int DEBUFF_TICK_INTERVAL = 10000; // 5 secondes
	private volatile boolean _debuffActive = false;
	private volatile ScheduledFuture<?> _debuffTask = null;
	
	// Drop tables (voir NPCs XML pour les drops principaux)
	private static final int[][] BOSS_DROPLIST_SPECIAL =
	{
		{
			57,
			100,
			50000,
			150000
		}, // Adena
		{
			9546,
			100,
			5,
			10
		}, // Fire Stone
		{
			729,
			30,
			1,
			2
		}, // EWA
		{
			730,
			30,
			1,
			2
		}, // EAA
		{
			1462,
			50,
			10,
			25
		}, // Crystal S
		{
			2133,
			40,
			2,
			5
		}, // Gemstone A
		{
			2134,
			20,
			1,
			3
		}, // Gemstone S
		{
			6622,
			15,
			1,
			1
		}, // Giant's Codex
	};
	
	// Event state
	private volatile boolean _eventActive = false;
	private volatile int _currentPhase = 0;
	private volatile ScheduledFuture<?> _eventTask = null;
	private volatile ScheduledFuture<?> _phaseTask = null;
	private final Set<Npc> _spawnedCreatures = ConcurrentHashMap.newKeySet();
	private final Map<Integer, Map<Integer, Long>> _bossParticipants = new ConcurrentHashMap<>();
	private volatile int _creaturesKilled = 0;
	private volatile boolean _bossSpawned = false;
	private final ReentrantReadWriteLock _eventLock = new ReentrantReadWriteLock();
	
	// Goddard coordinates (centre pour spawn)
	private static final int GODDARD_CENTER_X = 147700;
	private static final int GODDARD_CENTER_Y = -55500;
	private static final int GODDARD_CENTER_Z = -2734;
	private static final int SPAWN_RADIUS = 1000;
	
	// Messages
	private static final String[] PHASE_0_MESSAGES =
	{
		"Le sol tremble sous vos pieds...",
		"La terre gronde... La Forge des Dieux s'agite.",
		"Une chaleur inhabituelle monte des profondeurs..."
	};
	
	private static final String[] HEAT_DEBUFF_MESSAGES =
	{
		"La chaleur est insoutenable... votre corps s'affaiblit...",
		"Les flammes résiduelles vous brûlent de l'intérieur...",
		"Vous suffquez dans cette atmosphère incandescente..."
	};
	
	private ForgeShakes()
	{
		addSpawnId(FIRE_CREATURE_1, FIRE_CREATURE_2, FIRE_CREATURE_3, AVATAR_FURNACE);
		addKillId(FIRE_CREATURE_1, FIRE_CREATURE_2, FIRE_CREATURE_3, AVATAR_FURNACE);
		addAttackId(AVATAR_FURNACE);
		
		loadConfig();
		initializeZone();
	}
	
	private void initializeZone()
	{
		_goddardZone = ZoneManager.getInstance().getZoneByName(GODDARD_ZONE_NAME, ScriptZone.class);
		if (_goddardZone != null)
		{
			LOGGER.info("ForgeShakes: Zone '" + GODDARD_ZONE_NAME + "' trouvée et initialisée");
		}
		else
		{
			LOGGER.warning("ForgeShakes: Zone '" + GODDARD_ZONE_NAME + "' non trouvée! Vérifiez votre fichier zones.xml");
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
					parseDatapackFile("data/scripts/custom/events/ForgeShakes/config.xml");
				}
				catch (Exception e)
				{
					LOGGER.warning("ForgeShakes: Could not load config file: " + e.getMessage());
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
										LOGGER.warning("ForgeShakes: Invalid scheduling pattern: " + pattern);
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
					LOGGER.info("Event " + params.getString("Name") + " rescheduled at " + TimeUtil.getDateTimeString(System.currentTimeMillis() + delay));
				}
				catch (Exception e)
				{
					LOGGER.warning("ForgeShakes: Error rescheduling event: " + e.getMessage());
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
			
			if (!Config.CUSTOM_NPC_DATA)
			{
				LOGGER.info(getName() + ": Event can't be started because custom NPC table is disabled!");
				if (eventMaker != null)
				{
					eventMaker.sendMessage("Event " + getName() + " can't be started because custom NPC table is disabled!");
				}
				return false;
			}
			
			if (_goddardZone == null)
			{
				LOGGER.warning("ForgeShakes: Cannot start event - zone not initialized!");
				return false;
			}
			
			resetEventState();
			_eventActive = true;
			_currentPhase = 0;
			
			// Phase 0: Warning (30 sec)
			broadcastPhase0();
			_phaseTask = ThreadPool.schedule(() -> startPhase1(), 30000);
			
			// Schedule global timeout
			_eventTask = ThreadPool.schedule(() -> handleEventTimeout(), EVENT_DURATION_MINUTES * 60000L);
			
			return true;
		}
		finally
		{
			_eventLock.writeLock().unlock();
		}
	}
	
	private void resetEventState()
	{
		_currentPhase = 0;
		_creaturesKilled = 0;
		_bossSpawned = false;
		_debuffActive = false;
		_spawnedCreatures.clear();
		_bossParticipants.clear();
		
		// Cancel any existing debuff
		if (_debuffTask != null)
		{
			_debuffTask.cancel(false);
			_debuffTask = null;
		}
	}
	
	private void broadcastPhase0()
	{
		Broadcast.toAllOnlinePlayers("Le sol tremble... La Forge des Dieux s'agite.");
		for (Player player : World.getInstance().getPlayers())
		{
			if ((player != null) && player.isOnline())
			{
				player.sendPacket(new Earthquake(GODDARD_CENTER_X, GODDARD_CENTER_Y, GODDARD_CENTER_Z, 20, 10));
			}
		}
		Broadcast.toAllOnlinePlayers("Tenez vos positions, la terre n'a pas dit son dernier mot.");
		Broadcast.toAllOnlinePlayers("Goddard se prépare à l'assaut... (Niveau " + MIN_PLAYER_LEVEL + "+ requis)");
		
		// Warn players in zone
		sendMessageToZonePlayers(PHASE_0_MESSAGES[getRandom(PHASE_0_MESSAGES.length)]);
	}
	
	private void startPhase1()
	{
		_eventLock.writeLock().lock();
		try
		{
			if (!_eventActive)
			{
				return;
			}
			
			_currentPhase = 1;
			broadcastPhase1();
			spawnWave(WAVE_1_AMOUNT, true);
			
			_phaseTask = ThreadPool.schedule(() -> startPhase2(), WAVE_INTERVAL_MINUTES * 60000L);
		}
		finally
		{
			_eventLock.writeLock().unlock();
		}
	}
	
	private void broadcastPhase1()
	{
		
		Broadcast.toAllOnlinePlayers("Des créatures de feu surgissent des failles !");
		Broadcast.toAllOnlinePlayers("Elles marchent dans Goddard, quiconque peut tenir une lame doit se dresser !");
	}
	
	private void startPhase2()
	{
		_eventLock.writeLock().lock();
		try
		{
			if (!_eventActive)
			{
				return;
			}
			
			_currentPhase = 2;
			broadcastPhase2();
			spawnWave(WAVE_2_AMOUNT, true);
			
			_phaseTask = ThreadPool.schedule(() -> startPhase3(), WAVE_INTERVAL_MINUTES * 60000L);
		}
		finally
		{
			_eventLock.writeLock().unlock();
		}
	}
	
	private void broadcastPhase2()
	{
		Broadcast.toAllOnlinePlayers("Une seconde vague plus puissante déferle sur la cité !");
		Broadcast.toAllOnlinePlayers("Les flammes s'intensifient... Préparez-vous !");
	}
	
	private void startPhase3()
	{
		_eventLock.writeLock().lock();
		try
		{
			if (!_eventActive)
			{
				return;
			}
			
			_currentPhase = 3;
			broadcastPhase3();
			spawnBoss();
		}
		finally
		{
			_eventLock.writeLock().unlock();
		}
	}
	
	private void broadcastPhase3()
	{
		
		Broadcast.toAllOnlinePlayers("L'Avatar de la Fournaise s'élève !");
		Broadcast.toAllOnlinePlayers("Si nous ne l'abattons pas, Goddard suffoquera !");
		Broadcast.toAllOnlinePlayers("Tous aux armes ! C'est notre dernière chance !");
	}
	
	private void spawnWave(int amount, boolean mixedTypes)
	{
		List<int[]> usedPositions = new ArrayList<>();
		int successfulSpawns = 0;
		long despawnDelay = EVENT_DURATION_MINUTES * 60000L;
		
		for (int i = 0; i < amount; i++)
		{
			int[] position = findValidSpawnPosition(usedPositions);
			if (position != null)
			{
				int npcId = mixedTypes ? getRandomCreatureId() : FIRE_CREATURE_1;
				
				Npc spawned = addSpawn(npcId, position[0], position[1], GODDARD_CENTER_Z, getRandom(360), true, despawnDelay);
				if (spawned != null)
				{
					_spawnedCreatures.add(spawned);
					usedPositions.add(position);
					successfulSpawns++;
				}
			}
		}
		
		LOGGER.info("ForgeShakes: Successfully spawned " + successfulSpawns + "/" + amount + " fire creatures");
	}
	
	private int getRandomCreatureId()
	{
		int rand = getRandom(100);
		if (rand < 40)
		{
			return FIRE_CREATURE_1; // 40%
		}
		else if (rand < 75)
		{
			return FIRE_CREATURE_2; // 35%
		}
		else
		{
			return FIRE_CREATURE_3; // 25%
		}
	}
	
	private int[] findValidSpawnPosition(List<int[]> usedPositions)
	{
		final int SCATTER_RADIUS_SQUARED = 10000000;
		final int MAX_ATTEMPTS = 20;
		
		for (int attempts = 0; attempts < MAX_ATTEMPTS; attempts++)
		{
			int x = GODDARD_CENTER_X + getRandom(-SPAWN_RADIUS, SPAWN_RADIUS);
			int y = GODDARD_CENTER_Y + getRandom(-SPAWN_RADIUS, SPAWN_RADIUS);
			
			if ((attempts < 5) || isPositionValid(x, y, usedPositions, SCATTER_RADIUS_SQUARED))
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
	
	private boolean isPositionValid(int x, int y, List<int[]> usedPositions, int minDistSquared)
	{
		for (int[] pos : usedPositions)
		{
			long distanceSquared = ((long) (x - pos[0]) * (x - pos[0])) + ((long) (y - pos[1]) * (y - pos[1]));
			if (distanceSquared < minDistSquared)
			{
				return false;
			}
		}
		return true;
	}
	
	private void spawnBoss()
	{
		if (_bossSpawned)
		{
			return;
		}
		
		_bossSpawned = true;
		long despawnDelay = EVENT_DURATION_MINUTES * 60000L;
		
		Npc boss = addSpawn(AVATAR_FURNACE, GODDARD_CENTER_X, GODDARD_CENTER_Y, GODDARD_CENTER_Z, getRandom(360), true, despawnDelay);
		
		if (boss != null)
		{
			_spawnedCreatures.add(boss);
			LOGGER.info("ForgeShakes: Avatar de la Fournaise spawned!");
		}
		else
		{
			LOGGER.warning("ForgeShakes: Failed to spawn Avatar!");
			_bossSpawned = false;
		}
	}
	
	@Override
	public void onAttack(Npc npc, Player attacker, int damage, boolean isSummon)
	{
		if ((npc.getId() == AVATAR_FURNACE) && _eventActive && (attacker != null))
		{
			_bossParticipants.computeIfAbsent(npc.getObjectId(), k -> new ConcurrentHashMap<>()).merge(attacker.getObjectId(), (long) damage, Long::sum);
			
			if (_bossRegenTask != null)
			{
				_bossRegenTask.cancel(false);
				_bossRegenTask = null;
			}
			
			startBossRegenTimer(npc);
		}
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
				Broadcast.toAllOnlinePlayers("L'Avatar de la Fournaise se régénère dans les flammes !");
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
		
		_spawnedCreatures.remove(npc);
		
		int npcId = npc.getId();
		
		if ((npcId == FIRE_CREATURE_1) || (npcId == FIRE_CREATURE_2) || (npcId == FIRE_CREATURE_3))
		{
			_creaturesKilled++;
			
			if ((_currentPhase < 3) && areAllCreaturesDeadForPhase())
			{
				Broadcast.toAllOnlinePlayers("La vague est repoussée ! Préparez-vous pour la suite...");
			}
		}
		else if (npcId == AVATAR_FURNACE)
		{
			handleBossKill(npc, killer);
		}
	}
	
	private boolean areAllCreaturesDeadForPhase()
	{
		for (Npc npc : _spawnedCreatures)
		{
			if ((npc != null) && !npc.isDead() && (npc.getId() != AVATAR_FURNACE))
			{
				return false;
			}
		}
		return true;
	}
	
	private void handleBossKill(Npc npc, Player killer)
	{
		if (_bossRegenTask != null)
		{
			_bossRegenTask.cancel(false);
			_bossRegenTask = null;
		}
		
		Broadcast.toAllOnlinePlayers("L'Avatar de la Fournaise s'effondre !");
		Broadcast.toAllOnlinePlayers(killer.getName() + " a porté le coup fatal !");
		Broadcast.toAllOnlinePlayers("Goddard est sauvée ! Les flammes se retirent...");
		
		// Distribute drops
		Map<Integer, Long> participantDamages = _bossParticipants.get(npc.getObjectId());
		Map<Player, Long> damageMap = new HashMap<>();
		
		if ((participantDamages != null) && !participantDamages.isEmpty())
		{
			for (Map.Entry<Integer, Long> entry : participantDamages.entrySet())
			{
				Player participant = getPlayerById(entry.getKey());
				if ((participant != null) && participant.isOnline())
				{
					damageMap.put(participant, entry.getValue());
				}
			}
		}
		
		if (damageMap.isEmpty() && (killer != null))
		{
			damageMap.put(killer, 1000L);
		}
		
		distributeSpecialDrops(npc, damageMap);
		_bossParticipants.remove(npc.getObjectId());
		
		ThreadPool.schedule(() -> eventStop(), 5000);
	}
	
	private void distributeSpecialDrops(Npc npc, Map<Player, Long> damageMap)
	{
		if (damageMap.isEmpty())
		{
			return;
		}
		
		long totalDamage = damageMap.values().stream().mapToLong(Long::longValue).sum();
		
		for (int[] item : BOSS_DROPLIST_SPECIAL)
		{
			int itemId = item[0];
			int chance = item[1];
			int minAmount = item[2];
			int maxAmount = item[3];
			
			if (getRandom(100) < chance)
			{
				int amount = getRandom(minAmount, maxAmount + 1);
				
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
							Broadcast.toAllOnlinePlayers(winner.getName() + " a obtenu une récompense de l'Avatar !");
						}
						catch (Exception e)
						{
							LOGGER.warning("ForgeShakes: Error giving boss drop: " + e.getMessage());
						}
						break;
					}
				}
			}
		}
	}
	
	private void handleEventTimeout()
	{
		_eventLock.readLock().lock();
		try
		{
			if (!_eventActive)
			{
				return;
			}
			
			boolean bossAlive = false;
			for (Npc npc : _spawnedCreatures)
			{
				if ((npc != null) && !npc.isDead() && (npc.getId() == AVATAR_FURNACE))
				{
					bossAlive = true;
					break;
				}
			}
			
			if (bossAlive)
			{
				Broadcast.toAllOnlinePlayers("L'Avatar n'a pas été vaincu à temps !");
				Broadcast.toAllOnlinePlayers("La chaleur devient insoutenable à Goddard...");
				Broadcast.toAllOnlinePlayers("Tous ceux présents souffrent de l'intensité des flammes !");
				
				startHeatDebuff();
			}
			
			eventStop();
		}
		finally
		{
			_eventLock.readLock().unlock();
		}
	}
	
	private void startHeatDebuff()
	{
		_debuffActive = true;
		
		// Apply initial debuff
		applyHeatDebuffToZone();
		
		// Schedule periodic damage
		_debuffTask = ThreadPool.scheduleAtFixedRate(() ->
		{
			if (_debuffActive)
			{
				applyHeatDebuffToZone();
			}
		}, DEBUFF_TICK_INTERVAL, DEBUFF_TICK_INTERVAL);
		
		// Schedule debuff end
		ThreadPool.schedule(() ->
		{
			_debuffActive = false;
			if (_debuffTask != null)
			{
				_debuffTask.cancel(false);
				_debuffTask = null;
			}
			removeHeatDebuffFromZone();
			Broadcast.toAllOnlinePlayers("La chaleur intense de Goddard se dissipe enfin...");
		}, DEBUFF_DURATION_MS);
	}
	
	private void applyHeatDebuffToZone()
	{
		if (_goddardZone == null)
		{
			return;
		}
		
		for (Player player : _goddardZone.getPlayersInside())
		{
			if ((player != null) && player.isOnline() && !player.isDead())
			{
				applyHeatEffects(player);
				
				// Send message occasionally
				if (getRandom(100) < 20)
				{
					String message = HEAT_DEBUFF_MESSAGES[getRandom(HEAT_DEBUFF_MESSAGES.length)];
					player.sendPacket(new CreatureSay(null, ChatType.WHISPER, "[Forge des Dieux]", message));
				}
			}
		}
	}
	
	private void applyHeatEffects(Player player)
	{
		final Skill burnSkill = SkillData.getInstance().getSkill(HEAT_DEBUFF_SKILL_ID, HEAT_DEBUFF_LEVEL);
		final Skill dotSkill = SkillData.getInstance().getSkill(HEAT_DOT_SKILL_ID, HEAT_DOT_LEVEL);
		
		if ((burnSkill != null) && !player.isAffectedBySkill(HEAT_DEBUFF_SKILL_ID))
		{
			burnSkill.applyEffects(player, player);
		}
		
		if ((dotSkill != null) && !player.isAffectedBySkill(HEAT_DOT_SKILL_ID))
		{
			dotSkill.applyEffects(player, player);
		}
	}
	
	private void removeHeatDebuffFromZone()
	{
		if (_goddardZone == null)
		{
			return;
		}
		
		for (Player player : _goddardZone.getPlayersInside())
		{
			if ((player != null) && player.isOnline())
			{
				removeHeatEffects(player);
				player.sendPacket(new CreatureSay(null, ChatType.WHISPER, "[Forge des Dieux]", "La chaleur se dissipe... vous pouvez à nouveau respirer."));
			}
		}
	}
	
	private void removeHeatEffects(Player player)
	{
		player.stopSkillEffects(SkillFinishType.REMOVED, HEAT_DEBUFF_SKILL_ID);
		player.stopSkillEffects(SkillFinishType.REMOVED, HEAT_DOT_SKILL_ID);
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
			
			// Cancel all tasks
			if (_eventTask != null)
			{
				_eventTask.cancel(false);
				_eventTask = null;
			}
			if (_phaseTask != null)
			{
				_phaseTask.cancel(false);
				_phaseTask = null;
			}
			if (_bossRegenTask != null)
			{
				_bossRegenTask.cancel(false);
				_bossRegenTask = null;
			}
			if (_debuffTask != null)
			{
				_debuffTask.cancel(false);
				_debuffTask = null;
			}
			
			// Remove all NPCs
			for (Npc npc : _spawnedCreatures)
			{
				if ((npc != null) && !npc.isDead())
				{
					npc.deleteMe();
				}
			}
			
			resetEventState();
			
			LOGGER.info("ForgeShakes: Event ended");
			return true;
		}
		finally
		{
			_eventLock.writeLock().unlock();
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
	}
	
	private void sendMessageToZonePlayers(String message)
	{
		if (_goddardZone == null)
		{
			return;
		}
		
		for (Player player : _goddardZone.getPlayersInside())
		{
			if ((player != null) && player.isOnline())
			{
				player.sendPacket(new CreatureSay(null, ChatType.WHISPER, "[Forge des Dieux]", message));
			}
		}
	}
	
	private Player getPlayerById(int objectId)
	{
		try
		{
			return World.getInstance().getPlayer(objectId);
		}
		catch (Exception e)
		{
			return null;
		}
	}
	
	public static void main(String[] args)
	{
		new ForgeShakes();
	}
}