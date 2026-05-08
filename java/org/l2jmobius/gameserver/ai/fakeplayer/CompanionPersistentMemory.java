package org.l2jmobius.gameserver.ai.fakeplayer;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.l2jmobius.commons.database.DatabaseFactory;

/**
 * Persistance en base de données de l'historique de conversation des compagnons.
 * Permet au compagnon de se souvenir des échanges passés après un redémarrage serveur.
 * Clé de stockage : (owner_obj_id, interlocutor_id) — stable entre redémarrages
 * contrairement au npcObjectId qui change à chaque spawn.
 * @author Elmoreden II Staff
 */
public class CompanionPersistentMemory
{
	private static final Logger LOGGER = Logger.getLogger(CompanionPersistentMemory.class.getName());

	private static final String TABLE = "companion_memory";

	private static final String SQL_CREATE =
		"CREATE TABLE IF NOT EXISTS `" + TABLE + "` (" +
		"`id` INT AUTO_INCREMENT NOT NULL," +
		"`owner_obj_id` INT NOT NULL," +
		"`interlocutor_id` INT NOT NULL," +
		"`speaker` VARCHAR(64) NOT NULL," +
		"`message` VARCHAR(512) NOT NULL," +
		"`created_at` TIMESTAMP DEFAULT CURRENT_TIMESTAMP," +
		"PRIMARY KEY (`id`)," +
		"INDEX `idx_pair` (`owner_obj_id`, `interlocutor_id`)" +
		") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4";

	private static final String SQL_LOAD =
		"SELECT speaker, message FROM " + TABLE +
		" WHERE owner_obj_id = ? AND interlocutor_id = ? ORDER BY created_at ASC";

	private static final String SQL_INSERT =
		"INSERT INTO " + TABLE + " (owner_obj_id, interlocutor_id, speaker, message) VALUES (?,?,?,?)";

	// Supprime les plus anciens messages pour ne garder que les N derniers.
	// La sous-requête imbriquée contourne la limite MySQL qui interdit de référencer
	// la table source directement dans un DELETE...NOT IN.
	private static final String SQL_TRIM =
		"DELETE FROM " + TABLE + " WHERE owner_obj_id = ? AND interlocutor_id = ? " +
		"AND id NOT IN (SELECT id FROM (" +
		"SELECT id FROM " + TABLE + " WHERE owner_obj_id = ? AND interlocutor_id = ? " +
		"ORDER BY created_at DESC LIMIT ?) AS keep_rows)";

	private static final String SQL_DELETE_OWNER =
		"DELETE FROM " + TABLE + " WHERE owner_obj_id = ?";

	/**
	 * Paires (npcObjectId_interlocutorId) déjà chargées depuis la DB pour cette session.
	 * Évite de requêter la DB à chaque message après le premier chargement.
	 */
	private final Set<String> _loadedPairs = ConcurrentHashMap.newKeySet();

	protected CompanionPersistentMemory()
	{
		ensureTableExists();
	}

	private void ensureTableExists()
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(SQL_CREATE))
		{
			ps.executeUpdate();
			LOGGER.fine("CompanionPersistentMemory: Table " + TABLE + " prête.");
		}
		catch (SQLException e)
		{
			LOGGER.log(Level.WARNING, "CompanionPersistentMemory: Impossible de créer la table", e);
		}
	}

	// =========================================================================
	// API publique
	// =========================================================================

	/**
	 * Retourne true si l'historique de cette paire a déjà été chargé depuis la DB pour cette session.
	 */
	public boolean isLoaded(int npcObjectId, int interlocutorId)
	{
		return _loadedPairs.contains(npcObjectId + "_" + interlocutorId);
	}

	/**
	 * Charge l'historique depuis la DB et l'injecte dans FakePlayerMemory.
	 * Appelé la première fois qu'un joueur parle à ce compagnon après un restart.
	 * @param npcObjectId objectId courant du NPC compagnon
	 * @param ownerObjId  playerObjId du propriétaire (clé stable en DB)
	 * @param interlocutorId playerObjId de l'interlocuteur
	 */
	public void loadIntoMemory(int npcObjectId, int ownerObjId, int interlocutorId)
	{
		// Marquer immédiatement pour éviter un double-chargement si deux messages arrivent en rafale
		_loadedPairs.add(npcObjectId + "_" + interlocutorId);

		final List<String[]> rows = new ArrayList<>();

		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(SQL_LOAD))
		{
			ps.setInt(1, ownerObjId);
			ps.setInt(2, interlocutorId);
			try (ResultSet rs = ps.executeQuery())
			{
				while (rs.next())
				{
					rows.add(new String[]
					{
						rs.getString("speaker"),
						rs.getString("message")
					});
				}
			}
		}
		catch (SQLException e)
		{
			LOGGER.log(Level.WARNING, "CompanionPersistentMemory: Erreur lors du chargement", e);
			return;
		}

		for (String[] row : rows)
		{
			FakePlayerMemory.getInstance().addMessage(npcObjectId, interlocutorId, row[0], row[1]);
		}

		if (!rows.isEmpty())
		{
			LOGGER.fine("CompanionPersistentMemory: " + rows.size() + " messages rechargés (owner=" + ownerObjId + ", interlocutor=" + interlocutorId + ")");
		}
	}

	/**
	 * Persiste un message en BDD de manière asynchrone, puis élague pour ne conserver
	 * que les MEMORY_MAX_MESSAGES derniers messages de cette paire.
	 */
	public void saveMessageAsync(int ownerObjId, int interlocutorId, String speaker, String text)
	{
		final int maxMessages = FakePlayerLLMConfig.MEMORY_MAX_MESSAGES;
		final String truncatedText = text.length() > 500 ? text.substring(0, 497) + "..." : text;

		org.l2jmobius.commons.threads.ThreadPool.execute(() ->
		{
			try (Connection con = DatabaseFactory.getConnection())
			{
				try (PreparedStatement ps = con.prepareStatement(SQL_INSERT))
				{
					ps.setInt(1, ownerObjId);
					ps.setInt(2, interlocutorId);
					ps.setString(3, speaker);
					ps.setString(4, truncatedText);
					ps.executeUpdate();
				}

				try (PreparedStatement ps = con.prepareStatement(SQL_TRIM))
				{
					ps.setInt(1, ownerObjId);
					ps.setInt(2, interlocutorId);
					ps.setInt(3, ownerObjId);
					ps.setInt(4, interlocutorId);
					ps.setInt(5, maxMessages);
					ps.executeUpdate();
				}
			}
			catch (SQLException e)
			{
				LOGGER.log(Level.WARNING, "CompanionPersistentMemory: Erreur lors de la sauvegarde", e);
			}
		});
	}

	/**
	 * Supprime toutes les conversations d'un compagnon (mort permanente).
	 * @param ownerObjId playerObjId du propriétaire
	 */
	public void clearOwnerHistory(int ownerObjId)
	{
		// Nettoyer aussi le Set des paires chargées (les clés contiennent le npcObjectId,
		// pas le ownerObjId — on ne peut pas filtrer précisément, mais la prochaine session
		// aura un nouveau npcObjectId de toute façon, donc pas de fuite)
		org.l2jmobius.commons.threads.ThreadPool.execute(() ->
		{
			try (Connection con = DatabaseFactory.getConnection();
				PreparedStatement ps = con.prepareStatement(SQL_DELETE_OWNER))
			{
				ps.setInt(1, ownerObjId);
				final int deleted = ps.executeUpdate();
				if (deleted > 0)
				{
					LOGGER.fine("CompanionPersistentMemory: " + deleted + " messages supprimés (owner=" + ownerObjId + ")");
				}
			}
			catch (SQLException e)
			{
				LOGGER.log(Level.WARNING, "CompanionPersistentMemory: Erreur lors de la suppression", e);
			}
		});
	}

	// =========================================================================
	// Singleton
	// =========================================================================

	public static CompanionPersistentMemory getInstance()
	{
		return SingletonHolder.INSTANCE;
	}

	private static class SingletonHolder
	{
		protected static final CompanionPersistentMemory INSTANCE = new CompanionPersistentMemory();
	}
}
