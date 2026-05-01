/*
 * ELMOREDEN II — FakePlayerDatabaseInstaller.java
 * 
 * Crée automatiquement les tables SQL nécessaires au système LLM
 * si elles n'existent pas déjà.
 * 
 * EMPLACEMENT :
 *   gameserver/java/org/l2jmobius/gameserver/ai/fakeplayer/FakePlayerDatabaseInstaller.java
 */
package org.l2jmobius.gameserver.ai.fakeplayer;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.logging.Logger;

import org.l2jmobius.commons.database.DatabaseFactory;

/**
 * Installateur automatique des tables SQL pour le système LLM.
 * Vérifie et crée les tables nécessaires au démarrage.
 * @author Elmoreden II Staff
 */
public class FakePlayerDatabaseInstaller
{
	private static final Logger LOGGER = Logger.getLogger(FakePlayerDatabaseInstaller.class.getName());
	
	/**
	 * Installe les tables SQL si elles n'existent pas.
	 * Appelé au démarrage du GameServer.
	 */
	public static void install()
	{
		if (!FakePlayerLLMConfig.AUTO_CREATE_TABLES)
		{
			LOGGER.info("FakePlayerDatabaseInstaller: Auto-création des tables désactivée.");
			return;
		}
		
		LOGGER.info("FakePlayerDatabaseInstaller: Vérification des tables SQL...");
		
		try (Connection con = DatabaseFactory.getConnection())
		{
			// Table 1 : fake_player_relationships
			if (!tableExists(con, FakePlayerLLMConfig.TABLE_RELATIONSHIPS))
			{
				LOGGER.info("  - Création de la table " + FakePlayerLLMConfig.TABLE_RELATIONSHIPS);
				createRelationshipsTable(con);
			}
			else
			{
				LOGGER.info("  - Table " + FakePlayerLLMConfig.TABLE_RELATIONSHIPS + " existe déjà.");
			}
			
			// Table 2 : fake_player_shared_info
			if (!tableExists(con, FakePlayerLLMConfig.TABLE_SHARED_INFO))
			{
				LOGGER.info("  - Création de la table " + FakePlayerLLMConfig.TABLE_SHARED_INFO);
				createSharedInfoTable(con);
			}
			else
			{
				LOGGER.info("  - Table " + FakePlayerLLMConfig.TABLE_SHARED_INFO + " existe déjà.");
			}
			
			LOGGER.info("FakePlayerDatabaseInstaller: Vérification terminée.");
		}
		catch (Exception e)
		{
			LOGGER.severe("FakePlayerDatabaseInstaller: Erreur lors de l'installation des tables : " + e.getMessage());
			e.printStackTrace();
		}
	}
	
	/**
	 * Vérifie si une table existe dans la base de données.
	 */
	private static boolean tableExists(Connection con, String tableName) throws Exception
	{
		final String query = "SHOW TABLES LIKE ?";
		try (PreparedStatement ps = con.prepareStatement(query))
		{
			ps.setString(1, tableName);
			try (ResultSet rs = ps.executeQuery())
			{
				return rs.next();
			}
		}
	}
	
	/**
	 * Crée la table fake_player_relationships.
	 */
	private static void createRelationshipsTable(Connection con) throws Exception
	{
		final String sql = "CREATE TABLE IF NOT EXISTS `" + FakePlayerLLMConfig.TABLE_RELATIONSHIPS + "` (" +
			"`npc_object_id` INT UNSIGNED NOT NULL," +
			"`player_object_id` INT UNSIGNED NOT NULL," +
			"`relationship_level` TINYINT UNSIGNED NOT NULL DEFAULT 50," +
			"`first_meeting` TIMESTAMP DEFAULT CURRENT_TIMESTAMP," +
			"`last_interaction` TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP," +
			"`interactions_count` INT UNSIGNED NOT NULL DEFAULT 1," +
			"PRIMARY KEY (`npc_object_id`, `player_object_id`)," +
			"INDEX `idx_player` (`player_object_id`)," +
			"INDEX `idx_level` (`relationship_level`)" +
			") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci " +
			"COMMENT='Relations entre Fake Players et joueurs (système LLM)';";
		
		try (Statement stmt = con.createStatement())
		{
			stmt.execute(sql);
			LOGGER.info("    ✅ Table " + FakePlayerLLMConfig.TABLE_RELATIONSHIPS + " créée.");
		}
	}
	
	/**
	 * Crée la table fake_player_shared_info.
	 */
	private static void createSharedInfoTable(Connection con) throws Exception
	{
		final String sql = "CREATE TABLE IF NOT EXISTS `" + FakePlayerLLMConfig.TABLE_SHARED_INFO + "` (" +
			"`npc_object_id` INT UNSIGNED NOT NULL," +
			"`player_object_id` INT UNSIGNED NOT NULL," +
			"`info_id` VARCHAR(100) NOT NULL," +
			"`shared_date` TIMESTAMP DEFAULT CURRENT_TIMESTAMP," +
			"PRIMARY KEY (`npc_object_id`, `player_object_id`, `info_id`)," +
			"INDEX `idx_player_info` (`player_object_id`, `info_id`)" +
			") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci " +
			"COMMENT='Informations partagées par les Fake Players (système LLM)';";
		
		try (Statement stmt = con.createStatement())
		{
			stmt.execute(sql);
			LOGGER.info("    ✅ Table " + FakePlayerLLMConfig.TABLE_SHARED_INFO + " créée.");
		}
	}
}
