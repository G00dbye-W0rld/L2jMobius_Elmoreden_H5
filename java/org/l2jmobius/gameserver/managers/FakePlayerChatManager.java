/*
 * Copyright (c) 2013 L2jMobius
 * 
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 * 
 * The above copyright notice and this permission notice shall be
 * included in all copies or substantial portions of the Software.
 * 
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR
 * IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */
package org.l2jmobius.gameserver.managers;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

import org.w3c.dom.Document;

import org.l2jmobius.Config;
import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.commons.util.IXmlReader;
import org.l2jmobius.commons.util.Rnd;
import org.l2jmobius.gameserver.ai.fakeplayer.FakePlayerChatListener;
import org.l2jmobius.gameserver.data.SpawnTable;
import org.l2jmobius.gameserver.data.holders.FakePlayerChatHolder;
import org.l2jmobius.gameserver.data.xml.FakePlayerData;
import org.l2jmobius.gameserver.geoengine.GeoEngine;
import org.l2jmobius.gameserver.model.Spawn;
import org.l2jmobius.gameserver.model.StatSet;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.network.enums.ChatType;
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;

/**
 * @author Mobius
 * @patch Elmoreden II — Intégration LLM intelligent avec fallback XML
 */
public class FakePlayerChatManager implements IXmlReader
{
	private static final Logger LOGGER = Logger.getLogger(FakePlayerChatManager.class.getName());
	
	private static final List<FakePlayerChatHolder> MESSAGES = new ArrayList<>();
	
	// ═════════════════════════════════════════════════════════════
	// CONFIGURATION LLM
	// ═════════════════════════════════════════════════════════════
	
	/** Activer le système LLM (true) ou utiliser uniquement XML (false). */
	private static final boolean USE_LLM_SYSTEM = true;
	
	/** Si LLM échoue, utiliser le fallback XML. */
	private static final boolean FALLBACK_TO_XML = true;
	
	// ═════════════════════════════════════════════════════════════
	// CONFIGURATION COMPORTEMENT (conservée)
	// ═════════════════════════════════════════════════════════════
	
	private static final int MIN_DELAY = 800;
	private static final int MAX_DELAY = 2500;
	private static final int REPLY_DELAY_NAMED_MIN = 600;
	private static final int REPLY_DELAY_NAMED_MAX = 1400;
	private static final int CHAT_LISTEN_RADIUS = 1200;
	private static final int REPLY_CHANCE_PERCENT = 75;
	private static final long REPLY_COOLDOWN_MS = 4000;
	
	private final Map<Integer, Long> _lastReplyTime = new ConcurrentHashMap<>();
	
	// ═════════════════════════════════════════════════════════════
	// CHARGEMENT XML (inchangé)
	// ═════════════════════════════════════════════════════════════
	
	protected FakePlayerChatManager()
	{
		load();
	}
	
	@Override
	public void load()
	{
		if (Config.FAKE_PLAYERS_ENABLED)
		{
			FakePlayerData.getInstance().report();
			if (Config.FAKE_PLAYER_CHAT)
			{
				MESSAGES.clear();
				parseDatapackFile("data/FakePlayerChatData.xml");
				LOGGER.info(getClass().getSimpleName() + ": Loaded " + MESSAGES.size() + " chat templates.");
			}
		}
	}
	
	@Override
	public void parseDocument(Document document, File file)
	{
		forEach(document, "list", listNode -> forEach(listNode, "fakePlayerChat", fakePlayerChatNode ->
		{
			final StatSet set = new StatSet(parseAttributes(fakePlayerChatNode));
			MESSAGES.add(new FakePlayerChatHolder(set.getString("fpcName"), set.getString("searchMethod"), set.getString("searchText"), set.getString("answers")));
		}));
	}
	
	// ═════════════════════════════════════════════════════════════
	// POINT D'ENTREE : chat /all (GENERAL)
	// ═════════════════════════════════════════════════════════════
	
	/**
	 * Appelé depuis Say2.java quand chatType == ChatType.GENERAL. SYSTÈME HYBRIDE : 1. Si USE_LLM_SYSTEM = true → Délègue à FakePlayerChatListener 2. Sinon → Utilise l'ancien système XML
	 */
	public void onGeneralChat(Player player, String text)
	{
		if ((player == null) || (text == null) || text.isEmpty())
		{
			return;
		}
		
		// ────────────────────────────────────────────────────────
		// MODE LLM : Déléguer au système intelligent
		// ────────────────────────────────────────────────────────
		if (USE_LLM_SYSTEM)
		{
			FakePlayerChatListener.getInstance().onPlayerSpeak(player, text);
			return;
		}
		
		// ────────────────────────────────────────────────────────
		// MODE XML : Ancien système (conservé pour compatibilité)
		// ────────────────────────────────────────────────────────
		final String textLower = text.toLowerCase().trim();
		
		// Collecter les FPC talkables dans le rayon
		final List<Npc> nearbyFpc = new ArrayList<>();
		World.getInstance().forEachVisibleObjectInRange(player, Npc.class, CHAT_LISTEN_RADIUS, npc ->
		{
			if (npc.isFakePlayer() && npc.getTemplate().isTalkable())
			{
				nearbyFpc.add(npc);
			}
		});
		
		if (nearbyFpc.isEmpty())
		{
			return;
		}
		
		// Sélection du répondant
		Npc selectedFpc = null;
		boolean nameExplicitlyMentioned = false;
		
		for (Npc fpc : nearbyFpc)
		{
			if (textLower.contains(fpc.getName().toLowerCase()))
			{
				selectedFpc = fpc;
				nameExplicitlyMentioned = true;
				break;
			}
		}
		
		if (selectedFpc == null)
		{
			selectedFpc = getClosestFpc(player, nearbyFpc);
			if (Rnd.get(100) >= REPLY_CHANCE_PERCENT)
			{
				return;
			}
		}
		
		// Anti-spam cooldown
		final long now = System.currentTimeMillis();
		final Long lastReply = _lastReplyTime.get(selectedFpc.getObjectId());
		if ((lastReply != null) && ((now - lastReply) < REPLY_COOLDOWN_MS))
		{
			return;
		}
		_lastReplyTime.put(selectedFpc.getObjectId(), now);
		
		// Programmer la réponse avec délai naturel
		final String fpcName = selectedFpc.getName();
		final int delay = nameExplicitlyMentioned ? Rnd.get(REPLY_DELAY_NAMED_MIN, REPLY_DELAY_NAMED_MAX) : Rnd.get(MIN_DELAY, MAX_DELAY);
		
		ThreadPool.schedule(() -> manageResponce(player, fpcName, textLower), delay);
	}
	
	// ═════════════════════════════════════════════════════════════
	// MÉTHODES VANILLA (conservées pour compatibilité)
	// ═════════════════════════════════════════════════════════════
	
	public void manageChat(Player player, String fpcName, String message)
	{
		ThreadPool.schedule(() -> manageResponce(player, fpcName, message), Rnd.get(MIN_DELAY, MAX_DELAY));
	}
	
	public void manageChat(Player player, String fpcName, String message, int minDelay, int maxDelay)
	{
		ThreadPool.schedule(() -> manageResponce(player, fpcName, message), Rnd.get(minDelay, maxDelay));
	}
	
	/**
	 * Méthode de réponse vanilla basée sur FakePlayerChatData.xml. Utilisée en mode XML pur ou comme fallback si LLM échoue.
	 */
	private void manageResponce(Player player, String fpcName, String message)
	{
		if (player == null)
		{
			return;
		}
		
		final String text = message.toLowerCase();
		
		// Easter egg : "tu me vois ?"
		if (text.contains("tu me vois") || text.contains("tu peux me voir") || text.contains("vous me voyez"))
		{
			final Spawn spawn = SpawnTable.getInstance().getAnySpawn(FakePlayerData.getInstance().getNpcIdByName(fpcName));
			if (spawn != null)
			{
				final Npc npc = spawn.getLastSpawn();
				if (npc != null)
				{
					if (npc.calculateDistance2D(player) < 3000)
					{
						if (GeoEngine.getInstance().canSeeTarget(npc, player) && !player.isInvisible())
						{
							sendChat(player, fpcName, Rnd.nextBoolean() ? "Je ne suis pas aveugle." : Rnd.nextBoolean() ? "Bien sûr que je te vois." : "Oui. Et alors ?");
						}
						else
						{
							sendChat(player, fpcName, Rnd.nextBoolean() ? "Je sais que tu es dans le coin." : Rnd.nextBoolean() ? "Pas en ce moment... où te caches-tu ?" : "Non. Montre-toi.");
						}
					}
					else
					{
						sendChat(player, fpcName, Rnd.nextBoolean() ? "Non, tu es trop loin." : Rnd.nextBoolean() ? "Pas de là où je suis." : "Non.");
					}
					return;
				}
			}
		}
		
		// Parcours des entrées de chat XML
		for (FakePlayerChatHolder chatHolder : MESSAGES)
		{
			if (!chatHolder.getFpcName().equals(fpcName) && !chatHolder.getFpcName().equals("ALL"))
			{
				continue;
			}
			
			switch (chatHolder.getSearchMethod())
			{
				case "EQUALS":
				{
					if (text.equals(chatHolder.getSearchText().get(0)))
					{
						sendChat(player, fpcName, chatHolder.getAnswers().get(Rnd.get(chatHolder.getAnswers().size())));
					}
					break;
				}
				case "STARTS_WITH":
				{
					if (text.startsWith(chatHolder.getSearchText().get(0)))
					{
						sendChat(player, fpcName, chatHolder.getAnswers().get(Rnd.get(chatHolder.getAnswers().size())));
					}
					break;
				}
				case "CONTAINS":
				{
					boolean allFound = true;
					for (String word : chatHolder.getSearchText())
					{
						if (!text.contains(word))
						{
							allFound = false;
						}
					}
					if (allFound)
					{
						sendChat(player, fpcName, chatHolder.getAnswers().get(Rnd.get(chatHolder.getAnswers().size())));
					}
					break;
				}
			}
		}
	}
	
	/**
	 * Envoie la réponse du FPC en chat GENERAL. Utilisée par le système XML et peut servir de fallback au LLM.
	 */
	public void sendChat(Player player, String fpcName, String message)
	{
		final Spawn spawn = SpawnTable.getInstance().getAnySpawn(FakePlayerData.getInstance().getNpcIdByName(fpcName));
		if (spawn != null)
		{
			final Npc npc = spawn.getLastSpawn();
			if (npc != null)
			{
				npc.broadcastPacket(new CreatureSay(npc, ChatType.GENERAL, fpcName, message));
			}
		}
	}
	
	// ═════════════════════════════════════════════════════════════
	// UTILITAIRES
	// ═════════════════════════════════════════════════════════════
	
	private Npc getClosestFpc(Player player, List<Npc> fpcList)
	{
		Npc closest = null;
		double closestDist = Double.MAX_VALUE;
		for (Npc fpc : fpcList)
		{
			final double dist = player.calculateDistance3D(fpc);
			if (dist < closestDist)
			{
				closestDist = dist;
				closest = fpc;
			}
		}
		return closest;
	}
	
	// ═════════════════════════════════════════════════════════════
	// SINGLETON
	// ═════════════════════════════════════════════════════════════
	
	public static FakePlayerChatManager getInstance()
	{
		return SingletonHolder.INSTANCE;
	}
	
	private static class SingletonHolder
	{
		protected static final FakePlayerChatManager INSTANCE = new FakePlayerChatManager();
	}
}