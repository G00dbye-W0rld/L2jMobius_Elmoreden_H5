/*
 * ELMOREDEN II — FakePlayerLLMConfig.java
 * 
 * Classe de configuration pour le système LLM des Fake Players.
 * VERSION GROQ (Ollama supprimé)
 * 
 * EMPLACEMENT :
 *   gameserver/java/org/l2jmobius/gameserver/ai/fakeplayer/FakePlayerLLMConfig.java
 */
package org.l2jmobius.gameserver.ai.fakeplayer;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.Properties;
import java.util.logging.Logger;

/**
 * Configuration du système LLM pour les Fake Players. Charge les paramètres depuis config/Custom/FakePlayerLLM.ini
 * @author Elmoreden II Staff
 */
public class FakePlayerLLMConfig
{
	private static final Logger LOGGER = Logger.getLogger(FakePlayerLLMConfig.class.getName());
	
	// Chemin du fichier de configuration
	private static final String CONFIG_FILE = "./config/Custom/FakePlayerLLM.ini";
	
	// ═════════════════════════════════════════════════════════════
	// ACTIVATION DU SYSTÈME
	// ═════════════════════════════════════════════════════════════
	
	public static boolean USE_LLM_SYSTEM;
	
	// ═════════════════════════════════════════════════════════════
	// CONFIGURATION GROQ
	// ═════════════════════════════════════════════════════════════
	
	public static String GROQ_API_KEY;
	public static String GROQ_MODEL;
	public static int MAX_TOKENS;
	public static double TEMPERATURE;
	
	// ═════════════════════════════════════════════════════════════
	// COMPORTEMENT DES FAKE PLAYERS
	// ═════════════════════════════════════════════════════════════
	
	public static int CHAT_LISTEN_RADIUS;
	public static int REPLY_CHANCE_PERCENT;
	public static long REPLY_COOLDOWN_MS;
	public static int REPLY_DELAY_NAMED_MIN;
	public static int REPLY_DELAY_NAMED_MAX;
	
	// ═════════════════════════════════════════════════════════════
	// MÉMOIRE ET RELATIONS
	// ═════════════════════════════════════════════════════════════
	
	public static int MEMORY_MAX_MESSAGES;
	public static int MEMORY_TIMEOUT_MINUTES;
	public static int DEFAULT_RELATIONSHIP_LEVEL;
	public static int RELATIONSHIP_BONUS_BASE;
	
	// ═════════════════════════════════════════════════════════════
	// BASE DE DONNÉES
	// ═════════════════════════════════════════════════════════════
	
	public static boolean AUTO_CREATE_TABLES;
	public static String TABLE_RELATIONSHIPS;
	public static String TABLE_SHARED_INFO;
	
	// ═════════════════════════════════════════════════════════════
	// DEBUG & LOGS
	// ═════════════════════════════════════════════════════════════
	
	public static boolean LOG_PROMPTS;
	public static boolean LOG_RESPONSES;
	
	// ═════════════════════════════════════════════════════════════
	// CHARGEMENT
	// ═════════════════════════════════════════════════════════════
	
	/**
	 * Charge la configuration depuis le fichier INI.
	 */
	public static void load()
	{
		final File configFile = new File(CONFIG_FILE);
		
		if (!configFile.exists())
		{
			LOGGER.warning("FakePlayerLLMConfig: Fichier " + CONFIG_FILE + " introuvable. Utilisation des valeurs par défaut.");
			loadDefaults();
			return;
		}
		
		final Properties properties = new Properties();
		
		try (InputStream input = new FileInputStream(configFile))
		{
			properties.load(input);
			
			// ═══════════════════════════════════════════════════════
			// ACTIVATION
			// ═══════════════════════════════════════════════════════
			
			USE_LLM_SYSTEM = Boolean.parseBoolean(properties.getProperty("LLMSystemEnabled", "true"));
			
			// ═══════════════════════════════════════════════════════
			// GROQ CONFIG
			// ═══════════════════════════════════════════════════════
			
			GROQ_API_KEY = properties.getProperty("GroqApiKey", "");
			GROQ_MODEL = properties.getProperty("GroqModel", "llama-3.3-70b-versatile");
			MAX_TOKENS = Integer.parseInt(properties.getProperty("MaxTokens", "120"));
			TEMPERATURE = Double.parseDouble(properties.getProperty("Temperature", "0.7"));
			
			// ═══════════════════════════════════════════════════════
			// COMPORTEMENT
			// ═══════════════════════════════════════════════════════
			
			CHAT_LISTEN_RADIUS = Integer.parseInt(properties.getProperty("ChatListenRadius", "1500"));
			REPLY_CHANCE_PERCENT = Integer.parseInt(properties.getProperty("ReplyChancePercent", "0"));
			REPLY_COOLDOWN_MS = Long.parseLong(properties.getProperty("ReplyCooldownMS", "10000"));
			REPLY_DELAY_NAMED_MIN = Integer.parseInt(properties.getProperty("ReplyDelayNamedMin", "600"));
			REPLY_DELAY_NAMED_MAX = Integer.parseInt(properties.getProperty("ReplyDelayNamedMax", "1400"));
			
			// ═══════════════════════════════════════════════════════
			// MÉMOIRE & RELATIONS
			// ═══════════════════════════════════════════════════════
			
			MEMORY_MAX_MESSAGES = Integer.parseInt(properties.getProperty("MemoryMaxMessages", "20"));
			MEMORY_TIMEOUT_MINUTES = Integer.parseInt(properties.getProperty("MemoryTimeoutMinutes", "60"));
			DEFAULT_RELATIONSHIP_LEVEL = Integer.parseInt(properties.getProperty("DefaultRelationshipLevel", "0"));
			RELATIONSHIP_BONUS_BASE = Integer.parseInt(properties.getProperty("RelationshipBonusBase", "1"));
			
			// ═══════════════════════════════════════════════════════
			// BASE DE DONNÉES
			// ═══════════════════════════════════════════════════════
			
			AUTO_CREATE_TABLES = Boolean.parseBoolean(properties.getProperty("AutoCreateTables", "true"));
			TABLE_RELATIONSHIPS = properties.getProperty("TableRelationships", "fake_player_relationships");
			TABLE_SHARED_INFO = properties.getProperty("TableSharedInfo", "fake_player_shared_info");
			
			// ═══════════════════════════════════════════════════════
			// DEBUG
			// ═══════════════════════════════════════════════════════
			
			LOG_PROMPTS = Boolean.parseBoolean(properties.getProperty("LogPrompts", "false"));
			LOG_RESPONSES = Boolean.parseBoolean(properties.getProperty("LogResponses", "true"));
			
			// ═══════════════════════════════════════════════════════
			// VALIDATION & CONFIRMATION
			// ═══════════════════════════════════════════════════════
			
			if (USE_LLM_SYSTEM && ((GROQ_API_KEY == null) || GROQ_API_KEY.isEmpty()))
			{
				LOGGER.severe("FakePlayerLLMConfig: ERREUR - Système LLM activé mais GroqApiKey manquante !");
				LOGGER.severe("  -> Ajoutez votre clé API dans " + CONFIG_FILE);
				LOGGER.severe("  -> Obtenez une clé gratuite sur https://console.groq.com");
				USE_LLM_SYSTEM = false;
			}
			
			LOGGER.info("FakePlayerLLMConfig: Configuration chargée depuis " + CONFIG_FILE);
			LOGGER.info("  - Système LLM : " + (USE_LLM_SYSTEM ? "ACTIVÉ" : "DÉSACTIVÉ"));
			if (USE_LLM_SYSTEM)
			{
				LOGGER.info("  - Groq API Key : " + maskApiKey(GROQ_API_KEY));
				LOGGER.info("  - Modèle : " + GROQ_MODEL);
				LOGGER.info("  - Max Tokens : " + MAX_TOKENS);
				LOGGER.info("  - Temperature : " + TEMPERATURE);
			}
			LOGGER.info("  - Rayon d'écoute : " + CHAT_LISTEN_RADIUS);
			LOGGER.info("  - Cooldown : " + REPLY_COOLDOWN_MS + "ms");
		}
		catch (Exception e)
		{
			LOGGER.severe("FakePlayerLLMConfig: Erreur lors du chargement de " + CONFIG_FILE);
			e.printStackTrace();
			loadDefaults();
		}
	}
	
	/**
	 * Masque la clé API pour les logs (affiche seulement les 8 premiers caractères).
	 */
	private static String maskApiKey(String apiKey)
	{
		if ((apiKey == null) || (apiKey.length() < 12))
		{
			return "***";
		}
		return apiKey.substring(0, 8) + "*********************";
	}
	
	/**
	 * Charge les valeurs par défaut.
	 */
	private static void loadDefaults()
	{
		LOGGER.info("FakePlayerLLMConfig: Chargement des valeurs par défaut.");
		
		// Activation
		USE_LLM_SYSTEM = false; // Désactivé par défaut si pas de config
		
		// Groq config
		GROQ_API_KEY = "";
		GROQ_MODEL = "llama-3.3-70b-versatile";
		MAX_TOKENS = 120;
		TEMPERATURE = 0.7;
		
		// Comportement
		CHAT_LISTEN_RADIUS = 1500;
		REPLY_CHANCE_PERCENT = 0;
		REPLY_COOLDOWN_MS = 10000;
		REPLY_DELAY_NAMED_MIN = 600;
		REPLY_DELAY_NAMED_MAX = 1400;
		
		// Mémoire & relations
		MEMORY_MAX_MESSAGES = 20;
		MEMORY_TIMEOUT_MINUTES = 60;
		DEFAULT_RELATIONSHIP_LEVEL = 0;
		RELATIONSHIP_BONUS_BASE = 1;
		
		// Base de données
		AUTO_CREATE_TABLES = true;
		TABLE_RELATIONSHIPS = "fake_player_relationships";
		TABLE_SHARED_INFO = "fake_player_shared_info";
		
		// Debug
		LOG_PROMPTS = false;
		LOG_RESPONSES = true;
		
		LOGGER.info("  - Système LLM : " + (USE_LLM_SYSTEM ? "ACTIVÉ" : "DÉSACTIVÉ"));
		LOGGER.info("  - Modèle : " + GROQ_MODEL);
	}
}