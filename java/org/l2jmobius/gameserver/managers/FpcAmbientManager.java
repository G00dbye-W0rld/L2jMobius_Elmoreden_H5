/*
 * ELMOREDEN II — FpcAmbientManager.java
 * 
 * Gère les messages ambiants spontanés des FakePlayer passifs.
 * Sans interaction du joueur, les FPC "parlent" périodiquement
 * en /say, donnant vie aux villes.
 * 
 * UTILISATION :
 *   1. Créer ce fichier dans :
 *      org/l2jmobius/gameserver/managers/FpcAmbientManager.java
 *   2. L'appeler depuis FakePlayerChatManager.load() :
 *      FpcAmbientManager.getInstance().start();
 *   3. Parser le fichier FpcAmbientData.xml (voir plus bas)
 * 
 * FONCTIONNEMENT :
 *   - Un scheduler global tourne toutes les 30 secondes.
 *   - Pour chaque FPC passif enregistré, il y a une chance
 *     configurable (%) qu'il dise une phrase en /say.
 *   - Les phrases sont définies dans FpcAmbientData.xml par NPC.
 *   - Seuls les joueurs dans un rayon de 900 unités reçoivent
 *     le message (évite le spam global).
 */
package org.l2jmobius.gameserver.managers;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

import org.w3c.dom.Document;

import org.l2jmobius.Config;
import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.commons.util.IXmlReader;
import org.l2jmobius.commons.util.Rnd;
import org.l2jmobius.gameserver.data.SpawnTable;
import org.l2jmobius.gameserver.data.xml.FakePlayerData;
import org.l2jmobius.gameserver.model.StatSet;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.network.enums.ChatType;
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;

/**
 * Gestionnaire des dialogues ambiants spontanés des FakePlayer passifs.
 * @author Elmoreden II Staff (adapté de FakePlayerChatManager)
 */
public class FpcAmbientManager implements IXmlReader
{
	private static final Logger LOGGER = Logger.getLogger(FpcAmbientManager.class.getName());
	
	/** Rayon de diffusion des messages en /say (en unités L2). */
	private static final int SAY_RADIUS = 1000;
	
	/** Intervalle entre chaque cycle de vérification (en millisecondes). */
	private static final long CHECK_INTERVAL_MS = 45_000L;
	
	/** Chance (sur 100) qu'un FPC parle lors d'un cycle. */
	private static final int SPEAK_CHANCE = 20;
	
	/**
	 * Map : nom du FPC → liste de ses phrases ambiantes. Chargées depuis FpcAmbientData.xml.
	 */
	private final Map<String, List<String>> AMBIENT_LINES = new HashMap<>();
	
	protected FpcAmbientManager()
	{
	}
	
	@Override
	public void load()
	{
		if (!Config.FAKE_PLAYERS_ENABLED)
		{
			return;
		}
		
		AMBIENT_LINES.clear();
		parseDatapackFile("data/FpcAmbientData.xml");
		
		int total = AMBIENT_LINES.values().stream().mapToInt(List::size).sum();
		LOGGER.info(getClass().getSimpleName() + ": Chargé " + AMBIENT_LINES.size() + " FPC ambiants, " + total + " phrases.");
	}
	
	@Override
	public void parseDocument(Document document, File file)
	{
		forEach(document, "list", listNode -> forEach(listNode, "fpcAmbient", node ->
		{
			final StatSet set = new StatSet(parseAttributes(node));
			final String name = set.getString("fpcName", "");
			final String[] lines = set.getString("lines", "").split(";");
			
			if (name.isEmpty() || (lines.length == 0))
			{
				return;
			}
			
			final List<String> lineList = new ArrayList<>();
			for (String line : lines)
			{
				final String trimmed = line.trim();
				if (!trimmed.isEmpty())
				{
					lineList.add(trimmed);
				}
			}
			
			if (!lineList.isEmpty())
			{
				AMBIENT_LINES.put(name, lineList);
			}
		}));
	}
	
	/**
	 * Démarre le scheduler de dialogue ambiant. À appeler depuis FakePlayerChatManager.load().
	 */
	public void start()
	{
		if (!Config.FAKE_PLAYERS_ENABLED || AMBIENT_LINES.isEmpty())
		{
			return;
		}
		
		ThreadPool.scheduleAtFixedRate(this::processCycle, CHECK_INTERVAL_MS, CHECK_INTERVAL_MS);
		
		LOGGER.info(getClass().getSimpleName() + ": Scheduler ambiant démarré (intervalle: " + (CHECK_INTERVAL_MS / 1000) + "s, chance: " + SPEAK_CHANCE + "%).");
	}
	
	/**
	 * Cycle principal : pour chaque FPC enregistré, chance de parler.
	 */
	private void processCycle()
	{
		for (Map.Entry<String, List<String>> entry : AMBIENT_LINES.entrySet())
		{
			final String fpcName = entry.getKey();
			final List<String> lines = entry.getValue();
			
			// Vérification de la chance de parler
			if (Rnd.get(100) >= SPEAK_CHANCE)
			{
				continue;
			}
			
			// Récupération du NPC en jeu
			final int npcId = FakePlayerData.getInstance().getNpcIdByName(fpcName);
			if (npcId <= 0)
			{
				continue;
			}
			
			final var spawn = SpawnTable.getInstance().getAnySpawn(npcId);
			if (spawn == null)
			{
				continue;
			}
			
			final Npc npc = spawn.getLastSpawn();
			if ((npc == null) || !npc.isSpawned())
			{
				continue;
			}
			
			// Vérification qu'il y a des joueurs proches (inutile de parler dans le vide)
			final List<Player> nearbyPlayers = new ArrayList<>();
			World.getInstance().forEachVisibleObjectInRange(npc, Player.class, SAY_RADIUS, nearbyPlayers::add);
			
			if (nearbyPlayers.isEmpty())
			{
				continue;
			}
			
			// Envoi du message en /say
			final String line = lines.get(Rnd.get(lines.size()));
			final CreatureSay packet = new CreatureSay(npc, ChatType.GENERAL, fpcName, line);
			
			for (Player player : nearbyPlayers)
			{
				player.sendPacket(packet);
			}
		}
	}
	
	public static FpcAmbientManager getInstance()
	{
		return SingletonHolder.INSTANCE;
	}
	
	private static class SingletonHolder
	{
		protected static final FpcAmbientManager INSTANCE = new FpcAmbientManager();
	}
}