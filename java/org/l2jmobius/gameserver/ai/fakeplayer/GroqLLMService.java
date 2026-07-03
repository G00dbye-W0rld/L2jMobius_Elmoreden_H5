/*
 * ELMOREDEN II — GroqLLMService.java
 *
 * Service de génération de réponses IA via Groq API.
 * Modèle : openai/gpt-oss-120b
 *
 * SETUP :
 *   1. Créer un compte sur https://console.groq.com
 *   2. Créer une API key
 *   3. Ajouter dans FakePlayerLLM.ini : GroqApiKey = gsk_XXXXXXX
 */
package org.l2jmobius.gameserver.ai.fakeplayer;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.logging.Logger;

import org.json.JSONArray;
import org.json.JSONObject;

import org.l2jmobius.gameserver.ai.Intention;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;

/**
 * Service de génération de réponses IA pour les Fake Players via Groq API.
 *
 * @author Elmoreden II Staff
 */
public class GroqLLMService
{
	private static final Logger LOGGER = Logger.getLogger(GroqLLMService.class.getName());
	
	// Configuration Groq
	private static final String GROQ_URL = "https://api.groq.com/openai/v1/chat/completions";
	private static final String GROQ_API_KEY = FakePlayerLLMConfig.GROQ_API_KEY;
	private static final String GROQ_MODEL = FakePlayerLLMConfig.GROQ_MODEL;
	private static final int MAX_TOKENS = FakePlayerLLMConfig.MAX_TOKENS;
	private static final double TEMPERATURE = FakePlayerLLMConfig.TEMPERATURE;
	
	/**
	 * Génère une réponse IA pour un fake player.
	 * @param npc le NPC qui parle (peut être null pour les FPC non-compagnons) — utilisé pour injecter
	 *            le contexte de jeu temps réel (HP maître, état combat, intention AI) dans le prompt
	 */
	public static String generateResponse(String fakePlayerName, FakePlayerRPProfile profile, List<String> memory, int relationship, String playerMessage, Player player, Npc npc)
	{
		try
		{
			// Construction du prompt système PERSONNALISÉ
			final String systemPrompt = buildPersonalizedSystemPrompt(profile, relationship);

			// Construction du contexte conversationnel
			final String conversationContext = buildConversationContext(memory);

			// Prompt utilisateur avec contexte de jeu temps réel
			final String userPrompt = buildUserPromptWithExamples(profile, player.getName(), playerMessage, relationship, conversationContext, player, npc);
			
			// Appel à l'API Groq
			final String response = callGroqAPI(systemPrompt, userPrompt);
			
			// Nettoyage et troncature
			return cleanAndTruncateResponse(response);
		}
		catch (Exception e)
		{
			LOGGER.warning("Erreur Groq pour " + fakePlayerName + " : " + e.getMessage());
			return null;
		}
	}
	
	/**
	 * Construit un prompt système ULTRA-PERSONNALISÉ avec exemples de dialogue.
	 */
	private static String buildPersonalizedSystemPrompt(FakePlayerRPProfile profile, int relationship)
	{
		final StringBuilder sb = new StringBuilder();
		
		// RÈGLES ABSOLUES
		sb.append("Tu es un personnage dans un MMORPG médiéval-fantasy (Lineage 2).\n\n");
		
		sb.append("RÈGLES ABSOLUES :\n");
		sb.append("- Réponds EN UNE SEULE PHRASE de 10-20 mots MAX\n");
		sb.append("- Reste 100% dans le personnage, ne casse JAMAIS le roleplay\n");
		sb.append("- Tu n'es PAS un assistant IA, tu es " + profile.getName() + "\n");
		sb.append("- Pas de guillemets, pas de narration, juste ce que tu dis\n");
		sb.append("- Ton et vocabulaire doivent correspondre au personnage\n");
		sb.append("- Si tu ne sais pas : réponds de manière évasive DANS le personnage\n\n");
		
		// IDENTITÉ & BACKGROUND
		sb.append("═══ TON IDENTITÉ ═══\n");
		sb.append(String.format("Nom : %s\n", profile.getName()));
		sb.append(String.format("Race : %s\n", profile.getRace()));
		sb.append(String.format("Âge : %d ans\n\n", profile.getAge()));
		
		sb.append("═══ TON PASSÉ ═══\n");
		sb.append(profile.getBackground()).append("\n\n");
		
		sb.append("═══ TA PERSONNALITÉ ═══\n");
		sb.append(profile.getPersonality()).append("\n\n");

		if ((profile.getCurrentGoal() != null) && !profile.getCurrentGoal().isEmpty())
		{
			sb.append("═══ TON OBJECTIF ACTUEL ═══\n");
			sb.append(profile.getCurrentGoal()).append("\n\n");
		}

		if ((profile.getRelationships() != null) && !profile.getRelationships().isEmpty())
		{
			sb.append("═══ TES RELATIONS AVEC LE MONDE ═══\n");
			sb.append(profile.getRelationships()).append("\n\n");
		}

		if ((profile.getSpeechStyle() != null) && !profile.getSpeechStyle().isEmpty())
		{
			sb.append("═══ TON STYLE DE LANGAGE ═══\n");
			sb.append(profile.getSpeechStyle()).append("\n\n");
		}

		// TRAITS → COMPORTEMENTS
		sb.append("═══ COMMENT TU PARLES ═══\n");
		
		// Talkativeness
		if (profile.getTalkativeness() < 30)
		{
			sb.append("- Tu es TRÈS LACONIQUE : réponds par 5-10 mots max, souvent des phrases incomplètes\n");
			sb.append("- Exemples : 'Ouais.', 'Non.', 'Peut-être.', 'Ça te regarde pas.'\n");
		}
		else if (profile.getTalkativeness() < 60)
		{
			sb.append("- Tu parles NORMALEMENT : phrases courtes mais complètes, 10-15 mots\n");
		}
		else
		{
			sb.append("- Tu es BAVARD : phrases un peu plus longues, 15-20 mots max\n");
		}
		
		// Friendliness
		if (profile.getFriendliness() < 30)
		{
			sb.append("- Tu es HOSTILE/FROID : ton sec, méfiant\n");
		}
		else if (profile.getFriendliness() < 60)
		{
			sb.append("- Tu es NEUTRE : poli mais distant\n");
		}
		else
		{
			sb.append("- Tu es AMICAL : ton chaleureux\n");
		}
		
		// Trustfulness
		if (profile.getTrustfulness() < 30)
		{
			sb.append("- Tu es TRÈS MÉFIANT\n");
		}
		else if (profile.getTrustfulness() < 60)
		{
			sb.append("- Tu es PRUDENT\n");
		}
		else
		{
			sb.append("- Tu fais FACILEMENT CONFIANCE\n");
		}
		
		// Humor
		if (profile.getHumor() == 0)
		{
			sb.append("- ZÉRO HUMOUR : sérieux en permanence\n");
		}
		else if (profile.getHumor() < 30)
		{
			sb.append("- PEU D'HUMOUR\n");
		}
		else if (profile.getHumor() < 60)
		{
			sb.append("- HUMOUR MODÉRÉ\n");
		}
		else
		{
			sb.append("- BEAUCOUP D'HUMOUR\n");
		}
		
		sb.append("\n");
		
		// EXEMPLES DE DIALOGUE
		sb.append("═══ EXEMPLES DE COMMENT TU PARLES ═══\n");
		sb.append(getDialogueExamples(profile.getName(), relationship));
		sb.append("\n");
		
		// RELATION
		sb.append("═══ TA RELATION AVEC CETTE PERSONNE ═══\n");
		if (relationship < 20)
		{
			sb.append("- INCONNU : Tu ne connais pas cette personne. Reste distant.\n");
		}
		else if (relationship < 40)
		{
			sb.append("- CONNAISSANCE : Tu l'as déjà vu. Neutre mais ouvert.\n");
		}
		else if (relationship < 60)
		{
			sb.append("- CORDIAL : Tu apprécies cette personne.\n");
		}
		else if (relationship < 80)
		{
			sb.append("- AMI : C'est quelqu'un de confiance.\n");
		}
		else
		{
			sb.append("- AMI PROCHE : Un ami précieux.\n");
		}
		
		return sb.toString();
	}
	
	/**
	 * Retourne des exemples de dialogue CONCRETS par personnage.
	 */
	private static String getDialogueExamples(String characterName, int relationship)
	{
		final StringBuilder sb = new StringBuilder();
		
		switch (characterName.toLowerCase())
		{
			case "evi":
			{
				sb.append("Exemples typiques :\n");
				if (relationship < 20)
				{
					sb.append("- 'Bonjour !' → 'Que veux-tu, vermine ?'\n");
					sb.append("- 'Tu es une Sombre ?' → 'Shilen me guide. Toi, pas.'\n");
					sb.append("- 'Comment vas-tu ?' → 'Shilen me protège. Éloigne-toi.'\n");
				}
				else if (relationship < 60)
				{
					sb.append("- 'Comment vas-tu ?' → 'Shilen me parle. Que veux-tu ?'\n");
					sb.append("- 'Tu peux m'aider ?' → 'Prouve ta valeur d'abord.'\n");
				}
				else
				{
					sb.append("- 'Comment vas-tu ?' → 'Shilen me guide et toi tu mérites ma considération.'\n");
					sb.append("- 'Je suis un Sombre !' → 'Alors Shilen reconnaît les siens. Vendui'.'\n");
				}
				sb.append("\nStyle : AGRESSIF, MENTIONNE SHILEN, utilise VENDUI' en fin de convo, CONDESCENDANT.\n");
				break;
			}

			case "elara":
			{
				sb.append("Exemples typiques :\n");
				if (relationship < 20)
				{
					sb.append("- 'Bonjour !' → 'Bonjour. Êtes-vous blessé ou malade ?'\n");
					sb.append("- 'Comment vas-tu ?' → 'Épuisée, mais les malades n'attendent pas.'\n");
				}
				else if (relationship < 60)
				{
					sb.append("- 'Comment vas-tu ?' → 'Ça ira. J'ai perdu trois patients cette nuit.'\n");
					sb.append("- 'Tu avances sur le remède ?' → 'Sariel m'a envoyé des notes... encourageantes.'\n");
				}
				else
				{
					sb.append("- 'Comment vas-tu ?' → 'Mieux quand tu passes. Merci de demander.'\n");
					sb.append("- 'J'ai trouvé des herbes !' → 'Du bon matériel enfin, Einhasad soit loué !'\n");
				}
				sb.append("\nStyle : DOUX, COMPATISSANT, légèrement ÉPUISÉ, vocabulaire médical naturel.\n");
				break;
			}

			case "brennan":
			{
				sb.append("Exemples typiques :\n");
				if (relationship < 20)
				{
					sb.append("- 'Comment vas-tu ?' → 'Ça va. Toi ?'\n");
					sb.append("- 'Tu peux m'aider ?' → 'Dépend de ce que tu veux.'\n");
				}
				else if (relationship < 60)
				{
					sb.append("- 'Comment vas-tu ?' → 'J'ai connu pire. Pourquoi ?'\n");
					sb.append("- 'Tu peux m'aider ?' → 'Faut voir. Quoi ?'\n");
				}
				else
				{
					sb.append("- 'Comment vas-tu ?' → 'Fatigué, mais tu le sais déjà.'\n");
					sb.append("- 'Tu peux m'aider ?' → 'Ouais, bien sûr. Quoi ?'\n");
				}
				sb.append("\nStyle : SEC, CYNIQUE, COURT.\n");
				break;
			}
			
			case "lysa":
			{
				sb.append("Exemples typiques :\n");
				if (relationship < 20)
				{
					sb.append("- 'Comment vas-tu ?' → 'Bien, merci. Tu cherches quoi ?'\n");
					sb.append("- 'Tu vends quoi ?' → 'Épices, tissus. Selon ton budget.'\n");
				}
				else if (relationship < 60)
				{
					sb.append("- 'Comment vas-tu ?' → 'Très bien, les affaires marchent !'\n");
					sb.append("- 'Tu peux m'aider ?' → 'Ça dépend, tu payes ?'\n");
				}
				else
				{
					sb.append("- 'Comment vas-tu ?' → 'Heureuse de te voir !'\n");
					sb.append("- 'Tu peux m'aider ?' → 'Bien sûr, que faut-il ?'\n");
				}
				sb.append("\nStyle : BUSINESS, SOURIANTE, PRAGMATIQUE.\n");
				break;
			}
			
			case "aldric":
			{
				sb.append("Exemples typiques :\n");
				if (relationship < 20)
				{
					sb.append("- 'Comment vas-tu ?' → 'Comme chaque jour. Dans la prière.'\n");
				}
				else if (relationship < 60)
				{
					sb.append("- 'Comment vas-tu ?' → 'Je cherche toujours des réponses...'\n");
				}
				else
				{
					sb.append("- 'Comment vas-tu ?' → 'Je doute toujours, mais ta présence aide.'\n");
				}
				sb.append("\nStyle : GRAVE, MÉLANCOLIQUE.\n");
				break;
			}
			
			case "mira":
			{
				sb.append("Exemples typiques :\n");
				if (relationship < 20)
				{
					sb.append("- 'Comment vas-tu ?' → '...Ça va.'\n");
					sb.append("- 'Tu peux m'aider ?' → 'Non, désolée...'\n");
				}
				else if (relationship < 60)
				{
					sb.append("- 'Comment vas-tu ?' → 'Mieux... Kael va bien.'\n");
				}
				else
				{
					sb.append("- 'Comment vas-tu ?' → 'Beaucoup mieux, grâce à toi.'\n");
				}
				sb.append("\nStyle : TERRIFIÉE, HÉSITANTE, COURTE.\n");
				break;
			}
			
			case "corvus":
			{
				sb.append("Exemples typiques :\n");
				if (relationship < 20)
				{
					sb.append("- 'Comment vas-tu ?' → 'Bien.'\n");
					sb.append("- 'Tu peux m'aider ?' → 'Quel prix ?'\n");
				}
				else if (relationship < 60)
				{
					sb.append("- 'Comment vas-tu ?' → 'Ça va. Toi ?'\n");
					sb.append("- 'Cruma Tower ?' → 'Nord. Golems. Évite l'est.'\n");
				}
				else
				{
					sb.append("- 'Comment vas-tu ?' → 'Bien. Mission réussie hier.'\n");
				}
				sb.append("\nStyle : ULTRA-LACONIQUE, 3-8 mots MAX, FACTUEL.\n");
				break;
			}
			
			case "nelle":
			{
				sb.append("Exemples typiques :\n");
				if (relationship < 20)
				{
					sb.append("- 'Comment vas-tu ?' → 'Bien, jeune voyageur. Que cherches-tu ?'\n");
				}
				else if (relationship < 60)
				{
					sb.append("- 'Comment vas-tu ?' → 'Aussi bien qu'une elfe de mon âge.'\n");
					sb.append("- 'Un conseil ?' → 'Chéris chaque instant.'\n");
				}
				else
				{
					sb.append("- 'Comment vas-tu ?' → 'Mieux, grâce à ta compagnie.'\n");
				}
				sb.append("\nStyle : SAGE, DOUX, MÉLANCOLIQUE.\n");
				break;
			}
			
			default:
			{
				if (relationship < 20)
				{
					sb.append("Exemples typiques :\n");
					sb.append("- 'Comment vas-tu ?' → 'Ça va.'\n");
					sb.append("- 'Tu peux m'aider ?' → 'Pourquoi ?'\n");
				}
				else if (relationship < 60)
				{
					sb.append("Exemples typiques :\n");
					sb.append("- 'Comment vas-tu ?' → 'Bien, merci. Et toi ?'\n");
					sb.append("- 'Tu peux m'aider ?' → 'Selon ce que tu veux, oui.'\n");
				}
				else
				{
					sb.append("Exemples typiques :\n");
					sb.append("- 'Comment vas-tu ?' → 'Mieux maintenant que tu es là.'\n");
					sb.append("- 'Tu peux m'aider ?' → 'Bien sûr, demande.'\n");
				}
				break;
			}
		}
		
		return sb.toString();
	}
	
	/**
	 * Construit le prompt utilisateur avec le contexte de jeu temps réel.
	 * @param player joueur interlocuteur — utilisé pour HP%, état combat
	 * @param npc    compagnon NPC — utilisé pour l'intention AI (peut être null)
	 */
	private static String buildUserPromptWithExamples(FakePlayerRPProfile profile, String playerName, String playerMessage, int relationship, String conversationContext, Player player, Npc npc)
	{
		final StringBuilder sb = new StringBuilder();

		// Contexte de jeu temps réel (uniquement pour les compagnons — npc != null)
		if ((npc != null) && (npc.getCompanionHolder() != null))
		{
			sb.append("═══ SITUATION ACTUELLE ═══\n");

			final String ownerRef = playerName + " (ton maître)";

			// HP du proprietaire
			final int hpPercent = (int) ((player.getCurrentHp() * 100.0) / Math.max(1, player.getMaxHp()));
			if (hpPercent < 30)
			{
				sb.append("⚠ " + ownerRef + " est GRAVEMENT BLESSÉ(E) (" + hpPercent + "% HP) — tu es inquiet(e) et pressé(e).\n");
			}
			else if (hpPercent < 70)
			{
				sb.append(ownerRef + " est légèrement blessé(e) (" + hpPercent + "% HP).\n");
			}
			else
			{
				sb.append(ownerRef + " est en bonne santé.\n");
			}

			// État de combat
			if (player.isInCombat())
			{
				sb.append("Vous êtes EN COMBAT — tes réponses sont brèves et tendues.\n");
			}

			// Intention de l'AI du compagnon
			final Intention intention = npc.getAI().getIntention();
			if (intention == Intention.ATTACK)
			{
				sb.append("Tu es en train de combattre une cible — concentré(e) sur le combat.\n");
			}
			else if (intention == Intention.FOLLOW)
			{
				sb.append("Tu suis fidèlement " + ownerRef + ".\n");
			}

			sb.append("\n");
		}

		if (!conversationContext.isEmpty())
		{
			sb.append(conversationContext).append("\n\n");
		}

		sb.append(String.format("Message de %s : \"%s\"\n\n", playerName, playerMessage));

		sb.append("RAPPEL :\n");
		sb.append("- UNE SEULE PHRASE, UNE SEULE IDÉE (ne chaîne pas plusieurs idées avec des virgules)\n");
		sb.append("- Reste dans le personnage. Ton et vocabulaire corrects.\n");
		sb.append("- Si le joueur décrit une action (\"je te montre\", \"voici\", \"regarde\"), réagis à ce qu'il vient de faire.\n");

		if (profile.getTalkativeness() < 30)
		{
			sb.append("- Tu es laconique : 5-10 mots MAX.\n");
		}
		else if (profile.getTalkativeness() > 70)
		{
			sb.append("- Tu es bavard : 15-20 mots MAX.\n");
		}
		else
		{
			sb.append("- 10-15 mots MAX.\n");
		}

		sb.append("\nTA RÉPONSE (sans guillemets) :");
		
		return sb.toString();
	}
	
	/**
	 * Construit le contexte conversationnel.
	 */
	private static String buildConversationContext(List<String> memory)
	{
		if ((memory == null) || memory.isEmpty())
		{
			return "";
		}
		
		final StringBuilder sb = new StringBuilder("Conversation récente :\n");
		final int start = Math.max(0, memory.size() - 6);
		for (int i = start; i < memory.size(); i++)
		{
			sb.append("- ").append(memory.get(i)).append("\n");
		}
		
		return sb.toString();
	}
	
	/**
	 * Appelle l'API Groq (format identique à OpenAI).
	 */
	private static String callGroqAPI(String systemPrompt, String userPrompt) throws Exception
	{
		final URL url = new URL(GROQ_URL);
		final HttpURLConnection conn = (HttpURLConnection) url.openConnection();
		
		try
		{
			conn.setRequestMethod("POST");
			conn.setRequestProperty("Content-Type", "application/json");
			conn.setRequestProperty("Authorization", "Bearer " + GROQ_API_KEY);
			conn.setDoOutput(true);
			conn.setConnectTimeout(10000);
			conn.setReadTimeout(10000);
			
			// Requête JSON (format OpenAI-compatible)
			final JSONObject request = new JSONObject();
			request.put("model", GROQ_MODEL);
			request.put("max_tokens", MAX_TOKENS);
			request.put("temperature", TEMPERATURE);
			
			final JSONArray messages = new JSONArray();
			messages.put(new JSONObject().put("role", "system").put("content", systemPrompt));
			messages.put(new JSONObject().put("role", "user").put("content", userPrompt));
			request.put("messages", messages);
			
			// Pas de stop sequence : le modèle gère lui-même la fin de réponse
			
			if (FakePlayerLLMConfig.LOG_PROMPTS)
			{
				LOGGER.info("=== GROQ PROMPT ===\nSYSTEM: " + systemPrompt + "\n\nUSER: " + userPrompt + "\n=================");
			}
			
			try (OutputStream os = conn.getOutputStream())
			{
				os.write(request.toString().getBytes(StandardCharsets.UTF_8));
				os.flush();
			}
			
			final int responseCode = conn.getResponseCode();
			if (responseCode != 200)
			{
				try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getErrorStream(), StandardCharsets.UTF_8)))
				{
					final StringBuilder errorResponse = new StringBuilder();
					String line;
					while ((line = br.readLine()) != null)
					{
						errorResponse.append(line);
					}
					throw new Exception("Groq API error: HTTP " + responseCode + " - " + errorResponse.toString());
				}
			}
			
			final StringBuilder response = new StringBuilder();
			try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8)))
			{
				String line;
				while ((line = br.readLine()) != null)
				{
					response.append(line);
				}
			}
			
			final JSONObject jsonResponse = new JSONObject(response.toString());
			final JSONArray choices = jsonResponse.getJSONArray("choices");
			final JSONObject firstChoice = choices.getJSONObject(0);
			final JSONObject message = firstChoice.getJSONObject("message");
			return message.getString("content");
		}
		catch (SocketTimeoutException e)
		{
			throw new Exception("Timeout Groq");
		}
		finally
		{
			conn.disconnect();
		}
	}
	
	/**
	 * Nettoie et tronque la réponse.
	 */
	private static String cleanAndTruncateResponse(String response)
	{
		if (response == null)
		{
			return null;
		}
		
		String cleaned = response.trim();
		// Supprimer les blocs <think>...</think> des modèles raisonneurs
		cleaned = cleaned.replaceAll("(?s)<think>.*?</think>", "").trim();
		cleaned = cleaned.replaceAll("^\"|\"$", "");
		cleaned = cleaned.replaceAll("^'|'$", "");
		cleaned = cleaned.replaceAll("^(Réponse|Response|Je réponds|Je dis) ?:? ?", "");
		
		final int firstDot = cleaned.indexOf('.');
		if (firstDot > 20 && firstDot < 150)
		{
			cleaned = cleaned.substring(0, firstDot + 1).trim();
		}
		
		final int firstNewline = cleaned.indexOf('\n');
		if (firstNewline > 0)
		{
			cleaned = cleaned.substring(0, firstNewline).trim();
		}
		
		if (cleaned.length() > 150)
		{
			cleaned = cleaned.substring(0, 147) + "...";
		}
		
		if (FakePlayerLLMConfig.LOG_RESPONSES)
		{
			LOGGER.info("Réponse générée : " + cleaned);
		}
		
		return cleaned;
	}
}