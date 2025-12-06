package handlers.voicedcommandhandlers;

import org.l2jmobius.gameserver.handler.IVoicedCommandHandler;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.camp.Camp;

/**
 * Handler de commande vocale pour le système de campement Commandes: .camp, .campattaque
 * @author Harda (enhanced with PvP/PK protection)
 */
public class CampVoicedCommand implements IVoicedCommandHandler
{
	private static final String[] VOICED_COMMANDS =
	{
		"camp",
		"campattaque"
	};
	
	// Distance maximale pour attaquer un camp
	private static final int MAX_ATTACK_RANGE = 150;
	
	@Override
	public boolean useVoicedCommand(String command, Player player, String params)
	{
		if (command.equalsIgnoreCase("camp"))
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
			
			// Récupérer ou créer le camp du joueur
			final Camp camp = Camp.getPlayerCamp(player);
			
			// Faire évoluer le camp
			camp.evolve(player);
			return true;
		}
		else if (command.equalsIgnoreCase("campattaque"))
		{
			// Vérifications de sécurité
			if (player.isDead())
			{
				player.sendMessage("Vous ne pouvez pas attaquer de campement en étant mort.");
				return false;
			}
			
			// Chercher un camp ennemi à proximité
			final Camp[] targetCamp = new Camp[1];
			final Player[] campOwner = new Player[1];
			final double[] closestDistance = new double[]
			{
				Double.MAX_VALUE
			};
			
			World.getInstance().forEachVisibleObjectInRange(player, Player.class, 500, nearbyPlayer ->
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
			
			if (targetCamp[0] != null)
			{
				// Vérifier la distance
				if (closestDistance[0] > MAX_ATTACK_RANGE)
				{
					player.sendMessage("Le campement est trop éloigné. Vous devez être à moins de " + MAX_ATTACK_RANGE + " mètres.");
					return false;
				}
				
				// Vérifier les protections (zones de paix, événements, etc.)
				if (player.isInsideZone(org.l2jmobius.gameserver.model.zone.ZoneId.PEACE))
				{
					player.sendMessage("Vous ne pouvez pas attaquer un campement dans une zone de paix.");
					return false;
				}
				
				if ((campOwner[0] != null) && campOwner[0].isInsideZone(org.l2jmobius.gameserver.model.zone.ZoneId.PEACE))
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
				
				// Vérifier si c'est un membre du clan/alliance
				if ((campOwner[0] != null) && (player.getClan() != null))
				{
					if ((campOwner[0].getClan() != null) && (player.getClan().getId() == campOwner[0].getClan().getId()))
					{
						player.sendMessage("Vous ne pouvez pas attaquer le campement d'un membre de votre clan !");
						return false;
					}
					
					if ((campOwner[0].getAllyId() > 0) && (player.getAllyId() == campOwner[0].getAllyId()))
					{
						player.sendMessage("Vous ne pouvez pas attaquer le campement d'un membre de votre alliance !");
						return false;
					}
				}
				
				// Vérifier si c'est un membre du groupe
				if ((player.getParty() != null) && (campOwner[0] != null) && (campOwner[0].getParty() == player.getParty()))
				{
					player.sendMessage("Vous ne pouvez pas attaquer le campement d'un membre de votre groupe !");
					return false;
				}
				
				// Avertissement final avant l'attaque
				if ((campOwner[0] != null) && (campOwner[0] != player))
				{
					player.sendMessage("ATTENTION : Attaquer ce campement vous donnera du karma !");
				}
				
				// Détruire le camp (le flag PK/PvP est géré dans la méthode destroy())
				targetCamp[0].destroy(player);
			}
			else
			{
				player.sendMessage("Aucun campement ennemi à proximité.");
			}
			
			return true;
		}
		
		return false;
	}
	
	@Override
	public String[] getVoicedCommandList()
	{
		return VOICED_COMMANDS;
	}
}