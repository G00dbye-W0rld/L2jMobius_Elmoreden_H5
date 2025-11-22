package ai.areas.Schuttgart;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

import org.l2jmobius.gameserver.data.xml.SkillData;
import org.l2jmobius.gameserver.managers.ZoneManager;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.skill.Skill;
import org.l2jmobius.gameserver.model.skill.enums.SkillFinishType;
import org.l2jmobius.gameserver.model.zone.type.ScriptZone;
import org.l2jmobius.gameserver.network.enums.ChatType;
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;

import ai.AbstractNpcAI;

/**
 * Schuttgart Cold Wind AI - Vent glacial réduisant la vitesse de déplacement. Version optimisée anti-spam.
 */
public class SchuttgartCold extends AbstractNpcAI
{
	private static final Logger LOGGER = Logger.getLogger(SchuttgartCold.class.getName());
	
	private static final int[] SCHUTTGART_ZONE_IDS =
	{
		50001
	};
	private static final int COLD_WIND_SKILL = 1160;
	private static final int COLD_WIND_LEVEL = 3;
	
	private static final int COLD_CHECK_INTERVAL = 10000; // 10s
	private static final int MESSAGE_INTERVAL = 600000; // 10 MINUTES pour éviter le spam
	
	private final Map<Integer, Long> _lastEffectTime = new HashMap<>();
	private final Map<Integer, Long> _lastMessageTime = new HashMap<>();
	private final Set<ScriptZone> _coldZones = new HashSet<>();
	
	private static final String[] ENTRY_MESSAGES =
	{
		"Un vent glacial balaie les rues de Schuttgart...",
		"L’air est si froid qu’il vous mord la peau...",
		"Les rafales venues du nord vous transpercent jusqu’aux os..."
	};
	
	private static final String[] EFFECT_MESSAGES =
	{
		"Vos membres s’engourdissent sous le froid...",
		"Vous sentez la morsure du vent vous ralentir...",
		"Le givre s’accroche à vos vêtements, alourdissant vos pas..."
	};
	
	private static final String[] EXIT_MESSAGES =
	{
		"Le vent se calme enfin, vous retrouvez vos sensations...",
		"La chaleur revient lentement dans vos membres...",
		"Vous quittez la morsure du froid et respirez plus librement..."
	};
	
	public SchuttgartCold()
	{
		LOGGER.info("SchuttgartCold: Initialisation du script...");
		
		for (int zoneId : SCHUTTGART_ZONE_IDS)
		{
			final ScriptZone zone = ZoneManager.getInstance().getZoneById(zoneId, ScriptZone.class);
			if (zone != null)
			{
				_coldZones.add(zone);
			}
			else
			{
				LOGGER.warning("SchuttgartCold: Zone " + zoneId + " non trouvée.");
			}
		}
		
		startQuestTimer("ColdEffect", COLD_CHECK_INTERVAL, null, null, true);
		startQuestTimer("CheckPlayers", 2000, null, null, true);
	}
	
	@Override
	public String onEvent(String event, Npc npc, Player player)
	{
		if (event.equals("ColdEffect"))
		{
			processColdEffects();
		}
		else if (event.equals("CheckPlayers"))
		{
			checkPlayerZones();
		}
		return null;
	}
	
	private void checkPlayerZones()
	{
		for (Player player : World.getInstance().getPlayers())
		{
			if ((player == null) || !player.isOnline())
			{
				continue;
			}
			
			final int pid = player.getObjectId();
			final boolean wasIn = _lastEffectTime.containsKey(pid);
			final boolean isIn = isPlayerInColdZone(player);
			
			if (!wasIn && isIn)
			{
				onEnter(player);
			}
			else if (wasIn && !isIn)
			{
				onExit(player);
			}
		}
	}
	
	private void onEnter(Player player)
	{
		final int pid = player.getObjectId();
		_lastEffectTime.put(pid, System.currentTimeMillis());
		_lastMessageTime.put(pid, 0L);
		
		sendRandomMessage(player, ENTRY_MESSAGES);
		applyColdEffect(player);
	}
	
	private void onExit(Player player)
	{
		final int pid = player.getObjectId();
		_lastEffectTime.remove(pid);
		_lastMessageTime.remove(pid);
		
		removeColdEffect(player);
		sendRandomMessage(player, EXIT_MESSAGES);
	}
	
	private void processColdEffects()
	{
		final long now = System.currentTimeMillis();
		final Set<Integer> toRemove = new HashSet<>();
		
		for (int pid : _lastEffectTime.keySet())
		{
			final Player player = World.getInstance().getPlayer(pid);
			
			if ((player == null) || !player.isOnline() || !isPlayerInColdZone(player))
			{
				toRemove.add(pid);
				continue;
			}
			
			// Appliquer le slow
			applyColdEffect(player);
			
			// Message contrôlé (max toutes les 2 minutes)
			final long lastMsg = _lastMessageTime.getOrDefault(pid, 0L);
			if ((now - lastMsg) >= MESSAGE_INTERVAL)
			{
				sendRandomMessage(player, EFFECT_MESSAGES);
				_lastMessageTime.put(pid, now);
			}
		}
		
		for (int pid : toRemove)
		{
			_lastEffectTime.remove(pid);
			_lastMessageTime.remove(pid);
		}
	}
	
	private boolean isPlayerInColdZone(Player player)
	{
		for (ScriptZone zone : _coldZones)
		{
			if (zone.isCharacterInZone(player))
			{
				return true;
			}
		}
		return false;
	}
	
	private void applyColdEffect(Player player)
	{
		final Skill skill = SkillData.getInstance().getSkill(COLD_WIND_SKILL, COLD_WIND_LEVEL);
		if (skill != null)
		{
			skill.applyEffects(player, player);
		}
	}
	
	private void removeColdEffect(Player player)
	{
		player.stopSkillEffects(SkillFinishType.REMOVED, COLD_WIND_SKILL);
	}
	
	private void sendRandomMessage(Player player, String[] messages)
	{
		final String msg = messages[getRandom(messages.length)];
		player.sendPacket(new CreatureSay(null, ChatType.WHISPER, "[Vent de Schuttgart]", msg));
	}
	
	public static void main(String[] args)
	{
		new SchuttgartCold();
	}
}
