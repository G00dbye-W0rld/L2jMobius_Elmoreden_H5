/*
 * ELMOREDEN II — FakePlayerChatListener.java (VERSION CORRIGÉE)
 * 
 * Système de chat intelligent pour Fake Players avec LLM.
 * CORRIGÉ : Compatible avec la nouvelle signature de OllamaLLMService.
 * 
 * EMPLACEMENT :
 *   gameserver/java/org/l2jmobius/gameserver/ai/fakeplayer/FakePlayerChatListener.java
 */
package org.l2jmobius.gameserver.ai.fakeplayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

import org.l2jmobius.gameserver.data.xml.FakePlayerProfileData;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.network.enums.ChatType;
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;

/**
 * Gestionnaire singleton du chat intelligent des Fake Players.
 * @author Elmoreden II Staff
 */
public class FakePlayerChatListener
{
	private static final Logger LOGGER = Logger.getLogger(FakePlayerChatListener.class.getName());
	
	// =========================================================================
	// CONFIGURATION
	// =========================================================================
	
	private static final int CHAT_RADIUS = FakePlayerLLMConfig.CHAT_LISTEN_RADIUS;
	private static final long COOLDOWN_MS = FakePlayerLLMConfig.REPLY_COOLDOWN_MS;
	
	/** Timeout pour l'appel Ollama (ms). */
	private static final long OLLAMA_TIMEOUT_MS = 5000L;
	
	/** Probabilité de base de réponse (%). */
	private static final int BASE_RESPONSE_CHANCE = 30;
	
	/** Bonus si le nom du FPC est mentionné (%). */
	private static final int NAME_MENTION_BONUS = 50;
	
	/** Bonus par mot-clé pertinent détecté (%). */
	private static final int KEYWORD_BONUS = 10;
	
	// =========================================================================
	// DONNÉES
	// =========================================================================
	
	/** Map des dernières réponses : npcObjectId → timestamp. */
	private final Map<Integer, Long> _lastResponseTime = new ConcurrentHashMap<>();
	
	// =========================================================================
	// CONSTRUCTEUR
	// =========================================================================
	
	protected FakePlayerChatListener()
	{
	}
	
	// =========================================================================
	// MÉTHODE PRINCIPALE
	// =========================================================================
	
	/**
	 * Point d'entrée principal : un joueur a parlé en chat /all. Analyse les FPC proches et décide qui répond.
	 */
	public void onPlayerSpeak(Player speaker, String message)
	{
		if ((speaker == null) || (message == null) || message.isEmpty())
		{
			return;
		}

		// Ignorer les commandes vocales — évite que le LLM réponde à ".esclave salut"
		if (message.startsWith("."))
		{
			return;
		}

		// Convertir en minuscules pour analyse
		final String lowerMessage = message.toLowerCase();
		
		// Trouver les FPC proches et talkables
		final List<Npc> nearbyFPCs = findNearbyTalkableFPCs(speaker);
		
		if (nearbyFPCs.isEmpty())
		{
			return;
		}
		
		// Pour chaque FPC, décider s'il répond
		for (Npc fpc : nearbyFPCs)
		{
			// Vérifier le cooldown
			if (isOnCooldown(fpc.getObjectId()))
			{
				continue;
			}
			
			// Charger le profil RP
			// Les compagnons personnels ont une clé unique par instance (objectId) pour éviter les réponses croisées
			final String profileKey = (fpc.getCompanionHolder() != null)
				? "__companion_" + fpc.getObjectId()
				: fpc.getName();
			final FakePlayerRPProfile profile = FakePlayerProfileData.getInstance().getProfile(profileKey);
			if (profile == null)
			{
				continue; // Pas de profil = pas de réponse LLM
			}

			// Pour les compagnons, utiliser le vrai nom du compagnon pour la détection dans le message
			final String nameToCheck = (fpc.getCompanionHolder() != null)
				? fpc.getCompanionHolder().getCompanionName().toLowerCase()
				: profile.getName().toLowerCase();

			// Calculer la probabilité de réponse
			final int responseChance = calculateResponseChance(profile, lowerMessage, nameToCheck);
			
			// Lancer le dé
			if (!shouldRespond(responseChance))
			{
				continue;
			}
			
			// ✅ Le FPC va répondre
			LOGGER.fine("FPC " + fpc.getName() + " va répondre à " + speaker.getName() + " (chance: " + responseChance + "%)");
			
			// Marquer le cooldown
			_lastResponseTime.put(fpc.getObjectId(), System.currentTimeMillis());
			
			// Générer et envoyer la réponse (asynchrone)
			generateAndSendResponse(fpc, speaker, lowerMessage, profile);

		}
	}
	
	// =========================================================================
	// DÉTECTION DES FPC PROCHES
	// =========================================================================
	
	/**
	 * Trouve tous les FPC talkables dans un rayon autour du joueur.
	 */
	private List<Npc> findNearbyTalkableFPCs(Player player)
	{
		final List<Npc> result = new ArrayList<>();
		
		// Utiliser getVisibleObjectsInRange qui accepte un rayon
		for (Npc npc : World.getInstance().getVisibleObjectsInRange(player, Npc.class, CHAT_RADIUS))
		{
			// Vérifier que c'est un FPC talkable
			if (npc.isFakePlayer() && npc.isTalkable())
			{
				result.add(npc);
			}
		}
		
		return result;
	}
	
	// =========================================================================
	// CALCUL DE LA PROBABILITÉ DE RÉPONSE
	// =========================================================================
	
	/**
	 * Calcule la probabilité qu'un FPC réponde au message. RÈGLE : Le FPC ne répond QUE si son nom est mentionné.
	 */
	private int calculateResponseChance(FakePlayerRPProfile profile, String message, String nameToCheck)
	{
		// RÈGLE : Le nom DOIT être mentionné
		if (!message.contains(nameToCheck))
		{
			return 0; // Pas de réponse si le nom n'est pas mentionné
		}
		
		// Le nom est mentionné → on calcule la probabilité
		int chance = BASE_RESPONSE_CHANCE + NAME_MENTION_BONUS; // 30 + 50 = 80% de base
		
		// Facteur 1 : Talkativeness (0-100 → 0-20% de bonus)
		final int talkativenessBonus = (profile.getTalkativeness() * 20) / 100;
		chance += talkativenessBonus;
		
		// Facteur 2 : Mots-clés des connaissances
		final int keywordMatches = countKeywordMatches(profile, message);
		chance += (keywordMatches * KEYWORD_BONUS);
		
		// Clamper entre 0-100
		return Math.min(100, Math.max(0, chance));
	}
	
	/**
	 * Compte combien de mots-clés du profil sont présents dans le message.
	 */
	private int countKeywordMatches(FakePlayerRPProfile profile, String message)
	{
		int count = 0;
		
		for (FakePlayerRPProfile.KnowledgeInfo info : profile.getKnowledge())
		{
			for (String keyword : info.getKeywords())
			{
				if (message.contains(keyword.toLowerCase()))
				{
					count++;
					break; // Un seul match par info suffit
				}
			}
		}
		
		return count;
	}
	
	/**
	 * Décide si le FPC répond selon la probabilité.
	 */
	private boolean shouldRespond(int chance)
	{
		final int roll = org.l2jmobius.commons.util.Rnd.get(100);
		return roll < chance;
	}
	
	// =========================================================================
	// GÉNÉRATION ET ENVOI DE LA RÉPONSE
	// =========================================================================
	
	/**
	 * Génère la réponse du FPC via le LLM et l'envoie en chat. CORRIGÉ : Utilise la nouvelle signature statique de OllamaLLMService.
	 */
	private void generateAndSendResponse(Npc fpc, Player player, String message, FakePlayerRPProfile profile)
	{
		// Exécuter en asynchrone
		org.l2jmobius.commons.threads.ThreadPool.execute(() ->
		{
			try
			{
				// Pour les compagnons : charger la mémoire persistante depuis la DB si c'est
				// la première interaction de cette session (après un restart serveur).
				// isLoaded() garantit qu'on ne requête la DB qu'une seule fois par paire par session.
				if ((fpc.getCompanionHolder() != null) && !CompanionPersistentMemory.getInstance().isLoaded(fpc.getObjectId(), player.getObjectId()))
				{
					final int ownerObjId = fpc.getCompanionHolder().getPlayerObjId();
					CompanionPersistentMemory.getInstance().loadIntoMemory(fpc.getObjectId(), ownerObjId, player.getObjectId());
				}

				// 1. Récupérer l'historique de conversation (inclut l'historique DB rechargé si compagnon)
				final List<String> history = FakePlayerMemory.getInstance().getHistory(fpc.getObjectId(), player.getObjectId());

				// 2. Récupérer le niveau de relation
				final int relationshipLevel = FakePlayerRelationship.getInstance().getRelationshipLevel(fpc.getObjectId(), player.getObjectId());

				// Utiliser le vrai nom du compagnon (Npc.getName() retourne toujours "Compagnon")
				final String fpcName = (fpc.getCompanionHolder() != null)
					? fpc.getCompanionHolder().getCompanionName()
					: fpc.getName();

				// 3. APPEL GROQ — le NPC est passé pour injecter le contexte temps réel (HP, combat, intention)
				final String response = GroqLLMService.generateResponse(
					fpcName,          // nom du personnage
					profile,          // profil RP
					history,          // mémoire immédiate
					relationshipLevel,// niveau de relation
					message,          // message du joueur
					player,           // joueur (HP%, combat)
					fpc               // NPC (intention AI) — null pour FPC génériques
				);

				// 4. Si réponse vide ou erreur → arrêter
				if ((response == null) || response.isEmpty())
				{
					LOGGER.warning("Pas de réponse LLM pour " + fpc.getName());
					return;
				}

				// 5. Trouver les informations partageables
				final List<FakePlayerRPProfile.KnowledgeInfo> shareableInfos = findShareableInfos(fpc, player, profile, message, relationshipLevel);

				// 6. Ajouter à la mémoire RAM
				FakePlayerMemory.getInstance().addMessage(fpc.getObjectId(), player.getObjectId(), player.getName(), message);
				FakePlayerMemory.getInstance().addMessage(fpc.getObjectId(), player.getObjectId(), fpcName, response);

				// Pour les compagnons : persister les deux messages en DB pour survivre aux restarts
				if (fpc.getCompanionHolder() != null)
				{
					final int ownerObjId = fpc.getCompanionHolder().getPlayerObjId();
					CompanionPersistentMemory.getInstance().saveMessageAsync(ownerObjId, player.getObjectId(), player.getName(), message);
					CompanionPersistentMemory.getInstance().saveMessageAsync(ownerObjId, player.getObjectId(), fpcName, response);
				}
				
				// 7. Augmenter la relation
				final int relationBonus = calculateRelationshipBonus(shareableInfos);
				if (relationBonus > 0)
				{
					FakePlayerRelationship.getInstance().increaseRelationship(fpc.getObjectId(), player.getObjectId(), relationBonus);
				}
				
				// 8. Marquer les infos comme partagées
				for (FakePlayerRPProfile.KnowledgeInfo info : shareableInfos)
				{
					FakePlayerKnowledge.getInstance().markAsShared(fpc.getObjectId(), player.getObjectId(), info.getId());
				}
				
				// 9. Faire parler le NPC en chat
				broadcastNpcSay(fpc, response);
				
				LOGGER.fine(fpcName + " a répondu : " + response);
			}
			catch (Exception e)
			{
				LOGGER.warning("Erreur lors de la génération de réponse pour " + fpc.getName() + " : " + e.getMessage());
				e.printStackTrace();
			}
		});
	}
	
	/**
	 * Trouve les informations que le FPC peut partager dans ce contexte.
	 */
	private List<FakePlayerRPProfile.KnowledgeInfo> findShareableInfos(Npc fpc, Player player, FakePlayerRPProfile profile, String message, int relationshipLevel)
	{
		final List<FakePlayerRPProfile.KnowledgeInfo> result = new ArrayList<>();
		
		for (FakePlayerRPProfile.KnowledgeInfo info : profile.getKnowledge())
		{
			// Vérifier si déjà partagée
			final boolean alreadyShared = FakePlayerKnowledge.getInstance().isInfoShared(fpc.getObjectId(), player.getObjectId(), info.getId());
			
			// Vérifier les conditions de partage
			if (FakePlayerKnowledge.getInstance().canShareInfo(info, relationshipLevel, message, alreadyShared))
			{
				result.add(info);
			}
		}
		
		return result;
	}
	
	/**
	 * Calcule le bonus de relation à accorder.
	 */
	private int calculateRelationshipBonus(List<FakePlayerRPProfile.KnowledgeInfo> sharedInfos)
	{
		int bonus = 2; // Bonus de base pour avoir parlé
		
		for (FakePlayerRPProfile.KnowledgeInfo info : sharedInfos)
		{
			bonus += info.getRelationshipGain();
		}
		
		return bonus;
	}
	
	/**
	 * Fait parler le NPC en chat général.
	 * Utilise le vrai nom du compagnon (Npc.getName() retourne toujours le template "Compagnon").
	 */
	private void broadcastNpcSay(Npc npc, String text)
	{
		final String senderName = (npc.getCompanionHolder() != null)
			? npc.getCompanionHolder().getCompanionName()
			: npc.getName();
		npc.broadcastPacket(new CreatureSay(npc, ChatType.GENERAL, senderName, text));
	}
	
	// =========================================================================
	// GESTION DU COOLDOWN
	// =========================================================================
	
	/**
	 * Vérifie si un FPC est en cooldown.
	 */
	private boolean isOnCooldown(int npcObjectId)
	{
		final Long lastResponse = _lastResponseTime.get(npcObjectId);
		
		if (lastResponse == null)
		{
			return false;
		}
		
		final long elapsed = System.currentTimeMillis() - lastResponse;
		return elapsed < COOLDOWN_MS;
	}
	
	/**
	 * Réinitialise le cooldown d'un FPC (admin/debug).
	 */
	public void resetCooldown(int npcObjectId)
	{
		_lastResponseTime.remove(npcObjectId);
	}
	
	/**
	 * Réinitialise tous les cooldowns (admin/debug).
	 */
	public void resetAllCooldowns()
	{
		_lastResponseTime.clear();
	}
	
	// =========================================================================
	// SINGLETON
	// =========================================================================
	
	public static FakePlayerChatListener getInstance()
	{
		return SingletonHolder.INSTANCE;
	}
	
	private static class SingletonHolder
	{
		protected static final FakePlayerChatListener INSTANCE = new FakePlayerChatListener();
	}
}