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
package custom.events.Marche;

import java.io.File;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import org.w3c.dom.Document;
import org.w3c.dom.Node;

import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.commons.time.SchedulingPattern;
import org.l2jmobius.commons.time.TimeUtil;
import org.l2jmobius.commons.util.IXmlReader;
import org.l2jmobius.gameserver.model.Location;
import org.l2jmobius.gameserver.model.StatSet;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.network.enums.ChatType;
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;
import org.l2jmobius.gameserver.util.Broadcast;

import ai.AbstractNpcAI;

/**
 * Le Marché Itinérant des Lanternes Rouges Événement qui spawn des marchands spéciaux à Heine, Rune ou Giran aléatoirement
 * @author Harda
 */
public final class Marche extends AbstractNpcAI
{
	// Enum pour les villes
	private enum City
	{
		HEINE("Heine", 111400, 220600, -3664, 2000),
		RUNE("Rune", 43835, -47749, -792, 2000),
		GIRAN("Giran", 83400, 147943, -3404, 2000);
		
		private final String name;
		private final int centerX;
		private final int centerY;
		private final int centerZ;
		private final int radius;
		
		City(String name, int x, int y, int z, int radius)
		{
			this.name = name;
			this.centerX = x;
			this.centerY = y;
			this.centerZ = z;
			this.radius = radius;
		}
		
		public String getName()
		{
			return name;
		}
		
		public int getCenterX()
		{
			return centerX;
		}
		
		public int getCenterY()
		{
			return centerY;
		}
		
		public int getCenterZ()
		{
			return centerZ;
		}
		
		public int getRadius()
		{
			return radius;
		}
	}
	
	// Configuration des marchands avec ville(s) autorisée(s)
	private static class MerchantConfig
	{
		int npcId;
		Location heineLocation;
		Location runeLocation;
		Location giranLocation;
		boolean canSpawnInHeine;
		boolean canSpawnInRune;
		boolean canSpawnInGiran;
		boolean canSpeak;
		
		MerchantConfig(int npcId, Location heine, Location rune, Location giran, boolean inHeine, boolean inRune, boolean inGiran, boolean speak)
		{
			this.npcId = npcId;
			this.heineLocation = heine;
			this.runeLocation = rune;
			this.giranLocation = giran;
			this.canSpawnInHeine = inHeine;
			this.canSpawnInRune = inRune;
			this.canSpawnInGiran = inGiran;
			this.canSpeak = speak;
		}
	}
	
	// Configuration de tous les marchands
	private static final MerchantConfig[] MERCHANTS =
	{
		// Marchands présents dans TOUTES les villes
		new MerchantConfig(85110, // SACHS Agent de Change
			new Location(110053, 220233, -3664, 11273), // Heine
			new Location(37251, -38123, -3640, 59486), // Rune
			new Location(82502, 149536, -3464, 46638), // Giran
			true, true, true, true // Partout + peut parler
		),
		new MerchantConfig(85103, // LANTERNE
			new Location(111737, 220735, -3664, 53988), // Heine
			new Location(36976, -38951, -3600, 16384), // Rune
			new Location(82424, 149585, -3464, 46638), // Giran
			true, true, true, true // Partout + peut parler
		),
		new MerchantConfig(85103, // LANTERNE
			new Location(112117, 220445, -3664, 53988), // Heine
			new Location(36873, -38581, -3640, 16384), // Rune
			new Location(82218, 148783, -3464, 46638), // Giran
			true, true, true, true // Partout + peut parler
		),
		new MerchantConfig(85103, // LANTERNE
			new Location(111027, 220686, -3664, 53988), // Heine
			new Location(37350, -38110, -3640, 16384), // Rune
			new Location(82213, 148416, -3464, 46638), // Giran
			true, true, true, true // Partout + peut parler
		),
		new MerchantConfig(85103, // LANTERNE
			new Location(110641, 220412, -3664, 53988), // Heine
			new Location(37539, -38480, -3600, 16384), // Rune
			new Location(82532, 147756, -3464, 46638), // Giran
			true, true, true, true // Partout + peut parler
		),
		new MerchantConfig(85115, // MARLAY Marchand de potion
			new Location(112081, 220603, -3664, 39237), // Heine
			new Location(37484, -38624, -3600, 19947), // Rune
			new Location(82217, 148531, -3464, 0), // Giran
			true, true, true, true // Partout + peut parler
		),
		new MerchantConfig(85101, // FERGUS Marchand de Recette
			new Location(111833, 220205, -3664, 6839), new Location(37102, -38933, -3600, 21220), new Location(82210, 148707, -3464, 0), true, true, true, false // Partout + ne parle pas
		),
		
		// Marchands UNIQUEMENT à Heine (ville portuaire = contrebande)
		new MerchantConfig(85114, // HEPHE Marchand d'armes illégales
			new Location(111952, 220704, -3664, 43605), null, null, // Pas de position Rune/Giran
			true, false, false, false // Heine seulement
		),
		new MerchantConfig(85102, // MARKARIOS esclavagiste
			new Location(110781, 220622, -3664, 58498), null, null, true, false, false, true // Heine seulement + peut parler
		),
		
		// Marchands UNIQUEMENT à Rune (ville noble = objets rares)
		new MerchantConfig(85113, // KARL Accessoires
			null, // Pas de position Heine
			new Location(37064, -38341, -3640, 56264), null, // Pas de position Giran
			false, true, false, true // Rune seulement + peut parler
		),
		new MerchantConfig(85112, // PIERI Palefrenier
			null, new Location(37322, -38833, -3600, 0), null, false, true, false, true // Rune seulement + peut parler
		),
		new MerchantConfig(85118, // Echange Ketra
			null, new Location(37573, -37967, -3640, 51353), null, false, true, false, true // Rune seulement + peut parler
		),
		// Marchands UNIQUEMENT à Giran (grande cité commerciale = trafic)
		new MerchantConfig(85111, // ELON Trafiquant de capsules
			null, null, new Location(82611, 147740, -3464, 16383), false, false, true, true // Giran seulement + peut parler
		),
		new MerchantConfig(85116, // SEPHURA Cosmétique
			null, null, new Location(82028, 149589, -3464, 51562), false, false, true, true // Giran seulement + peut parler
		),
		new MerchantConfig(85117, // Echange Selmahum
			null, null, new Location(81924, 148298, -3464, 51929), false, false, true, true // Giran seulement + peut parler
		)// ,
		
		// Marchands dans PLUSIEURS villes (mais pas toutes)
		// new MerchantConfig(, // Marchand de potions (Heine + Giran)
		// new Location(112119, 220792, -3664, 38679), null, new Location(83400, 148050, -3404, 8192), true, false, true, false // Heine + Giran seulement
		// ),
		// new MerchantConfig(90007, // Guilde des Assassins (Rune + Giran)
		// null, new Location(43700, -47700, -792, 24576), new Location(83500, 147900, -3404, 24576), false, true, true, false // Rune + Giran seulement
		// )
	};
	
	// Messages d'ambiance aléatoires
	private static final String[] MERCHANT_PHRASES_COMMON =
	{
		"Tout s'achète ici... même l'oubli.",
		"Les chaînes qui libèrent, les potions qui enchaînent...",
		"Approchez, voyageurs. La nuit cache bien des merveilles.",
		"Les lanternes rouges n'éclairent que pour ceux qui osent.",
		"Vos adenas valent leur pesant d'âmes ici."
	};
	
	// Messages spécifiques à Heine (ville portuaire, contrebande)
	private static final String[] MERCHANT_PHRASES_HEINE =
	{
		"Les navires apportent plus que des marchandises aux quais d'Heine...",
		"Le sel de la mer cache bien des secrets interdits.",
		"Sur les canaux, tout finit par couler... ou flotter vers nous."
	};
	
	// Messages spécifiques à Rune (ville noble, luxe)
	private static final String[] MERCHANT_PHRASES_RUNE =
	{
		"Les nobles de Rune ont des goûts... particuliers.",
		"Dans l'ombre des tours, le sang bleu se mêle à l'or noir.",
		"La noblesse cache ses vices derrière des paravents de soie."
	};
	
	// Messages spécifiques à Giran (grande cité commerciale, trafic)
	private static final String[] MERCHANT_PHRASES_GIRAN =
	{
		"Malgré la Pestilence les affaires sont florissantes ! ",
		"Les allées marchandes de Giran cachent bien plus que des épices...",
		"L'or de Giran achète ce que le fer ne peut obtenir."
	};
	
	// Configuration temporelle
	private static final long EVENT_DURATION = 4 * 60 * 60 * 1000; // 4 heures
	private static final long ANNOUNCE_INTERVAL = 60 * 60 * 1000; // 1 heure
	private static final int MAX_ANNOUNCES = 3;
	
	// État de l'événement
	private volatile boolean _eventActive = false;
	private volatile int _announceCount = 0;
	private volatile City _currentCity = null;
	private volatile ScheduledFuture<?> _despawnTask = null;
	private volatile ScheduledFuture<?> _announceTask = null;
	private volatile ScheduledFuture<?> _ambientTask = null;
	private final Set<Npc> _spawnedMerchants = ConcurrentHashMap.newKeySet();
	private final ReentrantReadWriteLock _eventLock = new ReentrantReadWriteLock();
	
	private Marche()
	{
		
		for (MerchantConfig merchant : MERCHANTS)
		{
			addStartNpc(merchant.npcId);
			addTalkId(merchant.npcId);
		}
		
		loadConfig();
	}
	
	/**
	 * Charge la configuration XML pour les horaires d'événements
	 */
	private void loadConfig()
	{
		new IXmlReader()
		{
			@Override
			public void load()
			{
				try
				{
					parseDatapackFile("data/scripts/custom/events/Marche/config.xml");
				}
				catch (Exception e)
				{
					LOGGER.warning("Marche: Could not load config file: " + e.getMessage());
				}
			}
			
			@Override
			public void parseDocument(Document doc, File f)
			{
				final AtomicInteger count = new AtomicInteger(0);
				forEach(doc, "event", eventNode ->
				{
					final StatSet att = new StatSet(parseAttributes(eventNode));
					final String name = att.getString("name");
					
					for (Node node = eventNode.getFirstChild(); node != null; node = node.getNextSibling())
					{
						if ("schedule".equals(node.getNodeName()))
						{
							final StatSet attributes = new StatSet(parseAttributes(node));
							final String pattern = attributes.getString("pattern");
							if ((pattern != null) && !pattern.isEmpty())
							{
								try
								{
									final SchedulingPattern schedulingPattern = new SchedulingPattern(pattern);
									final StatSet params = new StatSet();
									params.set("Name", name);
									params.set("SchedulingPattern", pattern);
									
									final long delay = schedulingPattern.getDelayToNextFromNow();
									getTimers().addTimer("Schedule" + count.incrementAndGet(), params, delay + 5000, null, null);
									
									LOGGER.info("Event " + name + " scheduled at " + TimeUtil.getDateTimeString(System.currentTimeMillis() + delay));
								}
								catch (Exception e)
								{
									LOGGER.warning("Marche: Invalid scheduling pattern: " + pattern);
								}
							}
						}
					}
				});
			}
		}.load();
	}
	
	/**
	 * Démarre l'événement du marché nocturne dans une ville aléatoire
	 */
	private void startMarcheEvent()
	{
		_eventLock.writeLock().lock();
		try
		{
			if (_eventActive)
			{
				LOGGER.warning("Marche: Event already active!");
				return;
			}
			
			_eventActive = true;
			_announceCount = 0;
			
			// Choisir aléatoirement entre les 3 villes
			City[] cities = City.values();
			_currentCity = cities[getRandom(cities.length)];
			
			// Annonce globale du début avec la ville
			String openingMessage = getOpeningMessage(_currentCity);
			Broadcast.toAllOnlinePlayers(openingMessage);
			
			// Spawn des marchands dans la ville choisie
			spawnMerchants();
			
			// Annonce locale pour les joueurs dans la ville
			ThreadPool.schedule(() -> sendLocalMessage("Le marché nocturne ouvre ses étals. Approchez, si vous l'osez..."), 5000);
			
			// Planifier les tâches
			_despawnTask = ThreadPool.schedule(() -> stopMarcheEvent(), EVENT_DURATION);
			_announceTask = ThreadPool.schedule(() -> sendHourlyAnnouncement(), ANNOUNCE_INTERVAL);
			
			// Messages d'ambiance toutes les 10 minutes
			scheduleAmbientMessages();
			
			LOGGER.info("Marche: Event started in " + _currentCity.getName() + " - " + _spawnedMerchants.size() + " merchants spawned");
		}
		finally
		{
			_eventLock.writeLock().unlock();
		}
	}
	
	/**
	 * Génère le message d'ouverture selon la ville
	 * @param city
	 * @return
	 */
	private String getOpeningMessage(City city)
	{
		switch (city)
		{
			case HEINE:
				return "Les lanternes rouges s'allument sur les canaux d'Heine... Le sang, la soie et les chaînes se vendent à prix d'or ce soir.";
			case RUNE:
				return "Des ombres se glissent sur le port de Rune... Les Lanternes Rouges illuminent les quais.";
			case GIRAN:
				return "Le cœur de Giran bat au rythme des Lanternes Rouges... Le marché nocturne ouvre ses portes.";
			default:
				return "Les Lanternes Rouges s'allument dans la nuit...";
		}
	}
	
	/**
	 * Génère le message de fermeture selon la ville
	 * @param city
	 * @return
	 */
	private String getClosingMessage(City city)
	{
		switch (city)
		{
			case HEINE:
				return "Les lanternes de Heine s'éteignent une à une... Ne restent que les chaînes rouillées.";
			case RUNE:
				return "Le port de Rune replonge dans l'obscurité... Le marché nocturne n'est plus qu'un murmure.";
			case GIRAN:
				return "Les allées de Giran retrouvent leur calme... Les Lanternes Rouges s'évanouissent jusqu'à la prochaine lune.";
			default:
				return "Les Lanternes Rouges s'éteignent...";
		}
	}
	
	/**
	 * Spawn tous les marchands dans la ville actuelle
	 */
	private void spawnMerchants()
	{
		if (_currentCity == null)
		{
			return;
		}
		
		for (MerchantConfig merchant : MERCHANTS)
		{
			// Vérifier si le marchand peut spawn dans cette ville
			boolean canSpawn = ((_currentCity == City.HEINE) && merchant.canSpawnInHeine) || ((_currentCity == City.RUNE) && merchant.canSpawnInRune) || ((_currentCity == City.GIRAN) && merchant.canSpawnInGiran);
			
			if (!canSpawn)
			{
				continue;
			}
			
			// Récupérer la bonne location selon la ville
			Location spawnLoc = null;
			switch (_currentCity)
			{
				case HEINE:
					spawnLoc = merchant.heineLocation;
					break;
				case RUNE:
					spawnLoc = merchant.runeLocation;
					break;
				case GIRAN:
					spawnLoc = merchant.giranLocation;
					break;
			}
			
			if (spawnLoc == null)
			{
				LOGGER.warning("Marche: No location defined for merchant " + merchant.npcId + " in " + _currentCity.getName());
				continue;
			}
			
			try
			{
				Npc npc = addSpawn(merchant.npcId, spawnLoc, false, EVENT_DURATION);
				if (npc != null)
				{
					_spawnedMerchants.add(npc);
					
					// Faire parler le marchand aléatoirement s'il est autorisé
					if (merchant.canSpeak && (getRandom(100) < 40))
					{
						final Npc finalNpc = npc;
						final MerchantConfig finalConfig = merchant;
						ThreadPool.schedule(() -> merchantSpeak(finalNpc, finalConfig), getRandom(3000, 8000));
					}
				}
			}
			catch (Exception e)
			{
				LOGGER.warning("Marche: Failed to spawn merchant " + merchant.npcId + ": " + e.getMessage());
			}
		}
	}
	
	/**
	 * Messages d'ambiance périodiques
	 */
	private void scheduleAmbientMessages()
	{
		_ambientTask = ThreadPool.scheduleAtFixedRate(() ->
		{
			if (_eventActive && !_spawnedMerchants.isEmpty())
			{
				// Choisir un marchand aléatoire qui peut parler
				Npc randomMerchant = getRandomSpeakingMerchant();
				
				if (randomMerchant != null)
				{
					MerchantConfig config = getMerchantConfig(randomMerchant.getId());
					if (config != null)
					{
						merchantSpeak(randomMerchant, config);
					}
				}
			}
		}, 10 * 60 * 1000, 10 * 60 * 1000); // Toutes les 10 minutes
	}
	
	/**
	 * Récupère un marchand aléatoire parmi ceux autorisés à parler
	 * @return
	 */
	private Npc getRandomSpeakingMerchant()
	{
		Npc[] speakingMerchants = _spawnedMerchants.stream().filter(npc ->
		{
			MerchantConfig config = getMerchantConfig(npc.getId());
			return (config != null) && config.canSpeak;
		}).toArray(Npc[]::new);
		
		if (speakingMerchants.length == 0)
		{
			return null;
		}
		
		return speakingMerchants[getRandom(speakingMerchants.length)];
	}
	
	/**
	 * Récupère la config d'un marchand par son ID
	 * @param npcId
	 * @return
	 */
	private MerchantConfig getMerchantConfig(int npcId)
	{
		for (MerchantConfig config : MERCHANTS)
		{
			if (config.npcId == npcId)
			{
				return config;
			}
		}
		return null;
	}
	
	/**
	 * Fait parler un marchand avec un message approprié
	 * @param merchant
	 * @param config
	 */
	private void merchantSpeak(Npc merchant, MerchantConfig config)
	{
		if ((merchant == null) || merchant.isDead() || (_currentCity == null))
		{
			return;
		}
		
		// Choisir un message : 50% commun, 50% spécifique à la ville
		String message;
		if (getRandom(100) < 50)
		{
			message = MERCHANT_PHRASES_COMMON[getRandom(MERCHANT_PHRASES_COMMON.length)];
		}
		else
		{
			String[] cityPhrases;
			switch (_currentCity)
			{
				case HEINE:
					cityPhrases = MERCHANT_PHRASES_HEINE;
					break;
				case RUNE:
					cityPhrases = MERCHANT_PHRASES_RUNE;
					break;
				case GIRAN:
					cityPhrases = MERCHANT_PHRASES_GIRAN;
					break;
				default:
					cityPhrases = MERCHANT_PHRASES_COMMON;
					break;
			}
			message = cityPhrases[getRandom(cityPhrases.length)];
		}
		
		// Broadcast aux joueurs proches
		for (Player player : World.getInstance().getPlayers())
		{
			if ((player != null) && player.isOnline() && (player.calculateDistance2D(merchant) < 800))
			{
				player.sendPacket(new CreatureSay(merchant, ChatType.NPC_GENERAL, merchant.getName(), message));
			}
		}
	}
	
	/**
	 * Annonces horaires pendant l'événement
	 */
	private void sendHourlyAnnouncement()
	{
		_eventLock.readLock().lock();
		try
		{
			if (!_eventActive || (_currentCity == null))
			{
				return;
			}
			
			_announceCount++;
			
			String message;
			String cityName = _currentCity.getName();
			
			switch (_announceCount)
			{
				case 1:
					message = "Les Lanternes Rouges brûlent encore dans la nuit de " + cityName + ". Tout s'achète... et tout se perd.";
					break;
				case 2:
					message = "Le marché nocturne bat son plein à " + cityName + ". Les marchands attendent vos offrandes d'adena.";
					break;
				case 3:
					message = "Plus qu'une heure avant que les lanternes de " + cityName + " ne s'éteignent. Hâtez-vous, voyageurs.";
					break;
				default:
					return;
			}
			
			sendLocalMessage(message);
			
			// Planifier la prochaine annonce si nécessaire
			if (_announceCount < MAX_ANNOUNCES)
			{
				_announceTask = ThreadPool.schedule(() -> sendHourlyAnnouncement(), ANNOUNCE_INTERVAL);
			}
		}
		finally
		{
			_eventLock.readLock().unlock();
		}
	}
	
	/**
	 * Envoie un message local aux joueurs proches de la ville actuelle
	 * @param message
	 */
	private void sendLocalMessage(String message)
	{
		if (_currentCity == null)
		{
			return;
		}
		
		for (Player player : World.getInstance().getPlayers())
		{
			if ((player != null) && player.isOnline() && (player.calculateDistance3D(_currentCity.getCenterX(), _currentCity.getCenterY(), _currentCity.getCenterZ()) <= _currentCity.getRadius()))
			{
				player.sendPacket(new CreatureSay(null, ChatType.BATTLEFIELD, "[Lanternes Rouges]", message));
			}
		}
	}
	
	/**
	 * Arrête l'événement et despawn les marchands
	 */
	private void stopMarcheEvent()
	{
		_eventLock.writeLock().lock();
		try
		{
			if (!_eventActive)
			{
				return;
			}
			
			_eventActive = false;
			
			// Annuler les tâches en cours
			cancelTasks();
			
			// Despawn tous les marchands
			for (Npc merchant : _spawnedMerchants)
			{
				if ((merchant != null) && !merchant.isDead())
				{
					merchant.deleteMe();
				}
			}
			_spawnedMerchants.clear();
			
			// Sauvegarder la ville actuelle AVANT de la réinitialiser
			final City eventCity = _currentCity;
			
			// Annonce globale de fermeture
			if (eventCity != null)
			{
				String closingMessage = getClosingMessage(eventCity);
				Broadcast.toAllOnlinePlayers(closingMessage);
				
				// Annonce locale avec la référence locale
				ThreadPool.schedule(() ->
				{
					if (eventCity != null)
					{
						sendLocalMessageForCity(eventCity, "Le marché se referme. Les ombres reprennent leurs droits sur " + eventCity.getName() + ".");
					}
				}, 3000);
			}
			
			// Réinitialiser
			_announceCount = 0;
			_currentCity = null;
			
			LOGGER.info("Marche: Event ended - merchants despawned");
		}
		finally
		{
			_eventLock.writeLock().unlock();
		}
	}
	
	/**
	 * Envoie un message local aux joueurs proches d'une ville spécifique
	 * @param city
	 * @param message
	 */
	private void sendLocalMessageForCity(City city, String message)
	{
		if (city == null)
		{
			return;
		}
		
		for (Player player : World.getInstance().getPlayers())
		{
			if ((player != null) && player.isOnline() && (player.calculateDistance3D(city.getCenterX(), city.getCenterY(), city.getCenterZ()) <= city.getRadius()))
			{
				player.sendPacket(new CreatureSay(null, ChatType.BATTLEFIELD, "[Lanternes Rouges]", message));
			}
		}
	}
	
	/**
	 * Annule toutes les tâches planifiées
	 */
	private void cancelTasks()
	{
		if (_despawnTask != null)
		{
			_despawnTask.cancel(false);
			_despawnTask = null;
		}
		if (_announceTask != null)
		{
			_announceTask.cancel(false);
			_announceTask = null;
		}
		if (_ambientTask != null)
		{
			_ambientTask.cancel(false);
			_ambientTask = null;
		}
	}
	
	/**
	 * Arrêt manuel de l'événement (pour admin)
	 */
	public void forceStop()
	{
		LOGGER.info("Marche: Forced stop requested");
		stopMarcheEvent();
	}
	
	@Override
	public void onTimerEvent(String event, StatSet params, Npc npc, Player player)
	{
		if (event.startsWith("Schedule"))
		{
			startMarcheEvent();
			
			// Reprogrammer l'événement pour la prochaine occurrence
			final String pattern = params.getString("SchedulingPattern");
			if (pattern != null)
			{
				try
				{
					final SchedulingPattern schedulingPattern = new SchedulingPattern(pattern);
					final long delay = schedulingPattern.getDelayToNextFromNow();
					getTimers().addTimer(event, params, delay + 5000, null, null);
					LOGGER.info("Event " + params.getString("Name") + " rescheduled at " + TimeUtil.getDateTimeString(System.currentTimeMillis() + delay));
				}
				catch (Exception e)
				{
					LOGGER.warning("Marche: Error rescheduling event: " + e.getMessage());
				}
			}
		}
	}
	
	public static void main(String[] args)
	{
		new Marche();
	}
}