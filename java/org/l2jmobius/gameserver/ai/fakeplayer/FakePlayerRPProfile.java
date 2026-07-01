/*
 * ELMOREDEN II — FakePlayerRPProfile.java
 *
 * Représente le profil RP complet d'un Fake Player :
 * identité, personnalité, histoire, style de langage, connaissances.
 */
package org.l2jmobius.gameserver.ai.fakeplayer;

import java.util.ArrayList;
import java.util.List;

/**
 * Profil RP complet d'un Fake Player. Immutable après chargement (thread-safe).
 * @author Elmoreden II Staff
 */
public class FakePlayerRPProfile
{
	// =========================================================================
	// IDENTITÉ
	// =========================================================================
	
	private final String _name;
	private final String _race; // Human, Elf, DarkElf, Orc, Dwarf
	private final String _class; // Warrior, Mage, Rogue, etc.
	private final String _role; // "Marchand d'armes à Giran"
	private final int _age;
	private final String _homeland; // "Giran", "Aden", etc.
	
	// =========================================================================
	// HISTOIRE ET PERSONNALITÉ
	// =========================================================================
	
	private final String _background; // 200-400 mots d'histoire
	private final String _personality; // Description de la personnalité
	private final String _currentGoal; // Objectif actuel du personnage
	private final String _relationships; // Relations avec les factions/races
	private final String _speechStyle; // Style de langage caractéristique
	
	// =========================================================================
	// TRAITS NUMÉRIQUES (0-100)
	// =========================================================================
	
	private final int _friendliness; // 0 = hostile, 100 = très amical
	private final int _talkativeness; // 0 = mutique, 100 = bavard
	private final int _trustfulness; // 0 = méfiant, 100 = confiant
	private final int _humor; // 0 = sérieux, 100 = blagueur
	
	// =========================================================================
	// CONNAISSANCES (informations partageables)
	// =========================================================================
	
	private final List<KnowledgeInfo> _knowledge;
	
	/**
	 * Classe interne représentant une information partageable.
	 */
	public static class KnowledgeInfo
	{
		private final String _id; // "gareth_ant_nest"
		private final int _relationshipRequired; // Niveau de relation requis
		private final String _hint; // Indice pour le joueur
		private final List<String> _keywords; // Mots-clés déclencheurs
		private final String _content; // L'info elle-même
		private final int _relationshipGain; // Bonus de relation si partagée
		private final boolean _requiresKeyword; // true = besoin mot-clé dans message
		
		public KnowledgeInfo(String id, int relationshipRequired, String hint, List<String> keywords, String content, int relationshipGain, boolean requiresKeyword)
		{
			_id = id;
			_relationshipRequired = relationshipRequired;
			_hint = hint;
			_keywords = keywords;
			_content = content;
			_relationshipGain = relationshipGain;
			_requiresKeyword = requiresKeyword;
		}
		
		public String getId()
		{
			return _id;
		}
		
		public int getRelationshipRequired()
		{
			return _relationshipRequired;
		}
		
		public String getHint()
		{
			return _hint;
		}
		
		public List<String> getKeywords()
		{
			return _keywords;
		}
		
		public String getContent()
		{
			return _content;
		}
		
		public int getRelationshipGain()
		{
			return _relationshipGain;
		}
		
		public boolean requiresKeyword()
		{
			return _requiresKeyword;
		}
	}
	
	// =========================================================================
	// CONSTRUCTEUR
	// =========================================================================
	
	public FakePlayerRPProfile(String name, String race, String classType, String role, int age, String homeland, String background, String personality, String currentGoal, String relationships, String speechStyle, int friendliness, int talkativeness, int trustfulness, int humor, List<KnowledgeInfo> knowledge)
	{
		_name = name;
		_race = race;
		_class = classType;
		_role = role;
		_age = age;
		_homeland = homeland;
		_background = background;
		_personality = personality;
		_currentGoal = currentGoal;
		_relationships = relationships;
		_speechStyle = speechStyle;
		_friendliness = Math.max(0, Math.min(100, friendliness));
		_talkativeness = Math.max(0, Math.min(100, talkativeness));
		_trustfulness = Math.max(0, Math.min(100, trustfulness));
		_humor = Math.max(0, Math.min(100, humor));
		_knowledge = knowledge != null ? knowledge : new ArrayList<>();
	}
	
	// =========================================================================
	// CALCUL DE LA PROBABILITÉ DE RÉPONSE
	// =========================================================================
	
	/**
	 * Calcule la probabilité (0-100) que ce FPC réponde à un message. Facteurs : - talkativeness (trait de base) - si le nom du FPC est mentionné → +50% - si des mots-clés de connaissances sont présents → +20%
	 * @param message le message du joueur (en minuscules)
	 * @param isNameMentioned true si le nom du FPC est dans le message
	 * @return probabilité de réponse (0-100)
	 */
	public int getResponseChance(String message, boolean isNameMentioned)
	{
		int chance = _talkativeness;
		
		// Bonus si nom mentionné
		if (isNameMentioned)
		{
			chance += 50;
		}
		
		// Bonus si mots-clés de connaissances présents
		for (KnowledgeInfo info : _knowledge)
		{
			for (String keyword : info.getKeywords())
			{
				if (message.contains(keyword.toLowerCase()))
				{
					chance += 20;
					break; // Un seul bonus même si plusieurs mots-clés matchent
				}
			}
		}
		
		// Limiter à 100
		return Math.min(100, chance);
	}
	
	// =========================================================================
	// GESTION DES CONNAISSANCES
	// =========================================================================
	
	/**
	 * Trouve les informations partageables selon : 1. Le niveau de relation avec le joueur 2. La présence de mots-clés dans le message 3. Si l'info n'a pas déjà été partagée
	 * @param message le message du joueur (en minuscules)
	 * @param relationshipLevel le niveau de relation actuel (0-100)
	 * @param alreadySharedIds les IDs des infos déjà partagées
	 * @return la meilleure info à partager, ou null
	 */
	public KnowledgeInfo findShareableInfo(String message, int relationshipLevel, List<String> alreadySharedIds)
	{
		KnowledgeInfo bestMatch = null;
		int bestScore = 0;
		
		for (KnowledgeInfo info : _knowledge)
		{
			// Déjà partagée ?
			if ((alreadySharedIds != null) && alreadySharedIds.contains(info.getId()))
			{
				continue;
			}
			
			// Niveau de relation insuffisant ?
			if (relationshipLevel < info.getRelationshipRequired())
			{
				continue;
			}
			
			// Si l'info requiert un mot-clé, vérifier sa présence
			if (info.requiresKeyword())
			{
				boolean keywordFound = false;
				int keywordScore = 0;
				
				for (String keyword : info.getKeywords())
				{
					if (message.contains(keyword.toLowerCase()))
					{
						keywordFound = true;
						keywordScore++;
					}
				}
				
				if (!keywordFound)
				{
					continue; // Aucun mot-clé trouvé, skip cette info
				}
				
				// Score = nombre de mots-clés matchés
				if (keywordScore > bestScore)
				{
					bestScore = keywordScore;
					bestMatch = info;
				}
			}
			else
			{
				// Info sans mot-clé requis → peut être partagée directement
				// Priorité aux infos avec niveau de relation le plus élevé
				if (info.getRelationshipRequired() > bestScore)
				{
					bestScore = info.getRelationshipRequired();
					bestMatch = info;
				}
			}
		}
		
		return bestMatch;
	}
	
	// =========================================================================
	// GETTERS
	// =========================================================================
	
	public String getName()
	{
		return _name;
	}
	
	public String getRace()
	{
		return _race;
	}
	
	public String getClassType()
	{
		return _class;
	}
	
	public String getRole()
	{
		return _role;
	}
	
	public int getAge()
	{
		return _age;
	}
	
	public String getHomeland()
	{
		return _homeland;
	}
	
	public String getBackground()
	{
		return _background;
	}
	
	public String getPersonality()
	{
		return _personality;
	}
	
	public String getCurrentGoal()
	{
		return _currentGoal;
	}
	
	public String getRelationships()
	{
		return _relationships;
	}
	
	public String getSpeechStyle()
	{
		return _speechStyle;
	}
	
	public int getFriendliness()
	{
		return _friendliness;
	}
	
	public int getTalkativeness()
	{
		return _talkativeness;
	}
	
	public int getTrustfulness()
	{
		return _trustfulness;
	}
	
	public int getHumor()
	{
		return _humor;
	}
	
	public List<KnowledgeInfo> getKnowledge()
	{
		return new ArrayList<>(_knowledge); // Copie défensive
	}
}