package org.l2jmobius.gameserver.managers;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.logging.Logger;

import org.l2jmobius.commons.database.DatabaseFactory;
import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.gameserver.data.SpawnTable;
import org.l2jmobius.gameserver.data.sql.ClanTable;
import org.l2jmobius.gameserver.data.xml.NpcData;
import org.l2jmobius.gameserver.model.Spawn;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.actor.instance.Guard;
import org.l2jmobius.gameserver.model.actor.templates.NpcTemplate;
import org.l2jmobius.gameserver.model.clan.Clan;
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.model.merchantguild.MerchantGuild;
import org.l2jmobius.gameserver.model.merchantguild.MerchantGuildMember;
import org.l2jmobius.gameserver.model.merchantguild.MerchantGuildRank;
import org.l2jmobius.gameserver.model.merchantguild.MerchantLicense;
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

	/** Template NPC pour les marchands spéciaux de guilde (spawnable manuellement). */
	public static final int SPECIAL_MERCHANT_TEMPLATE_ID = 90210;

	/** Coût d'achat d'un permis de marchand spécial (déduit du trésor). */
	public static final long MERCHANT_PERMIT_COST = 5_000_000L; // 5 Lingots

	// =========================================================================
	// Gold Bar (Lingot d'Or) — monnaie forte des guildes marchandes
	// =========================================================================

	/** ID de l'item Lingot d'Or. */
	public static final int GOLD_BAR_ID = 3470;

	/** Valeur d'un Lingot d'Or en Adenas. */
	public static final long GOLD_BAR_VALUE = 1_000_000L;

	/** Enchère minimale : 1 Lingot d'Or. */
	public static final long MIN_BID_LINGOTS = 1L;

	// =========================================================================
	// Paliers de taxe — appliqués sur le prix payé par l'acheteur
	// =========================================================================

	/** Taux de taxe pour chaque palier (0 = Discret 5%, 1 = Standard 20%, 2 = Gourmand 50%). */
	public static final double[] TAX_TIERS = { 0.05, 0.20, 0.50 };

	/** Labels affichés au Consul. */
	public static final String[] TAX_TIER_LABELS = { "Discret (5%)", "Standard (20%)", "Gourmand (50%)" };

	// =========================================================================
	// Boutiques disponibles à la licence : shopKey → npcId original
	// =========================================================================

	/** Map des boutiques licensiables : shopKey → npcId du vendeur original. */
	public static final Map<String, Integer> LICENSABLE_SHOPS;
	static
	{
		// LinkedHashMap : ordre d'insertion garanti (nécessaire pour l'index dans les enchères)
		final Map<String, Integer> shops = new LinkedHashMap<>();
		shops.put("Armes et epees de Giran - Mage",      30085);
		shops.put("Armes et epees de Giran - Guerrier",  30084);
		shops.put("Accessoires de Giran 1",              30082);
		shops.put("Accessoires de Giran 2",              30091);
		shops.put("Accessoires de Giran 3",              30090);
		shops.put("Epicerie de Giran",                   30081);
		shops.put("Armures de Giran - Mage",             30087);
		shops.put("Armures de Giran - Guerrier",         30088);
		shops.put("Equipement pour mage de Giran",       30094);
		shops.put("Teinture de Giran",                   30093);
		LICENSABLE_SHOPS = Collections.unmodifiableMap(shops);
	}

	/**
	 * Retourne la clé de boutique par son index (0-based) dans LICENSABLE_SHOPS.
	 * Retourne null si l'index est hors bornes.
	 */
	public static String getShopKeyByIndex(int index)
	{
		int i = 0;
		for (String key : LICENSABLE_SHOPS.keySet())
		{
			if (i == index) return key;
			i++;
		}
		return null;
	}

	/** Nombre de boutiques disponibles à la licence. */
	public static int getShopCount()
	{
		return LICENSABLE_SHOPS.size();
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

	/** Tâches planifiées du cycle. */
	private ScheduledFuture<?> _hourlyTask = null;
	private ScheduledFuture<?> _cycleTask = null;
	private long _hourlyTaskStartedAt = 0;
	private long _cycleEndAt = 0;

	// =========================================================================
	// Constructeur
	// =========================================================================

	protected MerchantGuildManager()
	{
		initDatabase();
		purgeOrphanedLicenses();
		loadAll();
		startCycleTasks();
		LOGGER.info("MerchantGuildManager: Initialisé avec " + _guildsById.size() + " guildes.");
	}

	// =========================================================================
	// 1. Initialisation DB
	// =========================================================================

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
				"  `clan_id` INT NOT NULL DEFAULT 0," +
				"  `adena_treasury` BIGINT NOT NULL DEFAULT 0," +
				"  `level` INT NOT NULL DEFAULT 1," +
				"  `total_adena_processed` BIGINT NOT NULL DEFAULT 0," +
				"  `cycle_adena_processed` BIGINT NOT NULL DEFAULT 0," +
				"  `cycle_license_ticks` INT NOT NULL DEFAULT 0," +
				"  `cycle_tick_count` INT NOT NULL DEFAULT 0," +
				"  `has_merchant_permit` TINYINT NOT NULL DEFAULT 0," +
				"  PRIMARY KEY (`id`)" +
				") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"
			);

			// Migration douce : ajoute les colonnes si elles n'existent pas encore
			try { st.executeUpdate("ALTER TABLE `merchant_guilds` ADD COLUMN `clan_id` INT NOT NULL DEFAULT 0"); } catch (Exception ignored) {}
			try { st.executeUpdate("ALTER TABLE `merchant_guilds` ADD COLUMN `has_merchant_permit` TINYINT NOT NULL DEFAULT 0"); } catch (Exception ignored) {}
			try { st.executeUpdate("ALTER TABLE `merchant_guilds` ADD COLUMN `merchant_spec` INT NOT NULL DEFAULT 0"); } catch (Exception ignored) {}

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

			st.executeUpdate(
				"CREATE TABLE IF NOT EXISTS `merchant_guild_settings` (" +
				"  `key_name` VARCHAR(64) NOT NULL," +
				"  `value_long` BIGINT NOT NULL DEFAULT 0," +
				"  PRIMARY KEY (`key_name`)" +
				") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"
			);
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.initDatabase: " + e.getMessage());
		}
	}

	/**
	 * Supprime de la DB les licences et enchères dont la shop_key
	 * n'existe plus dans LICENSABLE_SHOPS (boutiques renommées ou retirées).
	 * Appelée au démarrage, avant loadAll().
	 */
	private void purgeOrphanedLicenses()
	{
		int purged = 0;
		try (Connection con = DatabaseFactory.getConnection())
		{
			// Licences orphelines
			try (PreparedStatement ps = con.prepareStatement("SELECT id, shop_key FROM merchant_licenses"))
			{
				try (ResultSet rs = ps.executeQuery())
				{
					while (rs.next())
					{
						final String key = rs.getString("shop_key");
						if (!LICENSABLE_SHOPS.containsKey(key))
						{
							try (PreparedStatement del = con.prepareStatement("DELETE FROM merchant_licenses WHERE id = ?"))
							{
								del.setInt(1, rs.getInt("id"));
								del.executeUpdate();
								purged++;
							}
						}
					}
				}
			}
			// Enchères orphelines
			try (PreparedStatement ps = con.prepareStatement("SELECT DISTINCT shop_key FROM merchant_license_bids"))
			{
				try (ResultSet rs = ps.executeQuery())
				{
					while (rs.next())
					{
						final String key = rs.getString("shop_key");
						if (!LICENSABLE_SHOPS.containsKey(key))
						{
							try (PreparedStatement del = con.prepareStatement("DELETE FROM merchant_license_bids WHERE shop_key = ?"))
							{
								del.setString(1, key);
								del.executeUpdate();
								purged++;
							}
						}
					}
				}
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.purgeOrphanedLicenses: " + e.getMessage());
		}
		if (purged > 0)
		{
			LOGGER.info("MerchantGuildManager: " + purged + " entree(s) orpheline(s) purgee(s) (boutiques modifiees).");
		}
	}

	// =========================================================================
	// 2. Chargement depuis DB
	// =========================================================================

	public void loadAll()
	{
		_guildsById.clear();
		_playerToGuild.clear();

		// Guildes
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("SELECT * FROM merchant_guilds"))
		{
			try (ResultSet rs = ps.executeQuery())
			{
				while (rs.next())
				{
					int specVal = 0;
					try { specVal = rs.getInt("merchant_spec"); } catch (Exception ignored) {}
					final MerchantGuild guild = new MerchantGuild(
						rs.getInt("id"),
						rs.getString("name"),
						rs.getInt("consul_obj_id"),
						rs.getInt("clan_id"),
						rs.getLong("adena_treasury"),
						rs.getInt("level"),
						rs.getLong("total_adena_processed"),
						rs.getLong("cycle_adena_processed"),
						rs.getInt("cycle_license_ticks"),
						rs.getInt("cycle_tick_count"),
						rs.getInt("has_merchant_permit") == 1,
						specVal
					);
					_guildsById.put(guild.getId(), guild);
				}
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.loadAll (guildes): " + e.getMessage());
		}

		// Membres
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

		// Licences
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
							rs.getDouble("margin_rate"),
							rs.getLong("expires_at"),
							rs.getLong("adena_generated")
						);
						guild.addLicense(license);
						if (!license.isExpired())
						{
							// Applique le titre de la guilde sur le NPC d'origine
							setNpcTitle(license.getNpcId(), guild.getName());
						}
					}
				}
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.loadAll (licences): " + e.getMessage());
		}

		// Marchands spéciaux actifs
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("SELECT * FROM merchant_special_merchants WHERE active = 1"))
		{
			try (ResultSet rs = ps.executeQuery())
			{
				while (rs.next())
				{
					final int guildId = rs.getInt("guild_id");
					spawnSpecialMerchant(guildId, rs.getInt("x"), rs.getInt("y"), rs.getInt("z"), rs.getInt("heading"), false);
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
	 * Le fondateur doit être chef de son clan.
	 */
	public MerchantGuild createGuild(Player consul, String name, long cost)
	{
		// Vérification : le consul doit être chef de clan
		if ((consul.getClan() == null) || !consul.isClanLeader())
		{
			consul.sendMessage("[Guilde] Vous devez être chef de votre propre clan pour fonder une guilde marchande.");
			return null;
		}

		if (consul.getAdena() < cost)
		{
			consul.sendMessage("[Guilde] Fonds insuffisants pour créer la guilde.");
			return null;
		}

		if (getGuildByName(name) != null)
		{
			consul.sendMessage("[Guilde] Une guilde avec ce nom existe déjà.");
			return null;
		}

		if (_playerToGuild.containsKey(consul.getObjectId()))
		{
			consul.sendMessage("[Guilde] Vous êtes déjà membre d'une guilde marchande.");
			return null;
		}

		consul.reduceAdena(ItemProcessType.FEE, cost, null, true);

		// La totalité de la mise de fondation est versée dans le trésor de départ
		final long startingTreasury = cost;

		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"INSERT INTO merchant_guilds (name, consul_obj_id, clan_id, adena_treasury, level, " +
				"total_adena_processed, cycle_adena_processed, cycle_license_ticks, cycle_tick_count, has_merchant_permit) " +
				"VALUES (?, ?, ?, ?, 1, 0, 0, 0, 0, 0)",
				Statement.RETURN_GENERATED_KEYS))
		{
			ps.setString(1, name);
			ps.setInt(2, consul.getObjectId());
			ps.setInt(3, consul.getClan().getId());
			ps.setLong(4, startingTreasury);
			ps.executeUpdate();

			try (ResultSet generatedKeys = ps.getGeneratedKeys())
			{
				if (generatedKeys.next())
				{
					final int guildId = generatedKeys.getInt(1);
					final MerchantGuild guild = new MerchantGuild(guildId, name, consul.getObjectId(), consul.getClan().getId(), startingTreasury, 1, 0, 0, 0, 0, false, 0);
					_guildsById.put(guildId, guild);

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

					consul.sendMessage("[Guilde] La guilde marchande '" + name + "' a été fondée !");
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

	public void disbandGuild(int guildId)
	{
		final MerchantGuild guild = _guildsById.remove(guildId);
		if (guild == null) return;

		for (MerchantGuildMember member : guild.getMembers())
		{
			_playerToGuild.remove(member.getPlayerObjId());
		}

		// Réinitialise les titres des NPC sous licence
		for (MerchantLicense license : guild.getLicenses())
		{
			if (!license.isExpired())
			{
				clearNpcTitle(license.getNpcId());
			}
		}

		final Npc specialNpc = _specialMerchantNpcs.remove(guildId);
		if (specialNpc != null) specialNpc.deleteMe();

		try (Connection con = DatabaseFactory.getConnection())
		{
			for (String table : new String[]{"merchant_guilds", "merchant_guild_members", "merchant_guild_invitations", "merchant_licenses", "merchant_special_merchants", "merchant_license_bids"})
			{
				try (PreparedStatement ps = con.prepareStatement("DELETE FROM " + table + " WHERE " + (table.equals("merchant_guilds") ? "id" : "guild_id") + " = ?"))
				{
					ps.setInt(1, guildId);
					ps.executeUpdate();
				}
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.disbandGuild: " + e.getMessage());
		}

		LOGGER.info("MerchantGuildManager: Guilde #" + guildId + " '" + guild.getName() + "' dissoute.");
	}

	public MerchantGuild getGuildById(int id) { return _guildsById.get(id); }

	public MerchantGuild getGuildByName(String name)
	{
		for (MerchantGuild guild : _guildsById.values())
		{
			if (guild.getName().equalsIgnoreCase(name)) return guild;
		}
		return null;
	}

	public MerchantGuild getGuildByPlayer(int playerObjId)
	{
		final Integer guildId = _playerToGuild.get(playerObjId);
		return guildId != null ? _guildsById.get(guildId) : null;
	}

	public List<MerchantGuild> getAllGuilds() { return new ArrayList<>(_guildsById.values()); }

	// =========================================================================
	// 4. Gestion des membres
	// =========================================================================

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
			player.sendMessage("[Guilde] Vous êtes déjà dans une guilde marchande.");
			return false;
		}

		try (Connection con = DatabaseFactory.getConnection())
		{
			try (PreparedStatement ps = con.prepareStatement(
				"INSERT IGNORE INTO merchant_guild_members (player_obj_id, guild_id, rank_id) VALUES (?, ?, ?)"))
			{
				ps.setInt(1, player.getObjectId());
				ps.setInt(2, guild.getId());
				ps.setInt(3, MerchantGuildRank.APPRENTI.getId());
				ps.executeUpdate();
			}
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

		guild.addMember(new MerchantGuildMember(player.getObjectId(), guild.getId(), MerchantGuildRank.APPRENTI));
		_playerToGuild.put(player.getObjectId(), guild.getId());
		player.sendMessage("[Guilde] Vous avez rejoint la guilde '" + guild.getName() + "'.");
		return true;
	}

	public void kickMember(int guildId, int playerObjId)
	{
		final MerchantGuild guild = _guildsById.get(guildId);
		if (guild == null) return;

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

	public void promoteMember(int guildId, int playerObjId)
	{
		final MerchantGuild guild = _guildsById.get(guildId);
		if (guild == null) return;
		final MerchantGuildMember member = guild.getMember(playerObjId);
		if (member == null) return;

		MerchantGuildRank newRank = null;
		switch (member.getRank())
		{
			case APPRENTI: newRank = MerchantGuildRank.NEGOCIANT; break;
			case NEGOCIANT:
			{
				// Un seul Consul autorisé : vérifier qu'il n'y en a pas déjà un
				for (MerchantGuildMember m : guild.getMembers())
				{
					if (m.getRank() == MerchantGuildRank.CONSUL)
					{
						return; // Consul existant — promotion refusée
					}
				}
				newRank = MerchantGuildRank.CONSUL;
				break;
			}
			default: return;
		}
		member.setRank(newRank);
		updateMemberRankInDB(playerObjId, guildId, newRank);
	}

	public void demoteMember(int guildId, int playerObjId)
	{
		final MerchantGuild guild = _guildsById.get(guildId);
		if (guild == null) return;
		final MerchantGuildMember member = guild.getMember(playerObjId);
		if (member == null) return;

		MerchantGuildRank newRank = null;
		switch (member.getRank())
		{
			case CONSUL: newRank = MerchantGuildRank.NEGOCIANT; break;
			case NEGOCIANT: newRank = MerchantGuildRank.APPRENTI; break;
			default: return;
		}
		member.setRank(newRank);
		updateMemberRankInDB(playerObjId, guildId, newRank);
	}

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
					if (System.currentTimeMillis() <= rs.getLong("expires_at"))
					{
						return _guildsById.get(rs.getInt("guild_id"));
					}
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
	 * Retourne la licence active pour un NPC de boutique identifié par son template ID.
	 * Utilisé pour intercepter les achats sur les NPC d'origine (ex. 30003 = épicerie Giran).
	 */
	public MerchantLicense getActiveLicenseForNpcId(int npcTemplateId)
	{
		String matchedShopKey = null;
		for (Map.Entry<String, Integer> entry : LICENSABLE_SHOPS.entrySet())
		{
			if (entry.getValue() == npcTemplateId)
			{
				matchedShopKey = entry.getKey();
				break;
			}
		}
		if (matchedShopKey == null) return null;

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
	 */
	public double getMarginRateForNpc(int npcId)
	{
		for (MerchantGuild guild : _guildsById.values())
		{
			for (MerchantLicense lic : guild.getLicenses())
			{
				if ((lic.getNpcId() == npcId) && !lic.isExpired())
				{
					return lic.getMarginRate();
				}
			}
		}
		return TAX_TIERS[0];
	}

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
	 * Appelée toutes les heures.
	 */
	public void processLicenseAuctions()
	{
		for (Map.Entry<String, Integer> entry : LICENSABLE_SHOPS.entrySet())
		{
			final String shopKey = entry.getKey();
			final int npcId = entry.getValue();

			// Vérifie si une licence active existe déjà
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
				if (!needsNewLicense) break;
			}

			// Si la licence vient d'expirer, on réinitialise le titre du NPC
			if (needsNewLicense)
			{
				clearNpcTitle(npcId);
			}
			else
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

			if (winnerGuildId < 0) continue;

			final MerchantGuild winnerGuild = _guildsById.get(winnerGuildId);
			if (winnerGuild == null) continue;

			// Vérification du plafond de licences avant d'attribuer
			if (winnerGuild.getActiveLicenseCount() >= winnerGuild.getMaxLicenses())
			{
				LOGGER.info("MerchantGuildManager.processLicenseAuctions: guilde '" + winnerGuild.getName() + "' a atteint son plafond de licences (" + winnerGuild.getMaxLicenses() + ") — enchère ignorée.");
				continue;
			}

			if (!winnerGuild.withdrawFromTreasury(highestBid))
			{
				LOGGER.warning("MerchantGuildManager.processLicenseAuctions: fonds insuffisants pour " + winnerGuild.getName() + " — enchère supprimée.");
				final Player failConsul = World.getInstance().getPlayer(winnerGuild.getConsulObjId());
				if (failConsul != null)
				{
					failConsul.sendMessage("[Guilde] Enchere pour '" + shopKey + "' annulee : tresor insuffisant au moment du reglement.");
				}
				// Supprime l'enchère défaillante pour que le prochain tour essaie le suivant
				try (Connection conDel = DatabaseFactory.getConnection();
					PreparedStatement psDel = conDel.prepareStatement(
						"DELETE FROM merchant_license_bids WHERE guild_id = ? AND shop_key = ?"))
				{
					psDel.setInt(1, winnerGuildId);
					psDel.setString(2, shopKey);
					psDel.executeUpdate();
				}
				catch (Exception ignored) {}
				continue;
			}
			saveGuild(winnerGuild);

			final long expiresAt = System.currentTimeMillis() + (15L * 24 * 60 * 60 * 1000);
			final double marginRate = getMarginRateForNpc(npcId);

			int licenseId = -1;
			try (Connection con = DatabaseFactory.getConnection();
				PreparedStatement ps = con.prepareStatement(
					"INSERT INTO merchant_licenses (guild_id, npc_id, shop_key, margin_rate, expires_at, adena_generated) VALUES (?, ?, ?, ?, ?, 0)",
					Statement.RETURN_GENERATED_KEYS))
			{
				ps.setInt(1, winnerGuildId);
				ps.setInt(2, npcId);
				ps.setString(3, shopKey);
				ps.setDouble(4, marginRate);
				ps.setLong(5, expiresAt);
				ps.executeUpdate();

				try (ResultSet generatedKeys = ps.getGeneratedKeys())
				{
					if (generatedKeys.next()) licenseId = generatedKeys.getInt(1);
				}
			}
			catch (Exception e)
			{
				LOGGER.warning("MerchantGuildManager.processLicenseAuctions (insertion licence): " + e.getMessage());
				continue;
			}

			if (licenseId < 0) continue;

			final MerchantLicense newLicense = new MerchantLicense(licenseId, winnerGuildId, npcId, shopKey, marginRate, expiresAt, 0);
			winnerGuild.addLicense(newLicense);

			// Applique le titre de la guilde sur le NPC d'origine
			setNpcTitle(npcId, winnerGuild.getName());

			// Notifie les guildes perdantes
			try (Connection conNotif = DatabaseFactory.getConnection();
				PreparedStatement psNotif = conNotif.prepareStatement(
					"SELECT guild_id FROM merchant_license_bids WHERE shop_key = ? AND guild_id <> ?"))
			{
				psNotif.setString(1, shopKey);
				psNotif.setInt(2, winnerGuildId);
				try (ResultSet rsNotif = psNotif.executeQuery())
				{
					while (rsNotif.next())
					{
						final MerchantGuild loser = _guildsById.get(rsNotif.getInt("guild_id"));
						if (loser == null) continue;
						final Player loserConsul = World.getInstance().getPlayer(loser.getConsulObjId());
						if (loserConsul != null)
						{
							loserConsul.sendMessage("[Guilde] Votre enchere pour '" + shopKey + "' a ete battue par '" + winnerGuild.getName() + "'.");
						}
					}
				}
			}
			catch (Exception ignored) {}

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

			Broadcast.toAllOnlinePlayers(new CreatureSay(null, ChatType.BATTLEFIELD, "Guilde Marchande",
				"La guilde '" + winnerGuild.getName() + "' a remporté la licence pour la boutique '" + shopKey + "'."));

			final Player consul = World.getInstance().getPlayer(winnerGuild.getConsulObjId());
			if (consul != null)
			{
				consul.sendMessage("[Guilde] Félicitations ! Votre guilde contrôle désormais '" + shopKey + "'.");
			}

			LOGGER.info("MerchantGuildManager: Licence '" + shopKey + "' → '" + winnerGuild.getName() + "' (enchère: " + highestBid + ").");
		}
	}

	/**
	 * Supprime les licences expirées de la RAM et de la base de données.
	 * Appelée au début de chaque tâche horaire, avant les enchères.
	 */
	public void purgeExpiredLicenses()
	{
		final List<Integer> expiredIds = new ArrayList<>();

		for (MerchantGuild guild : _guildsById.values())
		{
			final List<MerchantLicense> expired = new ArrayList<>();
			for (MerchantLicense lic : guild.getLicenses())
			{
				if (lic.isExpired()) expired.add(lic);
			}
			for (MerchantLicense lic : expired)
			{
				expiredIds.add(lic.getId());
				guild.removeLicense(lic.getId());
				clearNpcTitle(lic.getNpcId());
			}
		}

		if (expiredIds.isEmpty()) return;

		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("DELETE FROM merchant_licenses WHERE id = ?"))
		{
			for (int id : expiredIds)
			{
				ps.setInt(1, id);
				ps.addBatch();
			}
			ps.executeBatch();
			LOGGER.info("MerchantGuildManager.purgeExpiredLicenses: " + expiredIds.size() + " licence(s) expiree(s) supprimee(s).");
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.purgeExpiredLicenses: " + e.getMessage());
		}
	}

	/**
	 * Crédite le trésor de la guilde propriétaire d'une boutique sous licence.
	 * Le montant de taxe a déjà été prélevé sur l'acheteur dans RequestBuyItem.
	 *
	 * @param license    licence active de la boutique
	 * @param taxAmount  montant exact collecté sur l'acheteur (basePrice * taxRate * count)
	 */
	public void onLicensedNpcBuy(MerchantLicense license, long taxAmount)
	{
		if (license.isExpired() || (taxAmount <= 0)) return;

		final MerchantGuild ownerGuild = _guildsById.get(license.getGuildId());
		if (ownerGuild == null) return;

		final int levelBefore = ownerGuild.getLevel();
		ownerGuild.addToTreasury(taxAmount);
		ownerGuild.recordTransaction(taxAmount);
		license.addAdenaGenerated(taxAmount);

		// Sauvegarde immédiate à chaque transaction : garantit que total_adena_processed
		// n'est jamais perdu entre deux ticks horaires en cas de restart.
		saveGuild(ownerGuild);

		// Notifie le consul si le niveau vient de monter
		if (ownerGuild.getLevel() > levelBefore)
		{
			final Player consul = World.getInstance().getPlayer(ownerGuild.getConsulObjId());
			if (consul != null)
			{
				consul.sendMessage("[Guildes Marchandes] Votre guilde est passee au niveau " + ownerGuild.getLevel() + " !");
			}
		}
	}

	// =========================================================================
	// Lingots d'Or : dépôt, retrait, palier de taxe
	// =========================================================================

	/**
	 * Dépose des Lingots d'Or depuis l'inventaire du joueur dans le trésor de sa guilde.
	 * Accessible à tous les membres.
	 */
	public boolean depositGoldBars(int guildId, Player player, int count)
	{
		if (count <= 0) return false;
		final MerchantGuild guild = _guildsById.get(guildId);
		if (guild == null) return false;

		if (player.getInventory().getInventoryItemCount(GOLD_BAR_ID, -1) < count)
		{
			player.sendMessage("[Guilde] Vous n'avez pas assez de Lingots d'Or (besoin : " + count + ").");
			return false;
		}

		if (!player.destroyItemByItemId(ItemProcessType.FEE, GOLD_BAR_ID, count, player, true))
		{
			return false;
		}

		final long adenaAmount = (long) count * GOLD_BAR_VALUE;
		guild.addToTreasury(adenaAmount);
		saveGuild(guild);
		return true;
	}

	/**
	 * Retire des Lingots d'Or du trésor de guilde vers l'inventaire du joueur.
	 * Réservé au Consul (vérifié dans l'IA).
	 */
	public boolean withdrawGoldBars(int guildId, Player player, int count)
	{
		if (count <= 0) return false;
		final MerchantGuild guild = _guildsById.get(guildId);
		if (guild == null) return false;

		final long adenaAmount = (long) count * GOLD_BAR_VALUE;
		if (!guild.withdrawFromTreasury(adenaAmount))
		{
			player.sendMessage("[Guilde] Tresor insuffisant (besoin : " + count + " Lingot(s) = " + formatAdena(adenaAmount) + " A).");
			return false;
		}

		player.getInventory().addItem(ItemProcessType.REWARD, GOLD_BAR_ID, count, player, null);
		saveGuild(guild);
		return true;
	}

	/**
	 * Change le palier de taxe d'une licence active.
	 * La modification est immédiate en RAM et persistée en DB.
	 *
	 * @param guildId    identifiant de la guilde
	 * @param licenseId  identifiant de la licence
	 * @param tierIndex  0 = Discret (5%), 1 = Standard (20%), 2 = Gourmand (50%)
	 */
	public boolean setLicenseTaxTier(int guildId, int licenseId, int tierIndex)
	{
		if ((tierIndex < 0) || (tierIndex >= TAX_TIERS.length)) return false;
		final MerchantGuild guild = _guildsById.get(guildId);
		if (guild == null) return false;

		for (MerchantLicense lic : guild.getLicenses())
		{
			if ((lic.getId() == licenseId) && !lic.isExpired())
			{
				lic.setMarginRate(TAX_TIERS[tierIndex]);
				try (Connection con = DatabaseFactory.getConnection();
					PreparedStatement ps = con.prepareStatement(
						"UPDATE merchant_licenses SET margin_rate = ? WHERE id = ?"))
				{
					ps.setDouble(1, TAX_TIERS[tierIndex]);
					ps.setInt(2, licenseId);
					ps.executeUpdate();
				}
				catch (Exception e)
				{
					LOGGER.warning("MerchantGuildManager.setLicenseTaxTier: " + e.getMessage());
				}
				return true;
			}
		}
		return false;
	}

	private static String formatAdena(long amount)
	{
		return java.text.NumberFormat.getInstance(java.util.Locale.FRENCH).format(amount);
	}

	/**
	 * Applique le titre d'une guilde sur le NPC vendeur original (via SpawnTable).
	 */
	private void setNpcTitle(int npcTemplateId, String title)
	{
		final Set<Spawn> spawns = SpawnTable.getInstance().getSpawns(npcTemplateId);
		if (spawns == null) return;
		for (Spawn spawn : spawns)
		{
			final Npc npc = spawn.getLastSpawn();
			if (npc != null)
			{
				npc.setTitle(title);
				npc.broadcastInfo();
			}
		}
	}

	/**
	 * Efface le titre du NPC vendeur original.
	 */
	private void clearNpcTitle(int npcTemplateId)
	{
		setNpcTitle(npcTemplateId, "");
	}

	// =========================================================================
	// 6. Marchand spécial
	// =========================================================================

	/**
	 * Achète un permis de marchand spécial pour la guilde (1M déduit du trésor).
	 */
	public boolean buyMerchantPermit(int guildId)
	{
		final MerchantGuild guild = _guildsById.get(guildId);
		if (guild == null) return false;

		if (!guild.canSpawnSpecialMerchant())
		{
			return false;
		}

		if (guild.hasPermit())
		{
			return false; // déjà un permis actif
		}

		if (!guild.withdrawFromTreasury(MERCHANT_PERMIT_COST))
		{
			return false; // trésor insuffisant
		}

		guild.setHasPermit(true);
		saveGuild(guild);
		return true;
	}

	/**
	 * Spawne le marchand spécial via la voiced command (.marchand).
	 * Ne déduit rien — le permis a déjà été acheté.
	 */
	public boolean spawnSpecialMerchantFromCommand(int guildId, Player player)
	{
		final MerchantGuild guild = _guildsById.get(guildId);
		if (guild == null) return false;

		if (!guild.hasPermit())
		{
			player.sendMessage("[Guilde] Aucun permis actif. Rachetez-en un auprès du Greffier du Conseil.");
			return false;
		}

		spawnSpecialMerchant(guildId, player.getX(), player.getY(), player.getZ(), player.getHeading(), true);
		return true;
	}

	/**
	 * Spawne physiquement le marchand spécial.
	 * @param saveToDb true lors d'un nouveau spawn, false lors du rechargement au démarrage
	 */
	public void spawnSpecialMerchant(int guildId, int x, int y, int z, int heading, boolean saveToDb)
	{
		final MerchantGuild guild = _guildsById.get(guildId);
		if (guild == null) return;

		// Dépawne l'ancien si présent
		final Npc oldNpc = _specialMerchantNpcs.remove(guildId);
		if (oldNpc != null) oldNpc.deleteMe();

		try
		{
			final NpcTemplate template = NpcData.getInstance().getTemplate(SPECIAL_MERCHANT_TEMPLATE_ID);
			if (template == null)
			{
				LOGGER.warning("MerchantGuildManager.spawnSpecialMerchant: template " + SPECIAL_MERCHANT_TEMPLATE_ID + " introuvable !");
				return;
			}

			final Guard npc = new Guard(template);
			npc.setSpawn(null);
			npc.setTitle(guild.getName());
			npc.setHeading(heading);
			npc.setScriptValue(guildId);
			npc.spawnMe(x, y, z);
			npc.broadcastInfo();
			_specialMerchantNpcs.put(guildId, npc);
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.spawnSpecialMerchant: " + e.getMessage());
			return;
		}

		if (saveToDb)
		{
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
	}

	/**
	 * Retire le marchand spécial du monde (despawn volontaire par le consul).
	 * Le permis est conservé.
	 */
	public void despawnSpecialMerchant(int guildId)
	{
		final Npc npc = _specialMerchantNpcs.remove(guildId);
		if (npc != null) npc.deleteMe();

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
	 * Appelée par SpecialMerchantAI.onKill — consomme le permis.
	 */
	public void onSpecialMerchantKilled(Npc npc)
	{
		final int guildId = npc.getScriptValue();
		_specialMerchantNpcs.remove(guildId);

		final MerchantGuild guild = _guildsById.get(guildId);
		if (guild != null)
		{
			guild.setHasPermit(false);
			saveGuild(guild);

			// Notifie le consul en ligne
			final Player consul = World.getInstance().getPlayer(guild.getConsulObjId());
			if (consul != null)
			{
				consul.sendMessage("[Guilde] Votre Marchand Spécial a été tué ! Rachetez un permis auprès du Greffier du Conseil pour en déployer un nouveau.");
			}
		}

		// Marque inactif en DB
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"UPDATE merchant_special_merchants SET active = 0 WHERE guild_id = ?"))
		{
			ps.setInt(1, guildId);
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.onSpecialMerchantKilled: " + e.getMessage());
		}

		LOGGER.info("MerchantGuildManager: Marchand spécial de la guilde #" + guildId + " tué.");
	}

	/**
	 * Appelée depuis RequestBuyItem : crédite 100% du montant total au trésor de la guilde.
	 */
	public void onSpecialMerchantBuy(Npc npc, Player buyer, long subTotal)
	{
		final int guildId = npc.getScriptValue();
		final MerchantGuild guild = _guildsById.get(guildId);
		if (guild == null) return;

		final int levelBefore = guild.getLevel();
		guild.addToTreasury(subTotal);
		guild.recordTransaction(subTotal);

		// Sauvegarde immédiate à chaque vente : garantit que total_adena_processed
		// n'est jamais perdu entre deux ticks horaires en cas de restart.
		saveGuild(guild);

		// Notifie le consul si le niveau vient de monter
		if (guild.getLevel() > levelBefore)
		{
			final Player consul = World.getInstance().getPlayer(guild.getConsulObjId());
			if (consul != null)
			{
				consul.sendMessage("[Guildes Marchandes] Votre guilde est passee au niveau " + guild.getLevel() + " !");
			}
		}
	}

	/**
	 * Retourne le NPC marchand spécial actif pour une guilde, ou null.
	 */
	public Npc getSpecialMerchantNpc(int guildId)
	{
		return _specialMerchantNpcs.get(guildId);
	}

	// =========================================================================
	// 7. Cycle et classement (15 jours)
	// =========================================================================

	private long loadSetting(String key)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("SELECT value_long FROM merchant_guild_settings WHERE key_name = ?"))
		{
			ps.setString(1, key);
			try (ResultSet rs = ps.executeQuery())
			{
				if (rs.next()) return rs.getLong(1);
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.loadSetting(" + key + "): " + e.getMessage());
		}
		return 0;
	}

	private void saveSetting(String key, long value)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"INSERT INTO merchant_guild_settings (key_name, value_long) VALUES (?, ?) " +
				"ON DUPLICATE KEY UPDATE value_long = VALUES(value_long)"))
		{
			ps.setString(1, key);
			ps.setLong(2, value);
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.saveSetting(" + key + "): " + e.getMessage());
		}
	}

	public void startCycleTasks()
	{
		if (_hourlyTask != null) _hourlyTask.cancel(false);
		if (_cycleTask != null) _cycleTask.cancel(false);

		final long now = System.currentTimeMillis();
		final long oneHourMs = 60L * 60 * 1000;
		final long fifteenDaysMs = 15L * 24 * 60 * 60 * 1000;

		// --- Tache horaire ---
		final long lastHourlyTick = loadSetting("last_hourly_tick");
		final long timeSinceLastTick = now - lastHourlyTick;
		final long hourlyInitialDelay = (lastHourlyTick == 0 || timeSinceLastTick >= oneHourMs)
			? 0L
			: oneHourMs - timeSinceLastTick;

		_hourlyTaskStartedAt = now - (oneHourMs - hourlyInitialDelay);

		_hourlyTask = ThreadPool.scheduleAtFixedRate(() ->
		{
			try
			{
				_hourlyTaskStartedAt = System.currentTimeMillis();
				saveSetting("last_hourly_tick", _hourlyTaskStartedAt);
				purgeExpiredLicenses();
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
		}, hourlyInitialDelay, oneHourMs);

		// --- Tache de cycle (15 jours) ---
		_cycleEndAt = loadSetting("cycle_end_at");

		if (_cycleEndAt == 0)
		{
			// Premier demarrage : initialise le cycle
			_cycleEndAt = now + fifteenDaysMs;
			saveSetting("cycle_end_at", _cycleEndAt);
		}

		final long cycleDelay = Math.max(0, _cycleEndAt - now);

		if (cycleDelay == 0 && !_guildsById.isEmpty())
		{
			// Cycle expire pendant un arret serveur : cloture immediate
			ThreadPool.schedule(() ->
			{
				try
				{
					closeCycleAndAwardCastle();
				}
				catch (Exception e)
				{
					LOGGER.warning("MerchantGuildManager.cycleTask (catch-up): " + e.getMessage());
				}
			}, 5000); // 5s de delai pour laisser le monde se charger
		}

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
		}, Math.max(cycleDelay, fifteenDaysMs), fifteenDaysMs);

		// Restauration differee des titres NPC
		ThreadPool.schedule(() ->
		{
			for (MerchantGuild guild : _guildsById.values())
			{
				for (MerchantLicense license : guild.getLicenses())
				{
					if (!license.isExpired())
					{
						setNpcTitle(license.getNpcId(), guild.getName());
					}
				}
			}
		}, 60_000);

		LOGGER.info("MerchantGuildManager: Taches de cycle demarrees. Prochain tick: " +
			(hourlyInitialDelay / 1000) + "s. Fin de cycle dans: " + (cycleDelay / 1000 / 3600) + "h.");
	}

	public void closeCycleAndAwardCastle()
	{
		if (_guildsById.isEmpty()) return;

		final List<MerchantGuild> ranked = getRanking();
		if (ranked.isEmpty()) return;

		final MerchantGuild winner = ranked.get(0);

		// Attribution du château de Giran via ClanTable (ne nécessite pas que le consul soit en ligne)
		try
		{
			final Castle giran = CastleManager.getInstance().getCastle("giran");
			if (giran != null)
			{
				final Clan winnerClan = ClanTable.getInstance().getClan(winner.getClanId());
				if (winnerClan != null)
				{
					giran.setOwner(winnerClan);
					LOGGER.info("MerchantGuildManager: Château de Giran attribué au clan '" + winnerClan.getName() + "' (guilde '" + winner.getName() + "').");
				}
				else
				{
					LOGGER.warning("MerchantGuildManager: clan #" + winner.getClanId() + " introuvable pour la guilde '" + winner.getName() + "'.");
				}
			}
			else
			{
				LOGGER.warning("MerchantGuildManager: château 'giran' introuvable.");
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.closeCycleAndAwardCastle: " + e.getMessage());
		}

		Broadcast.toAllOnlinePlayers(new CreatureSay(null, ChatType.BATTLEFIELD, "Guildes Marchandes",
			"La guilde '" + winner.getName() + "' a dominé ce cycle et prend le contrôle du château de Giran !"));

		for (MerchantGuild guild : _guildsById.values())
		{
			guild.resetCycle();
		}
		saveAllTreasuries();

		_cycleEndAt = System.currentTimeMillis() + (15L * 24 * 60 * 60 * 1000);
		saveSetting("cycle_end_at", _cycleEndAt);

		LOGGER.info("MerchantGuildManager: Cycle clôturé. Gagnant : " + winner.getName() + " (score=" + (long) winner.getCycleScore() + ").");
	}

	public List<MerchantGuild> getRanking()
	{
		final List<MerchantGuild> list = new ArrayList<>(_guildsById.values());
		list.sort((a, b) -> Double.compare(b.getCycleScore(), a.getCycleScore()));
		return list;
	}

	// =========================================================================
	// 8. Sauvegarde DB
	// =========================================================================

	public void saveGuild(MerchantGuild guild)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"UPDATE merchant_guilds SET consul_obj_id = ?, clan_id = ?, adena_treasury = ?, level = ?, " +
				"total_adena_processed = ?, cycle_adena_processed = ?, cycle_license_ticks = ?, cycle_tick_count = ?, " +
				"has_merchant_permit = ?, merchant_spec = ? WHERE id = ?"))
		{
			ps.setInt(1, guild.getConsulObjId());
			ps.setInt(2, guild.getClanId());
			ps.setLong(3, guild.getAdenaTreasury());
			ps.setInt(4, guild.getLevel());
			ps.setLong(5, guild.getTotalAdenaProcessed());
			ps.setLong(6, guild.getCycleAdenaProcessed());
			ps.setInt(7, guild.getCycleLicenseTicks());
			ps.setInt(8, guild.getCycleTickCount());
			ps.setInt(9, guild.hasPermit() ? 1 : 0);
			ps.setInt(10, guild.getMerchantSpec());
			ps.setInt(11, guild.getId());
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.saveGuild #" + guild.getId() + ": " + e.getMessage());
		}
	}

	public void saveAllTreasuries()
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"UPDATE merchant_guilds SET adena_treasury = ?, cycle_adena_processed = ?, total_adena_processed = ?, " +
				"level = ?, cycle_license_ticks = ?, cycle_tick_count = ?, has_merchant_permit = ? WHERE id = ?"))
		{
			for (MerchantGuild guild : _guildsById.values())
			{
				ps.setLong(1, guild.getAdenaTreasury());
				ps.setLong(2, guild.getCycleAdenaProcessed());
				ps.setLong(3, guild.getTotalAdenaProcessed());
				ps.setInt(4, guild.getLevel());
				ps.setInt(5, guild.getCycleLicenseTicks());
				ps.setInt(6, guild.getCycleTickCount());
				ps.setInt(7, guild.hasPermit() ? 1 : 0);
				ps.setInt(8, guild.getId());
				ps.addBatch();
			}
			ps.executeBatch();
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.saveAllTreasuries: " + e.getMessage());
		}
	}

	/** Retourne l'enchère la plus haute actuellement en DB pour une boutique donnée. */
	public long getHighestBidForShop(String shopKey)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"SELECT COALESCE(MAX(bid_amount), 0) FROM merchant_license_bids WHERE shop_key = ?"))
		{
			ps.setString(1, shopKey);
			try (ResultSet rs = ps.executeQuery())
			{
				if (rs.next()) return rs.getLong(1);
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.getHighestBidForShop: " + e.getMessage());
		}
		return 0;
	}

	/** Retourne la somme de tous les bids en attente d'une guilde. */
	public long getTotalPendingBids(int guildId)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"SELECT COALESCE(SUM(bid_amount), 0) FROM merchant_license_bids WHERE guild_id = ?"))
		{
			ps.setInt(1, guildId);
			try (ResultSet rs = ps.executeQuery())
			{
				if (rs.next()) return rs.getLong(1);
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.getTotalPendingBids: " + e.getMessage());
		}
		return 0;
	}

	/** Retourne le montant du bid actuel d'une guilde pour une boutique spécifique. */
	public long getGuildBidForShop(int guildId, String shopKey)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"SELECT bid_amount FROM merchant_license_bids WHERE guild_id = ? AND shop_key = ?"))
		{
			ps.setInt(1, guildId);
			ps.setString(2, shopKey);
			try (ResultSet rs = ps.executeQuery())
			{
				if (rs.next()) return rs.getLong(1);
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("MerchantGuildManager.getGuildBidForShop: " + e.getMessage());
		}
		return 0;
	}

	/** Retourne le nombre de secondes avant le prochain tick horaire d'enchères. */
	public long getSecondsUntilNextTick()
	{
		if (_hourlyTaskStartedAt == 0) return 3600;
		final long elapsed = System.currentTimeMillis() - _hourlyTaskStartedAt;
		final long oneHourMs = 60L * 60 * 1000;
		final long remaining = oneHourMs - (elapsed % oneHourMs);
		return remaining / 1000;
	}

	/** Retourne le timestamp de fin du cycle courant (ms). */
	public long getCycleEndAt()
	{
		return _cycleEndAt;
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
