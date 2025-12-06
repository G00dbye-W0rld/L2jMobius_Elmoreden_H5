package handlers.voicedcommandhandlers;

import org.l2jmobius.commons.util.Rnd;
import org.l2jmobius.gameserver.handler.IVoicedCommandHandler;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.network.enums.ChatType;
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;
import org.l2jmobius.gameserver.util.Broadcast;

/**
 * Système de dés simplifié pour le Role-Play Usage: .rp [facile|moyen|difficile|extreme|pile|face] [description]
 */
public class RPDice implements IVoicedCommandHandler
{
	private static final int BROADCAST_DISTANCE = 450;
	
	// Modificateurs de difficulté
	private static final String DIFF_FACILE = "facile";
	private static final String DIFF_MOYEN = "moyen";
	private static final String DIFF_DIFFICILE = "difficile";
	private static final String DIFF_EXTREME = "extreme";
	private static final String COIN = "pile";
	
	private static final String[] VOICED_COMMANDS =
	{
		"rpdice"
	};
	
	@Override
	public boolean useVoicedCommand(String command, Player activeChar, String params)
	{
		if ((params == null) || params.isEmpty())
		{
			showHelp(activeChar);
			return true;
		}
		
		final String[] parts = params.trim().split(" ", 2);
		final String action = parts[0].toLowerCase();
		final String description = parts.length > 1 ? parts[1] : "";
		
		// Vérifier si c'est un pile ou face
		if (action.equals(COIN) || action.equals("face"))
		{
			coinFlip(activeChar, description);
			return true;
		}
		
		// Sinon c'est un test de difficulté
		rpCheck(activeChar, action, description);
		return true;
	}
	
	/**
	 * Affiche l'aide
	 */
	private void showHelp(Player activeChar)
	{
		activeChar.sendMessage("============== Système RP ==============");
		activeChar.sendMessage("Tests de difficulté :");
		activeChar.sendMessage("  .rpdice facile [action] - Seuil: 8");
		activeChar.sendMessage("  .rpdice moyen [action] - Seuil: 12");
		activeChar.sendMessage("  .rpdice difficile [action] - Seuil: 16");
		activeChar.sendMessage("  .rpdice extreme [action] - Seuil: 19");
		activeChar.sendMessage("");
		activeChar.sendMessage("Décision binaire :");
		activeChar.sendMessage("  .rpdice pile [question]");
		activeChar.sendMessage("");
		activeChar.sendMessage("Exemples :");
		activeChar.sendMessage("  .rpdice difficile crochetage de serrure");
		activeChar.sendMessage("  .rpdice pile qui commence ?");
		activeChar.sendMessage("========================================");
	}
	
	/**
	 * Système de test RP avec difficulté prédéfinie
	 */
	private void rpCheck(Player activeChar, String difficulty, String description)
	{
		int threshold;
		String difficultyName;
		
		switch (difficulty)
		{
			case DIFF_FACILE:
			case "f":
			case "easy":
				threshold = 8;
				difficultyName = "Facile";
				break;
			case DIFF_MOYEN:
			case "m":
			case "medium":
				threshold = 12;
				difficultyName = "Moyen";
				break;
			case DIFF_DIFFICILE:
			case "d":
			case "hard":
				threshold = 16;
				difficultyName = "Difficile";
				break;
			case DIFF_EXTREME:
			case "e":
			case "ex":
				threshold = 19;
				difficultyName = "Extreme";
				break;
			default:
				activeChar.sendMessage("Difficulté non reconnue. Tapez .rpdice pour voir l'aide");
				return;
		}
		
		final int roll = Rnd.get(1, 20);
		final boolean success = roll >= threshold;
		
		String result;
		if (roll == 20)
		{
			result = "REUSSITE CRITIQUE";
		}
		else if (roll == 1)
		{
			result = "ECHEC CRITIQUE";
		}
		else if (success)
		{
			result = "REUSSITE";
		}
		else
		{
			result = "ECHEC";
		}
		
		final String actionDesc = description.isEmpty() ? "action" : description;
		final String message = String.format("[RP] %s tente « %s » (Difficulté: %s, Seuil: %d) : [%d] → %s", activeChar.getName(), actionDesc, difficultyName, threshold, roll, result);
		
		broadcastMessage(activeChar, message);
	}
	
	/**
	 * Lance une pièce pour une décision binaire
	 */
	private void coinFlip(Player activeChar, String description)
	{
		final String throwerName = activeChar.getName();
		final String descStr = description.isEmpty() ? "" : " pour « " + description + " »";
		
		String coinResult;
		final int chance = Rnd.get(1, 100);
		
		if (chance == 42) // 1% de chance
		{
			coinResult = "parfaitement sur la tranche... (Destin incertain !)";
		}
		else if (chance <= 50)
		{
			coinResult = "Face (Oui / Succès)";
		}
		else
		{
			coinResult = "Pile (Non / Échec)";
		}
		
		final String message = String.format("[RP] %s lance une pièce%s : %s", throwerName, descStr, coinResult);
		
		broadcastMessage(activeChar, message);
	}
	
	/**
	 * Diffuse le message aux joueurs proches
	 */
	private void broadcastMessage(Player player, String message)
	{
		final CreatureSay cs = new CreatureSay(player, ChatType.GENERAL, "[Dés]", message);
		Broadcast.toSelfAndKnownPlayersInRadius(player, cs, BROADCAST_DISTANCE);
	}
	
	@Override
	public String[] getVoicedCommandList()
	{
		return VOICED_COMMANDS;
	}
}