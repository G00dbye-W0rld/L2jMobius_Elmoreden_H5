package handlers.voicedcommandhandlers;

import org.l2jmobius.gameserver.handler.IVoicedCommandHandler;
import org.l2jmobius.gameserver.managers.CompanionManager;
import org.l2jmobius.gameserver.model.actor.Player;

/**
 * Commande vocale .esclave pour invoquer/révoquer son compagnon personnel.
 * @author Elmoreden II Staff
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
			player.sendMessage("Vous ne pouvez pas invoquer votre esclave durant l'Olympiade.");
			return false;
		}

		final int playerObjId = player.getObjectId();

		if (!CompanionManager.getInstance().hasCompanion(playerObjId))
		{
			player.sendMessage("Vous n'avez pas de contrat. Rendez-vous chez le Recruteur à Giran.");
			return false;
		}

		if (CompanionManager.getInstance().getActiveCompanion(playerObjId) != null)
		{
			CompanionManager.getInstance().despawnCompanion(player);
			player.sendMessage("Votre esclave se retire.");
		}
		else
		{
			CompanionManager.getInstance().spawnCompanion(player);
			player.sendMessage("Votre esclave répond à l'appel.");
		}

		return true;
	}

	@Override
	public String[] getVoicedCommandList()
	{
		return VOICED_COMMANDS;
	}
}
