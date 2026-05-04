package org.l2jmobius.gameserver.managers;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Logger;

import org.l2jmobius.commons.database.DatabaseFactory;
import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.gameserver.ai.Intention;
import org.l2jmobius.gameserver.data.xml.FakePlayerProfileData;
import org.l2jmobius.gameserver.data.xml.NpcData;
import org.l2jmobius.gameserver.model.Location;
import org.l2jmobius.gameserver.model.Spawn;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.actor.templates.NpcTemplate;
import org.l2jmobius.gameserver.model.companions.CompanionHolder;
import org.l2jmobius.gameserver.model.events.Containers;
import org.l2jmobius.gameserver.model.events.EventType;
import org.l2jmobius.gameserver.model.events.holders.actor.player.OnPlayerLogout;
import org.l2jmobius.gameserver.model.events.listeners.ConsumerEventListener;
import org.l2jmobius.gameserver.network.serverpackets.DynamicFakePlayerInfo;
import org.l2jmobius.gameserver.ai.fakeplayer.FakePlayerRPProfile;

/**
 * Gestionnaire des compagnons personnels.
 * @author Elmoreden II Staff
 */
public class CompanionManager
{
	private static final Logger LOGGER = Logger.getLogger(CompanionManager.class.getName());

	/** ID du template NPC compagnon de base. */
	public static final int COMPANION_NPC_ID = 90201;

	private static final String EXISTS_SQL = "SELECT 1 FROM companion_data WHERE player_obj_id = ?";
	private static final String LOAD_APPEARANCE_SQL = "SELECT appearance FROM character_profiles WHERE char_obj_id = ?";

	/** playerObjId → NPC actif */
	private final Map<Integer, Npc> _activeCompanions = new ConcurrentHashMap<>();
	/** playerObjId → tâche de suivi */
	private final Map<Integer, ScheduledFuture<?>> _followTasks = new ConcurrentHashMap<>();
	/** playerObjId → données en cache */
	private final Map<Integer, CompanionHolder> _holderCache = new ConcurrentHashMap<>();

	private final Consumer<OnPlayerLogout> _logoutHandler = event -> onPlayerDisconnect(event.getPlayer());

	protected CompanionManager()
	{
		Containers.Players().addListener(new ConsumerEventListener(Containers.Players(), EventType.ON_PLAYER_LOGOUT, _logoutHandler, this));
		LOGGER.info("CompanionManager: Initialisé.");
	}

	// =========================================================================
	// API publique
	// =========================================================================

	/**
	 * Vérifie si un joueur possède déjà un compagnon en DB.
	 */
	public boolean hasCompanion(int playerObjId)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(EXISTS_SQL))
		{
			ps.setInt(1, playerObjId);
			try (ResultSet rs = ps.executeQuery())
			{
				return rs.next();
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("CompanionManager.hasCompanion: " + e.getMessage());
		}
		return false;
	}

	/**
	 * Retourne le NPC actif du compagnon, ou null.
	 */
	public Npc getActiveCompanion(int playerObjId)
	{
		return _activeCompanions.get(playerObjId);
	}

	/**
	 * Retourne la map complète des compagnons actifs (lecture seule).
	 * Utilisé par CompanionNpcAI pour retrouver le propriétaire d'un NPC.
	 */
	public Map<Integer, Npc> getActiveCompanionsMap()
	{
		return _activeCompanions;
	}

	/**
	 * Charge ou retourne le holder en cache.
	 */
	public CompanionHolder getHolder(int playerObjId)
	{
		return _holderCache.computeIfAbsent(playerObjId, CompanionHolder::loadFromDb);
	}

	/**
	 * Spawne le compagnon à la position du joueur.
	 */
	public void spawnCompanion(Player player)
	{
		final int playerObjId = player.getObjectId();

		if (_activeCompanions.containsKey(playerObjId))
		{
			return; // Déjà actif
		}

		final CompanionHolder holder = getHolder(playerObjId);
		if (holder == null)
		{
			LOGGER.warning("CompanionManager.spawnCompanion: holder null pour " + player.getName());
			return;
		}

		try
		{
			final NpcTemplate template = NpcData.getInstance().getTemplate(COMPANION_NPC_ID);
			if (template == null)
			{
				LOGGER.warning("CompanionManager: Template " + COMPANION_NPC_ID + " introuvable !");
				return;
			}

			final Spawn spawn = new Spawn(template);
			spawn.setXYZ(player.getX() + 50, player.getY(), player.getZ());
			spawn.setHeading(player.getHeading());
			spawn.setAmount(1);
			spawn.setRespawnDelay(0);

			final Npc npc = spawn.doSpawn(false);
			if (npc == null)
			{
				LOGGER.warning("CompanionManager: doSpawn() a retourné null !");
				return;
			}

			npc.setName(holder.getCompanionName());
			npc.setTalkable(true);
			npc.setInvul(true);
			npc.setCompanionHolder(holder);

			// Envoie DynamicFakePlayerInfo aux joueurs proches
			broadcastDynamicInfo(npc, holder);

			_activeCompanions.put(playerObjId, npc);
			_holderCache.put(playerObjId, holder);

			// Enregistre le profil LLM dynamique
			registerLLMProfile(npc, holder, player);

			// Démarre la tâche de suivi
			final ScheduledFuture<?> task = ThreadPool.scheduleAtFixedRate(new FollowTask(player, npc, playerObjId), 500, 500, TimeUnit.MILLISECONDS);
			_followTasks.put(playerObjId, task);
		}
		catch (Exception e)
		{
			LOGGER.warning("CompanionManager.spawnCompanion: " + e.getMessage());
			e.printStackTrace();
		}
	}

	/**
	 * Fait disparaître le compagnon.
	 */
	public void despawnCompanion(Player player)
	{
		despawnCompanionById(player.getObjectId());
	}

	private void despawnCompanionById(int playerObjId)
	{
		// Stoppe la tâche de suivi
		final ScheduledFuture<?> task = _followTasks.remove(playerObjId);
		if (task != null)
		{
			task.cancel(false);
		}

		// Supprime le NPC du monde
		final Npc npc = _activeCompanions.remove(playerObjId);
		if (npc != null)
		{
			FakePlayerProfileData.getInstance().unregisterDynamicProfile(npc.getName());
			npc.deleteMe();
		}
	}

	/**
	 * Met à jour l'apparence et re-broadcaste le packet.
	 */
	public void updateAppearance(int playerObjId, CompanionHolder newHolder)
	{
		_holderCache.put(playerObjId, newHolder);
		newHolder.saveToDb();

		final Npc npc = _activeCompanions.get(playerObjId);
		if (npc != null)
		{
			npc.setCompanionHolder(newHolder);
			broadcastDynamicInfo(npc, newHolder);
		}
	}

	/**
	 * Met à jour le profil LLM après changement de nom ou background.
	 */
	public void refreshLLMProfile(int playerObjId)
	{
		final Npc npc = _activeCompanions.get(playerObjId);
		final CompanionHolder holder = _holderCache.get(playerObjId);
		if ((npc == null) || (holder == null))
		{
			return;
		}

		final Player player = World.getInstance().getPlayer(playerObjId);
		if (player != null)
		{
			FakePlayerProfileData.getInstance().unregisterDynamicProfile(npc.getName());
			registerLLMProfile(npc, holder, player);
		}
	}

	/**
	 * Appelé lors de la déconnexion d'un joueur.
	 */
	public void onPlayerDisconnect(Player player)
	{
		if (_activeCompanions.containsKey(player.getObjectId()))
		{
			despawnCompanionById(player.getObjectId());
		}
	}

	// =========================================================================
	// Helpers internes
	// =========================================================================

	private void broadcastDynamicInfo(Npc npc, CompanionHolder holder)
	{
		final DynamicFakePlayerInfo packet = new DynamicFakePlayerInfo(npc, holder);
		for (Player p : World.getInstance().getVisibleObjectsInRange(npc, Player.class, 2000))
		{
			p.sendPacket(packet);
		}
	}

	private void registerLLMProfile(Npc npc, CompanionHolder holder, Player owner)
	{
		final String ownerDesc = loadOwnerDescription(owner.getObjectId());
		final String race = raceToString(holder.getRace());
		final String gender = holder.getSex() == 0 ? "masculin" : "féminin";
		final String background = holder.getBackground().isEmpty() ? "Pas d'histoire connue." : holder.getBackground();

		final String personality = "Tu es loyal(e) envers ton maître " + owner.getName() + ". Tu as une personnalité propre. Genre : " + gender + ". Race : " + race + ".";
		final String currentGoal = "Accompagner et servir " + owner.getName() + " dans ses aventures à Elmoreden.";
		final String relationships = "Maître : " + owner.getName() + " (dévotion absolue). Ton maître est décrit ainsi : " + ownerDesc;
		final String speechStyle = "Médiéval-fantastique, franc(he), en français. Réponses courtes de 1-2 phrases.";

		final FakePlayerRPProfile profile = new FakePlayerRPProfile(
			holder.getCompanionName(),
			race,
			"Compagnon",
			"Esclave et compagnon de voyage",
			25,
			"Elmoreden",
			background,
			personality,
			currentGoal,
			relationships,
			speechStyle,
			65, 70, 80, 40,
			new ArrayList<>()
		);

		FakePlayerProfileData.getInstance().registerDynamicProfile(npc.getName(), profile);
	}

	private String loadOwnerDescription(int playerObjId)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(LOAD_APPEARANCE_SQL))
		{
			ps.setInt(1, playerObjId);
			try (ResultSet rs = ps.executeQuery())
			{
				if (rs.next())
				{
					final String desc = rs.getString("appearance");
					return (desc != null && !desc.isEmpty()) ? desc : "Pas de description.";
				}
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("CompanionManager.loadOwnerDescription: " + e.getMessage());
		}
		return "Pas de description.";
	}

	private static String raceToString(int raceOrdinal)
	{
		switch (raceOrdinal)
		{
			case 0: return "Humain";
			case 1: return "Elfe";
			case 2: return "Elfe Noir";
			case 3: return "Orc";
			case 4: return "Nain";
			case 5: return "Kamael";
			default: return "Humain";
		}
	}

	// =========================================================================
	// Tâche de suivi
	// =========================================================================

	private class FollowTask implements Runnable
	{
		private final Player _player;
		private final Npc _npc;
		private final int _playerObjId;

		FollowTask(Player player, Npc npc, int playerObjId)
		{
			_player = player;
			_npc = npc;
			_playerObjId = playerObjId;
		}

		@Override
		public void run()
		{
			try
			{
				if (!_player.isOnline())
				{
					despawnCompanionById(_playerObjId);
					return;
				}

				if ((_npc == null) || _npc.isDead() || !_npc.isSpawned())
				{
					_followTasks.remove(_playerObjId);
					_activeCompanions.remove(_playerObjId);
					return;
				}

				final double dist = _npc.calculateDistance2D(_player);
				if (dist > 200)
				{
					_npc.getAI().setIntention(Intention.MOVE_TO, new Location(_player.getX(), _player.getY(), _player.getZ()));
				}
			}
			catch (Exception e)
			{
				// Tâche robuste : on ne laisse pas une exception tuer la boucle
			}
		}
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
