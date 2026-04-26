/*
 * ELMOREDEN II — OllamaLLMService.java
 * 
 * Service de communication avec Ollama LLM pour générer des réponses
 * RP intelligentes pour les Fake Players.
 * 
 * FONCTIONNALITÉS :
 *   - Communication HTTP avec Ollama (localhost:11434)
 *   - Cache intelligent pour éviter les requêtes répétitives
 *   - Gestion d'erreurs robuste (fallback si Ollama down)
 *   - Appels asynchrones (ThreadPool) pour ne pas bloquer le serveur
 *   - Nettoyage automatique des réponses
 * 
 * UTILISATION :
 *   String response = OllamaLLMService.getInstance().generateResponse(prompt);
 */
package org.l2jmobius.gameserver.ai.fakeplayer;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.json.JSONObject;

/**
 * Service singleton de communication avec Ollama LLM. Thread-safe, avec cache et gestion d'erreurs.
 * @author Elmoreden II Staff
 */
public class OllamaLLMService
{
	private static final Logger LOGGER = Logger.getLogger(OllamaLLMService.class.getName());
	
	// =========================================================================
	// CONFIGURATION
	// =========================================================================
	
	/** URL de l'API Ollama (serveur local). */
	private static final String OLLAMA_URL = "http://127.0.0.1:11434/api/generate";
	
	/** Modèle LLM à utiliser. */
	private static final String MODEL = "qwen2.5:1.5b";
	
	/** Timeout de connexion (3 secondes). */
	private static final int CONNECT_TIMEOUT = 3000;
	
	/** Timeout de lecture (5 secondes - les réponses sont rapides). */
	private static final int READ_TIMEOUT = 5000;
	
	/** Température de génération (0.8 = créatif mais cohérent). */
	private static final double TEMPERATURE = 0.8;
	
	/** Nombre maximum de tokens générés (80 = ~2 phrases courtes). */
	private static final int MAX_TOKENS = 250;
	
	/** Taille du contexte (512 tokens = 5-10 messages, économie RAM). */
	private static final int CONTEXT_SIZE = 512;
	
	// =========================================================================
	// CACHE
	// =========================================================================
	
	/**
	 * Cache des réponses récentes (prompt → réponse). Évite de régénérer la même réponse pour le même prompt. Expiration : 10 minutes.
	 */
	private final Map<String, CachedResponse> _cache = new ConcurrentHashMap<>();
	
	/** Durée de vie d'une entrée de cache (10 minutes). */
	private static final long CACHE_EXPIRATION_MS = TimeUnit.MINUTES.toMillis(10);
	
	/** Taille maximale du cache (évite la fuite mémoire). */
	private static final int MAX_CACHE_SIZE = 100;
	
	/**
	 * Classe interne pour stocker une réponse en cache avec son timestamp.
	 */
	private static class CachedResponse
	{
		final String response;
		final long timestamp;
		
		CachedResponse(String response)
		{
			this.response = response;
			this.timestamp = System.currentTimeMillis();
		}
		
		boolean isExpired()
		{
			return (System.currentTimeMillis() - timestamp) > CACHE_EXPIRATION_MS;
		}
	}
	
	// =========================================================================
	// MÉTHODES PUBLIQUES
	// =========================================================================
	
	/**
	 * Génère une réponse RP à partir d'un prompt. Utilise le cache si disponible, sinon appelle Ollama. ATTENTION : Cette méthode est SYNCHRONE (bloquante). Pour un appel asynchrone, utiliser CompletableFuture ou ThreadPool.
	 * @param prompt le prompt complet construit par FakePlayerRPProfile
	 * @return la réponse générée par le LLM, ou null en cas d'erreur
	 */
	public String generateResponse(String prompt)
	{
		if ((prompt == null) || prompt.isEmpty())
		{
			LOGGER.warning("Prompt vide fourni à OllamaLLMService.");
			return null;
		}
		
		// Étape 1 : Vérifier le cache
		final String cacheKey = prompt.hashCode() + ""; // Simple hash comme clé
		final CachedResponse cached = _cache.get(cacheKey);
		
		if ((cached != null) && !cached.isExpired())
		{
			LOGGER.fine("Réponse trouvée en cache pour prompt #" + cacheKey);
			return cached.response;
		}
		
		// Étape 2 : Cache manquant ou expiré → appel à Ollama
		final String response = callOllama(prompt);
		
		// Étape 3 : Mise en cache si succès
		if (response != null)
		{
			addToCache(cacheKey, response);
		}
		
		return response;
	}
	
	/**
	 * Vide le cache manuellement (utile pour tests ou rechargement de config).
	 */
	public void clearCache()
	{
		_cache.clear();
		LOGGER.info("Cache Ollama vidé.");
	}
	
	/**
	 * Vérifie qu'Ollama est accessible et fonctionnel.
	 * @return true si Ollama répond, false sinon
	 */
	public boolean isOllamaAvailable()
	{
		final String testPrompt = "Test";
		final String response = callOllama(testPrompt);
		return response != null;
	}
	
	// =========================================================================
	// MÉTHODES PRIVÉES
	// =========================================================================
	
	/**
	 * Envoie une requête HTTP POST à Ollama et retourne la réponse du LLM. Gestion robuste des erreurs avec logging détaillé.
	 * @param prompt le texte du prompt à envoyer au LLM
	 * @return la réponse générée par le LLM, ou null en cas d'erreur
	 */
	private String callOllama(String prompt)
	{
		HttpURLConnection conn = null;
		
		try
		{
			// Étape 1 : Ouvrir la connexion HTTP
			final URL url = new URL(OLLAMA_URL);
			conn = (HttpURLConnection) url.openConnection();
			conn.setRequestMethod("POST");
			conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
			conn.setConnectTimeout(CONNECT_TIMEOUT);
			conn.setReadTimeout(READ_TIMEOUT);
			conn.setDoOutput(true);
			
			// Étape 2 : Construire le JSON de la requête
			final JSONObject requestJson = new JSONObject();
			requestJson.put("model", MODEL);
			requestJson.put("prompt", prompt);
			requestJson.put("stream", false); // Pas de streaming
			
			// Options de génération
			final JSONObject options = new JSONObject();
			options.put("temperature", TEMPERATURE);
			options.put("max_tokens", MAX_TOKENS);
			options.put("top_p", 0.9);
			options.put("num_ctx", CONTEXT_SIZE);
			requestJson.put("options", options);
			
			// Étape 3 : Envoyer la requête
			final byte[] requestBytes = requestJson.toString().getBytes(StandardCharsets.UTF_8);
			try (OutputStream os = conn.getOutputStream())
			{
				os.write(requestBytes);
				os.flush();
			}
			
			// Étape 4 : Lire la réponse HTTP
			final int responseCode = conn.getResponseCode();
			if (responseCode != 200)
			{
				LOGGER.warning("Ollama a renvoyé le code HTTP " + responseCode);
				return null;
			}
			
			final StringBuilder responseBuilder = new StringBuilder();
			try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8)))
			{
				String line;
				while ((line = br.readLine()) != null)
				{
					responseBuilder.append(line);
				}
			}
			
			// Étape 5 : Parser le JSON de réponse
			final JSONObject responseJson = new JSONObject(responseBuilder.toString());
			final String generatedText = responseJson.optString("response", "");
			
			if (generatedText.isEmpty())
			{
				LOGGER.warning("Ollama a renvoyé une réponse vide.");
				return null;
			}
			
			// Étape 6 : Nettoyer et retourner
			return cleanResponse(generatedText);
		}
		catch (java.net.SocketTimeoutException e)
		{
			LOGGER.log(Level.WARNING, "Timeout lors de la connexion à Ollama (serveur surchargé ?)", e);
			return null;
		}
		catch (java.net.ConnectException e)
		{
			LOGGER.log(Level.WARNING, "Impossible de se connecter à Ollama (service arrêté ?)", e);
			return null;
		}
		catch (Exception e)
		{
			LOGGER.log(Level.SEVERE, "Erreur lors de l'appel à Ollama", e);
			return null;
		}
		finally
		{
			if (conn != null)
			{
				conn.disconnect();
			}
		}
	}
	
	/**
	 * Nettoie la réponse du LLM en supprimant : - Les espaces multiples - Les retours à la ligne excessifs - Les balises de formatage (**, -, etc.) - Les préfixes type "Réponse :" ou "Gareth :"
	 * @param text la réponse brute du LLM
	 * @return la réponse nettoyée, prête à être affichée en jeu
	 */
	private String cleanResponse(String text)
	{
		if ((text == null) || text.isEmpty())
		{
			return "";
		}
		
		String cleaned = text.trim();
		
		// Suppression des balises Markdown (**, *, -, etc.)
		cleaned = cleaned.replaceAll("\\*\\*", "");
		cleaned = cleaned.replaceAll("\\*", "");
		cleaned = cleaned.replaceAll("^-\\s+", "");
		
		// Suppression des préfixes type "Réponse :" ou "Gareth :"
		cleaned = cleaned.replaceAll("^(Réponse|TA RÉPONSE)\\s*:\\s*", "");
		cleaned = cleaned.replaceAll("^[A-Z][a-z]+\\s*:\\s*", "");
		
		// Suppression des espaces multiples
		cleaned = cleaned.replaceAll("\\s+", " ");
		
		// Suppression des retours à la ligne excessifs
		cleaned = cleaned.replaceAll("\\n{3,}", "\n\n");
		
		// Limitation de la longueur (sécurité)
		if (cleaned.length() > 300)
		{
			cleaned = cleaned.substring(0, 297) + "...";
		}
		
		return cleaned.trim();
	}
	
	/**
	 * Ajoute une réponse au cache. Si le cache est plein, supprime les entrées les plus anciennes.
	 * @param key la clé du cache (hash du prompt)
	 * @param response la réponse à stocker
	 */
	private void addToCache(String key, String response)
	{
		// Nettoyage du cache si plein
		if (_cache.size() >= MAX_CACHE_SIZE)
		{
			cleanOldCacheEntries();
		}
		
		_cache.put(key, new CachedResponse(response));
	}
	
	/**
	 * Supprime les entrées de cache expirées. Si le cache est toujours plein après nettoyage, supprime 20% des entrées les plus anciennes.
	 */
	private void cleanOldCacheEntries()
	{
		// Suppression des entrées expirées
		_cache.entrySet().removeIf(entry -> entry.getValue().isExpired());
		
		// Si toujours plein, supprimer les 20 plus vieilles entrées
		if (_cache.size() >= MAX_CACHE_SIZE)
		{
			_cache.entrySet().stream().sorted((e1, e2) -> Long.compare(e1.getValue().timestamp, e2.getValue().timestamp)).limit(20).forEach(entry -> _cache.remove(entry.getKey()));
		}
	}
	
	// =========================================================================
	// SINGLETON
	// =========================================================================
	
	public static OllamaLLMService getInstance()
	{
		return SingletonHolder.INSTANCE;
	}
	
	private static class SingletonHolder
	{
		protected static final OllamaLLMService INSTANCE = new OllamaLLMService();
	}
}