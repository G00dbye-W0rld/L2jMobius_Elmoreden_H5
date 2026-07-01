/*
 * ELMOREDEN II — FakePlayerProfileData.java
 * 
 * Charge les profils RP des Fake Players depuis le fichier XML profiles.xml.
 * Singleton thread-safe accessible via getInstance().
 * 
 * EMPLACEMENT :
 *   gameserver/java/org/l2jmobius/gameserver/data/xml/FakePlayerProfileData.java
 * 
 * FONCTIONNEMENT :
 *   1. Parse gameserver/data/fakeplayers/profiles.xml au démarrage
 *   2. Crée des objets FakePlayerRPProfile pour chaque <profile>
 *   3. Stocke dans une Map (nom → profil)
 *   4. Fournit accès via getProfile(name)
 */
package org.l2jmobius.gameserver.data.xml;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

import org.w3c.dom.Document;
import org.w3c.dom.Node;

import org.l2jmobius.commons.util.IXmlReader;
import org.l2jmobius.gameserver.ai.fakeplayer.FakePlayerRPProfile;
import org.l2jmobius.gameserver.ai.fakeplayer.FakePlayerRPProfile.KnowledgeInfo;
import org.l2jmobius.gameserver.model.StatSet;

/**
 * Gestionnaire de chargement des profils RP des Fake Players.
 * @author Elmoreden II Staff
 */
public class FakePlayerProfileData implements IXmlReader
{
	private static final Logger LOGGER = Logger.getLogger(FakePlayerProfileData.class.getName());
	
	/** Map des profils chargés (nom → profil). Thread-safe. */
	private final Map<String, FakePlayerRPProfile> _profiles = new ConcurrentHashMap<>();
	/** Map des profils dynamiques (compagnons, etc.) — vérifiée en priorité. */
	private final Map<String, FakePlayerRPProfile> _dynamicProfiles = new ConcurrentHashMap<>();
	
	/**
	 * Constructeur privé (singleton).
	 */
	protected FakePlayerProfileData()
	{
		load();
	}
	
	@Override
	public void load()
	{
		_profiles.clear();
		parseDatapackDirectory("data/fakeplayers", false);
		LOGGER.info(getClass().getSimpleName() + ": Chargé " + _profiles.size() + " profils RP.");
	}
	
	@Override
	public void parseDocument(Document doc, File f)
	{
		forEach(doc, "list", listNode -> forEach(listNode, "profile", profileNode ->
		{
			final FakePlayerRPProfile profile = parseProfile(profileNode);
			if (profile != null)
			{
				_profiles.put(profile.getName(), profile);
			}
		}));
	}
	
	/**
	 * Parse un nœud <profile> et retourne un objet FakePlayerRPProfile.
	 * @param profileNode le nœud XML <profile>
	 * @return le profil parsé, ou null en cas d'erreur
	 */
	private FakePlayerRPProfile parseProfile(Node profileNode)
	{
		try
		{
			// Attributs du <profile>
			final StatSet attrs = new StatSet(parseAttributes(profileNode));
			final String name = attrs.getString("name");
			
			// Initialisation des variables
			String race = "";
			String classType = "";
			String role = "";
			int age = 0;
			String homeland = "";
			String background = "";
			String personality = "";
			String currentGoal = "";
			String relationships = "";
			String speechStyle = "";
			final List<KnowledgeInfo> knowledge = new ArrayList<>();
			
			// Traits numériques (valeurs par défaut)
			int friendliness = 50;
			int talkativeness = 50;
			int trustfulness = 50;
			int humor = 50;
			
			// Parcours des enfants du <profile>
			for (Node child = profileNode.getFirstChild(); child != null; child = child.getNextSibling())
			{
				if (child.getNodeType() != Node.ELEMENT_NODE)
				{
					continue;
				}
				
				final String nodeName = child.getNodeName();
				final String nodeValue = child.getTextContent().trim();
				
				switch (nodeName)
				{
					case "race":
						race = nodeValue;
						break;
					case "class":
						classType = nodeValue;
						break;
					case "role":
						role = nodeValue;
						break;
					case "age":
						age = Integer.parseInt(nodeValue);
						break;
					case "homeland":
						homeland = nodeValue;
						break;
					case "background":
						background = nodeValue;
						break;
					case "personality":
						personality = nodeValue;
						break;
					case "currentGoal":
						currentGoal = nodeValue;
						break;
					case "relationships":
						relationships = nodeValue;
						break;
					case "speechStyle":
						speechStyle = nodeValue;
						break;
					case "talkativeness":
						talkativeness = Integer.parseInt(nodeValue);
						break;
					case "friendliness":
						friendliness = Integer.parseInt(nodeValue);
						break;
					case "trustfulness":
						trustfulness = Integer.parseInt(nodeValue);
						break;
					case "humor":
						humor = Integer.parseInt(nodeValue);
						break;
					case "traits":
					{
						final StatSet traits = parseTraitsToStatSet(child);
						friendliness = traits.getInt("friendliness", friendliness);
						talkativeness = traits.getInt("talkativeness", talkativeness);
						trustfulness = traits.getInt("trustfulness", trustfulness);
						humor = traits.getInt("humor", humor);
						break;
					}
					case "knowledge":
					{
						// Parse les connaissances
						parseKnowledge(child, knowledge);
						break;
					}
				}
			}
			
			// Création du profil
			return new FakePlayerRPProfile(name, race, classType, role, age, homeland, background, personality, currentGoal, relationships, speechStyle, friendliness, talkativeness, trustfulness, humor, knowledge);
		}
		catch (Exception e)
		{
			LOGGER.warning("Erreur lors du parsing d'un profil : " + e.getMessage());
			e.printStackTrace();
			return null;
		}
	}
	
	/**
	 * Parse le nœud <traits> et retourne un StatSet.
	 * @param traitsNode le nœud <traits>
	 * @return StatSet contenant les traits
	 */
	private StatSet parseTraitsToStatSet(Node traitsNode)
	{
		final StatSet traits = new StatSet();
		
		for (Node child = traitsNode.getFirstChild(); child != null; child = child.getNextSibling())
		{
			if (child.getNodeType() != Node.ELEMENT_NODE)
			{
				continue;
			}
			
			final String traitName = child.getNodeName();
			final String traitValue = child.getTextContent().trim();
			
			try
			{
				traits.set(traitName, Integer.parseInt(traitValue));
			}
			catch (NumberFormatException e)
			{
				LOGGER.warning("Valeur invalide pour le trait " + traitName + " : " + traitValue);
			}
		}
		
		return traits;
	}
	
	/**
	 * Parse le nœud <knowledge> et ajoute les infos à la liste.
	 * @param knowledgeNode le nœud <knowledge>
	 * @param knowledgeList la liste où ajouter les infos
	 */
	private void parseKnowledge(Node knowledgeNode, List<KnowledgeInfo> knowledgeList)
	{
		for (Node infoNode = knowledgeNode.getFirstChild(); infoNode != null; infoNode = infoNode.getNextSibling())
		{
			if (infoNode.getNodeType() != Node.ELEMENT_NODE)
			{
				continue;
			}
			
			if (!infoNode.getNodeName().equals("info"))
			{
				continue;
			}
			
			try
			{
				// Attributs de <info>
				final StatSet infoAttrs = new StatSet(parseAttributes(infoNode));
				final String id = infoAttrs.getString("id");
				final String revealCondition = infoAttrs.getString("reveal_condition");
				final boolean requiresKeyword = infoAttrs.getBoolean("requires_keyword", true);
				
				// Parse reveal_condition (format: "relationship_50")
				final int relationshipRequired = parseRelationshipRequirement(revealCondition);
				
				// Enfants de <info>
				String hint = "";
				final List<String> keywords = new ArrayList<>();
				String content = "";
				int relationshipGain = 0;
				
				for (Node child = infoNode.getFirstChild(); child != null; child = child.getNextSibling())
				{
					if (child.getNodeType() != Node.ELEMENT_NODE)
					{
						continue;
					}
					
					final String childName = child.getNodeName();
					final String childValue = child.getTextContent().trim();
					
					switch (childName)
					{
						case "hint":
							hint = childValue;
							break;
						case "keywords":
						{
							// Parse les mots-clés (séparés par ;)
							final String[] keywordArray = childValue.split(";");
							for (String kw : keywordArray)
							{
								final String trimmed = kw.trim();
								if (!trimmed.isEmpty())
								{
									keywords.add(trimmed);
								}
							}
							break;
						}
						case "content":
							content = childValue;
							break;
						case "relationship_gain":
							relationshipGain = Integer.parseInt(childValue);
							break;
					}
				}
				
				// Création de l'objet KnowledgeInfo
				final KnowledgeInfo info = new KnowledgeInfo(id, relationshipRequired, hint, keywords, content, relationshipGain, requiresKeyword);
				knowledgeList.add(info);
			}
			catch (Exception e)
			{
				LOGGER.warning("Erreur lors du parsing d'une info : " + e.getMessage());
			}
		}
	}
	
	/**
	 * Parse une condition de révélation (format: "relationship_50").
	 * @param condition la chaîne de condition
	 * @return le niveau de relation requis
	 */
	private int parseRelationshipRequirement(String condition)
	{
		if ((condition == null) || condition.isEmpty())
		{
			return 0;
		}
		
		try
		{
			// Format : "relationship_50"
			if (condition.startsWith("relationship_"))
			{
				final String levelStr = condition.substring("relationship_".length());
				return Integer.parseInt(levelStr);
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("Format de condition invalide : " + condition);
		}
		
		return 0;
	}
	
	/**
	 * Enregistre un profil dynamique (compagnon personnel). Écrase tout profil existant de même nom.
	 */
	public void registerDynamicProfile(String name, FakePlayerRPProfile profile)
	{
		_dynamicProfiles.put(name, profile);
	}
	
	/**
	 * Supprime un profil dynamique.
	 */
	public void unregisterDynamicProfile(String name)
	{
		_dynamicProfiles.remove(name);
	}
	
	/**
	 * Retourne le profil d'un Fake Player par son nom. Les profils dynamiques (compagnons) ont priorité sur les profils XML statiques.
	 * @param name le nom du FPC (ex: "Brennan")
	 * @return le profil, ou null si introuvable
	 */
	public FakePlayerRPProfile getProfile(String name)
	{
		final FakePlayerRPProfile dynamic = _dynamicProfiles.get(name);
		return dynamic != null ? dynamic : _profiles.get(name);
	}
	
	/**
	 * Retourne tous les profils chargés.
	 * @return map des profils
	 */
	public Map<String, FakePlayerRPProfile> getAllProfiles()
	{
		return new ConcurrentHashMap<>(_profiles); // Copie défensive
	}
	
	/**
	 * Recharge les profils depuis le XML.
	 */
	public void reload()
	{
		load();
	}
	
	public static FakePlayerProfileData getInstance()
	{
		return SingletonHolder.INSTANCE;
	}
	
	private static class SingletonHolder
	{
		protected static final FakePlayerProfileData INSTANCE = new FakePlayerProfileData();
	}
}