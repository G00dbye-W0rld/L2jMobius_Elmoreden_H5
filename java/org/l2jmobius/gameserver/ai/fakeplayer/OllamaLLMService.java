/*
 * ELMOREDEN II — OllamaLLMService.java
 * 
 * Service HTTP pour communiquer avec Ollama (LLM local).
 * 
 * EMPLACEMENT :
 *   gameserver/java/org/l2jmobius/gameserver/ai/fakeplayer/OllamaLLMService.java
 */
package org.l2jmobius.gameserver.ai.fakeplayer;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

import org.json.JSONObject;

/**
 * Service singleton pour appeler Ollama via HTTP.
 * @author Elmoreden II Staff
 */
public class OllamaLLMService
{
	private static final Logger LOGGER = Logger.getLogger(OllamaLLMService.class.getName());
	
	// Cache des réponses récentes (prompt → réponse)
	private final Map<String, CachedResponse> _cache = new ConcurrentHashMap<>();
	
	// Durée de vie du cache (millisecondes)
	private static final long CACHE_EXPIRY_MS = 600_000L; // 10 minutes
	
	// Taille max du cache
	private static final int MAX_CACHE_SIZE = 100;
	
	// ═════════════════════════════════════════════════════════════
	// GÉNÉRATION DE RÉPONSE
	// ═════════════════════════════════════════════════════════════
	
	/**
	 * Génère une réponse via Ollama pour un prompt donné. Utilise le cache si disponible.
	 * @param prompt le prompt complet
	 * @return la réponse générée, ou null si erreur
	 */
	public String generateResponse(String prompt)
	{
		if ((prompt == null) || prompt.isEmpty())
		{
			return null;
		}
		
		// Vérifier le cache
		final CachedResponse cached = _cache.get(prompt);
		if ((cached != null) && !cached.isExpired())
		{
			if (FakePlayerLLMConfig.LOG_RESPONSES)
			{
				LOGGER.fine("Réponse trouvée dans le cache.");
			}
			return cached.response;
		}
		
		// Appeler Ollama
		final String response = callOllama(prompt);
		
		// Mettre en cache si succès
		if ((response != null) && !response.isEmpty())
		{
			cacheResponse(prompt, response);
		}
		
		return response;
	}
	
	/**
	 * Appelle Ollama via HTTP POST.
	 * @param prompt le prompt
	 * @return la réponse, ou null si erreur
	 */
	private String callOllama(String prompt)
	{
		HttpURLConnection conn = null;
		try
		{
			// Préparer la requête
			final URL url = new URL(FakePlayerLLMConfig.OLLAMA_URL + "/api/generate");
			conn = (HttpURLConnection) url.openConnection();
			conn.setRequestMethod("POST");
			conn.setRequestProperty("Content-Type", "application/json");
			conn.setDoOutput(true);
			conn.setConnectTimeout(FakePlayerLLMConfig.OLLAMA_TIMEOUT_MS);
			conn.setReadTimeout(FakePlayerLLMConfig.OLLAMA_TIMEOUT_MS);
			
			// Construire le JSON
			final JSONObject json = new JSONObject();
			json.put("model", FakePlayerLLMConfig.OLLAMA_MODEL);
			json.put("prompt", prompt);
			json.put("stream", false);
			
			final JSONObject options = new JSONObject();
			options.put("num_predict", FakePlayerLLMConfig.MAX_TOKENS);
			options.put("temperature", FakePlayerLLMConfig.TEMPERATURE);
			options.put("num_ctx", FakePlayerLLMConfig.CONTEXT_SIZE);
			json.put("options", options);
			
			// Envoyer la requête
			try (OutputStream os = conn.getOutputStream())
			{
				os.write(json.toString().getBytes("UTF-8"));
				os.flush();
			}
			
			// Lire la réponse
			final int responseCode = conn.getResponseCode();
			if (responseCode != 200)
			{
				LOGGER.warning("Ollama a retourné le code HTTP " + responseCode);
				return null;
			}
			
			final StringBuilder response = new StringBuilder();
			try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8")))
			{
				String line;
				while ((line = br.readLine()) != null)
				{
					response.append(line);
				}
			}
			
			// Parser la réponse JSON
			final JSONObject responseJson = new JSONObject(response.toString());
			final String generatedText = responseJson.optString("response", "");
			
			// Nettoyer et retourner
			final String cleaned = cleanResponse(generatedText);
			
			if (FakePlayerLLMConfig.LOG_RESPONSES && (cleaned != null) && !cleaned.isEmpty())
			{
				LOGGER.info("Réponse Ollama : " + cleaned);
			}
			
			return cleaned;
		}
		catch (java.net.SocketTimeoutException e)
		{
			LOGGER.warning("Timeout lors de la connexion à Ollama (serveur surchargé ?)");
			return null;
		}
		catch (Exception e)
		{
			LOGGER.warning("Erreur lors de l'appel à Ollama : " + e.getMessage());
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
	 * Nettoie la réponse générée. Retire les marqueurs Markdown, les espaces superflus, etc.
	 */
	private String cleanResponse(String response)
	{
		if ((response == null) || response.isEmpty())
		{
			return null;
		}
		
		String cleaned = response.trim();
		
		// Retirer les backticks Markdown
		cleaned = cleaned.replace("```", "");
		
		// Retirer les guillemets au début/fin
		if (cleaned.startsWith("\"") && cleaned.endsWith("\""))
		{
			cleaned = cleaned.substring(1, cleaned.length() - 1);
		}
		
		// Retirer les préfixes courants
		cleaned = cleaned.replaceFirst("^(Réponse|Response|Answer)\\s*:\\s*", "");
		
		return cleaned.trim();
	}
	
	// ═════════════════════════════════════════════════════════════
	// GESTION DU CACHE
	// ═════════════════════════════════════════════════════════════
	
	/**
	 * Met une réponse en cache.
	 */
	private void cacheResponse(String prompt, String response)
	{
		// Nettoyer le cache si trop grand
		if (_cache.size() >= MAX_CACHE_SIZE)
		{
			cleanCache();
		}
		
		_cache.put(prompt, new CachedResponse(response));
	}
	
	/**
	 * Nettoie les entrées expirées du cache.
	 */
	private void cleanCache()
	{
		_cache.entrySet().removeIf(entry -> entry.getValue().isExpired());
	}
	
	/**
	 * Vide complètement le cache (admin/debug).
	 */
	public void clearCache()
	{
		_cache.clear();
		LOGGER.info("Cache Ollama vidé.");
	}
	
	// ═════════════════════════════════════════════════════════════
	// CLASSE INTERNE : CACHED RESPONSE
	// ═════════════════════════════════════════════════════════════
	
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
			return (System.currentTimeMillis() - timestamp) > CACHE_EXPIRY_MS;
		}
	}
	
	// ═════════════════════════════════════════════════════════════
	// SINGLETON
	// ═════════════════════════════════════════════════════════════
	
	public static OllamaLLMService getInstance()
	{
		return SingletonHolder.INSTANCE;
	}
	
	private static class SingletonHolder
	{
		protected static final OllamaLLMService INSTANCE = new OllamaLLMService();
	}
}