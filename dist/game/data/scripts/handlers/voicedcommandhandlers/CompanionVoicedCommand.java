package handlers.voicedcommandhandlers;

import org.l2jmobius.gameserver.handler.IVoicedCommandHandler;
import org.l2jmobius.gameserver.managers.CompanionManager;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;

/**
 * Commande vocale .esclave
 */
public class CompanionVoicedCommand implements IVoicedCommandHandler
{
	private static final String[] VOICED_COMMANDS =
	{
		"esclave"
	};
	
	@Override
	public boolean useVoicedCommand(String command, Player player, String params)
	{
		if (!command.equals("esclave"))
		{
			return false;
		}
		
		final CompanionManager cm = CompanionManager.getInstance();
		final Npc npc = cm.getActiveCompanion(player.getObjectId());
		
		if (npc == null)
		{
			player.sendMessage("Votre compagnon n'est pas invoqué.");
			return false;
		}
		
		if ((params == null) || params.isEmpty())
		{
			player.sendMessage("Commandes: attaque, reste, suit, salut, menace, insulte, seduire, pardon");
			return true;
		}
		
		cm.handleCommand(player, npc, params.toLowerCase());
		return true;
	}
	
	@Override
	public String[] getVoicedCommandList()
	{
		return VOICED_COMMANDS;
	}
}