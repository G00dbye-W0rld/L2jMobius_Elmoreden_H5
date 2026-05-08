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
		
		if (player.isInOlympiadMode())
		{
			player.sendMessage("Vous ne pouvez pas utiliser cette commande durant l'Olympiade.");
			return false;
		}
		
		final CompanionManager cm = CompanionManager.getInstance();
		final int id = player.getObjectId();
		
		// Sans paramètre : toggle spawn / despawn
		if ((params == null) || params.isEmpty())
		{
			if (!cm.hasCompanion(id))
			{
				player.sendMessage("Vous n'avez pas de contrat. Rendez-vous aux Lanternes Rouges chez Markarios.");
				return false;
			}
			
			if (cm.getActiveCompanion(id) != null)
			{
				cm.despawnCompanion(player);
				player.sendMessage("Votre esclave se retire.");
			}
			else
			{
				cm.spawnCompanion(player);
				player.sendMessage("Votre esclave répond à l'appel.");
			}
			return true;
		}
		
		// Avec paramètre : commande vers le compagnon actif
		final Npc npc = cm.getActiveCompanion(id);
		if (npc == null)
		{
			player.sendMessage("Votre compagnon n'est pas invoqué. Tapez .esclave pour l'appeler.");
			return false;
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