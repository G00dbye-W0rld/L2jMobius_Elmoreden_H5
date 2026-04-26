/*
 * ELMOREDEN II — FakePlayerMemory.java
 * 
 * Gère la mémoire immédiate des conversations entre Fake Players et joueurs.
 * Stocke les 5-10 derniers messages par paire (FPC, Joueur).
 * Timeout automatique après 10 minutes d'inactivité.
 * 
 * EMPLACEMENT :
 *   gameserver/java/org/l2jmobius/gameserver/ai/fakeplayer/FakePlayerMemory.java
 * 
 * UTILISATION :
 *   FakePlayerMemory.getInstance().addMessage(npcObjectId, playerObjectId, speaker, text);
 *   List<String> history = FakePlayerMemory.getInstance().getHistory(npcObjectId, playerObjectId);
 */
package org.l2jmobius.gameserver.ai.fakeplayer;

import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * Gestionnaire singleton de la mémoire immédiate des conversations. Thread-safe, avec nettoyage automatique.
 * @author Elmoreden II Staff
 */
public class FakePlayerMemory
{
	private static final Logger LOGGER = Logger.getLogger(FakePlayerMemory.class.getName());
	
	// =========================================================================
	// CONFIGURATION
	// =========================================================================
	
	/** Nombre maximum de messages conservés par conversation. */
	private static final int MAX_MESSAGES = 10;
	
	/** Timeout d'inactivité (10 minutes = 600 000 ms). */
	private static final long TIMEOUT_MS = 600_000L;
	
	/** Intervalle de nettoyage automatique (2 minutes). */
	private static final long CLEANUP_INTERVAL_MS = 120_000L;
	
	// =========================================================================
	// STRUCTURES DE DONNÉES
	// =========================================================================
	
	/**
	 * Map principale : npcObjectId → Map(playerObjectId → ConversationHistory) Structure en 2 niveaux pour éviter les collisions.
	 */
	private final Map<Integer, Map<Integer, ConversationHistory>> _conversations = new ConcurrentHashMap<>();
	
	/**
	 * Classe interne représentant l'historique d'une conversation.
	 */
	private static class ConversationHistory
	{
		private final LinkedList<Message> _messages;
		private long _lastMessageTime;
		
		public ConversationHistory()
		{
			_messages = new LinkedList<>();
			_lastMessageTime = System.currentTimeMillis();
		}
		
		public void addMessage(String speaker, String text)
		{
			// Ajouter le message
			_messages.add(new Message(speaker, text));
			
			// Limiter à MAX_MESSAGES
			while (_messages.size() > MAX_MESSAGES)
			{
				_messages.removeFirst();
			}
			
			// Mettre à jour le timestamp
			_lastMessageTime = System.currentTimeMillis();
		}
		
		public List<String> getFormattedMessages()
		{
			final List<String> formatted = new LinkedList<>();
			for (Message msg : _messages)
			{
				formatted.add(msg.speaker + " : \"" + msg.text + "\"");
			}
			return formatted;
		}
		
		public boolean isExpired()
		{
			return (System.currentTimeMillis() - _lastMessageTime) > TIMEOUT_MS;
		}
	}
	
	/**
	 * Classe interne représentant un message.
	 */
	private static class Message
	{
		private final String speaker;
		private final String text;
		private final long timestamp;
		
		public Message(String speaker, String text)
		{
			this.speaker = speaker;
			this.text = text;
			this.timestamp = System.currentTimeMillis();
		}
	}
	
	// =========================================================================
	// CONSTRUCTEUR ET DÉMARRAGE
	// =========================================================================
	
	protected FakePlayerMemory()
	{
		// Démarrer le nettoyage automatique
		startCleanupTask();
	}
	
	/**
	 * Démarre la tâche de nettoyage automatique toutes les 2 minutes.
	 */
	private void startCleanupTask()
	{
		org.l2jmobius.commons.threads.ThreadPool.scheduleAtFixedRate(() ->
		{
			cleanExpiredConversations();
		}, CLEANUP_INTERVAL_MS, CLEANUP_INTERVAL_MS);
	}
	
	// =========================================================================
	// MÉTHODES PUBLIQUES
	// =========================================================================
	
	/**
	 * Ajoute un message à l'historique de conversation.
	 * @param npcObjectId l'ObjectId du NPC
	 * @param playerObjectId l'ObjectId du joueur
	 * @param speaker le nom de celui qui parle ("Brennan" ou "NomJoueur")
	 * @param text le contenu du message
	 */
	public void addMessage(int npcObjectId, int playerObjectId, String speaker, String text)
	{
		// Obtenir ou créer la map pour ce NPC
		final Map<Integer, ConversationHistory> npcConversations = _conversations.computeIfAbsent(npcObjectId, k -> new ConcurrentHashMap<>());
		
		// Obtenir ou créer l'historique pour ce joueur
		final ConversationHistory history = npcConversations.computeIfAbsent(playerObjectId, k -> new ConversationHistory());
		
		// Ajouter le message
		history.addMessage(speaker, text);
	}
	
	/**
	 * Récupère l'historique de conversation formaté.
	 * @param npcObjectId l'ObjectId du NPC
	 * @param playerObjectId l'ObjectId du joueur
	 * @return liste de messages formatés ("Speaker : Message"), ou liste vide si aucun historique
	 */
	public List<String> getHistory(int npcObjectId, int playerObjectId)
	{
		final Map<Integer, ConversationHistory> npcConversations = _conversations.get(npcObjectId);
		if (npcConversations == null)
		{
			return new LinkedList<>();
		}
		
		final ConversationHistory history = npcConversations.get(playerObjectId);
		if (history == null)
		{
			return new LinkedList<>();
		}
		
		return history.getFormattedMessages();
	}
	
	/**
	 * Supprime manuellement l'historique d'une conversation.
	 * @param npcObjectId l'ObjectId du NPC
	 * @param playerObjectId l'ObjectId du joueur
	 */
	public void clearHistory(int npcObjectId, int playerObjectId)
	{
		final Map<Integer, ConversationHistory> npcConversations = _conversations.get(npcObjectId);
		if (npcConversations != null)
		{
			npcConversations.remove(playerObjectId);
		}
	}
	
	/**
	 * Supprime toutes les conversations d'un NPC.
	 * @param npcObjectId l'ObjectId du NPC
	 */
	public void clearNpcConversations(int npcObjectId)
	{
		_conversations.remove(npcObjectId);
	}
	
	/**
	 * Vide complètement la mémoire (utile pour tests/debug).
	 */
	public void clearAll()
	{
		_conversations.clear();
		LOGGER.info("Mémoire des conversations vidée.");
	}
	
	// =========================================================================
	// NETTOYAGE AUTOMATIQUE
	// =========================================================================
	
	/**
	 * Nettoie les conversations expirées (timeout de 10 minutes). Appelé automatiquement toutes les 2 minutes.
	 */
	private void cleanExpiredConversations()
	{
		final java.util.concurrent.atomic.AtomicInteger cleanedCount = new java.util.concurrent.atomic.AtomicInteger(0);
		
		for (Map.Entry<Integer, Map<Integer, ConversationHistory>> npcEntry : _conversations.entrySet())
		{
			final Map<Integer, ConversationHistory> npcConversations = npcEntry.getValue();
			
			// Supprimer les conversations expirées pour ce NPC
			npcConversations.entrySet().removeIf(entry ->
			{
				if (entry.getValue().isExpired())
				{
					cleanedCount.incrementAndGet();
					return true;
				}
				return false;
			});
			
			// Si le NPC n'a plus aucune conversation, supprimer l'entrée
			if (npcConversations.isEmpty())
			{
				_conversations.remove(npcEntry.getKey());
			}
		}
		
		if (cleanedCount.get() > 0)
		{
			LOGGER.fine("Nettoyage mémoire : " + cleanedCount.get() + " conversations expirées supprimées.");
		}
	}
	
	/**
	 * Retourne le nombre total de conversations actives.
	 * @return nombre de paires (NPC, Joueur) en mémoire
	 */
	public int getActiveConversationsCount()
	{
		int count = 0;
		for (Map<Integer, ConversationHistory> npcConversations : _conversations.values())
		{
			count += npcConversations.size();
		}
		return count;
	}
	
	// =========================================================================
	// SINGLETON
	// =========================================================================
	
	public static FakePlayerMemory getInstance()
	{
		return SingletonHolder.INSTANCE;
	}
	
	private static class SingletonHolder
	{
		protected static final FakePlayerMemory INSTANCE = new FakePlayerMemory();
	}
}