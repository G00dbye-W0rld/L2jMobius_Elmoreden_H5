package org.l2jmobius.gameserver.managers;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

import java.util.function.Consumer;

import org.l2jmobius.commons.database.DatabaseFactory;
import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.gameserver.data.xml.SkillData;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Creature;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.events.Containers;
import org.l2jmobius.gameserver.model.events.EventType;
import org.l2jmobius.gameserver.model.events.holders.actor.creature.OnCreatureSkillUse;
import org.l2jmobius.gameserver.model.events.holders.actor.player.OnPlayerLogin;
import org.l2jmobius.gameserver.model.events.holders.actor.player.OnPlayerLogout;
import org.l2jmobius.gameserver.model.events.listeners.ConsumerEventListener;
import org.l2jmobius.gameserver.model.events.listeners.FunctionEventListener;
import org.l2jmobius.gameserver.model.events.returns.TerminateReturn;
import org.l2jmobius.gameserver.model.skill.Skill;
import org.l2jmobius.gameserver.model.skill.enums.SkillFinishType;
import org.l2jmobius.gameserver.network.serverpackets.MagicSkillUse;

/**
 * Gestionnaire du systeme vampirique.
 * Gere la jauge de faim, les lignees, la transmission et les effets periodiques.
 * @author Elmoreden II Staff
 */
public class VampireManager
{
	private static final Logger LOGGER = Logger.getLogger(VampireManager.class.getName());

	// Configuration
	public static final int HUNGER_MAX = 100;
	public static final int HUNGER_DRAIN_PER_TICK = 5; // par heure
	public static final int HUNGER_THRESHOLD_MESSAGE = 75;
	public static final int HUNGER_THRESHOLD_DEBUFF = 50;
	public static final int HUNGER_THRESHOLD_KARMA_LOW = 25;
	public static final int HUNGER_THRESHOLD_FRENZY = 0;

	public static final int KARMA_LOW_PER_5MIN = 50;
	public static final int KARMA_FRENZY_PER_5MIN = 100;

	public static final int MIN_FEEDS_TO_TRANSMIT = 20;
	public static final int MAX_DESCENDANTS = 3;

	// Skills
	public static final int SKILL_DRAIN_BLOOD = 10011;
	public static final int SKILL_DARK_EMBRACE = 10012;
	public static final int SKILL_NIGHT_BUFF = 10013;
	public static final int SKILL_DONOR_MARK = 10014;

	// Donnees en RAM pour les vampires connectes
	private final Map<Integer, VampireData> _onlineVampires = new ConcurrentHashMap<>();

	// =========================================================================
	// Classe interne
	// =========================================================================

	public static class VampireData
	{
		private final int _playerObjId;
		private int _sireId;
		private int _hunger;
		private long _turnedDate;
		private int _totalFeeds;
		private int _descendantsCount;

		public VampireData(int playerObjId, int sireId, int hunger, long turnedDate, int totalFeeds, int descendantsCount)
		{
			_playerObjId = playerObjId;
			_sireId = sireId;
			_hunger = hunger;
			_turnedDate = turnedDate;
			_totalFeeds = totalFeeds;
			_descendantsCount = descendantsCount;
		}

		public int getPlayerObjId() { return _playerObjId; }
		public int getSireId() { return _sireId; }
		public int getHunger() { return _hunger; }
		public long getTurnedDate() { return _turnedDate; }
		public int getTotalFeeds() { return _totalFeeds; }
		public int getDescendantsCount() { return _descendantsCount; }

		public void setHunger(int val) { _hunger = Math.max(0, Math.min(HUNGER_MAX, val)); }
		public void addFeed() { _totalFeeds++; }
		public void addDescendant() { _descendantsCount++; }
	}

	// =========================================================================
	// Constructeur
	// =========================================================================

	protected VampireManager()
	{
		initDatabase();
		registerListeners();
		startHungerChecker();
		startKarmaChecker();
		startPassiveBuffChecker();
		startPeriodicSave();
		LOGGER.info("VampireManager: Initialise.");
	}

	private void registerListeners()
	{
		final var container = Containers.Players();
		container.addListener(new ConsumerEventListener(container, EventType.ON_PLAYER_LOGIN, (Consumer<OnPlayerLogin>) event -> onPlayerLogin(event.getPlayer()), this));
		container.addListener(new ConsumerEventListener(container, EventType.ON_PLAYER_LOGOUT, (Consumer<OnPlayerLogout>) event -> onPlayerLogout(event.getPlayer()), this));

		final var globalContainer = Containers.Global();
		globalContainer.addListener(new FunctionEventListener(globalContainer, EventType.ON_CREATURE_SKILL_USE, (java.util.function.Function<OnCreatureSkillUse, TerminateReturn>) this::onSkillUse, this));
	}

	private TerminateReturn onSkillUse(OnCreatureSkillUse event)
	{
		if (event.getSkill().getId() != SKILL_DARK_EMBRACE)
		{
			return null;
		}

		final Creature caster = event.getCaster();
		if (!caster.isPlayer())
		{
			return null;
		}

		final Player sire = caster.asPlayer();

		if (!isVampire(sire.getObjectId()))
		{
			sire.sendMessage("[Vampire] Vous n'etes pas un vampire.");
			return new TerminateReturn(true, true, true);
		}

		final Creature target = event.getTarget();
		if ((target == null) || !target.isPlayer())
		{
			sire.sendMessage("[Vampire] Vous devez cibler un joueur.");
			return new TerminateReturn(true, true, true);
		}

		final Player targetPlayer = target.asPlayer();

		if (isVampire(targetPlayer.getObjectId()))
		{
			sire.sendMessage("[Vampire] Cette personne est deja un vampire.");
			return new TerminateReturn(true, true, true);
		}

		if (LycanManager.getInstance().isLycan(targetPlayer.getObjectId()))
		{
			sire.sendMessage("[Vampire] Le sang lycanthrope de cette personne rejette la malediction.");
			return new TerminateReturn(true, true, true);
		}

		if (!canTransmit(sire.getObjectId()))
		{
			final VampireData data = getVampireData(sire.getObjectId());
			if ((data != null) && (data.getTotalFeeds() < MIN_FEEDS_TO_TRANSMIT))
			{
				sire.sendMessage("[Vampire] Vous devez avoir bu au moins " + MIN_FEEDS_TO_TRANSMIT + " repas de sang pour transmettre la malediction.");
			}
			else
			{
				sire.sendMessage("[Vampire] Vous avez atteint le nombre maximum de descendants (" + MAX_DESCENDANTS + ").");
			}
			return new TerminateReturn(true, true, true);
		}

		sire.sendMessage("[Vampire] L'Etreinte Sombre commence... 10 minutes d'incantation.");
		return null;
	}

	// =========================================================================
	// DB
	// =========================================================================

	private void initDatabase()
	{
		try (Connection con = DatabaseFactory.getConnection();
			Statement st = con.createStatement())
		{
			st.executeUpdate(
				"CREATE TABLE IF NOT EXISTS `vampire_data` (" +
				"  `player_obj_id` INT NOT NULL," +
				"  `sire_id` INT NOT NULL DEFAULT 0," +
				"  `hunger` INT NOT NULL DEFAULT 100," +
				"  `turned_date` BIGINT NOT NULL DEFAULT 0," +
				"  `total_feeds` INT NOT NULL DEFAULT 0," +
				"  `descendants_count` INT NOT NULL DEFAULT 0," +
				"  PRIMARY KEY (`player_obj_id`)" +
				") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"
			);
		}
		catch (Exception e)
		{
			LOGGER.warning("VampireManager.initDatabase: " + e.getMessage());
		}
	}

	// =========================================================================
	// Verification vampire
	// =========================================================================

	public boolean isVampire(int playerObjId)
	{
		if (_onlineVampires.containsKey(playerObjId)) return true;

		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("SELECT 1 FROM vampire_data WHERE player_obj_id = ?"))
		{
			ps.setInt(1, playerObjId);
			try (ResultSet rs = ps.executeQuery())
			{
				return rs.next();
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("VampireManager.isVampire: " + e.getMessage());
		}
		return false;
	}

	public VampireData getVampireData(int playerObjId)
	{
		return _onlineVampires.get(playerObjId);
	}

	// =========================================================================
	// Login / Logout
	// =========================================================================

	public void onPlayerLogin(Player player)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("SELECT * FROM vampire_data WHERE player_obj_id = ?"))
		{
			ps.setInt(1, player.getObjectId());
			try (ResultSet rs = ps.executeQuery())
			{
				if (rs.next())
				{
					final VampireData data = new VampireData(
						rs.getInt("player_obj_id"),
						rs.getInt("sire_id"),
						rs.getInt("hunger"),
						rs.getLong("turned_date"),
						rs.getInt("total_feeds"),
						rs.getInt("descendants_count")
					);
					_onlineVampires.put(player.getObjectId(), data);

					giveVampireSkills(player);
					applyPassiveBuff(player);

					player.sendMessage("[Vampire] La soif de sang vous accompagne...");
				}
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("VampireManager.onPlayerLogin: " + e.getMessage());
		}
	}

	public void onPlayerLogout(Player player)
	{
		final VampireData data = _onlineVampires.remove(player.getObjectId());
		if (data != null)
		{
			saveVampireData(data);
		}
	}

	// =========================================================================
	// Transformation en vampire
	// =========================================================================

	public boolean turnPlayer(Player target, int sireId)
	{
		if (isVampire(target.getObjectId()))
		{
			return false;
		}

		if (LycanManager.getInstance().isLycan(target.getObjectId()))
		{
			target.sendMessage("[Vampire] Le sang lycanthrope rejette la malediction vampirique.");
			return false;
		}

		final VampireData data = new VampireData(
			target.getObjectId(), sireId, HUNGER_MAX,
			System.currentTimeMillis(), 0, 0
		);

		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"INSERT INTO vampire_data (player_obj_id, sire_id, hunger, turned_date, total_feeds, descendants_count) VALUES (?, ?, ?, ?, 0, 0)"))
		{
			ps.setInt(1, target.getObjectId());
			ps.setInt(2, sireId);
			ps.setInt(3, HUNGER_MAX);
			ps.setLong(4, data.getTurnedDate());
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			LOGGER.warning("VampireManager.turnPlayer: " + e.getMessage());
			return false;
		}

		_onlineVampires.put(target.getObjectId(), data);

		// Incrementer le compteur de descendants du sire
		if (sireId > 0)
		{
			incrementSireDescendants(sireId);
		}

		// Animation de transformation
		target.broadcastPacket(new MagicSkillUse(target, target, 1519, 1, 3000, 0));

		// Donner les skills vampiriques
		giveVampireSkills(target);

		// Appliquer le buff passif
		applyPassiveBuff(target);

		target.sendMessage("[Vampire] La malediction coule dans vos veines. Vous etes devenu un vampire.");
		LOGGER.info("VampireManager: " + target.getName() + " est devenu vampire (sire=" + sireId + ").");
		return true;
	}

	private void incrementSireDescendants(int sireId)
	{
		// En RAM si connecte
		final VampireData sireData = _onlineVampires.get(sireId);
		if (sireData != null)
		{
			sireData.addDescendant();
		}

		// En DB
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"UPDATE vampire_data SET descendants_count = descendants_count + 1 WHERE player_obj_id = ?"))
		{
			ps.setInt(1, sireId);
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			LOGGER.warning("VampireManager.incrementSireDescendants: " + e.getMessage());
		}
	}

	public void removeVampire(Player player)
	{
		// Retirer les skills
		for (int skillId : VAMPIRE_SKILL_IDS)
		{
			final Skill skill = player.getKnownSkill(skillId);
			if (skill != null)
			{
				player.removeSkill(skill, true);
			}
		}

		// Retirer le buff passif
		if (player.isAffectedBySkill(SKILL_NIGHT_BUFF))
		{
			player.stopSkillEffects(SkillFinishType.REMOVED, SKILL_NIGHT_BUFF);
		}

		// Retirer de la RAM
		_onlineVampires.remove(player.getObjectId());

		// Supprimer de la DB
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("DELETE FROM vampire_data WHERE player_obj_id = ?"))
		{
			ps.setInt(1, player.getObjectId());
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			LOGGER.warning("VampireManager.removeVampire: " + e.getMessage());
		}

		player.sendSkillList();
		LOGGER.info("VampireManager: " + player.getName() + " n'est plus un vampire.");
	}

	public boolean canTransmit(int vampireObjId)
	{
		final VampireData data = _onlineVampires.get(vampireObjId);
		if (data == null) return false;
		return (data.getTotalFeeds() >= MIN_FEEDS_TO_TRANSMIT) && (data.getDescendantsCount() < MAX_DESCENDANTS);
	}

	// =========================================================================
	// Nourriture (Drain de Sang)
	// =========================================================================

	public void onFeed(Player vampire, Player donor)
	{
		final VampireData data = _onlineVampires.get(vampire.getObjectId());
		if (data == null) return;

		data.setHunger(HUNGER_MAX);
		data.addFeed();
		saveVampireData(data);

		vampire.sendMessage("[Vampire] Le sang coule en vous. La soif s'apaise.");

		// Marque du Donneur sur la cible
		final Skill mark = SkillData.getInstance().getSkill(SKILL_DONOR_MARK, 1);
		if (mark != null)
		{
			mark.applyEffects(vampire, donor);
		}
	}

	// =========================================================================
	// Checkers periodiques
	// =========================================================================

	private void startHungerChecker()
	{
		// Toutes les 12 minutes = 1 point de faim (5 points/heure)
		ThreadPool.scheduleAtFixedRate(() ->
		{
			for (Map.Entry<Integer, VampireData> entry : _onlineVampires.entrySet())
			{
				final VampireData data = entry.getValue();
				if (data.getHunger() <= 0) continue;

				data.setHunger(data.getHunger() - 1);

				final Player player = World.getInstance().getPlayer(entry.getKey());
				if (player == null) continue;

				// Messages RP selon le seuil
				final int hunger = data.getHunger();
				if (hunger == 75)
				{
					player.sendMessage("[Vampire] Vous ressentez une legere soif.");
				}
				else if (hunger == 50)
				{
					player.sendMessage("[Vampire] Le parfum du sang devient difficile a ignorer.");
				}
				else if (hunger == 25)
				{
					player.sendMessage("[Vampire] Votre gorge brule d'une faim surnaturelle. La Bete reclame son du.");
				}
				else if (hunger == 10)
				{
					player.sendMessage("[Vampire] ATTENTION : La frenesie approche. Buvez immediatement !");
				}
			}
		}, 720_000, 720_000); // 12 minutes = 720 000 ms
	}

	private void startKarmaChecker()
	{
		// Toutes les 5 minutes : applique le karma si sous le seuil
		ThreadPool.scheduleAtFixedRate(() ->
		{
			for (Map.Entry<Integer, VampireData> entry : _onlineVampires.entrySet())
			{
				final VampireData data = entry.getValue();
				final int hunger = data.getHunger();

				if (hunger > HUNGER_THRESHOLD_KARMA_LOW) continue;

				final Player player = World.getInstance().getPlayer(entry.getKey());
				if ((player == null) || !player.isOnline()) continue;

				if (hunger <= HUNGER_THRESHOLD_FRENZY)
				{
					player.setKarma(player.getKarma() + KARMA_FRENZY_PER_5MIN);
					player.broadcastUserInfo();
					player.sendMessage("[Vampire] La Bete a pris le dessus ! Votre nature monstrueuse se revele...");
				}
				else
				{
					player.setKarma(player.getKarma() + KARMA_LOW_PER_5MIN);
					player.broadcastUserInfo();
					player.sendMessage("[Vampire] Votre soif vous trahit... Les gens vous regardent avec mefiance.");
				}
			}
		}, 300_000, 300_000); // 5 minutes
	}

	private void startPassiveBuffChecker()
	{
		// Toutes les 60 secondes : verifie que le buff passif est actif sur les vampires connectes
		ThreadPool.scheduleAtFixedRate(() ->
		{
			for (Map.Entry<Integer, VampireData> entry : _onlineVampires.entrySet())
			{
				final Player player = World.getInstance().getPlayer(entry.getKey());
				if ((player == null) || !player.isOnline()) continue;

				if (!player.isAffectedBySkill(SKILL_NIGHT_BUFF))
				{
					applyPassiveBuff(player);
				}
			}
		}, 60_000, 60_000);
	}

	private void applyPassiveBuff(Player player)
	{
		final Skill buff = SkillData.getInstance().getSkill(SKILL_NIGHT_BUFF, 1);
		if (buff != null)
		{
			buff.applyEffects(player, player);
		}
	}

	// =========================================================================
	// Sauvegarde
	// =========================================================================

	private void startPeriodicSave()
	{
		ThreadPool.scheduleAtFixedRate(() ->
		{
			for (VampireData data : _onlineVampires.values())
			{
				saveVampireData(data);
			}
		}, 1_800_000, 1_800_000); // 30 minutes
	}

	private void saveVampireData(VampireData data)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"UPDATE vampire_data SET hunger = ?, total_feeds = ?, descendants_count = ? WHERE player_obj_id = ?"))
		{
			ps.setInt(1, data.getHunger());
			ps.setInt(2, data.getTotalFeeds());
			ps.setInt(3, data.getDescendantsCount());
			ps.setInt(4, data.getPlayerObjId());
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			LOGGER.warning("VampireManager.saveVampireData: " + e.getMessage());
		}
	}

	// =========================================================================
	// Infos lignee
	// =========================================================================

	public String getSireName(int sireId)
	{
		if (sireId <= 0) return "Eilhalder Von Hellmann";

		final Player online = World.getInstance().getPlayer(sireId);
		if (online != null) return online.getName();

		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("SELECT char_name FROM characters WHERE charId = ?"))
		{
			ps.setInt(1, sireId);
			try (ResultSet rs = ps.executeQuery())
			{
				if (rs.next()) return rs.getString("char_name");
			}
		}
		catch (Exception ignored) {}
		return "Inconnu";
	}

	public int getDescendantCount(int playerObjId)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("SELECT COUNT(*) FROM vampire_data WHERE sire_id = ?"))
		{
			ps.setInt(1, playerObjId);
			try (ResultSet rs = ps.executeQuery())
			{
				if (rs.next()) return rs.getInt(1);
			}
		}
		catch (Exception ignored) {}
		return 0;
	}

	public int getTotalVampireCount()
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("SELECT COUNT(*) FROM vampire_data"))
		{
			try (ResultSet rs = ps.executeQuery())
			{
				if (rs.next()) return rs.getInt(1);
			}
		}
		catch (Exception ignored) {}
		return 0;
	}

	// =========================================================================
	// Skills vampiriques
	// =========================================================================

	private static final int[] VAMPIRE_SKILL_IDS = {SKILL_DRAIN_BLOOD, SKILL_DARK_EMBRACE};

	private void giveVampireSkills(Player player)
	{
		for (int skillId : VAMPIRE_SKILL_IDS)
		{
			if (player.getSkillLevel(skillId) < 1)
			{
				final Skill skill = SkillData.getInstance().getSkill(skillId, 1);
				if (skill != null)
				{
					player.addSkill(skill, true);
				}
			}
		}
		player.sendSkillList();
	}

	// =========================================================================
	// Singleton
	// =========================================================================

	public static VampireManager getInstance()
	{
		return SingletonHolder.INSTANCE;
	}

	private static class SingletonHolder
	{
		protected static final VampireManager INSTANCE = new VampireManager();
	}
}
