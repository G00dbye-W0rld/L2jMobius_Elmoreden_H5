/*
 * ELMOREDEN II — FakePlayerLLMConfig.java
 * 
 * Classe de configuration pour le système LLM des Fake Players.
 * Lit le fichier config/custom/FakePlayerLLM.ini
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
 * Configuration du système LLM pour les Fake Players.
 * Charge les paramètres depuis config/custom/FakePlayerLLM.ini
 * @author Elmoreden II Staff
 */
public class FakePlayerLLMConfig
{
	private static final Logger LOGGER = Logger.getLogger(FakePlayerLLMConfig.class.getName());
	
	// Chemin du fichier de configuration
	private static final String CONFIG_FILE = "config/custom/FakePlayerLLM.ini";
	
	// ═════════════════════════════════════════════════════════════
	// ACTIVATION DU SYSTÈME
	// ═════════════════════════════════════════════════════════════
	
	public static boolean USE_LLM_SYSTEM;
	public static boolean FALLBACK_TO_XML;
	
	// ═════════════════════════════════════════════════════════════
	// DÉMARRAGE AUTOMATIQUE OLLAMA
	// ═════════════════════════════════════════════════════════════
	
	public static boolean AUTO_START_OLLAMA;
	public static boolean AUTO_INSTALL_OLLAMA;
	public static String OLLAMA_MODEL;
	
	// ═════════════════════════════════════════════════════════════
	// CONFIGURATION OLLAMA
	// ═════════════════════════════════════════════════════════════
	
	public static String OLLAMA_URL;
	public static int OLLAMA_TIMEOUT_MS;
	public static int MAX_TOKENS;
	public static double TEMPERATURE;
	public static int CONTEXT_SIZE;
	
	// ═════════════════════════════════════════════════════════════
	// COMPORTEMENT DES FAKE PLAYERS
	// ═════════════════════════════════════════════════════════════
	
	public static int CHAT_LISTEN_RADIUS;
	public static boolean REQUIRE_NAME_MENTION;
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
	public static boolean LOG_PROBABILITY;
	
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
			
			// Activation du système
			USE_LLM_SYSTEM = Boolean.parseBoolean(properties.getProperty("UseLLMSystem", "true"));
			FALLBACK_TO_XML = Boolean.parseBoolean(properties.getProperty("FallbackToXML", "true"));
			
			// Démarrage Ollama
			AUTO_START_OLLAMA = Boolean.parseBoolean(properties.getProperty("AutoStartOllama", "true"));
			AUTO_INSTALL_OLLAMA = Boolean.parseBoolean(properties.getProperty("AutoInstallOllama", "false"));
			OLLAMA_MODEL = properties.getProperty("OllamaModel", "qwen2.5:1.5b");
			
			// Configuration Ollama
			OLLAMA_URL = properties.getProperty("OllamaURL", "http://127.0.0.1:11434");
			OLLAMA_TIMEOUT_MS = Integer.parseInt(properties.getProperty("OllamaTimeoutMs", "5000"));
			MAX_TOKENS = Integer.parseInt(properties.getProperty("MaxTokens", "150"));
			TEMPERATURE = Double.parseDouble(properties.getProperty("Temperature", "0.9"));
			CONTEXT_SIZE = Integer.parseInt(properties.getProperty("ContextSize", "1024"));
			
			// Comportement
			CHAT_LISTEN_RADIUS = Integer.parseInt(properties.getProperty("ChatListenRadius", "1200"));
			REQUIRE_NAME_MENTION = Boolean.parseBoolean(properties.getProperty("RequireNameMention", "true"));
			REPLY_CHANCE_PERCENT = Integer.parseInt(properties.getProperty("ReplyChancePercent", "0"));
			REPLY_COOLDOWN_MS = Long.parseLong(properties.getProperty("ReplyCooldownMs", "4000"));
			REPLY_DELAY_NAMED_MIN = Integer.parseInt(properties.getProperty("ReplyDelayNamedMin", "600"));
			REPLY_DELAY_NAMED_MAX = Integer.parseInt(properties.getProperty("ReplyDelayNamedMax", "1400"));
			
			// Mémoire
			MEMORY_MAX_MESSAGES = Integer.parseInt(properties.getProperty("MemoryMaxMessages", "10"));
			MEMORY_TIMEOUT_MINUTES = Integer.parseInt(properties.getProperty("MemoryTimeoutMinutes", "10"));
			DEFAULT_RELATIONSHIP_LEVEL = Integer.parseInt(properties.getProperty("DefaultRelationshipLevel", "50"));
			RELATIONSHIP_BONUS_BASE = Integer.parseInt(properties.getProperty("RelationshipBonusBase", "2"));
			
			// Base de données
			AUTO_CREATE_TABLES = Boolean.parseBoolean(properties.getProperty("AutoCreateTables", "true"));
			TABLE_RELATIONSHIPS = properties.getProperty("TableRelationships", "fake_player_relationships");
			TABLE_SHARED_INFO = properties.getProperty("TableSharedInfo", "fake_player_shared_info");
			
			// Debug
			LOG_PROMPTS = Boolean.parseBoolean(properties.getProperty("LogPrompts", "false"));
			LOG_RESPONSES = Boolean.parseBoolean(properties.getProperty("LogResponses", "true"));
			LOG_PROBABILITY = Boolean.parseBoolean(properties.getProperty("LogProbability", "false"));
			
			LOGGER.info("FakePlayerLLMConfig: Configuration chargée depuis " + CONFIG_FILE);
			LOGGER.info("  - Système LLM : " + (USE_LLM_SYSTEM ? "ACTIVÉ" : "DÉSACTIVÉ"));
			LOGGER.info("  - Fallback XML : " + (FALLBACK_TO_XML ? "ACTIVÉ" : "DÉSACTIVÉ"));
			LOGGER.info("  - Auto-start Ollama : " + (AUTO_START_OLLAMA ? "OUI" : "NON"));
			LOGGER.info("  - Modèle : " + OLLAMA_MODEL);
		}
		catch (Exception e)
		{
			LOGGER.warning("FakePlayerLLMConfig: Erreur lors du chargement de " + CONFIG_FILE + " : " + e.getMessage());
			LOGGER.warning("Utilisation des valeurs par défaut.");
			loadDefaults();
		}
	}
	
	/**
	 * Charge les valeurs par défaut si le fichier INI n'existe pas.
	 */
	private static void loadDefaults()
	{
		USE_LLM_SYSTEM = true;
		FALLBACK_TO_XML = true;
		AUTO_START_OLLAMA = true;
		AUTO_INSTALL_OLLAMA = false;
		OLLAMA_MODEL = "qwen2.5:1.5b";
		OLLAMA_URL = "http://127.0.0.1:11434";
		OLLAMA_TIMEOUT_MS = 5000;
		MAX_TOKENS = 150;
		TEMPERATURE = 0.9;
		CONTEXT_SIZE = 1024;
		CHAT_LISTEN_RADIUS = 1200;
		REQUIRE_NAME_MENTION = true;
		REPLY_CHANCE_PERCENT = 0;
		REPLY_COOLDOWN_MS = 4000L;
		REPLY_DELAY_NAMED_MIN = 600;
		REPLY_DELAY_NAMED_MAX = 1400;
		MEMORY_MAX_MESSAGES = 10;
		MEMORY_TIMEOUT_MINUTES = 10;
		DEFAULT_RELATIONSHIP_LEVEL = 50;
		RELATIONSHIP_BONUS_BASE = 2;
		AUTO_CREATE_TABLES = true;
		TABLE_RELATIONSHIPS = "fake_player_relationships";
		TABLE_SHARED_INFO = "fake_player_shared_info";
		LOG_PROMPTS = false;
		LOG_RESPONSES = true;
		LOG_PROBABILITY = false;
	}
}
