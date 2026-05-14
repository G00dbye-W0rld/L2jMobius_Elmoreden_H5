package handlers.voicedcommandhandlers;

import handlers.chathandlers.EnhancedRPHandler;

import org.l2jmobius.gameserver.handler.IVoicedCommandHandler;
import org.l2jmobius.gameserver.model.actor.Player;

/**
 * Commandes vocales du systeme RP.
 *
 * Usage joueur :
 *   .rp          → affiche ses stats RP personnelles
 *   .rptop       → classement hebdomadaire des 10 meilleurs RPeurs
 *
 * Usage GM uniquement :
 *   .rpadmin config      → affiche la configuration du systeme
 *   .rpadmin reset       → remet a zero la session RP du GM cible
 *   .rpadmin resetdaily  → remet a zero les recompenses quotidiennes du GM cible
 */
public class RPVoicedCommand implements IVoicedCommandHandler
{
	private static final String[] VOICED_COMMANDS =
	{
		"rp",
		"rptop",
		"rpadmin"
	};

	@Override
	public boolean useVoicedCommand(String command, Player player, String params)
	{
		switch (command)
		{
			case "rp":
			{
				EnhancedRPHandler.showRPStats(player);
				return true;
			}

			case "rptop":
			{
				EnhancedRPHandler.showLeaderboard(player);
				return true;
			}

			case "rpadmin":
			{
				if (!player.isGM())
				{
					player.sendMessage("Commande reservee aux GMs.");
					return false;
				}

				if ((params == null) || params.isEmpty())
				{
					sendAdminHelp(player);
					return true;
				}

				switch (params.trim().toLowerCase())
				{
					case "config":
					{
						EnhancedRPHandler.showConfig(player);
						return true;
					}
					case "reset":
					{
						EnhancedRPHandler.resetSession(player);
						return true;
					}
					case "resetdaily":
					{
						EnhancedRPHandler.resetDailyRewards(player);
						return true;
					}
					default:
					{
						sendAdminHelp(player);
						return true;
					}
				}
			}

			default:
				return false;
		}
	}

	private static void sendAdminHelp(Player player)
	{
		player.sendMessage("=== Commandes GM RP ===");
		player.sendMessage(".rpadmin config      - Affiche la config du systeme RP");
		player.sendMessage(".rpadmin reset       - Reinitialise votre session item");
		player.sendMessage(".rpadmin resetdaily  - Reinitialise vos recompenses quotidiennes");
		player.sendMessage("======================");
	}

	@Override
	public String[] getVoicedCommandList()
	{
		return VOICED_COMMANDS;
	}
}
