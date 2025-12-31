package handlers.voicedcommandhandlers;

import org.l2jmobius.gameserver.handler.IVoicedCommandHandler;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.camp.Camp;
import org.l2jmobius.gameserver.model.zone.ZoneId;

/**
 * Handler de commande vocale pour le système de campement Commandes: .camp, .campattaque
 * @author Harda (v2.0 - improved checks and feedback)
 */
public class CampVoicedCommand implements IVoicedCommandHandler
{
	private static final String[] VOICED_COMMANDS =
	{
		"camp",
		"campattaque"
	};
	
	// Distance maximale pour attaquer un camp (augmentée pour être plus réaliste)
	private static final int MAX_ATTACK_RANGE = 250;
	
	@Override
	public boolean useVoicedCommand(String command, Player player, String params)
	{
		if (command.equalsIgnoreCase("camp"))
		{
			return handleCampCommand(player);
		}
		else if (command.equalsIgnoreCase("campattaque"))
		{
			return handleCampAttackCommand(player);
		}
		
		return false;
	}
	
	/**
	 * Gère la commande .camp (créer/évoluer son propre campement)
	 */
	private boolean handleCampCommand(Player player)
	{
		// Vérifications de sécurité
		if (player.isDead())
		{
			player.sendMessage("Vous ne pouvez pas établir de campement en étant mort.");
			return false;
		}
		
		if (player.isInCombat())
		{
			player.sendMessage("Vous ne pouvez pas établir de campement en combat.");
			return false;
		}
		
		if (player.isInsideZone(ZoneId.PEACE))
		{
			player.sendMessage("Vous ne pouvez pas établir de campement dans une zone de paix.");
			return false;
		}
		
		if (player.isInsideZone(ZoneId.WATER))
		{
			player.sendMessage("Vous ne pouvez pas établir de campement dans l'eau.");
			return false;
		}
		
		if (player.isInsideZone(ZoneId.DANGER_AREA))
		{
			player.sendMessage("Cette zone est trop dangereuse pour établir un campement.");
			return false;
		}
		
		// Vérifier si un autre joueur a un camp actif trop proche
		final boolean[] tooClose =
		{
			false
		};
		final String[] nearbyOwnerName =
		{
			null
		};
		
		World.getInstance().forEachVisibleObjectInRange(player, Player.class, 200, nearbyPlayer ->
		{
			if (nearbyPlayer == player)
			{
				return;
			}
			
			final Camp nearbyCamp = Camp.getPlayerCamp(nearbyPlayer);
			if ((nearbyCamp != null) && nearbyCamp.isActive())
			{
				tooClose[0] = true;
				nearbyOwnerName[0] = nearbyPlayer.getName();
			}
		});
		
		if (tooClose[0])
		{
			player.sendMessage("Le campement de " + nearbyOwnerName[0] + " est trop proche. Éloignez-vous d'au moins 200 mètres.");
			return false;
		}
		
		// Récupérer ou créer le camp du joueur
		final Camp camp = Camp.getPlayerCamp(player);
		
		// Faire évoluer le camp
		camp.evolve(player);
		return true;
	}
	
	/**
	 * Gère la commande .campattaque (détruire le campement d'un ennemi)
	 */
	private boolean handleCampAttackCommand(Player player)
	{
		// Vérifications de sécurité
		if (player.isDead())
		{
			player.sendMessage("Vous ne pouvez pas attaquer de campement en étant mort.");
			return false;
		}
		
		if (player.isInsideZone(ZoneId.PEACE))
		{
			player.sendMessage("Vous ne pouvez pas attaquer un campement dans une zone de paix.");
			return false;
		}
		
		// Chercher un camp ennemi à proximité
		final Camp[] targetCamp = new Camp[1];
		final Player[] campOwner = new Player[1];
		final double[] closestDistance =
		{
			Double.MAX_VALUE
		};
		
		World.getInstance().forEachVisibleObjectInRange(player, Player.class, MAX_ATTACK_RANGE + 100, nearbyPlayer ->
		{
			if (nearbyPlayer == player)
			{
				return;
			}
			
			final Camp camp = Camp.getPlayerCamp(nearbyPlayer);
			if ((camp != null) && camp.isActive() && (camp.getOwner() == nearbyPlayer))
			{
				final double distance = player.calculateDistance2D(nearbyPlayer);
				if (distance < closestDistance[0])
				{
					targetCamp[0] = camp;
					campOwner[0] = nearbyPlayer;
					closestDistance[0] = distance;
				}
			}
		});
		
		// Aucun camp trouvé
		if (targetCamp[0] == null)
		{
			player.sendMessage("Aucun campement ennemi à proximité.");
			return false;
		}
		
		// Vérifier la distance
		if (closestDistance[0] > MAX_ATTACK_RANGE)
		{
			player.sendMessage("Le campement est trop éloigné. Vous devez être à moins de " + MAX_ATTACK_RANGE + " mètres.");
			return false;
		}
		
		// Vérifier si le propriétaire est dans une zone protégée
		if ((campOwner[0] != null) && campOwner[0].isInsideZone(ZoneId.PEACE))
		{
			player.sendMessage("Le propriétaire du campement est dans une zone protégée.");
			return false;
		}
		
		// Vérifier si c'est son propre camp
		if ((campOwner[0] != null) && (campOwner[0] == player))
		{
			player.sendMessage("Vous ne pouvez pas attaquer votre propre campement. Utilisez .camp pour le démonter.");
			return false;
		}
		
		// Vérifier si c'est un membre du clan
		if ((campOwner[0] != null) && (player.getClan() != null) && (campOwner[0].getClan() != null))
		{
			if (player.getClan().getId() == campOwner[0].getClan().getId())
			{
				player.sendMessage("Vous ne pouvez pas attaquer le campement d'un membre de votre clan !");
				return false;
			}
		}
		
		// Vérifier si c'est un membre de l'alliance
		if ((campOwner[0] != null) && (player.getAllyId() > 0) && (player.getAllyId() == campOwner[0].getAllyId()))
		{
			player.sendMessage("Vous ne pouvez pas attaquer le campement d'un membre de votre alliance !");
			return false;
		}
		
		// Vérifier si c'est un membre du groupe
		if ((player.getParty() != null) && (campOwner[0] != null) && (campOwner[0].getParty() == player.getParty()))
		{
			player.sendMessage("Vous ne pouvez pas attaquer le campement d'un membre de votre groupe !");
			return false;
		}
		
		// Information sur le karma (mis à jour)
		if ((campOwner[0] != null) && (campOwner[0] != player))
		{
			final int karmaGain = campOwner[0].isOnline() ? 100 : 50;
			final String ownerStatus = campOwner[0].isOnline() ? "§conline" : "§eoffline";
			
			player.sendMessage("Propriétaire: " + campOwner[0].getName() + " (" + ownerStatus + ")");
			player.sendMessage("Karma gagné si destruction: " + karmaGain + " points");
			player.sendMessage("Vous devez rester immobile pendant 10 secondes pour détruire le campement.");
		}
		
		// Démarrer la destruction progressive
		final boolean started = targetCamp[0].startDestruction(player);
		
		return started;
	}
	
	@Override
	public String[] getVoicedCommandList()
	{
		return VOICED_COMMANDS;
	}
}