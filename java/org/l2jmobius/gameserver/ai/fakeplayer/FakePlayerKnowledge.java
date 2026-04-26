/*
 * ELMOREDEN II — FakePlayerKnowledge.java
 * 
 * Gère le système de partage d'informations des Fake Players.
 * Vérifie les conditions (relation, mots-clés) et enregistre ce qui a été partagé.
 * 
 * EMPLACEMENT :
 *   gameserver/java/org/l2jmobius/gameserver/ai/fakeplayer/FakePlayerKnowledge.java
 * 
 * TABLE SQL REQUISE :
 *   fake_player_shared_info (voir script SQL fourni)
 */
package org.l2jmobius.gameserver.ai.fakeplayer;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.l2jmobius.commons.database.DatabaseFactory;
import org.l2jmobius.gameserver.ai.fakeplayer.FakePlayerRPProfile.KnowledgeInfo;

/**
 * Gestionnaire du partage de connaissances entre FPC et joueurs.
 * @author Elmoreden II Staff
 */
public class FakePlayerKnowledge
{
	private static final Logger LOGGER = Logger.getLogger(FakePlayerKnowledge.class.getName());
	
	// =========================================================================
	// CACHE
	// =========================================================================
	
	/**
	 * Cache : clé "npcObjectId_playerObjectId" → Set<infoId> des infos déjà partagées.
	 */
	private final Map<String, Set<String>> _sharedInfoCache = new ConcurrentHashMap<>();
	
	// =========================================================================
	// CONSTRUCTEUR
	// =========================================================================
	
	protected FakePlayerKnowledge()
	{
	}
	
	// =========================================================================
	// MÉTHODES PUBLIQUES
	// =========================================================================
	
	/**
	 * Vérifie si une information a déjà été partagée avec un joueur.
	 * @param npcObjectId l'ObjectId du NPC
	 * @param playerObjectId l'ObjectId du joueur
	 * @param infoId l'ID de l'information
	 * @return true si déjà partagée
	 */
	public boolean isInfoShared(int npcObjectId, int playerObjectId, String infoId)
	{
		final String key = buildKey(npcObjectId, playerObjectId);
		
		// Vérifier le cache
		Set<String> sharedInfos = _sharedInfoCache.get(key);
		
		// Si pas en cache, charger depuis BDD
		if (sharedInfos == null)
		{
			sharedInfos = loadSharedInfosFromDatabase(npcObjectId, playerObjectId);
			_sharedInfoCache.put(key, sharedInfos);
		}
		
		return sharedInfos.contains(infoId);
	}
	
	/**
	 * Marque une information comme partagée.
	 * @param npcObjectId l'ObjectId du NPC
	 * @param playerObjectId l'ObjectId du joueur
	 * @param infoId l'ID de l'information
	 */
	public void markAsShared(int npcObjectId, int playerObjectId, String infoId)
	{
		final String key = buildKey(npcObjectId, playerObjectId);
		
		// Ajouter au cache
		final Set<String> sharedInfos = _sharedInfoCache.computeIfAbsent(key, k -> ConcurrentHashMap.newKeySet());
		sharedInfos.add(infoId);
		
		// Sauvegarder en BDD (async)
		saveToDatabaseAsync(npcObjectId, playerObjectId, infoId);
	}
	
	/**
	 * Récupère la liste des IDs d'informations déjà partagées.
	 * @param npcObjectId l'ObjectId du NPC
	 * @param playerObjectId l'ObjectId du joueur
	 * @return liste des IDs déjà partagés
	 */
	public List<String> getSharedInfoIds(int npcObjectId, int playerObjectId)
	{
		final String key = buildKey(npcObjectId, playerObjectId);
		
		Set<String> sharedInfos = _sharedInfoCache.get(key);
		
		if (sharedInfos == null)
		{
			sharedInfos = loadSharedInfosFromDatabase(npcObjectId, playerObjectId);
			_sharedInfoCache.put(key, sharedInfos);
		}
		
		return new ArrayList<>(sharedInfos);
	}
	
	/**
	 * Vérifie si une information peut être partagée selon les conditions.
	 * @param info l'information à vérifier
	 * @param relationshipLevel le niveau de relation actuel
	 * @param message le message du joueur (en minuscules)
	 * @param alreadyShared true si déjà partagée
	 * @return true si peut être partagée
	 */
	public boolean canShareInfo(KnowledgeInfo info, int relationshipLevel, String message, boolean alreadyShared)
	{
		// Déjà partagée ?
		if (alreadyShared)
		{
			return false;
		}
		
		// Niveau de relation insuffisant ?
		if (relationshipLevel < info.getRelationshipRequired())
		{
			return false;
		}
		
		// Si l'info requiert un mot-clé, vérifier sa présence
		if (info.requiresKeyword())
		{
			boolean keywordFound = false;
			
			for (String keyword : info.getKeywords())
			{
				if (message.contains(keyword.toLowerCase()))
				{
					keywordFound = true;
					break;
				}
			}
			
			if (!keywordFound)
			{
				return false;
			}
		}
		
		// Toutes les conditions sont remplies
		return true;
	}
	
	/**
	 * Vide le cache (utile pour rechargement).
	 */
	public void clearCache()
	{
		_sharedInfoCache.clear();
		LOGGER.info("Cache des connaissances partagées vidé.");
	}
	
	// =========================================================================
	// MÉTHODES PRIVÉES - BDD
	// =========================================================================
	
	/**
	 * Charge les infos partagées depuis la BDD.
	 * @param npcObjectId l'ObjectId du NPC
	 * @param playerObjectId l'ObjectId du joueur
	 * @return Set des IDs déjà partagés
	 */
	private Set<String> loadSharedInfosFromDatabase(int npcObjectId, int playerObjectId)
	{
		final Set<String> sharedInfos = ConcurrentHashMap.newKeySet();
		
		final String SQL_SELECT = "SELECT info_id FROM fake_player_shared_info WHERE npc_object_id = ? AND player_object_id = ?";
		
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(SQL_SELECT))
		{
			ps.setInt(1, npcObjectId);
			ps.setInt(2, playerObjectId);
			
			try (ResultSet rs = ps.executeQuery())
			{
				while (rs.next())
				{
					sharedInfos.add(rs.getString("info_id"));
				}
			}
		}
		catch (SQLException e)
		{
			LOGGER.log(Level.SEVERE, "Erreur lors du chargement des infos partagées", e);
		}
		
		return sharedInfos;
	}
	
	/**
	 * Sauvegarde une info partagée en BDD (asynchrone).
	 * @param npcObjectId l'ObjectId du NPC
	 * @param playerObjectId l'ObjectId du joueur
	 * @param infoId l'ID de l'information
	 */
	private void saveToDatabaseAsync(int npcObjectId, int playerObjectId, String infoId)
	{
		org.l2jmobius.commons.threads.ThreadPool.execute(() -> saveToDatabase(npcObjectId, playerObjectId, infoId));
	}
	
	/**
	 * Sauvegarde une info partagée en BDD (synchrone).
	 * @param npcObjectId l'ObjectId du NPC
	 * @param playerObjectId l'ObjectId du joueur
	 * @param infoId l'ID de l'information
	 */
	private void saveToDatabase(int npcObjectId, int playerObjectId, String infoId)
	{
		final String SQL_INSERT = "INSERT IGNORE INTO fake_player_shared_info (npc_object_id, player_object_id, info_id) VALUES (?, ?, ?)";
		
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(SQL_INSERT))
		{
			ps.setInt(1, npcObjectId);
			ps.setInt(2, playerObjectId);
			ps.setString(3, infoId);
			
			ps.executeUpdate();
		}
		catch (SQLException e)
		{
			LOGGER.log(Level.SEVERE, "Erreur lors de la sauvegarde de l'info partagée", e);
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
	
	public static FakePlayerKnowledge getInstance()
	{
		return SingletonHolder.INSTANCE;
	}
	
	private static class SingletonHolder
	{
		protected static final FakePlayerKnowledge INSTANCE = new FakePlayerKnowledge();
	}
}