/*
 * ELMOREDEN II — OllamaAutoStarter.java
 * 
 * Démarre automatiquement Ollama au lancement du GameServer
 * si AUTO_START_OLLAMA est activé dans la configuration.
 * 
 * EMPLACEMENT :
 *   gameserver/java/org/l2jmobius/gameserver/ai/fakeplayer/OllamaAutoStarter.java
 */
package org.l2jmobius.gameserver.ai.fakeplayer;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.logging.Logger;

/**
 * Gestionnaire du démarrage automatique d'Ollama.
 * @author Elmoreden II Staff
 */
public class OllamaAutoStarter
{
	private static final Logger LOGGER = Logger.getLogger(OllamaAutoStarter.class.getName());
	
	/**
	 * Démarre Ollama si nécessaire selon la configuration.
	 * Appelé au démarrage du GameServer.
	 */
	public static void start()
	{
		if (!FakePlayerLLMConfig.USE_LLM_SYSTEM)
		{
			LOGGER.info("OllamaAutoStarter: Système LLM désactivé, Ollama non démarré.");
			return;
		}
		
		if (!FakePlayerLLMConfig.AUTO_START_OLLAMA)
		{
			LOGGER.info("OllamaAutoStarter: Démarrage automatique désactivé.");
			return;
		}
		
		LOGGER.info("OllamaAutoStarter: Vérification d'Ollama...");
		
		// Vérifier si Ollama est déjà actif
		if (isOllamaRunning())
		{
			LOGGER.info("  ✅ Ollama est déjà actif.");
			return;
		}
		
		LOGGER.info("  ⚠️  Ollama n'est pas actif. Tentative de démarrage...");
		
		// Lancer le script start-ollama.sh
		try
		{
			final ProcessBuilder pb = new ProcessBuilder("bash", "start-ollama.sh");
			pb.redirectErrorStream(true);
			
			final Process process = pb.start();
			
			// Lire la sortie du script
			try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream())))
			{
				String line;
				while ((line = reader.readLine()) != null)
				{
					LOGGER.info("  [Ollama] " + line);
				}
			}
			
			// Attendre la fin du script
			final int exitCode = process.waitFor();
			
			if (exitCode == 0)
			{
				LOGGER.info("  ✅ Ollama démarré avec succès.");
				
				// Vérifier à nouveau
				if (isOllamaRunning())
				{
					LOGGER.info("  ✅ Ollama répond correctement.");
				}
				else
				{
					LOGGER.warning("  ⚠️  Ollama ne répond pas. Vérifier les logs.");
				}
			}
			else
			{
				LOGGER.warning("  ❌ Erreur lors du démarrage d'Ollama (code " + exitCode + ").");
				LOGGER.warning("     Le système LLM utilisera le fallback XML.");
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("OllamaAutoStarter: Erreur lors du démarrage d'Ollama : " + e.getMessage());
			LOGGER.warning("  Le système LLM utilisera le fallback XML.");
		}
	}
	
	/**
	 * Vérifie si Ollama est actif en testant l'API.
	 * @return true si Ollama répond
	 */
	private static boolean isOllamaRunning()
	{
		try
		{
			final URL url = new URL(FakePlayerLLMConfig.OLLAMA_URL + "/api/version");
			final HttpURLConnection conn = (HttpURLConnection) url.openConnection();
			conn.setRequestMethod("GET");
			conn.setConnectTimeout(2000); // 2 secondes
			conn.setReadTimeout(2000);
			
			final int responseCode = conn.getResponseCode();
			conn.disconnect();
			
			return (responseCode == 200);
		}
		catch (Exception e)
		{
			return false;
		}
	}
}
