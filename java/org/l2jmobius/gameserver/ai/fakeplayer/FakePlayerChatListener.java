/*
 * ELMOREDEN II — FakePlayerChatListener.java
 * 
 * Système de chat intelligent pour Fake Players avec LLM.
 * Détecte les messages /all, analyse le contexte, construit les prompts,
 * et fait répondre les FPC de manière naturelle.
 * 
 * EMPLACEMENT :
 *   gameserver/java/org/l2jmobius/gameserver/ai/fakeplayer/FakePlayerChatListener.java
 * 
 * INTÉGRATION :
 *   À appeler depuis le handler de Say2 (ChatType.GENERAL)
 *   Voir guide d'intégration pour les détails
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
	
	/** Rayon de détection du chat (en unités L2). */
	private static final int CHAT_RADIUS = 1200;
	
	/** Cooldown entre deux réponses d'un même FPC (ms). */
	private static final long COOLDOWN_MS = 4000L;
	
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
	 * @param speaker le joueur qui a parlé
	 * @param message le message (en minuscules)
	 */
	public void onPlayerSpeak(Player speaker, String message)
	{
		if ((speaker == null) || (message == null) || message.isEmpty())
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
			final FakePlayerRPProfile profile = FakePlayerProfileData.getInstance().getProfile(fpc.getName());
			if (profile == null)
			{
				continue; // Pas de profil = pas de réponse LLM
			}
			
			// Calculer la probabilité de réponse
			final int responseChance = calculateResponseChance(profile, lowerMessage);
			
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
	 * @param player le joueur
	 * @return liste des NPCs FPC proches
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
	 * Calcule la probabilité qu'un FPC réponde au message. RÈGLE : Le FPC ne répond QUE si son nom est mentionné. Si le nom est mentionné, la probabilité est calculée selon talkativeness + mots-clés.
	 * @param profile le profil RP du FPC
	 * @param message le message (en minuscules)
	 * @return probabilité de réponse (0-100+)
	 */
	private int calculateResponseChance(FakePlayerRPProfile profile, String message)
	{
		// RÈGLE : Le nom DOIT être mentionné
		if (!message.contains(profile.getName().toLowerCase()))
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
	 * @param profile le profil RP
	 * @param message le message (en minuscules)
	 * @return nombre de mots-clés matchés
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
	 * @param chance probabilité de réponse (0-100)
	 * @return true si le FPC répond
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
	 * Génère la réponse du FPC via le LLM et l'envoie en chat. Méthode asynchrone pour ne pas bloquer le thread principal.
	 * @param fpc le NPC qui répond
	 * @param player le joueur qui a parlé
	 * @param message le message du joueur
	 * @param profile le profil RP du FPC
	 */
	private void generateAndSendResponse(Npc fpc, Player player, String message, FakePlayerRPProfile profile)
	{
		// Exécuter en asynchrone
		org.l2jmobius.commons.threads.ThreadPool.execute(() ->
		{
			try
			{
				// 1. Récupérer l'historique de conversation
				final List<String> history = FakePlayerMemory.getInstance().getHistory(fpc.getObjectId(), player.getObjectId());
				
				// 2. Récupérer le niveau de relation
				final int relationshipLevel = FakePlayerRelationship.getInstance().getRelationshipLevel(fpc.getObjectId(), player.getObjectId());
				
				// 3. Trouver les informations partageables
				final List<FakePlayerRPProfile.KnowledgeInfo> shareableInfos = findShareableInfos(fpc, player, profile, message, relationshipLevel);
				
				// 4. Construire le prompt LLM complet
				final String prompt = profile.buildLLMPrompt(player.getName(), message, history, relationshipLevel, shareableInfos);
				
				// 5. Appeler Ollama
				final String response = OllamaLLMService.getInstance().generateResponse(prompt);
				
				// 6. Si réponse vide ou erreur → fallback
				if ((response == null) || response.isEmpty() || response.startsWith("Erreur"))
				{
					LOGGER.warning("Erreur LLM pour " + fpc.getName() + " : " + response);
					// TODO: Fallback sur FakePlayerChatData.xml ici si implémenté
					return;
				}
				
				// 7. Ajouter à la mémoire
				FakePlayerMemory.getInstance().addMessage(fpc.getObjectId(), player.getObjectId(), player.getName(), message);
				FakePlayerMemory.getInstance().addMessage(fpc.getObjectId(), player.getObjectId(), fpc.getName(), response);
				
				// 8. Augmenter la relation
				final int relationBonus = calculateRelationshipBonus(shareableInfos);
				if (relationBonus > 0)
				{
					FakePlayerRelationship.getInstance().increaseRelationship(fpc.getObjectId(), player.getObjectId(), relationBonus);
				}
				
				// 9. Marquer les infos comme partagées
				for (FakePlayerRPProfile.KnowledgeInfo info : shareableInfos)
				{
					FakePlayerKnowledge.getInstance().markAsShared(fpc.getObjectId(), player.getObjectId(), info.getId());
				}
				
				// 10. Faire parler le NPC en chat
				broadcastNpcSay(fpc, response);
				
				LOGGER.fine(fpc.getName() + " a répondu : " + response);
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
	 * @param fpc le NPC
	 * @param player le joueur
	 * @param profile le profil RP
	 * @param message le message du joueur
	 * @param relationshipLevel le niveau de relation actuel
	 * @return liste des infos partageables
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
	 * @param sharedInfos les infos partagées
	 * @return bonus de relation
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
	 * @param npc le NPC
	 * @param text le texte à dire
	 */
	private void broadcastNpcSay(Npc npc, String text)
	{
		// Créer le packet de chat
		final CreatureSay cs = new CreatureSay(npc, ChatType.GENERAL, npc.getName(), text);
		
		// Broadcaster aux joueurs proches
		npc.broadcastPacket(cs);
	}
	
	// =========================================================================
	// GESTION DU COOLDOWN
	// =========================================================================
	
	/**
	 * Vérifie si un FPC est en cooldown.
	 * @param npcObjectId l'ObjectId du NPC
	 * @return true si en cooldown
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
	 * @param npcObjectId l'ObjectId du NPC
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