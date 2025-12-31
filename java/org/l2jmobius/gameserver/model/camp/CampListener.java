package org.l2jmobius.gameserver.model.camp;

import org.l2jmobius.gameserver.model.events.AbstractScript;
import org.l2jmobius.gameserver.model.events.EventType;
import org.l2jmobius.gameserver.model.events.ListenerRegisterType;
import org.l2jmobius.gameserver.model.events.annotations.RegisterEvent;
import org.l2jmobius.gameserver.model.events.annotations.RegisterType;
import org.l2jmobius.gameserver.model.events.holders.actor.player.OnPlayerLogout;

/**
 * Listener pour nettoyer les camps à la déconnexion
 * @author Harda (v2.0 - with initialization)
 */
public class CampListener extends AbstractScript
{
	public CampListener()
	{
		// Initialiser le système de nettoyage automatique des camps
		Camp.initialize();
	}
	
	@RegisterEvent(EventType.ON_PLAYER_LOGOUT)
	@RegisterType(ListenerRegisterType.GLOBAL)
	public void onPlayerLogout(OnPlayerLogout event)
	{
		Camp.removePlayerCamp(event.getPlayer());
	}
	
	@Override
	public String getScriptName()
	{
		return "CampListener";
	}
}