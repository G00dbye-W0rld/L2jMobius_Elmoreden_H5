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
package custom.events.SelMahumAssault;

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
import org.l2jmobius.gameserver.ai.Intention;
import org.l2jmobius.gameserver.model.StatSet;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Attackable;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.actor.instance.EventMonster;
import org.l2jmobius.gameserver.model.quest.Event;
import org.l2jmobius.gameserver.network.enums.ChatType;
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;
import org.l2jmobius.gameserver.util.Broadcast;

/**
 * L'Assaut des Sel Mahum avec soldats d'Aden alliés. Les Sel Mahum attaquent les gardes d'Aden et les joueurs. Les gardes d'Aden attaquent uniquement les Sel Mahum (pas les joueurs).
 * @author Harda
 */
public class SelMahumAssault extends Event
{
	// Mobs Sel Mahum (ennemis)
	private static final int[] SELMAHUM_SCOUTS =
	{
		900451,
		900452
	};
	private static final int[] SELMAHUM_WARRIORS =
	{
		900454,
		900455,
		900453
	};
	private static final int SELMAHUM_COMMANDER = 900457;
	
	// Soldats Aden (alliés - ne doivent PAS attaquer les joueurs)
	private static final int[] ADEN_SOLDIERS =
	{
		900458,
		900459,
		900460
	};
	
	// Configuration
	private static final int WAVE_1_SCOUTS = 25;
	private static final int WAVE_2_WARRIORS = 40;
	private static final int WAVE_DELAY_MS = 5 * 60 * 1000; // 5 minutes
	private static final int SPAWN_RADIUS = 800;
	private static final int EVENT_DURATION_MS = 30 * 60 * 1000; // 30 minutes max
	
	// Points de spawn (portes d'Oren)
	private static final int[][] PORTES =
	{
		{
			76790,
			44731,
			-3008
		}, // Nord
		{
			73978,
			57369,
			-2856
		}, // Est
		{
			77748,
			61256,
			-2976
		} // Sud
	};
	
	// Messages RP
	private static final String[] SELMAHUM_MESSAGES =
	{
		"Pour la gloire des Sel Mahum!",
		"Nous écraserons ces faibles humains!",
		"A l'assaut, frères!",
		"Le sang coulera!"
	};
	
	private static final String[] ADEN_MESSAGES =
	{
		"Pour Oren et la justice!",
		"Repoussez ces monstres!",
		"Tenez bon, soldats!",
		"Ne laissez rien passer!"
	};
	
	// Event state
	private volatile boolean _eventActive = false;
	private volatile int _currentPhase = 0;
	private volatile ScheduledFuture<?> _eventTask = null;
	private volatile ScheduledFuture<?> _phaseTask = null;
	private final Set<Npc> _spawnedNpcs = ConcurrentHashMap.newKeySet();
	private final Set<Npc> _selmahumMobs = ConcurrentHashMap.newKeySet();
	private final Set<Npc> _adenMobs = ConcurrentHashMap.newKeySet();
	private final ReentrantReadWriteLock _eventLock = new ReentrantReadWriteLock();
	
	private SelMahumAssault()
	{
		addSpawnId(SELMAHUM_SCOUTS);
		addSpawnId(SELMAHUM_WARRIORS);
		addSpawnId(SELMAHUM_COMMANDER);
		addSpawnId(ADEN_SOLDIERS);
		addKillId(SELMAHUM_SCOUTS);
		addKillId(SELMAHUM_WARRIORS);
		addKillId(SELMAHUM_COMMANDER);
		addKillId(ADEN_SOLDIERS);
		addFirstTalkId(ADEN_SOLDIERS);
		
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
					parseDatapackFile("data/scripts/custom/events/SelMahumAssault/config.xml");
				}
				catch (Exception e)
				{
					LOGGER.warning("SelMahumAssault: Could not load config file: " + e.getMessage());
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
						if ("schedule".equals(node.getNodeName()))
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
									LOGGER.warning("SelMahumAssault: Invalid scheduling pattern: " + pattern);
								}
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
					LOGGER.warning("SelMahumAssault: Error rescheduling event: " + e.getMessage());
				}
			}
		}
	}
	
	@Override
	public boolean eventStart(Player eventMaker)
	{
		_eventLock.writeLock().lock();
		try
		{
			if (_eventActive)
			{
				if (eventMaker != null)
				{
					eventMaker.sendMessage("L'assaut est déjà en cours.");
				}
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
			
			resetEventState();
			_eventActive = true;
			_currentPhase = 0;
			
			// Annonce initiale
			Broadcast.toAllOnlinePlayers("Les tambours résonnent dans les plaines... Les Sel Mahum s'avancent vers Oren !");
			
			// Démarrer Phase 1 après 10 secondes
			_phaseTask = ThreadPool.schedule(() -> startPhase1(), 10000);
			
			// Timeout global
			_eventTask = ThreadPool.schedule(() -> handleEventTimeout(), EVENT_DURATION_MS);
			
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
		_spawnedNpcs.clear();
		_selmahumMobs.clear();
		_adenMobs.clear();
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
			sendMessageToZonePlayers("Les cors résonnent ! Des éclaireurs Sel Mahum avancent vers les portes d'Oren !");
			
			spawnWave(SELMAHUM_SCOUTS, ADEN_SOLDIERS, WAVE_1_SCOUTS);
			
			// Phase 2 après délai
			_phaseTask = ThreadPool.schedule(() -> startPhase2(), WAVE_DELAY_MS);
		}
		finally
		{
			_eventLock.writeLock().unlock();
		}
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
			sendMessageToZonePlayers("Les vagues se succèdent ! Des guerriers Sel Mahum se joignent à l'assaut !");
			
			spawnWave(SELMAHUM_WARRIORS, ADEN_SOLDIERS, WAVE_2_WARRIORS);
			
			// Phase 3 (Boss) après délai
			_phaseTask = ThreadPool.schedule(() -> startPhase3(), WAVE_DELAY_MS);
		}
		finally
		{
			_eventLock.writeLock().unlock();
		}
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
			sendMessageToZonePlayers("Le commandant Sel Mahum s'avance ! La bataille finale commence !");
			
			spawnBoss();
		}
		finally
		{
			_eventLock.writeLock().unlock();
		}
	}
	
	private void spawnWave(int[] selmahumNpcs, int[] adenNpcs, int count)
	{
		List<int[]> usedPositions = new ArrayList<>();
		long despawnDelay = EVENT_DURATION_MS;
		
		// Spawn Sel Mahum (ennemis)
		for (int i = 0; i < count; i++)
		{
			int[] position = findValidSpawnPosition(usedPositions);
			if (position != null)
			{
				int npcId = selmahumNpcs[getRandomInt(selmahumNpcs.length)];
				Npc selmahum = addSpawn(npcId, position[0], position[1], position[2], getRandomInt(360), true, despawnDelay);
				if (selmahum != null)
				{
					_spawnedNpcs.add(selmahum);
					_selmahumMobs.add(selmahum);
					usedPositions.add(position);
					
					// Message RP aléatoire
					if (getRandomInt(100) < 30)
					{
						ThreadPool.schedule(() -> broadcastNpcMessage(selmahum, SELMAHUM_MESSAGES[getRandomInt(SELMAHUM_MESSAGES.length)]), getRandomInt(2000, 5000));
					}
				}
			}
		}
		
		// Spawn soldats Aden (alliés - moitié du nombre de Sel Mahum)
		int adenCount = count / 2;
		for (int i = 0; i < adenCount; i++)
		{
			int[] position = findValidSpawnPosition(usedPositions);
			if (position != null)
			{
				int npcId = adenNpcs[getRandomInt(adenNpcs.length)];
				Npc aden = addSpawn(npcId, position[0], position[1], position[2], getRandomInt(360), true, despawnDelay);
				if (aden != null)
				{
					_spawnedNpcs.add(aden);
					_adenMobs.add(aden);
					usedPositions.add(position);
					
					// Message RP aléatoire
					if (getRandomInt(100) < 30)
					{
						ThreadPool.schedule(() -> broadcastNpcMessage(aden, ADEN_MESSAGES[getRandomInt(ADEN_MESSAGES.length)]), getRandomInt(2000, 5000));
					}
				}
			}
		}
		
		// Déclencher les combats entre Sel Mahum et Aden
		ThreadPool.schedule(() -> initiateHostilities(), 3000);
		
		LOGGER.info("SelMahumAssault: Wave spawned - " + count + " Sel Mahum, " + adenCount + " Aden soldiers");
	}
	
	private void spawnBoss()
	{
		int[] base = PORTES[getRandomInt(PORTES.length)];
		long despawnDelay = EVENT_DURATION_MS;
		
		Npc boss = addSpawn(SELMAHUM_COMMANDER, base[0], base[1], base[2], getRandomInt(360), true, despawnDelay);
		if (boss != null)
		{
			_spawnedNpcs.add(boss);
			_selmahumMobs.add(boss);
			
			// Le boss parle
			ThreadPool.schedule(() -> broadcastNpcMessage(boss, "Tremblez, humains ! Les Sel Mahum triompheront !"), 2000);
			
			// Déclencher combat
			ThreadPool.schedule(() -> initiateHostilities(), 3000);
		}
		
		LOGGER.info("SelMahumAssault: Boss spawned!");
	}
	
	/**
	 * Fait attaquer les Sel Mahum contre les soldats Aden (et vice-versa) Les soldats Aden NE doivent PAS attaquer les joueurs
	 */
	private void initiateHostilities()
	{
		// Sel Mahum attaquent les Aden
		for (Npc selmahum : _selmahumMobs)
		{
			if ((selmahum != null) && !selmahum.isDead() && (selmahum instanceof Attackable))
			{
				Attackable attackable = (Attackable) selmahum;
				
				// Chercher le soldat Aden le plus proche
				Npc closestAden = findClosestNpc(selmahum, _adenMobs);
				if (closestAden != null)
				{
					attackable.addDamageHate(closestAden, 0, 999);
					attackable.getAI().setIntention(Intention.ATTACK, closestAden);
				}
			}
		}
		
		// Soldats Aden attaquent UNIQUEMENT les Sel Mahum (pas les joueurs)
		for (Npc aden : _adenMobs)
		{
			if ((aden != null) && !aden.isDead() && (aden instanceof Attackable))
			{
				Attackable attackable = (Attackable) aden;
				
				// Chercher le Sel Mahum le plus proche
				Npc closestSelmahum = findClosestNpc(aden, _selmahumMobs);
				if (closestSelmahum != null)
				{
					attackable.addDamageHate(closestSelmahum, 0, 999);
					attackable.getAI().setIntention(Intention.ATTACK, closestSelmahum);
				}
			}
		}
	}
	
	/**
	 * Trouve le NPC le plus proche dans une liste
	 */
	private Npc findClosestNpc(Npc source, Set<Npc> targets)
	{
		Npc closest = null;
		double minDist = Double.MAX_VALUE;
		
		for (Npc target : targets)
		{
			if ((target != null) && !target.isDead())
			{
				double dist = source.calculateDistance2D(target);
				if (dist < minDist)
				{
					minDist = dist;
					closest = target;
				}
			}
		}
		
		return closest;
	}
	
	private int[] findValidSpawnPosition(List<int[]> usedPositions)
	{
		final int MIN_DISTANCE_SQUARED = 10000; // ~100 unités minimum
		final int MAX_ATTEMPTS = 20;
		
		for (int attempts = 0; attempts < MAX_ATTEMPTS; attempts++)
		{
			int[] base = PORTES[getRandomInt(PORTES.length)];
			int x = base[0] + getRandomInt(-SPAWN_RADIUS, SPAWN_RADIUS);
			int y = base[1] + getRandomInt(-SPAWN_RADIUS, SPAWN_RADIUS);
			int z = base[2];
			
			if ((attempts < 5) || isPositionValid(x, y, usedPositions, MIN_DISTANCE_SQUARED))
			{
				return new int[]
				{
					x,
					y,
					z
				};
			}
		}
		
		// Fallback: spawn à une porte aléatoire
		int[] base = PORTES[getRandomInt(PORTES.length)];
		return new int[]
		{
			base[0],
			base[1],
			base[2]
		};
	}
	
	private boolean isPositionValid(int x, int y, List<int[]> usedPositions, int minDistSquared)
	{
		for (int[] pos : usedPositions)
		{
			long distSquared = ((long) (x - pos[0]) * (x - pos[0])) + ((long) (y - pos[1]) * (y - pos[1]));
			if (distSquared < minDistSquared)
			{
				return false;
			}
		}
		return true;
	}
	
	private void broadcastNpcMessage(Npc npc, String message)
	{
		if ((npc == null) || npc.isDead())
		{
			return;
		}
		
		for (Player player : World.getInstance().getPlayers())
		{
			if ((player != null) && player.isOnline() && (player.calculateDistance2D(npc) < 1000))
			{
				player.sendPacket(new CreatureSay(npc, ChatType.NPC_GENERAL, npc.getName(), message));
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
		
		// S'assurer que les soldats Aden sont configurés comme "friendly" envers les joueurs
		if (isAdenSoldier(npc.getId()) && (npc instanceof Attackable))
		{
			// Les soldats Aden ne doivent pas auto-agro les joueurs
			// Cela dépend de votre config NPC XML (clan/faction)
		}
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
		
		_spawnedNpcs.remove(npc);
		_selmahumMobs.remove(npc);
		_adenMobs.remove(npc);
		
		// Si c'est le boss
		if (npc.getId() == SELMAHUM_COMMANDER)
		{
			sendMessageToZonePlayers(killer.getName() + " a vaincu le commandant Sel Mahum !");
			Broadcast.toAllOnlinePlayers("Les tambours se taisent... Les Sel Mahum battent en retraite.");
			ThreadPool.schedule(() -> eventStop(), 5000);
		}
	}
	
	@Override
	public String onFirstTalk(Npc npc, Player player)
	{
		// Les soldats Aden peuvent parler aux joueurs
		if (isAdenSoldier(npc.getId()))
		{
			String[] phrases =
			{
				"Courage, aventurier ! Ensemble nous vaincrons !",
				"Tenez la ligne ! Ne les laissez pas passer !",
				"Pour Oren et la gloire !"
			};
			npc.broadcastSay(ChatType.NPC_GENERAL, phrases[getRandomInt(phrases.length)]);
			return null; // Pas de dialogue HTML
		}
		return null;
	}
	
	private boolean isAdenSoldier(int npcId)
	{
		for (int id : ADEN_SOLDIERS)
		{
			if (id == npcId)
			{
				return true;
			}
		}
		return false;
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
			
			sendMessageToZonePlayers("Le temps est écoulé... Les Sel Mahum se retirent pour aujourd'hui.");
			eventStop();
		}
		finally
		{
			_eventLock.readLock().unlock();
		}
	}
	
	/**
	 * Envoie un message ChatType.BATTLEFIELD aux joueurs proches des zones de combat
	 */
	private void sendMessageToZonePlayers(String message)
	{
		for (int[] base : PORTES)
		{
			for (Player player : World.getInstance().getPlayers())
			{
				if ((player != null) && player.isOnline() && (player.calculateDistance3D(base[0], base[1], base[2]) <= (SPAWN_RADIUS + 500)))
				{
					player.sendPacket(new CreatureSay(null, ChatType.BATTLEFIELD, "[Assaut Sel Mahum]", message));
				}
			}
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
			
			// Cancel tasks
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
			
			// Remove all NPCs
			for (Npc npc : _spawnedNpcs)
			{
				if ((npc != null) && !npc.isDead())
				{
					npc.deleteMe();
				}
			}
			
			resetEventState();
			
			LOGGER.info("SelMahumAssault: Event ended");
			return true;
		}
		finally
		{
			_eventLock.writeLock().unlock();
		}
	}
	
	@Override
	public boolean eventBypass(Player player, String bypass)
	{
		return false;
	}
	
	private int getRandomInt(int bound)
	{
		return (int) (Math.random() * bound);
	}
	
	private int getRandomInt(int min, int max)
	{
		return min + getRandomInt((max - min) + 1);
	}
	
	public static void main(String[] args)
	{
		new SelMahumAssault();
	}
}