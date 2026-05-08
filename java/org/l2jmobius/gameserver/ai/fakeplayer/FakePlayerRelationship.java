/*
 * ELMOREDEN II — FakePlayerRelationship.java
 * 
 * Gère les niveaux de relation entre Fake Players et joueurs (0-100).
 * Persistance en base de données MySQL.
 * 
 * EMPLACEMENT :
 *   gameserver/java/org/l2jmobius/gameserver/ai/fakeplayer/FakePlayerRelationship.java
 * 
 * TABLE SQL REQUISE :
 *   fake_player_relationships (voir script SQL fourni)
 * 
 * UTILISATION :
 *   int level = FakePlayerRelationship.getInstance().getRelationshipLevel(npcObjectId, playerObjectId);
 *   FakePlayerRelationship.getInstance().increaseRelationship(npcObjectId, playerObjectId, amount);
 */
package org.l2jmobius.gameserver.ai.fakeplayer;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.l2jmobius.commons.database.DatabaseFactory;

/**
 * Gestionnaire singleton des relations NPC-Joueur. Thread-safe, avec cache en RAM et persistance en BDD.
 * @author Elmoreden II Staff
 */
public class FakePlayerRelationship
{
	private static final Logger LOGGER = Logger.getLogger(FakePlayerRelationship.class.getName());
	
	// =========================================================================
	// CONFIGURATION
	// =========================================================================
	
	/** Niveau de relation par défaut (neutre). */
	private static final int DEFAULT_RELATIONSHIP = FakePlayerLLMConfig.DEFAULT_RELATIONSHIP_LEVEL;
	
	/** Niveau minimum de relation. */
	private static final int MIN_RELATIONSHIP = 0;
	
	/** Niveau maximum de relation. */
	private static final int MAX_RELATIONSHIP = 100;
	
	// =========================================================================
	// CACHE
	// =========================================================================
	
	/**
	 * Cache en RAM : clé "npcObjectId_playerObjectId" → niveau de relation. Évite les requêtes BDD répétitives.
	 */
	private final Map<String, Integer> _relationshipCache = new ConcurrentHashMap<>();
	
	// =========================================================================
	// CONSTRUCTEUR
	// =========================================================================
	
	protected FakePlayerRelationship()
	{
	}
	
	// =========================================================================
	// MÉTHODES PUBLIQUES
	// =========================================================================
	
	/**
	 * Récupère le niveau de relation entre un NPC et un joueur. Cherche d'abord en cache, puis en BDD si absent.
	 * @param npcObjectId l'ObjectId du NPC
	 * @param playerObjectId l'ObjectId du joueur
	 * @return le niveau de relation (0-100)
	 */
	public int getRelationshipLevel(int npcObjectId, int playerObjectId)
	{
		final String key = buildKey(npcObjectId, playerObjectId);
		
		// Vérifier le cache
		final Integer cached = _relationshipCache.get(key);
		if (cached != null)
		{
			return cached;
		}
		
		// Charger depuis la BDD
		final int level = loadFromDatabase(npcObjectId, playerObjectId);
		
		// Mettre en cache
		_relationshipCache.put(key, level);
		
		return level;
	}
	
	/**
	 * Augmente le niveau de relation entre un NPC et un joueur.
	 * @param npcObjectId l'ObjectId du NPC
	 * @param playerObjectId l'ObjectId du joueur
	 * @param amount le montant à ajouter (peut être négatif)
	 */
	public void increaseRelationship(int npcObjectId, int playerObjectId, int amount)
	{
		if (amount == 0)
		{
			return;
		}
		
		// Récupérer le niveau actuel
		int currentLevel = getRelationshipLevel(npcObjectId, playerObjectId);
		
		// Calculer le nouveau niveau (clamped entre MIN et MAX)
		int newLevel = Math.max(MIN_RELATIONSHIP, Math.min(MAX_RELATIONSHIP, currentLevel + amount));
		
		// Si pas de changement, ne rien faire
		if (newLevel == currentLevel)
		{
			return;
		}
		
		// Mettre à jour le cache
		final String key = buildKey(npcObjectId, playerObjectId);
		_relationshipCache.put(key, newLevel);
		
		// Sauvegarder en BDD (async)
		saveToDatabaseAsync(npcObjectId, playerObjectId, newLevel);
	}
	
	/**
	 * Définit directement un niveau de relation (admin/debug).
	 * @param npcObjectId l'ObjectId du NPC
	 * @param playerObjectId l'ObjectId du joueur
	 * @param level le nouveau niveau (sera clamped entre 0-100)
	 */
	public void setRelationship(int npcObjectId, int playerObjectId, int level)
	{
		final int clampedLevel = Math.max(MIN_RELATIONSHIP, Math.min(MAX_RELATIONSHIP, level));
		
		final String key = buildKey(npcObjectId, playerObjectId);
		_relationshipCache.put(key, clampedLevel);
		
		saveToDatabaseAsync(npcObjectId, playerObjectId, clampedLevel);
	}
	
	/**
	 * Supprime une relation (admin/debug).
	 * @param npcObjectId l'ObjectId du NPC
	 * @param playerObjectId l'ObjectId du joueur
	 */
	public void removeRelationship(int npcObjectId, int playerObjectId)
	{
		final String key = buildKey(npcObjectId, playerObjectId);
		_relationshipCache.remove(key);
		
		deleteFromDatabaseAsync(npcObjectId, playerObjectId);
	}
	
	/**
	 * Supprime toutes les relations d'un NPC (mort permanente du compagnon).
	 * Nettoie le cache RAM et la BDD pour éviter les fuites mémoire.
	 * @param npcObjectId l'ObjectId du NPC supprimé
	 */
	public void clearNpcRelationships(int npcObjectId)
	{
		final String prefix = npcObjectId + "_";
		_relationshipCache.keySet().removeIf(k -> k.startsWith(prefix));
		deleteNpcFromDatabaseAsync(npcObjectId);
	}

	/**
	 * Vide tout le cache (utile pour rechargement config).
	 */
	public void clearCache()
	{
		_relationshipCache.clear();
		LOGGER.info("Cache des relations vidé.");
	}
	
	// =========================================================================
	// MÉTHODES PRIVÉES - BDD
	// =========================================================================
	
	/**
	 * Charge le niveau de relation depuis la BDD.
	 * @param npcObjectId l'ObjectId du NPC
	 * @param playerObjectId l'ObjectId du joueur
	 * @return le niveau de relation, ou DEFAULT_RELATIONSHIP si absent
	 */
	private int loadFromDatabase(int npcObjectId, int playerObjectId)
	{
		final String SQL_SELECT = "SELECT relationship_level FROM " + FakePlayerLLMConfig.TABLE_RELATIONSHIPS + " WHERE npc_object_id = ? AND player_object_id = ?";
		
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(SQL_SELECT))
		{
			ps.setInt(1, npcObjectId);
			ps.setInt(2, playerObjectId);
			
			try (ResultSet rs = ps.executeQuery())
			{
				if (rs.next())
				{
					return rs.getInt("relationship_level");
				}
			}
		}
		catch (SQLException e)
		{
			LOGGER.log(Level.SEVERE, "Erreur lors du chargement de la relation depuis la BDD", e);
		}
		
		// Pas trouvé → valeur par défaut
		return DEFAULT_RELATIONSHIP;
	}
	
	/**
	 * Sauvegarde le niveau de relation en BDD (asynchrone).
	 * @param npcObjectId l'ObjectId du NPC
	 * @param playerObjectId l'ObjectId du joueur
	 * @param level le niveau de relation
	 */
	private void saveToDatabaseAsync(int npcObjectId, int playerObjectId, int level)
	{
		org.l2jmobius.commons.threads.ThreadPool.execute(() -> saveToDatabase(npcObjectId, playerObjectId, level));
	}
	
	/**
	 * Sauvegarde le niveau de relation en BDD (synchrone).
	 * @param npcObjectId l'ObjectId du NPC
	 * @param playerObjectId l'ObjectId du joueur
	 * @param level le niveau de relation
	 */
	private void saveToDatabase(int npcObjectId, int playerObjectId, int level)
	{
		final String SQL_UPSERT = "INSERT INTO " + FakePlayerLLMConfig.TABLE_RELATIONSHIPS + " (npc_object_id, player_object_id, relationship_level, last_interaction) " + "VALUES (?, ?, ?, NOW()) " + "ON DUPLICATE KEY UPDATE relationship_level = ?, last_interaction = NOW(), interactions_count = interactions_count + 1";
		
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(SQL_UPSERT))
		{
			ps.setInt(1, npcObjectId);
			ps.setInt(2, playerObjectId);
			ps.setInt(3, level);
			ps.setInt(4, level);
			
			ps.executeUpdate();
		}
		catch (SQLException e)
		{
			LOGGER.log(Level.SEVERE, "Erreur lors de la sauvegarde de la relation en BDD", e);
		}
	}
	
	/**
	 * Supprime une relation de la BDD (asynchrone).
	 * @param npcObjectId l'ObjectId du NPC
	 * @param playerObjectId l'ObjectId du joueur
	 */
	private void deleteFromDatabaseAsync(int npcObjectId, int playerObjectId)
	{
		org.l2jmobius.commons.threads.ThreadPool.execute(() -> deleteFromDatabase(npcObjectId, playerObjectId));
	}

	/**
	 * Supprime toutes les relations d'un NPC de la BDD (asynchrone).
	 * @param npcObjectId l'ObjectId du NPC
	 */
	private void deleteNpcFromDatabaseAsync(int npcObjectId)
	{
		org.l2jmobius.commons.threads.ThreadPool.execute(() -> deleteNpcFromDatabase(npcObjectId));
	}

	/**
	 * Supprime toutes les relations d'un NPC de la BDD (synchrone).
	 * @param npcObjectId l'ObjectId du NPC
	 */
	private void deleteNpcFromDatabase(int npcObjectId)
	{
		final String SQL_DELETE_NPC = "DELETE FROM " + FakePlayerLLMConfig.TABLE_RELATIONSHIPS + " WHERE npc_object_id = ?";

		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(SQL_DELETE_NPC))
		{
			ps.setInt(1, npcObjectId);
			ps.executeUpdate();
		}
		catch (SQLException e)
		{
			LOGGER.log(Level.SEVERE, "Erreur lors de la suppression des relations NPC en BDD", e);
		}
	}
	
	/**
	 * Supprime une relation de la BDD (synchrone).
	 * @param npcObjectId l'ObjectId du NPC
	 * @param playerObjectId l'ObjectId du joueur
	 */
	private void deleteFromDatabase(int npcObjectId, int playerObjectId)
	{
		final String SQL_DELETE = "DELETE FROM " + FakePlayerLLMConfig.TABLE_RELATIONSHIPS + " WHERE npc_object_id = ? AND player_object_id = ?";
		
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(SQL_DELETE))
		{
			ps.setInt(1, npcObjectId);
			ps.setInt(2, playerObjectId);
			
			ps.executeUpdate();
		}
		catch (SQLException e)
		{
			LOGGER.log(Level.SEVERE, "Erreur lors de la suppression de la relation en BDD", e);
		}
	}
	
	/**
	 * Construit une clé de cache unique.
	 * @param npcObjectId l'ObjectId du NPC
	 * @param playerObjectId l'ObjectId du joueur
	 * @return clé au format "npcObjectId_playerObjectId"
	 */
	private String buildKey(int npcObjectId, int playerObjectId)
	{
		return npcObjectId + "_" + playerObjectId;
	}
	
	// =========================================================================
	// SINGLETON
	// =========================================================================
	
	public static FakePlayerRelationship getInstance()
	{
		return SingletonHolder.INSTANCE;
	}
	
	private static class SingletonHolder
	{
		protected static final FakePlayerRelationship INSTANCE = new FakePlayerRelationship();
	}
}