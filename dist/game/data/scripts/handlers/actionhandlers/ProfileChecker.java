package handlers.actionhandlers;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.HashSet;
import java.util.Set;
import java.util.logging.Logger;

import org.l2jmobius.commons.database.DatabaseFactory;
import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.gameserver.data.xml.SkillData;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.events.EventType;
import org.l2jmobius.gameserver.model.events.ListenerRegisterType;
import org.l2jmobius.gameserver.model.events.annotations.RegisterEvent;
import org.l2jmobius.gameserver.model.events.annotations.RegisterType;
import org.l2jmobius.gameserver.model.events.holders.actor.player.OnPlayerLogin;
import org.l2jmobius.gameserver.model.skill.AbnormalType;
import org.l2jmobius.gameserver.model.skill.BuffInfo;
import org.l2jmobius.gameserver.model.skill.Skill;
import org.l2jmobius.gameserver.model.skill.enums.SkillFinishType;
import org.l2jmobius.gameserver.network.enums.ChatType;
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;

import ai.AbstractNpcAI;

public class ProfileChecker extends AbstractNpcAI
{
	private static final Logger LOGGER = Logger.getLogger(ProfileChecker.class.getName());
	
	private static final int PARALYZE_SKILL_ID = 4319;
	private static final int PARALYZE_SKILL_LEVEL = 1;
	
	private static final int CHECK_DELAY = 10; // secondes
	private static final int RECHECK_INTERVAL = 5; // secondes
	
	private final Set<Integer> _paralyzedPlayers = new HashSet<>();
	
	public ProfileChecker()
	{
		LOGGER.info("ProfileEnforcer: Script initialisé");
	}
	
	@RegisterEvent(EventType.ON_PLAYER_LOGIN)
	@RegisterType(ListenerRegisterType.GLOBAL_PLAYERS)
	public void onPlayerLogin(OnPlayerLogin event)
	{
		final Player player = event.getPlayer();
		if ((player == null) || player.isGM())
		{
			return;
		}
		
		ThreadPool.schedule(() -> checkPlayerProfile(player), CHECK_DELAY * 1000L); // H5: delay en ms
	}
	
	private void checkPlayerProfile(Player player)
	{
		if ((player == null) || !player.isOnline())
		{
			return;
		}
		
		boolean hasProfile = hasLinkedProfile(player.getObjectId());
		
		if (!hasProfile)
		{
			sendWhisperWarning(player);
			applyParalyze(player);
			_paralyzedPlayers.add(player.getObjectId());
			
			ThreadPool.schedule(() -> checkAndMaintainParalyze(player), RECHECK_INTERVAL * 1000L);
		}
		else
		{
			removeParalyze(player);
			_paralyzedPlayers.remove(player.getObjectId());
		}
	}
	
	private void checkAndMaintainParalyze(Player player)
	{
		if ((player == null) || !player.isOnline())
		{
			return;
		}
		
		if (hasLinkedProfile(player.getObjectId()))
		{
			removeParalyze(player);
			_paralyzedPlayers.remove(player.getObjectId());
			player.sendMessage("Fiche RP détectée ! Vous êtes maintenant libre de vous déplacer.");
		}
		else
		{
			if (!isParalyzed(player))
			{
				applyParalyze(player);
				sendWhisperWarning(player);
			}
			
			ThreadPool.schedule(() -> checkAndMaintainParalyze(player), RECHECK_INTERVAL * 1000L);
		}
	}
	
	private void sendWhisperWarning(Player player)
	{
		if ((player == null) || !player.isOnline())
		{
			return;
		}
		
		player.sendPacket(new CreatureSay(null, ChatType.WHISPER, "STAFF", "Vous devez créer votre fiche personnage RP ! Rendez-vous sur : www.elmoreden.fr"));
		
	}
	
	private void applyParalyze(Player player)
	{
		if ((player == null) || !player.isOnline())
		{
			return;
		}
		
		try
		{
			Skill skill = SkillData.getInstance().getSkill(PARALYZE_SKILL_ID, PARALYZE_SKILL_LEVEL);
			if (skill != null)
			{
				skill.applyEffects(player, player);
			}
			else
			{
				LOGGER.warning("ProfileEnforcer: PARALYZE skill introuvable (id=" + PARALYZE_SKILL_ID + ")");
				player.sendMessage("Erreur serveur : effet immobilisation indisponible. Contacte un admin.");
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("ProfileEnforcer: Exception lors de l'application de PARALYZE à " + player.getName() + " : " + e);
		}
	}
	
	private void removeParalyze(Player player)
	{
		if ((player == null) || !player.isOnline())
		{
			return;
		}
		
		try
		{
			// Parcourir tous les buffs et retirer ceux avec AbnormalType.PARALYZE
			player.getEffectList().getEffects().stream().filter(buff -> (buff != null) && (buff.getSkill() != null) && (buff.getSkill().getAbnormalType() == AbnormalType.PARALYZE)).forEach(buff -> player.stopSkillEffects(SkillFinishType.REMOVED, buff.getSkill().getId()));
		}
		catch (Exception e)
		{
			LOGGER.warning("ProfileEnforcer: Exception lors du retrait de PARALYZE pour " + player.getName() + " : " + e);
		}
	}
	
	private boolean isParalyzed(Player player)
	{
		if (player == null)
		{
			return false;
		}
		
		try
		{
			for (BuffInfo buff : player.getEffectList().getEffects())
			{
				if ((buff != null) && (buff.getSkill() != null) && (buff.getSkill().getAbnormalType() == AbnormalType.PARALYZE))
				{
					return true;
				}
			}
		}
		catch (Exception e)
		{
			return false;
		}
		
		return false;
	}
	
	private boolean hasLinkedProfile(int charObjId)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("SELECT 1 FROM character_profiles WHERE char_obj_id=? LIMIT 1"))
		{
			ps.setInt(1, charObjId);
			try (ResultSet rs = ps.executeQuery())
			{
				return rs.next();
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("ProfileEnforcer: Erreur DB pour charObjId=" + charObjId + " : " + e);
		}
		
		return false;
	}
	
	public static void main(String[] args)
	{
		new ProfileChecker();
	}
}
