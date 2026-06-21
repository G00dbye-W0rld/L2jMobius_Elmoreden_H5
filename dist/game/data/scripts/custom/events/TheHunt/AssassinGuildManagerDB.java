package custom.events.TheHunt;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.logging.Logger;

import org.l2jmobius.commons.database.DatabaseFactory;

/**
 * Gestionnaire de base de donnees pour la Guilde des Assassins.
 * Gere l'adhesion et les statistiques de chasse.
 * @author Harda
 */
public class AssassinGuildManagerDB
{
	private static final Logger LOGGER = Logger.getLogger(AssassinGuildManagerDB.class.getName());

	private static final String CREATE_TABLE =
		"CREATE TABLE IF NOT EXISTS rp_job (" +
		"  player_id INT NOT NULL," +
		"  job VARCHAR(50) NOT NULL," +
		"  hunt_kills INT NOT NULL DEFAULT 0," +
		"  hunt_survivals INT NOT NULL DEFAULT 0," +
		"  hunts_participated INT NOT NULL DEFAULT 0," +
		"  PRIMARY KEY (player_id, job)" +
		") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4";

	private static final String SELECT_IS_ASSASSIN = "SELECT COUNT(*) FROM rp_job WHERE player_id = ? AND job = 'assassin'";
	private static final String INSERT_ASSASSIN = "INSERT INTO rp_job (player_id, job) VALUES (?, 'assassin')";
	private static final String DELETE_ASSASSIN = "DELETE FROM rp_job WHERE player_id = ? AND job = 'assassin'";
	private static final String COUNT_ASSASSINS = "SELECT COUNT(*) FROM rp_job WHERE job = 'assassin'";
	private static final String SELECT_STATS = "SELECT hunt_kills, hunt_survivals, hunts_participated FROM rp_job WHERE player_id = ? AND job = 'assassin'";
	private static final String UPDATE_KILL = "UPDATE rp_job SET hunt_kills = hunt_kills + 1, hunts_participated = hunts_participated + 1 WHERE player_id = ? AND job = 'assassin'";
	private static final String UPDATE_SURVIVAL = "UPDATE rp_job SET hunt_survivals = hunt_survivals + 1 WHERE player_id = ? AND job = 'assassin'";

	static
	{
		createTableIfNotExists();
	}

	private static void createTableIfNotExists()
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(CREATE_TABLE))
		{
			ps.execute();

			// Migration : ajouter les colonnes stats si elles n'existent pas
			try (PreparedStatement m = con.prepareStatement("ALTER TABLE rp_job ADD COLUMN hunt_kills INT NOT NULL DEFAULT 0")) { m.execute(); } catch (Exception ignored) {}
			try (PreparedStatement m = con.prepareStatement("ALTER TABLE rp_job ADD COLUMN hunt_survivals INT NOT NULL DEFAULT 0")) { m.execute(); } catch (Exception ignored) {}
			try (PreparedStatement m = con.prepareStatement("ALTER TABLE rp_job ADD COLUMN hunts_participated INT NOT NULL DEFAULT 0")) { m.execute(); } catch (Exception ignored) {}

			LOGGER.info("AssassinGuildManagerDB: Table rp_job initialisee.");
		}
		catch (SQLException e)
		{
			LOGGER.severe("AssassinGuildManagerDB: Erreur creation table: " + e.getMessage());
		}
	}

	public static boolean isPlayerAssassin(int playerId)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(SELECT_IS_ASSASSIN))
		{
			ps.setInt(1, playerId);
			try (ResultSet rs = ps.executeQuery())
			{
				if (rs.next()) return rs.getInt(1) > 0;
			}
		}
		catch (SQLException e)
		{
			LOGGER.warning("AssassinGuildManagerDB: Erreur check assassin " + playerId + ": " + e.getMessage());
		}
		return false;
	}

	public static boolean addPlayerToGuild(int playerId)
	{
		if (isPlayerAssassin(playerId)) return false;

		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(INSERT_ASSASSIN))
		{
			ps.setInt(1, playerId);
			return ps.executeUpdate() > 0;
		}
		catch (SQLException e)
		{
			LOGGER.severe("AssassinGuildManagerDB: Erreur ajout assassin " + playerId + ": " + e.getMessage());
			return false;
		}
	}

	public static boolean removePlayerFromGuild(int playerId)
	{
		if (!isPlayerAssassin(playerId)) return false;

		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(DELETE_ASSASSIN))
		{
			ps.setInt(1, playerId);
			return ps.executeUpdate() > 0;
		}
		catch (SQLException e)
		{
			LOGGER.severe("AssassinGuildManagerDB: Erreur retrait assassin " + playerId + ": " + e.getMessage());
			return false;
		}
	}

	public static int getTotalAssassinsCount()
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(COUNT_ASSASSINS))
		{
			try (ResultSet rs = ps.executeQuery())
			{
				if (rs.next()) return rs.getInt(1);
			}
		}
		catch (SQLException e)
		{
			LOGGER.warning("AssassinGuildManagerDB: Erreur comptage: " + e.getMessage());
		}
		return 0;
	}

	public static int[] getPlayerStats(int playerId)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(SELECT_STATS))
		{
			ps.setInt(1, playerId);
			try (ResultSet rs = ps.executeQuery())
			{
				if (rs.next())
				{
					return new int[] { rs.getInt("hunt_kills"), rs.getInt("hunt_survivals"), rs.getInt("hunts_participated") };
				}
			}
		}
		catch (SQLException e)
		{
			LOGGER.warning("AssassinGuildManagerDB: Erreur stats " + playerId + ": " + e.getMessage());
		}
		return new int[] {0, 0, 0};
	}

	public static void recordHuntKill(int playerId)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(UPDATE_KILL))
		{
			ps.setInt(1, playerId);
			ps.executeUpdate();
		}
		catch (SQLException e)
		{
			LOGGER.warning("AssassinGuildManagerDB: Erreur record kill " + playerId + ": " + e.getMessage());
		}
	}

	public static void recordHuntSurvival(int playerId)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(UPDATE_SURVIVAL))
		{
			ps.setInt(1, playerId);
			ps.executeUpdate();
		}
		catch (SQLException e)
		{
			LOGGER.warning("AssassinGuildManagerDB: Erreur record survival " + playerId + ": " + e.getMessage());
		}
	}
}
