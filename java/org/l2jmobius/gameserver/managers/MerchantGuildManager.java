package org.l2jmobius.gameserver.managers;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.logging.Logger;

import org.l2jmobius.commons.database.DatabaseFactory;
import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.gameserver.data.xml.NpcData;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.actor.templates.NpcTemplate;
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.model.merchantguild.MerchantGuild;
import org.l2jmobius.gameserver.model.merchantguild.MerchantGuildMember;
import org.l2jmobius.gameserver.model.merchantguild.MerchantGuildRank;
import org.l2jmobius.gameserver.model.merchantguild.MerchantLicense;
import org.l2jmobius.gameserver.model.merchantguild.MerchantSpecialItem;
import org.l2jmobius.gameserver.model.siege.Castle;
import org.l2jmobius.gameserver.network.enums.ChatType;
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;
import org.l2jmobius.gameserver.util.Broadcast;

/**
 * Gestionnaire des guildes marchandes.
 * Gère le chargement, la création, la gestion des membres, les licences de boutiques,
 * les marchands spéciaux, et le cycle de classement (15 jours).
 * @author Elmoreden II Staff
 */
public class MerchantGuildManager
{
	private static final Logger LOGGER = Logger.getLogger(MerchantGuildManager.class.getName());

	// =========================================================================
	// IDs des templates NPC
	// =========================================================================

	/** Template NPC pour les marchands sous licence. */
	public static final int LICENSED_NPC_TEMPLATE_ID = 90210;
	/** Template NPC pour les marchands spéciaux. */
	public static final int SPECIAL_MERCHANT_TEMPLATE_ID = 90211;

	// =========================================================================
	// Boutiques disponibles à la licence : clé → {npcId, x, y, z, heading}
	// =========================================================================

	/** Map des boutiques licensiables : shopKey → {npcId, x, y, z, heading}. */
	public static final Map<String, int[]> LICENSABLE_SHOPS;
	static
	{
		final Map<String, int[]> shops = new HashMap<>();
		shops.put("gludio_grocery",  new int[] { 30001, -84058,  243228, -3730, 0 });
		shops.put("dion_grocery",    new int[] { 30061,  15670,  143956, -2696, 0 });
		shops.put("giran_grocery",   new int[] { 30003,  83400,  148120, -3404, 0 });
		shops.put("giran_weapons",   new int[] { 30175,  83635,  148044, -3404, 0 });
		shops.put("giran_armor",     new int[] { 30176,  83520,  148100, -3404, 0 });
		LICENSABLE_SHOPS = Collections.unmodifiableMap(shops);
	}

	// =========================================================================
	// Données en RAM
	// =========================================================================

	/** guildId → MerchantGuild */
	private final Map<Integer, MerchantGuild> _guildsById = new ConcurrentHashMap<>();
	/** playerObjId → guildId (index rapide) */
	private final Map<Integer, Integer> _playerToGuild = new ConcurrentHashMap<>();
	/** guildId → NPC marchand spécial actif */
	private final Map<Integer, Npc> _specialMerchantNpcs = new ConcurrentHashMap<>();
	/** shopKey → NPC sous licence actif */
	private final Map<String, Npc> _licensedNpcs = new ConcurrentHashMap<>();

	/** Tâches planifiées du cycle. */
	private ScheduledFuture<?> _hourlyTask = null;
	private ScheduledFuture<?> _cycleTask = null;

	// =========================================================================
	// Constructeur
	// =========================================================================

	protected MerchantGuildManager()
	{
		// Crée les tables si elles n'existent pas
		initDatabase();
		// Charge toutes les données depuis la DB
		loadAll();
		// Lance les tâches planifiées
		startCycleTasks();
		LOGGER.info("MerchantGuildManager: Initialisé avec " + _guildsById.size() + " guildes.");
	}

	// =========================================================================
	// 1. Initialisation DB
	// =========================================================================

	/**
	 * Crée les tables manquantes si elles n'existent pas encore.
	 */
	private void initDatabase()
	{
		try (Connection con = DatabaseFactory.getConnection();
			Statement st = con.createStatement())
		{
			st.executeUpdate(
				"CREATE TABLE IF NOT EXISTS `merchant_guilds` (" +
				"  `id` INT NOT NULL AUTO_INCREMENT," +
				"  `name` VARCHAR(64) NOT NULL UNIQUE," +
				"  `consul_obj_id` INT NOT NULL," +
				"  `adena_treasury` BIGINT NOT NULL DEFAULT 0," +
				"  `level` INT NOT NULL DEFAULT 1," +
				"  `total_adena_processed` BIGINT NOT NULL DEFAULT 0," +
				"  `cycle_adena_processed` BIGINT NOT NULL DEFAULT 0," +
				"  `cycle_license_ticks` INT NOT NULL DEFAULT 0," +
				"  `cycle_tick_count` INT NOT NULL DEFAULT 0," +
				"  PRIMARY KEY (`id`)" +
				") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"
			);

			st.executeUpdate(
				"CREATE TABLE IF NOT EXISTS `merchant_guild_members` (" +
				"  `player_obj_id` INT NOT NULL," +
				"  `guild_id` INT NOT NULL," +
				"  `rank_id` INT NOT NULL DEFAULT 3," +
				"  PRIMARY KEY (`player_obj_id`)" +
				") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"
			);

			st.executeUpdate(
				"CREATE TABLE IF NOT EXISTS `merchant_guild_invitations` (" +
				"  `player_obj_id` INT NOT NULL," +
				"  `guild_id` INT NOT NULL," +
				"  `expires_at` BIGINT NOT NULL," +
				"  PRIMARY KEY (`player_obj_id`)" +
				") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"
			);

			st.executeUpdate(
				"CREATE TABLE IF NOT EXISTS `merchant_licenses` (" +
				"  `id` INT NOT NULL AUTO_INCREMENT," +
				"  `guild_id` INT NOT NULL," +
				"  `npc_id` INT NOT NULL," +
				"  `shop_key` VARCHAR(64) NOT NULL," +
				"  `zone_name` VARCHAR(64) NOT NULL DEFAULT ''," +
				"  `spawn_x` INT NOT NULL DEFAULT 0," +
				"  `spawn_y` INT NOT NULL DEFAULT 0," +
				"  `spawn_z` INT NOT NULL DEFAULT 0," +
				"  `heading` INT NOT NULL DEFAULT 0," +
				"  `margin_rate` DOUBLE NOT NULL DEFAULT 0.01," +
				"  `expires_at` BIGINT NOT NULL DEFAULT 0," +
				"  `adena_generated` BIGINT NOT NULL DEFAULT 0," +
				"  PRIMARY KEY (`id`)" +
				") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"
			);

			st.executeUpdate(
				"CREATE TABLE IF NOT EXISTS `merchant_license_bids` (" +
				"  `guild_id` INT NOT NULL," +
				"  `shop_key` VARCHAR(64) NOT NULL," +
				"  `bid_amount` BIGINT NOT NULL DEFAULT 0," +
				"  `placed_at` BIGINT NOT NULL DEFAULT 0," +
				"  PRIMARY KEY (`guild_id`, `shop_key`)" +
				") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"
			);

			st.executeUpdate(
				"CREATE TABLE IF NOT EXISTS `merchant_special_items` (" +
				"  `id` INT NOT NULL AUTO_INCREMENT," +
				"  `guild_id` INT NOT NULL," +
				"  `item_id` INT NOT NULL," +
				"  `price` BIGINT NOT NULL DEFAULT 0," +
				"  `count` INT NOT NULL DEFAULT -1," +
				"  PRIMARY KEY (`id`)" +
				") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"
			);

			st.executeUpdate(
				"CREATE TABLE IF NOT EXISTS `merchant_special_merchants` (" +
				"  `guild_id` INT NOT NULL," +
				"  `x` INT NOT NULL DEFAULT 0," +
				"  `y` INT NOT NULL DEFAULT 0," +
				"  `z` INT NOT NULL DEFAULT 0," +
				"  `heading` INT NOT NULL DEFAULT 0," +
				"  `active` TINYINT NOT NULL DEFAULT 0," +
				"  PRIMARY KEY (`guild_id`)" +
				") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"
			);
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.initDatabase: " + e.getMessage());
		}
	}

	// =========================================================================
	// 2. Chargement depuis DB
	// =========================================================================

	/**
	 * Charge toutes les guildes, membres, licences et items spéciaux depuis la base de données.
	 */
	public void loadAll()
	{
		_guildsById.clear();
		_playerToGuild.clear();

		// Chargement des guildes
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("SELECT * FROM merchant_guilds"))
		{
			try (ResultSet rs = ps.executeQuery())
			{
				while (rs.next())
				{
					final MerchantGuild guild = new MerchantGuild(
						rs.getInt("id"),
						rs.getString("name"),
						rs.getInt("consul_obj_id"),
						rs.getLong("adena_treasury"),
						rs.getInt("level"),
						rs.getLong("total_adena_processed"),
						rs.getLong("cycle_adena_processed"),
						rs.getInt("cycle_license_ticks"),
						rs.getInt("cycle_tick_count")
					);
					_guildsById.put(guild.getId(), guild);
				}
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.loadAll (guildes): " + e.getMessage());
		}

		// Chargement des membres
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("SELECT * FROM merchant_guild_members"))
		{
			try (ResultSet rs = ps.executeQuery())
			{
				while (rs.next())
				{
					final int guildId = rs.getInt("guild_id");
					final int playerObjId = rs.getInt("player_obj_id");
					final MerchantGuildRank rank = MerchantGuildRank.fromId(rs.getInt("rank_id"));
					final MerchantGuild guild = _guildsById.get(guildId);
					if (guild != null)
					{
						guild.addMember(new MerchantGuildMember(playerObjId, guildId, rank));
						_playerToGuild.put(playerObjId, guildId);
					}
				}
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.loadAll (membres): " + e.getMessage());
		}

		// Chargement des licences
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("SELECT * FROM merchant_licenses"))
		{
			try (ResultSet rs = ps.executeQuery())
			{
				while (rs.next())
				{
					final int guildId = rs.getInt("guild_id");
					final MerchantGuild guild = _guildsById.get(guildId);
					if (guild != null)
					{
						final MerchantLicense license = new MerchantLicense(
							rs.getInt("id"),
							guildId,
							rs.getInt("npc_id"),
							rs.getString("shop_key"),
							rs.getString("zone_name"),
							rs.getInt("spawn_x"),
							rs.getInt("spawn_y"),
							rs.getInt("spawn_z"),
							rs.getInt("heading"),
							rs.getDouble("margin_rate"),
							rs.getLong("expires_at"),
							rs.getLong("adena_generated")
						);
						guild.addLicense(license);
						// Re-spawne les NPC licenciés non expirés
						if (!license.isExpired())
						{
							spawnLicensedNpc(license, guild.getName());
						}
					}
				}
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.loadAll (licences): " + e.getMessage());
		}

		// Chargement des items spéciaux
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("SELECT * FROM merchant_special_items"))
		{
			try (ResultSet rs = ps.executeQuery())
			{
				while (rs.next())
				{
					final int guildId = rs.getInt("guild_id");
					final MerchantGuild guild = _guildsById.get(guildId);
					if (guild != null)
					{
						guild.addSpecialItem(new MerchantSpecialItem(
							rs.getInt("id"),
							guildId,
							rs.getInt("item_id"),
							rs.getLong("price"),
							rs.getInt("count")
						));
					}
				}
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.loadAll (items spéciaux): " + e.getMessage());
		}

		// Re-spawne les marchands spéciaux actifs
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("SELECT * FROM merchant_special_merchants WHERE active = 1"))
		{
			try (ResultSet rs = ps.executeQuery())
			{
				while (rs.next())
				{
					final int guildId = rs.getInt("guild_id");
					spawnSpecialMerchant(guildId, rs.getInt("x"), rs.getInt("y"), rs.getInt("z"), rs.getInt("heading"));
				}
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.loadAll (marchands spéciaux): " + e.getMessage());
		}
	}

	// =========================================================================
	// 3. Gestion des guildes (CRUD)
	// =========================================================================

	/**
	 * Crée une nouvelle guilde marchande.
	 * @param consul le joueur fondateur (consul)
	 * @param name le nom de la guilde
	 * @param cost le coût en adena de création
	 * @return le MerchantGuild créé, ou null en cas d'échec (nom dupliqué ou fonds insuffisants)
	 */
	public MerchantGuild createGuild(Player consul, String name, long cost)
	{
		// Vérification des fonds
		if (consul.getAdena() < cost)
		{
			consul.sendMessage("[Guilde] Fonds insuffisants pour créer la guilde.");
			return null;
		}

		// Vérification du nom dupliqué
		if (getGuildByName(name) != null)
		{
			consul.sendMessage("[Guilde] Une guilde avec ce nom existe déjà.");
			return null;
		}

		// Vérification que le joueur n'est pas déjà dans une guilde
		if (_playerToGuild.containsKey(consul.getObjectId()))
		{
			consul.sendMessage("[Guilde] Vous êtes déjà membre d'une guilde.");
			return null;
		}

		// Débit de l'adena
		consul.reduceAdena(ItemProcessType.FEE, cost, null, true);

		// Insertion en DB
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"INSERT INTO merchant_guilds (name, consul_obj_id, adena_treasury, level, " +
				"total_adena_processed, cycle_adena_processed, cycle_license_ticks, cycle_tick_count) " +
				"VALUES (?, ?, 0, 1, 0, 0, 0, 0)",
				Statement.RETURN_GENERATED_KEYS))
		{
			ps.setString(1, name);
			ps.setInt(2, consul.getObjectId());
			ps.executeUpdate();

			try (ResultSet generatedKeys = ps.getGeneratedKeys())
			{
				if (generatedKeys.next())
				{
					final int guildId = generatedKeys.getInt(1);
					final MerchantGuild guild = new MerchantGuild(guildId, name, consul.getObjectId(), 0, 1, 0, 0, 0, 0);
					_guildsById.put(guildId, guild);

					// Ajoute le consul comme membre
					final MerchantGuildMember consulMember = new MerchantGuildMember(consul.getObjectId(), guildId, MerchantGuildRank.CONSUL);
					guild.addMember(consulMember);
					_playerToGuild.put(consul.getObjectId(), guildId);

					try (PreparedStatement psMember = con.prepareStatement(
						"INSERT INTO merchant_guild_members (player_obj_id, guild_id, rank_id) VALUES (?, ?, ?)"))
					{
						psMember.setInt(1, consul.getObjectId());
						psMember.setInt(2, guildId);
						psMember.setInt(3, MerchantGuildRank.CONSUL.getId());
						psMember.executeUpdate();
					}

					consul.sendMessage("[Guilde] La guilde '" + name + "' a été fondée.");
					return guild;
				}
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.createGuild: " + e.getMessage());
		}
		return null;
	}

	/**
	 * Dissout une guilde et supprime toutes ses données en DB et en RAM.
	 * @param guildId l'identifiant de la guilde à dissoudre
	 */
	public void disbandGuild(int guildId)
	{
		final MerchantGuild guild = _guildsById.remove(guildId);
		if (guild == null)
		{
			return;
		}

		// Nettoyage RAM : index joueurs
		for (MerchantGuildMember member : guild.getMembers())
		{
			_playerToGuild.remove(member.getPlayerObjId());
		}

		// Dépawne le marchand spécial si actif
		final Npc specialNpc = _specialMerchantNpcs.remove(guildId);
		if (specialNpc != null)
		{
			specialNpc.deleteMe();
		}

		// Dépawne les NPC sous licence
		for (MerchantLicense license : guild.getLicenses())
		{
			final Npc licensedNpc = _licensedNpcs.remove(license.getShopKey());
			if (licensedNpc != null)
			{
				licensedNpc.deleteMe();
			}
		}

		// Suppression en DB
		try (Connection con = DatabaseFactory.getConnection())
		{
			try (PreparedStatement ps = con.prepareStatement("DELETE FROM merchant_guilds WHERE id = ?"))
			{
				ps.setInt(1, guildId);
				ps.executeUpdate();
			}
			try (PreparedStatement ps = con.prepareStatement("DELETE FROM merchant_guild_members WHERE guild_id = ?"))
			{
				ps.setInt(1, guildId);
				ps.executeUpdate();
			}
			try (PreparedStatement ps = con.prepareStatement("DELETE FROM merchant_guild_invitations WHERE guild_id = ?"))
			{
				ps.setInt(1, guildId);
				ps.executeUpdate();
			}
			try (PreparedStatement ps = con.prepareStatement("DELETE FROM merchant_licenses WHERE guild_id = ?"))
			{
				ps.setInt(1, guildId);
				ps.executeUpdate();
			}
			try (PreparedStatement ps = con.prepareStatement("DELETE FROM merchant_special_items WHERE guild_id = ?"))
			{
				ps.setInt(1, guildId);
				ps.executeUpdate();
			}
			try (PreparedStatement ps = con.prepareStatement("DELETE FROM merchant_special_merchants WHERE guild_id = ?"))
			{
				ps.setInt(1, guildId);
				ps.executeUpdate();
			}
			try (PreparedStatement ps = con.prepareStatement("DELETE FROM merchant_license_bids WHERE guild_id = ?"))
			{
				ps.setInt(1, guildId);
				ps.executeUpdate();
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.disbandGuild: " + e.getMessage());
		}

		LOGGER.info("MerchantGuildManager: Guilde #" + guildId + " '" + guild.getName() + "' dissoute.");
	}

	/**
	 * Retourne une guilde par son identifiant.
	 */
	public MerchantGuild getGuildById(int id)
	{
		return _guildsById.get(id);
	}

	/**
	 * Retourne une guilde par son nom (insensible à la casse).
	 */
	public MerchantGuild getGuildByName(String name)
	{
		for (MerchantGuild guild : _guildsById.values())
		{
			if (guild.getName().equalsIgnoreCase(name))
			{
				return guild;
			}
		}
		return null;
	}

	/**
	 * Retourne la guilde d'un joueur donné, ou null s'il n'en a pas.
	 */
	public MerchantGuild getGuildByPlayer(int playerObjId)
	{
		final Integer guildId = _playerToGuild.get(playerObjId);
		return guildId != null ? _guildsById.get(guildId) : null;
	}

	/**
	 * Retourne la liste de toutes les guildes.
	 */
	public List<MerchantGuild> getAllGuilds()
	{
		return new ArrayList<>(_guildsById.values());
	}

	// =========================================================================
	// 4. Gestion des membres
	// =========================================================================

	/**
	 * Invite un joueur dans une guilde (crée une invitation valide 48h).
	 * @param guildId identifiant de la guilde
	 * @param playerObjId identifiant du joueur invité
	 */
	public void invitePlayer(int guildId, int playerObjId)
	{
		final long expiresAt = System.currentTimeMillis() + (48L * 60 * 60 * 1000);

		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"REPLACE INTO merchant_guild_invitations (player_obj_id, guild_id, expires_at) VALUES (?, ?, ?)"))
		{
			ps.setInt(1, playerObjId);
			ps.setInt(2, guildId);
			ps.setLong(3, expiresAt);
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.invitePlayer: " + e.getMessage());
		}
	}

	/**
	 * Accepte l'invitation en attente pour un joueur.
	 * Vérifie la validité, insère le membre en DB et en RAM, supprime l'invitation.
	 * @param player le joueur qui accepte
	 * @return true si l'acceptation a réussi
	 */
	public boolean acceptInvitation(Player player)
	{
		final MerchantGuild guild = getPendingInvitation(player.getObjectId());
		if (guild == null)
		{
			player.sendMessage("[Guilde] Aucune invitation valide.");
			return false;
		}

		if (_playerToGuild.containsKey(player.getObjectId()))
		{
			player.sendMessage("[Guilde] Vous êtes déjà dans une guilde.");
			return false;
		}

		try (Connection con = DatabaseFactory.getConnection())
		{
			// Insère le membre
			try (PreparedStatement ps = con.prepareStatement(
				"INSERT IGNORE INTO merchant_guild_members (player_obj_id, guild_id, rank_id) VALUES (?, ?, ?)"))
			{
				ps.setInt(1, player.getObjectId());
				ps.setInt(2, guild.getId());
				ps.setInt(3, MerchantGuildRank.APPRENTI.getId());
				ps.executeUpdate();
			}

			// Supprime l'invitation
			try (PreparedStatement ps = con.prepareStatement(
				"DELETE FROM merchant_guild_invitations WHERE player_obj_id = ?"))
			{
				ps.setInt(1, player.getObjectId());
				ps.executeUpdate();
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.acceptInvitation: " + e.getMessage());
			return false;
		}

		// Mise à jour RAM
		final MerchantGuildMember member = new MerchantGuildMember(player.getObjectId(), guild.getId(), MerchantGuildRank.APPRENTI);
		guild.addMember(member);
		_playerToGuild.put(player.getObjectId(), guild.getId());

		player.sendMessage("[Guilde] Vous avez rejoint la guilde '" + guild.getName() + "'.");
		return true;
	}

	/**
	 * Exclut un membre de la guilde.
	 * @param guildId identifiant de la guilde
	 * @param playerObjId identifiant du joueur à exclure
	 */
	public void kickMember(int guildId, int playerObjId)
	{
		final MerchantGuild guild = _guildsById.get(guildId);
		if (guild == null)
		{
			return;
		}

		guild.removeMember(playerObjId);
		_playerToGuild.remove(playerObjId);

		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"DELETE FROM merchant_guild_members WHERE player_obj_id = ? AND guild_id = ?"))
		{
			ps.setInt(1, playerObjId);
			ps.setInt(2, guildId);
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.kickMember: " + e.getMessage());
		}
	}

	/**
	 * Monte d'un rang un membre (APPRENTI → NEGOCIANT → CONSUL).
	 * @param guildId identifiant de la guilde
	 * @param playerObjId identifiant du membre
	 */
	public void promoteMember(int guildId, int playerObjId)
	{
		final MerchantGuild guild = _guildsById.get(guildId);
		if (guild == null)
		{
			return;
		}

		final MerchantGuildMember member = guild.getMember(playerObjId);
		if (member == null)
		{
			return;
		}

		MerchantGuildRank newRank = null;
		switch (member.getRank())
		{
			case APPRENTI:
				newRank = MerchantGuildRank.NEGOCIANT;
				break;
			case NEGOCIANT:
				newRank = MerchantGuildRank.CONSUL;
				break;
			default:
				// Déjà consul, pas de promotion possible
				return;
		}

		member.setRank(newRank);
		updateMemberRankInDB(playerObjId, guildId, newRank);
	}

	/**
	 * Descend d'un rang un membre (CONSUL → NEGOCIANT → APPRENTI).
	 * @param guildId identifiant de la guilde
	 * @param playerObjId identifiant du membre
	 */
	public void demoteMember(int guildId, int playerObjId)
	{
		final MerchantGuild guild = _guildsById.get(guildId);
		if (guild == null)
		{
			return;
		}

		final MerchantGuildMember member = guild.getMember(playerObjId);
		if (member == null)
		{
			return;
		}

		MerchantGuildRank newRank = null;
		switch (member.getRank())
		{
			case CONSUL:
				newRank = MerchantGuildRank.NEGOCIANT;
				break;
			case NEGOCIANT:
				newRank = MerchantGuildRank.APPRENTI;
				break;
			default:
				// Déjà apprenti, pas de rétrogradation possible
				return;
		}

		member.setRank(newRank);
		updateMemberRankInDB(playerObjId, guildId, newRank);
	}

	/**
	 * Met à jour le rang d'un membre en base de données.
	 */
	private void updateMemberRankInDB(int playerObjId, int guildId, MerchantGuildRank rank)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"UPDATE merchant_guild_members SET rank_id = ? WHERE player_obj_id = ? AND guild_id = ?"))
		{
			ps.setInt(1, rank.getId());
			ps.setInt(2, playerObjId);
			ps.setInt(3, guildId);
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.updateMemberRankInDB: " + e.getMessage());
		}
	}

	/**
	 * Retourne la guilde pour laquelle le joueur a une invitation valide, ou null.
	 * @param playerObjId identifiant du joueur
	 */
	public MerchantGuild getPendingInvitation(int playerObjId)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"SELECT guild_id, expires_at FROM merchant_guild_invitations WHERE player_obj_id = ?"))
		{
			ps.setInt(1, playerObjId);
			try (ResultSet rs = ps.executeQuery())
			{
				if (rs.next())
				{
					final long expiresAt = rs.getLong("expires_at");
					if (System.currentTimeMillis() <= expiresAt)
					{
						return _guildsById.get(rs.getInt("guild_id"));
					}

					// Invitation expirée, on la purge
					try (PreparedStatement psDel = con.prepareStatement(
						"DELETE FROM merchant_guild_invitations WHERE player_obj_id = ?"))
					{
						psDel.setInt(1, playerObjId);
						psDel.executeUpdate();
					}
				}
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.getPendingInvitation: " + e.getMessage());
		}
		return null;
	}

	/**
	 * Supprime l'invitation en attente pour un joueur (refus explicite).
	 * @param playerObjId identifiant du joueur qui refuse
	 */
	public void declineInvitation(int playerObjId)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"DELETE FROM merchant_guild_invitations WHERE player_obj_id = ?"))
		{
			ps.setInt(1, playerObjId);
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.declineInvitation: " + e.getMessage());
		}
	}

	// =========================================================================
	// 5. Gestion des licences
	// =========================================================================

	/**
	 * Vérifie si un NPC spawné (par son objectId) est un NPC marchand sous licence actif.
	 * @param npcObjectId l'objectId du NPC en jeu
	 * @return true si ce NPC est enregistré comme NPC licencié actif
	 */
	public boolean isLicensedNpc(int npcObjectId)
	{
		for (Npc npc : _licensedNpcs.values())
		{
			if (npc.getObjectId() == npcObjectId)
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * Retourne la licence active pour un NPC de boutique identifié par son template ID.
	 * Utilisé pour intercepter les achats sur les NPC d'origine (ex. 30003 = épicerie Giran).
	 * @param npcTemplateId l'ID de template du NPC vendeur
	 * @return la MerchantLicense active, ou null si aucune licence active ne couvre ce NPC
	 */
	public MerchantLicense getActiveLicenseForNpcId(int npcTemplateId)
	{
		// Recherche la clé boutique correspondant à ce template NPC
		String matchedShopKey = null;
		for (Map.Entry<String, int[]> entry : LICENSABLE_SHOPS.entrySet())
		{
			if (entry.getValue()[0] == npcTemplateId)
			{
				matchedShopKey = entry.getKey();
				break;
			}
		}
		if (matchedShopKey == null)
		{
			return null;
		}

		// Recherche la licence active pour cette boutique
		for (MerchantGuild guild : _guildsById.values())
		{
			for (MerchantLicense license : guild.getLicenses())
			{
				if (license.getShopKey().equals(matchedShopKey) && !license.isExpired())
				{
					return license;
				}
			}
		}
		return null;
	}

	/**
	 * Retourne le taux de marge applicable selon l'ID du NPC de boutique.
	 * @param npcId l'identifiant du NPC de référence de la boutique
	 * @return taux de marge (ex. 0.01 = 1%)
	 */
	public double getMarginRateForNpc(int npcId)
	{
		switch (npcId)
		{
			// Boutiques d'épicerie (grocery)
			case 30001:
			case 30061:
			case 30003:
				return 0.01;
			// Armes
			case 30175:
				return 0.025;
			// Armures
			case 30176:
				return 0.025;
			// Magie (réservé)
			case 30177:
				return 0.035;
			// Forgeron (réservé)
			case 30178:
				return 0.04;
			default:
				return 0.01;
		}
	}

	/**
	 * Enregistre ou met à jour une enchère pour une boutique.
	 * @param guildId identifiant de la guilde enchérissante
	 * @param shopKey clé de la boutique
	 * @param bidAmount montant de l'enchère en adena
	 */
	public void placeBid(int guildId, String shopKey, long bidAmount)
	{
		if (!LICENSABLE_SHOPS.containsKey(shopKey))
		{
			LOGGER.warning("MerchantGuildManager.placeBid: shopKey inconnu: " + shopKey);
			return;
		}

		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"INSERT INTO merchant_license_bids (guild_id, shop_key, bid_amount, placed_at) VALUES (?, ?, ?, ?) " +
				"ON DUPLICATE KEY UPDATE bid_amount = VALUES(bid_amount), placed_at = VALUES(placed_at)"))
		{
			ps.setInt(1, guildId);
			ps.setString(2, shopKey);
			ps.setLong(3, bidAmount);
			ps.setLong(4, System.currentTimeMillis());
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.placeBid: " + e.getMessage());
		}
	}

	/**
	 * Traite les enchères pour toutes les boutiques listées.
	 * Si la licence active est expirée, attribue la boutique au plus haut enchérisseur,
	 * spawne le NPC et notifie les joueurs concernés.
	 */
	public void processLicenseAuctions()
	{
		for (Map.Entry<String, int[]> entry : LICENSABLE_SHOPS.entrySet())
		{
			final String shopKey = entry.getKey();
			final int[] shopData = entry.getValue(); // {npcId, x, y, z, heading}

			// Vérifie si la licence active est expirée ou absente
			boolean needsNewLicense = true;
			for (MerchantGuild guild : _guildsById.values())
			{
				for (MerchantLicense license : guild.getLicenses())
				{
					if (license.getShopKey().equals(shopKey) && !license.isExpired())
					{
						needsNewLicense = false;
						break;
					}
				}
				if (!needsNewLicense)
				{
					break;
				}
			}

			if (!needsNewLicense)
			{
				continue;
			}

			// Cherche le plus haut enchérisseur
			int winnerGuildId = -1;
			long highestBid = 0;

			try (Connection con = DatabaseFactory.getConnection();
				PreparedStatement ps = con.prepareStatement(
					"SELECT guild_id, bid_amount FROM merchant_license_bids WHERE shop_key = ? ORDER BY bid_amount DESC LIMIT 1"))
			{
				ps.setString(1, shopKey);
				try (ResultSet rs = ps.executeQuery())
				{
					if (rs.next())
					{
						winnerGuildId = rs.getInt("guild_id");
						highestBid = rs.getLong("bid_amount");
					}
				}
			}
			catch (Exception e)
			{
				LOGGER.warning("MerchantGuildManager.processLicenseAuctions (lecture enchères): " + e.getMessage());
				continue;
			}

			if (winnerGuildId < 0)
			{
				continue;
			}

			final MerchantGuild winnerGuild = _guildsById.get(winnerGuildId);
			if (winnerGuild == null)
			{
				continue;
			}

			// Débite l'enchère du trésor de la guilde
			if (!winnerGuild.withdrawFromTreasury(highestBid))
			{
				LOGGER.warning("MerchantGuildManager.processLicenseAuctions: fonds insuffisants pour la guilde " + winnerGuild.getName() + " (enchère " + shopKey + ")");
				continue;
			}
			saveGuild(winnerGuild);

			// Durée de la licence : 15 jours
			final long expiresAt = System.currentTimeMillis() + (15L * 24 * 60 * 60 * 1000);
			final double marginRate = getMarginRateForNpc(shopData[0]);

			// Insère la licence en DB
			int licenseId = -1;
			try (Connection con = DatabaseFactory.getConnection();
				PreparedStatement ps = con.prepareStatement(
					"INSERT INTO merchant_licenses (guild_id, npc_id, shop_key, zone_name, spawn_x, spawn_y, spawn_z, heading, margin_rate, expires_at, adena_generated) " +
					"VALUES (?, ?, ?, '', ?, ?, ?, ?, ?, ?, 0)",
					Statement.RETURN_GENERATED_KEYS))
			{
				ps.setInt(1, winnerGuildId);
				ps.setInt(2, shopData[0]);
				ps.setString(3, shopKey);
				ps.setInt(4, shopData[1]);
				ps.setInt(5, shopData[2]);
				ps.setInt(6, shopData[3]);
				ps.setInt(7, shopData[4]);
				ps.setDouble(8, marginRate);
				ps.setLong(9, expiresAt);
				ps.executeUpdate();

				try (ResultSet generatedKeys = ps.getGeneratedKeys())
				{
					if (generatedKeys.next())
					{
						licenseId = generatedKeys.getInt(1);
					}
				}
			}
			catch (Exception e)
			{
				LOGGER.warning("MerchantGuildManager.processLicenseAuctions (insertion licence): " + e.getMessage());
				continue;
			}

			if (licenseId < 0)
			{
				continue;
			}

			// Crée la licence en RAM
			final MerchantLicense newLicense = new MerchantLicense(licenseId, winnerGuildId, shopData[0], shopKey, "", shopData[1], shopData[2], shopData[3], shopData[4], marginRate, expiresAt, 0);
			winnerGuild.addLicense(newLicense);

			// Spawne le NPC
			spawnLicensedNpc(newLicense, winnerGuild.getName());

			// Supprime les enchères pour ce shop
			try (Connection con = DatabaseFactory.getConnection();
				PreparedStatement ps = con.prepareStatement("DELETE FROM merchant_license_bids WHERE shop_key = ?"))
			{
				ps.setString(1, shopKey);
				ps.executeUpdate();
			}
			catch (Exception e)
			{
				LOGGER.warning("MerchantGuildManager.processLicenseAuctions (suppression enchères): " + e.getMessage());
			}

			// Notification serveur
			Broadcast.toAllOnlinePlayers(new CreatureSay(null, ChatType.BATTLEFIELD, "Guilde Marchande", "La guilde '" + winnerGuild.getName() + "' a remporté la licence pour la boutique '" + shopKey + "'."));

			// Notification au consul de la guilde
			final Player consul = World.getInstance().getPlayer(winnerGuild.getConsulObjId());
			if (consul != null)
			{
				consul.sendMessage("[Guilde] Félicitations ! Votre guilde a obtenu la licence pour '" + shopKey + "'.");
			}

			LOGGER.info("MerchantGuildManager: Licence '" + shopKey + "' attribuée à la guilde '" + winnerGuild.getName() + "' (enchère: " + highestBid + ").");
		}
	}

	/**
	 * Spawne un NPC marchand sous licence à la position définie dans la licence.
	 * Le NPC aura le titre de la guilde et son script value sera l'ID de la licence.
	 * @param license la licence concernée
	 * @param guildName le nom de la guilde propriétaire
	 */
	public void spawnLicensedNpc(MerchantLicense license, String guildName)
	{
		// Dépawne l'ancien NPC si présent
		final Npc oldNpc = _licensedNpcs.remove(license.getShopKey());
		if (oldNpc != null)
		{
			oldNpc.deleteMe();
		}

		try
		{
			final NpcTemplate template = NpcData.getInstance().getTemplate(LICENSED_NPC_TEMPLATE_ID);
			if (template == null)
			{
				LOGGER.warning("MerchantGuildManager.spawnLicensedNpc: template " + LICENSED_NPC_TEMPLATE_ID + " introuvable !");
				return;
			}

			final Npc npc = new Npc(template);
			npc.setSpawn(null);
			npc.setTitle(guildName);
			npc.setHeading(license.getHeading());
			// Stocke l'ID de la licence pour le handler d'achat
			npc.setScriptValue(license.getId());
			npc.spawnMe(license.getSpawnX(), license.getSpawnY(), license.getSpawnZ());

			_licensedNpcs.put(license.getShopKey(), npc);
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.spawnLicensedNpc: " + e.getMessage());
		}
	}

	/**
	 * Variante directe appelée depuis le handler d'achat avec la licence déjà résolue.
	 * Utilisée quand l'achat se fait sur le NPC d'origine (template ID matching).
	 * @param license la licence marchande active
	 * @param buyer le joueur acheteur
	 * @param itemId identifiant de l'item acheté
	 * @param count quantité achetée
	 * @param pricePerItem prix unitaire en adena
	 */
	public void onLicensedNpcBuy(MerchantLicense license, Player buyer, int itemId, long count, long pricePerItem)
	{
		if (license.isExpired())
		{
			return;
		}

		final MerchantGuild ownerGuild = _guildsById.get(license.getGuildId());
		if (ownerGuild == null)
		{
			return;
		}

		final long totalPrice = pricePerItem * count;
		final long margin = (long) (totalPrice * license.getMarginRate());
		if (margin > 0)
		{
			ownerGuild.addToTreasury(margin);
			ownerGuild.recordTransaction(totalPrice);
			license.addAdenaGenerated(margin);
		}
	}

	/**
	 * Appelée depuis le handler d'achat lorsqu'un joueur achète à un NPC sous licence.
	 * Calcule la marge, crédite le trésor de la guilde et enregistre la transaction.
	 * @param npc le NPC marchand licencié (template 90210, script value = license ID)
	 * @param buyer le joueur acheteur
	 * @param itemId identifiant de l'item acheté
	 * @param count quantité achetée
	 * @param pricePerItem prix unitaire en adena
	 */
	public void onLicensedNpcBuy(Npc npc, Player buyer, int itemId, long count, long pricePerItem)
	{
		// Retrouve la licence via la script value du NPC
		final int licenseId = npc.getScriptValue();

		MerchantLicense foundLicense = null;
		MerchantGuild ownerGuild = null;

		for (MerchantGuild guild : _guildsById.values())
		{
			for (MerchantLicense license : guild.getLicenses())
			{
				if (license.getId() == licenseId)
				{
					foundLicense = license;
					ownerGuild = guild;
					break;
				}
			}
			if (foundLicense != null)
			{
				break;
			}
		}

		if ((foundLicense == null) || (ownerGuild == null))
		{
			LOGGER.warning("MerchantGuildManager.onLicensedNpcBuy: licence #" + licenseId + " introuvable.");
			return;
		}

		if (foundLicense.isExpired())
		{
			return;
		}

		// Calcul de la marge
		final long totalPrice = pricePerItem * count;
		final long margin = (long) (totalPrice * foundLicense.getMarginRate());

		if (margin > 0)
		{
			ownerGuild.addToTreasury(margin);
			ownerGuild.recordTransaction(totalPrice);
			foundLicense.addAdenaGenerated(margin);

			// Sauvegarde périodique (lazy) — on ne sauvegarde pas à chaque achat
			// La sauvegarde complète se fera via saveAllTreasuries() chaque heure
		}
	}

	// =========================================================================
	// 6. Marchand spécial
	// =========================================================================

	/**
	 * Spawne un marchand spécial pour la guilde et l'enregistre en DB.
	 * @param guildId identifiant de la guilde
	 * @param x coordonnée X
	 * @param y coordonnée Y
	 * @param z coordonnée Z
	 * @param heading orientation
	 */
	public void spawnSpecialMerchant(int guildId, int x, int y, int z, int heading)
	{
		final MerchantGuild guild = _guildsById.get(guildId);
		if (guild == null)
		{
			return;
		}

		if (!guild.canSpawnSpecialMerchant())
		{
			LOGGER.warning("MerchantGuildManager.spawnSpecialMerchant: la guilde '" + guild.getName() + "' n'a pas le niveau requis (4+).");
			return;
		}

		// Dépawne le précédent si présent
		final Npc oldNpc = _specialMerchantNpcs.remove(guildId);
		if (oldNpc != null)
		{
			oldNpc.deleteMe();
		}

		try
		{
			final NpcTemplate template = NpcData.getInstance().getTemplate(SPECIAL_MERCHANT_TEMPLATE_ID);
			if (template == null)
			{
				LOGGER.warning("MerchantGuildManager.spawnSpecialMerchant: template " + SPECIAL_MERCHANT_TEMPLATE_ID + " introuvable !");
				return;
			}

			final Npc npc = new Npc(template);
			npc.setSpawn(null);
			npc.setTitle(guild.getName());
			npc.setHeading(heading);
			npc.setScriptValue(guildId);
			npc.spawnMe(x, y, z);

			_specialMerchantNpcs.put(guildId, npc);
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.spawnSpecialMerchant: " + e.getMessage());
			return;
		}

		// Enregistrement en DB
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"REPLACE INTO merchant_special_merchants (guild_id, x, y, z, heading, active) VALUES (?, ?, ?, ?, ?, 1)"))
		{
			ps.setInt(1, guildId);
			ps.setInt(2, x);
			ps.setInt(3, y);
			ps.setInt(4, z);
			ps.setInt(5, heading);
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.spawnSpecialMerchant (DB): " + e.getMessage());
		}
	}

	/**
	 * Retire le marchand spécial d'une guilde du monde et le marque inactif en DB.
	 * @param guildId identifiant de la guilde
	 */
	public void despawnSpecialMerchant(int guildId)
	{
		final Npc npc = _specialMerchantNpcs.remove(guildId);
		if (npc != null)
		{
			npc.deleteMe();
		}

		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"UPDATE merchant_special_merchants SET active = 0 WHERE guild_id = ?"))
		{
			ps.setInt(1, guildId);
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.despawnSpecialMerchant: " + e.getMessage());
		}
	}

	/**
	 * Ajoute un item à la liste de vente du marchand spécial d'une guilde.
	 * @param guildId identifiant de la guilde
	 * @param itemId identifiant de l'item
	 * @param price prix de vente en adena
	 * @param count stock disponible (-1 = illimité)
	 */
	public void addSpecialItem(int guildId, int itemId, long price, int count)
	{
		final MerchantGuild guild = _guildsById.get(guildId);
		if (guild == null)
		{
			return;
		}

		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"INSERT INTO merchant_special_items (guild_id, item_id, price, count) VALUES (?, ?, ?, ?)",
				Statement.RETURN_GENERATED_KEYS))
		{
			ps.setInt(1, guildId);
			ps.setInt(2, itemId);
			ps.setLong(3, price);
			ps.setInt(4, count);
			ps.executeUpdate();

			try (ResultSet generatedKeys = ps.getGeneratedKeys())
			{
				if (generatedKeys.next())
				{
					final int id = generatedKeys.getInt(1);
					guild.addSpecialItem(new MerchantSpecialItem(id, guildId, itemId, price, count));
				}
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.addSpecialItem: " + e.getMessage());
		}
	}

	/**
	 * Supprime un item de la liste de vente du marchand spécial d'une guilde.
	 * @param guildId identifiant de la guilde
	 * @param itemId identifiant de l'item à retirer
	 */
	public void removeSpecialItem(int guildId, int itemId)
	{
		final MerchantGuild guild = _guildsById.get(guildId);
		if (guild == null)
		{
			return;
		}

		guild.removeSpecialItem(itemId);

		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"DELETE FROM merchant_special_items WHERE guild_id = ? AND item_id = ?"))
		{
			ps.setInt(1, guildId);
			ps.setInt(2, itemId);
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.removeSpecialItem: " + e.getMessage());
		}
	}

	/**
	 * Appelée lorsqu'un joueur achète un item auprès du marchand spécial.
	 * Vérifie le stock, débite l'acheteur et crédite le trésor de la guilde.
	 * @param npc le NPC marchand spécial
	 * @param buyer le joueur acheteur
	 * @param itemId identifiant de l'item acheté
	 * @param count quantité achetée
	 */
	public void onSpecialMerchantBuy(Npc npc, Player buyer, int itemId, int count)
	{
		final int guildId = npc.getScriptValue();
		final MerchantGuild guild = _guildsById.get(guildId);
		if (guild == null)
		{
			buyer.sendMessage("[Marchand] Ce marchand n'est plus actif.");
			return;
		}

		// Recherche l'item dans la liste de vente
		MerchantSpecialItem specialItem = null;
		for (MerchantSpecialItem si : guild.getSpecialItems())
		{
			if (si.getItemId() == itemId)
			{
				specialItem = si;
				break;
			}
		}

		if (specialItem == null)
		{
			buyer.sendMessage("[Marchand] Cet article n'est pas disponible.");
			return;
		}

		// Vérification du stock
		if (!specialItem.isUnlimited() && (specialItem.getCount() < count))
		{
			buyer.sendMessage("[Marchand] Stock insuffisant (disponible : " + specialItem.getCount() + ").");
			return;
		}

		final long totalCost = specialItem.getPrice() * count;

		// Vérification des fonds de l'acheteur
		if (buyer.getAdena() < totalCost)
		{
			buyer.sendMessage("[Marchand] Fonds insuffisants.");
			return;
		}

		// Débit de l'acheteur
		buyer.reduceAdena(ItemProcessType.BUY, totalCost, npc, true);

		// Crédit du trésor de la guilde
		guild.addToTreasury(totalCost);
		guild.recordTransaction(totalCost);

		// Décrémente le stock si non illimité
		if (!specialItem.isUnlimited())
		{
			final int newCount = specialItem.getCount() - count;
			specialItem.setCount(newCount);

			// Mise à jour du stock en DB
			try (Connection con = DatabaseFactory.getConnection();
				PreparedStatement ps = con.prepareStatement(
					"UPDATE merchant_special_items SET count = ? WHERE id = ?"))
			{
				ps.setInt(1, newCount);
				ps.setInt(2, specialItem.getId());
				ps.executeUpdate();
			}
			catch (Exception e)
			{
				LOGGER.warning("MerchantGuildManager.onSpecialMerchantBuy (stock): " + e.getMessage());
			}
		}

		// Donne l'item à l'acheteur
		buyer.getInventory().addItem(ItemProcessType.BUY, itemId, count, buyer, npc);
	}

	// =========================================================================
	// 7. Cycle et classement (15 jours)
	// =========================================================================

	/**
	 * Lance les tâches planifiées du cycle marchand.
	 * - Toutes les heures : tick des licences + sauvegarde des trésors.
	 * - Tous les 15 jours : clôture du cycle et attribution du château.
	 */
	public void startCycleTasks()
	{
		// Annule les tâches précédentes si présentes
		if (_hourlyTask != null)
		{
			_hourlyTask.cancel(false);
		}
		if (_cycleTask != null)
		{
			_cycleTask.cancel(false);
		}

		final long oneHourMs = 60L * 60 * 1000;
		final long fifteenDaysMs = 15L * 24 * 60 * 60 * 1000;

		// Tâche horaire : tick des licences, traitement des enchères et sauvegarde des trésors
		_hourlyTask = ThreadPool.scheduleAtFixedRate(() ->
		{
			try
			{
				for (MerchantGuild guild : _guildsById.values())
				{
					guild.tickLicenseCount();
				}
				processLicenseAuctions();
				saveAllTreasuries();
			}
			catch (Exception e)
			{
				LOGGER.warning("MerchantGuildManager.hourlyTask: " + e.getMessage());
			}
		}, oneHourMs, oneHourMs);

		// Tâche de cycle : clôture tous les 15 jours
		_cycleTask = ThreadPool.scheduleAtFixedRate(() ->
		{
			try
			{
				closeCycleAndAwardCastle();
			}
			catch (Exception e)
			{
				LOGGER.warning("MerchantGuildManager.cycleTask: " + e.getMessage());
			}
		}, fifteenDaysMs, fifteenDaysMs);

		LOGGER.info("MerchantGuildManager: Tâches de cycle démarrées (toutes les heures + tous les 15 jours).");
	}

	/**
	 * Clôture le cycle en cours :
	 * - Calcule les scores et trouve le gagnant.
	 * - Assigne la propriété du château de Giran à la guilde gagnante.
	 * - Annonce le résultat à tous les joueurs en ligne.
	 * - Réinitialise les cycles de toutes les guildes.
	 * - Sauvegarde toutes les guildes en DB.
	 */
	public void closeCycleAndAwardCastle()
	{
		if (_guildsById.isEmpty())
		{
			return;
		}

		// Calcul du classement
		final List<MerchantGuild> ranked = getRanking();
		if (ranked.isEmpty())
		{
			return;
		}

		final MerchantGuild winner = ranked.get(0);

		// Tente d'assigner le château de Giran
		try
		{
			final Castle giran = CastleManager.getInstance().getCastle("giran");
			if (giran != null)
			{
				// Retrouve le clan du consul gagnant
				final Player consul = World.getInstance().getPlayer(winner.getConsulObjId());
				if ((consul != null) && (consul.getClan() != null))
				{
					giran.setOwner(consul.getClan());
					LOGGER.info("MerchantGuildManager.closeCycleAndAwardCastle: Château de Giran attribué au clan '" + consul.getClan().getName() + "' (guilde '" + winner.getName() + "').");
				}
				else
				{
					LOGGER.warning("MerchantGuildManager.closeCycleAndAwardCastle: consul de la guilde gagnante '" + winner.getName() + "' hors ligne ou sans clan — château non attribué.");
				}
			}
			else
			{
				LOGGER.warning("MerchantGuildManager.closeCycleAndAwardCastle: château 'giran' introuvable.");
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.closeCycleAndAwardCastle (château): " + e.getMessage());
		}

		// Annonce serveur
		Broadcast.toAllOnlinePlayers(new CreatureSay(null, ChatType.BATTLEFIELD, "Guildes Marchandes", "La guilde '" + winner.getName() + "' a remporté le cycle marchand avec un score de " + (long) winner.getCycleScore() + " adenas ! Elle prend le contrôle de Giran."));

		// Réinitialisation des cycles
		for (MerchantGuild guild : _guildsById.values())
		{
			guild.resetCycle();
		}

		// Sauvegarde en DB
		saveAllTreasuries();

		LOGGER.info("MerchantGuildManager: Cycle clôturé. Gagnant : " + winner.getName() + " (score=" + (long) winner.getCycleScore() + ").");
	}

	/**
	 * Retourne la liste de toutes les guildes triée par score de cycle (décroissant).
	 */
	public List<MerchantGuild> getRanking()
	{
		final List<MerchantGuild> list = new ArrayList<>(_guildsById.values());
		list.sort((a, b) -> Double.compare(b.getCycleScore(), a.getCycleScore()));
		return list;
	}

	// =========================================================================
	// 8. Sauvegarde DB
	// =========================================================================

	/**
	 * Sauvegarde les données d'une guilde en base de données.
	 * @param guild la guilde à sauvegarder
	 */
	public void saveGuild(MerchantGuild guild)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"UPDATE merchant_guilds SET consul_obj_id = ?, adena_treasury = ?, level = ?, " +
				"total_adena_processed = ?, cycle_adena_processed = ?, cycle_license_ticks = ?, cycle_tick_count = ? " +
				"WHERE id = ?"))
		{
			ps.setInt(1, guild.getConsulObjId());
			ps.setLong(2, guild.getAdenaTreasury());
			ps.setInt(3, guild.getLevel());
			ps.setLong(4, guild.getTotalAdenaProcessed());
			ps.setLong(5, guild.getCycleAdenaProcessed());
			ps.setInt(6, guild.getCycleLicenseTicks());
			ps.setInt(7, guild.getCycleTickCount());
			ps.setInt(8, guild.getId());
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.saveGuild #" + guild.getId() + ": " + e.getMessage());
		}
	}

	/**
	 * Sauvegarde le trésor de toutes les guildes en base de données.
	 * Appelée périodiquement (toutes les heures) par la tâche planifiée.
	 */
	public void saveAllTreasuries()
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"UPDATE merchant_guilds SET adena_treasury = ?, cycle_adena_processed = ?, " +
				"total_adena_processed = ?, level = ?, cycle_license_ticks = ?, cycle_tick_count = ? WHERE id = ?"))
		{
			for (MerchantGuild guild : _guildsById.values())
			{
				ps.setLong(1, guild.getAdenaTreasury());
				ps.setLong(2, guild.getCycleAdenaProcessed());
				ps.setLong(3, guild.getTotalAdenaProcessed());
				ps.setInt(4, guild.getLevel());
				ps.setInt(5, guild.getCycleLicenseTicks());
				ps.setInt(6, guild.getCycleTickCount());
				ps.setInt(7, guild.getId());
				ps.addBatch();
			}
			ps.executeBatch();
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.saveAllTreasuries: " + e.getMessage());
		}
	}

	// =========================================================================
	// Singleton
	// =========================================================================

	public static MerchantGuildManager getInstance()
	{
		return SingletonHolder.INSTANCE;
	}

	private static class SingletonHolder
	{
		protected static final MerchantGuildManager INSTANCE = new MerchantGuildManager();
	}
}
