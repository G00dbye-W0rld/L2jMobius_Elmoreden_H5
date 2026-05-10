package handlers.voicedcommandhandlers;

import org.l2jmobius.gameserver.handler.IVoicedCommandHandler;
import org.l2jmobius.gameserver.managers.MerchantGuildManager;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.merchantguild.MerchantGuild;
import org.l2jmobius.gameserver.model.merchantguild.MerchantGuildMember;
import org.l2jmobius.gameserver.model.merchantguild.MerchantGuildRank;

/**
 * Commande vocale .marchand
 * Permet au Consul d'une guilde marchande (niveau 3+) de spawner/despawner
 * le Marchand Spécial à sa position actuelle.
 *
 * Règles :
 * - Marchand actif → .marchand le retire (sans frais, permis conservé).
 * - Marchand absent + permis actif → .marchand le spawne.
 * - Marchand absent + pas de permis → message d'erreur (acheter via Greffier).
 *
 * @author Elmoreden II Staff
 */
public class MerchantGuildVoicedCommand implements IVoicedCommandHandler
{
	private static final String[] VOICED_COMMANDS =
	{
		"marchand"
	};

	@Override
	public boolean useVoicedCommand(String command, Player player, String params)
	{
		if (!command.equals("marchand"))
		{
			return false;
		}

		if (player.isInOlympiadMode())
		{
			player.sendMessage("[Guilde] Impossible d'utiliser cette commande en Olympiade.");
			return false;
		}

		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		if (guild == null)
		{
			player.sendMessage("[Guilde] Vous n'appartenez à aucune guilde marchande.");
			return false;
		}

		final MerchantGuildMember self = guild.getMember(player.getObjectId());
		if ((self == null) || (self.getRank() != MerchantGuildRank.CONSUL))
		{
			player.sendMessage("[Guilde] Seul le Consul peut invoquer le Marchand Spécial.");
			return false;
		}

		if (!guild.canSpawnSpecialMerchant())
		{
			player.sendMessage("[Guilde] Le Marchand Spécial requiert le niveau 3 de guilde (votre guilde est niveau " + guild.getLevel() + ").");
			return false;
		}

		final Npc activeMerchant = MerchantGuildManager.getInstance().getSpecialMerchantNpc(guild.getId());

		if (activeMerchant != null)
		{
			// Marchand vivant → on le retire
			MerchantGuildManager.getInstance().despawnSpecialMerchant(guild.getId());
			player.sendMessage("[Guilde] Votre Marchand Spécial a été retiré. Le permis est conservé.");
			return true;
		}

		// Marchand absent — vérification du permis
		if (!guild.hasPermit())
		{
			player.sendMessage("[Guilde] Aucun permis actif. Rendez-vous auprès du Greffier du Conseil pour en acheter un (1 000 000 Adenas du trésor).");
			return false;
		}

		// Spawn à la position actuelle du joueur
		final boolean spawned = MerchantGuildManager.getInstance().spawnSpecialMerchantFromCommand(guild.getId(), player);
		if (spawned)
		{
			player.sendMessage("[Guilde] Votre Marchand Spécial est invoqué ici. Protégez-le !");
		}

		return spawned;
	}

	@Override
	public String[] getVoicedCommandList()
	{
		return VOICED_COMMANDS;
	}
}
