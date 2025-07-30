package custom.events.Marche;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import org.w3c.dom.Document;
import org.w3c.dom.Node;

import org.l2jmobius.commons.time.SchedulingPattern;
import org.l2jmobius.commons.time.TimeUtil;
import org.l2jmobius.commons.util.IXmlReader;
import org.l2jmobius.gameserver.model.Location;
import org.l2jmobius.gameserver.model.StatSet;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.util.Broadcast;

import ai.AbstractNpcAI;

public final class Marche extends AbstractNpcAI
{
	// 16 ID de NPCs différents pour 16 marchands
	private static final int[] MARCHANT_NPC_IDS =
	{
		35606,
		35427,
		35427,
		35422,
		90001,
		32050,
		32050,
		32050,
		32050,
		900131,
		900131,
		31691,
		31691,
		900009,
		90013
	};
	
	// 16 positions correspondant aux 16 NPCs
	private static final Location[] MARCHANT_LOCATIONS =
	{
		new Location(82142, 54195, -1499, 49151),
		new Location(82088, 54584, -1528, 63881),
		new Location(82061, 54781, -1528, 7037),
		new Location(82481, 55011, -1528, 37821),
		new Location(82187, 54567, -1528, 0),
		new Location(82391, 54869, -1528),
		new Location(82404, 54910, -1528),
		new Location(82408, 55127, -1528),
		new Location(82404, 55162, -1528),
		new Location(82424, 55099, -1528, 10833),
		new Location(82446, 55150, -1528, 31935),
		new Location(82085, 55111, -1528, 65182),
		new Location(82094, 54993, -1528, 63509),
		new Location(82197, 54681, -1528, 23986),
		new Location(82321, 55054, -1528, 30212)
	};
	
	// Liste des NPCs spawnés pour les despawn après
	private static final List<Npc> spawnedMarchands = new ArrayList<>();
	private static final long EVENT_DURATION = 14400000; // 4 heures
	private static final long ANNOUNCE_INTERVAL = 3600000; // 1 heure
	
	private Marche()
	{
		loadConfig();
	}
	
	// 📜 Lecture de la configuration XML pour récupérer les horaires d'événements
	private void loadConfig()
	{
		new IXmlReader()
		{
			@Override
			public void load()
			{
				parseDatapackFile("data/scripts/custom/events/Marche/config.xml");
			}
			
			@Override
			public void parseDocument(Document doc, File f)
			{
				forEach(doc, "event", eventNode ->
				{
					final StatSet att = new StatSet(parseAttributes(eventNode));
					final String name = att.getString("name");
					
					for (Node node = eventNode.getFirstChild(); node != null; node = node.getNextSibling())
					{
						if ("schedule".equals(node.getNodeName()))
						{
							final String pattern = new StatSet(parseAttributes(node)).getString("pattern");
							final SchedulingPattern schedulingPattern = new SchedulingPattern(pattern);
							final StatSet params = new StatSet();
							params.set("Name", name);
							params.set("SchedulingPattern", pattern);
							
							long delay = schedulingPattern.getDelayToNextFromNow();
							getTimers().addTimer("ScheduleMarche", params, delay + 5000, null, null);
							LOGGER.info("Événement " + name + " planifié à " + TimeUtil.getDateTimeString(System.currentTimeMillis() + delay));
						}
					}
				});
			}
		}.load();
	}
	
	// Lancement de l'événement (spawn des NPCs)
	private void startMarcheEvent()
	{
		// Annonce globale du début du marché
		Broadcast.toAllOnlinePlayers("La foire aux Lames d'Oren vient de commencer, venez y faire commerce !");
		
		// Spawn des 16 marchands différents aux positions définies
		for (int i = 0; i < MARCHANT_LOCATIONS.length; i++)
		{
			Npc marchand = addSpawn(MARCHANT_NPC_IDS[i], MARCHANT_LOCATIONS[i], false, EVENT_DURATION); // 4 heures (18h-22h)
			spawnedMarchands.add(marchand);
		}
		
		LOGGER.info("Les 16 marchands uniques ont été spawn.");
		
		// Planifier la suppression des NPCs après 4 heures
		getTimers().addTimer("DespawnMarche", null, EVENT_DURATION, null, null);
		
		// Annonces toutes les heures pendant 4 heures
		getTimers().addTimer("HourlyAnnouncement", null, ANNOUNCE_INTERVAL, null, null);
	}
	
	// Gestion du despawn des NPCs
	private void stopMarcheEvent()
	{
		for (Npc marchand : spawnedMarchands)
		{
			if (marchand != null)
			{
				marchand.deleteMe();
			}
		}
		spawnedMarchands.clear();
		
		// Annonce de fermeture du marché
		Broadcast.toAllOnlinePlayers("La foire des lames se termine, revenez la prochaine fois !");
		LOGGER.info("Les 16 marchands ont été despawn.");
	}
	
	// Annonce toutes les heures pendant l'événement
	private void sendHourlyAnnouncement()
	{
		Broadcast.toAllOnlinePlayers("La foire est toujours en cours a Oren ! Venez y faire commerce avant la fermeture.");
	}
	
	@Override
	public void onTimerEvent(String event, StatSet params, Npc npc, Player player)
	{
		if ("ScheduleMarche".equals(event))
		{
			startMarcheEvent();
			final SchedulingPattern schedulingPattern = new SchedulingPattern(params.getString("SchedulingPattern"));
			final long delay = schedulingPattern.getDelayToNextFromNow();
			getTimers().addTimer(event, params, delay + 5000, null, null);
			LOGGER.info("Événement " + params.getString("Name") + " reprogrammé à " + TimeUtil.getDateTimeString(System.currentTimeMillis() + delay));
		}
		else if ("DespawnMarche".equals(event))
		{
			stopMarcheEvent();
		}
		else if ("HourlyAnnouncement".equals(event))
		{
			sendHourlyAnnouncement();
		}
	}
	
	public static void main(String[] args)
	{
		new Marche();
	}
}
