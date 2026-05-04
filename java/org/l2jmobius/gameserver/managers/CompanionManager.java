package org.l2jmobius.gameserver.managers;

import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.logging.Logger;

import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.gameserver.ai.Intention;
import org.l2jmobius.gameserver.data.xml.FakePlayerProfileData;
import org.l2jmobius.gameserver.data.xml.NpcData;
import org.l2jmobius.gameserver.model.Location;
import org.l2jmobius.gameserver.model.Spawn;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.actor.templates.NpcTemplate;
import org.l2jmobius.gameserver.model.companions.CompanionHolder;
import org.l2jmobius.gameserver.network.enums.ChatType;

public class CompanionManager
{
	private static final Logger LOGGER = Logger.getLogger(CompanionManager.class.getName());
	
	public static final int COMPANION_NPC_ID = 90201;
	
	private final Map<Integer, Npc> _activeCompanions = new ConcurrentHashMap<>();
	private final Map<Integer, ScheduledFuture<?>> _followTasks = new ConcurrentHashMap<>();
	private final Map<Integer, CompanionHolder> _holderCache = new ConcurrentHashMap<>();
	
	// =========================================================
	
	public Npc getActiveCompanion(int playerObjId)
	{
		return _activeCompanions.get(playerObjId);
	}
	
	public CompanionHolder getHolder(int playerObjId)
	{
		return _holderCache.computeIfAbsent(playerObjId, CompanionHolder::loadFromDb);
	}
	
	// =========================================================
	// SPAWN FIXED
	// =========================================================
	
	public void spawnCompanion(Player player)
	{
		final int id = player.getObjectId();
		
		if (_activeCompanions.containsKey(id))
		{
			return;
		}
		
		final CompanionHolder holder = getHolder(id);
		final NpcTemplate template = NpcData.getInstance().getTemplate(COMPANION_NPC_ID);
		
		if ((holder == null) || (template == null))
		{
			return;
		}
		
		final Spawn spawn;
		try
		{
			spawn = new Spawn(template);
		}
		catch (ClassNotFoundException | NoSuchMethodException e)
		{
			LOGGER.warning("CompanionManager: Spawn creation failed: " + e.getMessage());
			return;
		}

		spawn.setXYZ(player.getX() + 50, player.getY(), player.getZ());
		spawn.setHeading(player.getHeading());
		spawn.setRespawnDelay(0);
		spawn.stopRespawn();

		final Npc npc = spawn.doSpawn(false);

		if (npc == null)
		{
			return;
		}
		
		if (npc.getSpawn() != null)
		{
			npc.getSpawn().stopRespawn();
		}
		
		npc.setName(holder.getCompanionName());
		npc.setInvul(true);
		npc.setRunning();
		npc.broadcastInfo();
		
		_activeCompanions.put(id, npc);
		
		registerLLMProfile(player, npc, holder);
		startFollow(player, npc);
	}
	
	// =========================================================
	// DESPAWN FIXED
	// =========================================================
	
	public void despawnCompanion(Player player)
	{
		final int id = player.getObjectId();
		
		final ScheduledFuture<?> task = _followTasks.remove(id);
		if (task != null)
		{
			task.cancel(true);
		}
		
		final Npc npc = _activeCompanions.remove(id);
		if (npc != null)
		{
			FakePlayerProfileData.getInstance().unregisterDynamicProfile(npc.getName());
			_holderCache.remove(id);

			if (npc.getSpawn() != null)
			{
				npc.getSpawn().stopRespawn();
			}

			if (!npc.isDead() && npc.isSpawned())
			{
				npc.deleteMe();
			}
		}
	}
	
	// =========================================================
	// COMMANDS
	// =========================================================
	
	public void handleCommand(Player player, Npc npc, String cmd)
	{
		switch (cmd)
		{
			case "attaque" -> handleAttack(player, npc);
			case "reste" -> npc.getAI().setIntention(Intention.IDLE);
			case "suit" -> {
			}
			
			case "salut", "menace", "insulte", "seduire", "pardon" -> handleRP(player, npc, cmd);
		
			default -> player.sendMessage("Commande inconnue.");
		}
	}
	
	private void handleAttack(Player player, Npc npc)
	{
		if (player.getTarget() != null)
		{
			npc.getAI().setIntention(Intention.ATTACK, player.getTarget());
		}
	}
	
	// =========================================================
	// RP SYSTEM (FIXED CHAT API)
	// =========================================================
	
	private void handleRP(Player player, Npc npc, String type)
	{
		Player target = (player.getTarget() instanceof Player) ? (Player) player.getTarget() : null;
		
		String targetName = (target != null) ? target.getName() : "personne";
		
		String response = buildSimpleRP(player, type, targetName);
		
		npc.broadcastSay(ChatType.NPC_GENERAL, response);
	}
	
	private String buildSimpleRP(Player player, String type, String target)
	{
		CompanionHolder h = getHolder(player.getObjectId());
		
		String bg = ((h != null) && (h.getBackground() != null)) ? h.getBackground() : "inconnu";
		
		return switch (type)
		{
			case "salut" -> "Je salue " + target + ".";
			case "menace" -> "Je te mets en garde, " + target + ".";
			case "insulte" -> "Tu n’es rien à mes yeux, " + target + ".";
			case "seduire" -> "Approche… " + target;
			case "pardon" -> "Je demande pardon.";
			default -> "…";
		};
	}
	
	// =========================================================
	// FOLLOW + RUN/WALK FIXED
	// =========================================================
	
	private void startFollow(Player player, Npc npc)
	{
		final int id = player.getObjectId();
		
		_followTasks.put(id, ThreadPool.scheduleAtFixedRate(() ->
		{
			if (!player.isOnline())
			{
				despawnCompanion(player);
				return;
			}

			if ((npc == null) || !npc.isSpawned())
			{
				// NPC orphelin ou supprimé : on nettoie
				_followTasks.remove(id);
				_activeCompanions.remove(id);
				_holderCache.remove(id);
				return;
			}

			if (npc.isDead())
			{
				// Mort permanente : message RP + suppression DB
				onCompanionDeath(player, npc);
				return;
			}

			double dist = npc.calculateDistance2D(player);
			
			if (dist > 200)
			{
				// 🔥 MOVEMENT STATE (H5 SAFE)
				if (player.isRunning())
				{
					npc.setRunning();
				}
				else
				{
					npc.setWalking();
				}
				
				npc.getAI().setIntention(Intention.MOVE_TO, new Location(player.getX(), player.getY(), player.getZ()));
			}
		}, 500, 500));
	}
	
	// =========================================================
	
	/**
	 * Mort permanente : message RP, suppression DB, nettoyage maps.
	 */
	private void onCompanionDeath(Player player, Npc npc)
	{
		final int id = player.getObjectId();

		final ScheduledFuture<?> task = _followTasks.remove(id);
		if (task != null)
		{
			task.cancel(false);
		}

		final CompanionHolder holder = _holderCache.remove(id);
		_activeCompanions.remove(id);

		FakePlayerProfileData.getInstance().unregisterDynamicProfile(npc.getName());
		CompanionHolder.deleteFromDb(id);

		final String name = (holder != null) ? holder.getCompanionName() : "Votre compagnon";
		player.sendMessage("[Compagnon] " + name + " est mort(e) au combat. Son âme s'est dissipée pour toujours.");
	}

	// =========================================================================

	public boolean hasCompanion(int playerObjId)
	{
		return getHolder(playerObjId) != null;
	}

	/**
	 * Met à jour l'apparence et re-broadcaste le packet (appelé par CompanionNpcAI).
	 */
	public void updateAppearance(int playerObjId, CompanionHolder newHolder)
	{
		_holderCache.put(playerObjId, newHolder);
		newHolder.saveToDb();

		final Npc npc = _activeCompanions.get(playerObjId);
		if (npc != null)
		{
			npc.setCompanionHolder(newHolder);
			npc.broadcastInfo();
		}
	}

	/**
	 * Re-crée le profil LLM après changement de nom ou background (appelé par CompanionNpcAI).
	 */
	public void refreshLLMProfile(int playerObjId)
	{
		final Npc npc = _activeCompanions.get(playerObjId);
		final CompanionHolder holder = _holderCache.get(playerObjId);
		if ((npc == null) || (holder == null))
		{
			return;
		}

		final Player player = org.l2jmobius.gameserver.model.World.getInstance().getPlayer(playerObjId);
		if (player != null)
		{
			FakePlayerProfileData.getInstance().unregisterDynamicProfile(npc.getName());
			registerLLMProfile(player, npc, holder);
		}
	}

	public Map<Integer, Npc> getActiveCompanionsMap()
	{
		return _activeCompanions;
	}

	// =========================================================================

	private void registerLLMProfile(Player player, Npc npc, CompanionHolder holder)
	{
		var profile = new org.l2jmobius.gameserver.ai.fakeplayer.FakePlayerRPProfile(holder.getCompanionName(), "Humain", "Compagnon", holder.getBackground(), 25, "Elmoreden", holder.getBackground(), "Loyal envers " + player.getName(), "Servir", "Maître : " + player.getName(), "RP médiéval", 50, 50, 50, 50, new ArrayList<>());
		// Clé = nom du compagnon, identique à ce que FakePlayerChatListener utilise pour lookup
		FakePlayerProfileData.getInstance().registerDynamicProfile(npc.getName(), profile);
	}

	// =========================================================================
	// Singleton
	// =========================================================================

	public static CompanionManager getInstance()
	{
		return SingletonHolder.INSTANCE;
	}

	private static class SingletonHolder
	{
		protected static final CompanionManager INSTANCE = new CompanionManager();
	}
}