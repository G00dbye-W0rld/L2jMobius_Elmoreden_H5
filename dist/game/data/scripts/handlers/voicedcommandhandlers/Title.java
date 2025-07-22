/*
 * This file is part of the L2J Mobius project.
 * 
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 * 
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 * 
 * You should have received a copy of the GNU General Public License along with this program.
 * If not, see <http://www.gnu.org/licenses/>.
 */
package handlers.voicedcommandhandlers;
import java.util.StringTokenizer;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.l2jmobius.gameserver.handler.IVoicedCommandHandler;
import org.l2jmobius.gameserver.model.actor.Player;
/**
 * Commande .titre pour changer le titre du joueur (avec prise en charge des espaces). Vérifie également la validité du titre avant de l'appliquer.
 * @author Harda
 */
public class Title implements IVoicedCommandHandler
{
	private static final String[] VOICED_COMMANDS =
	{
		"titre"
	};
	private static final Logger LOGGER = Logger.getLogger(Title.class.getName());
	
	@Override
	public boolean useVoicedCommand(String command, Player activeChar, String target)
	{
		try
		{
			// Si pas de paramètres ou paramètres vides, retirer le titre
			if ((target == null) || target.trim().isEmpty())
			{
				activeChar.setTitle("");
				activeChar.broadcastTitleInfo();
				activeChar.sendMessage("Votre titre a ete supprime.");
				return true;
			}
			
			// Construire le titre en conservant les espaces
			StringTokenizer st = new StringTokenizer(target);
			StringBuilder titleBuilder = new StringBuilder();
			
			while (st.hasMoreTokens())
			{
				if (titleBuilder.length() > 0)
				{
					titleBuilder.append(" ");
				}
				titleBuilder.append(st.nextToken());
			}
			
			String newTitle = titleBuilder.toString().trim(); // Nettoyage des espaces superflus
			
			// Si après traitement le titre est vide, le supprimer
			if (newTitle.isEmpty())
			{
				activeChar.setTitle("");
				activeChar.broadcastTitleInfo();
				activeChar.sendMessage("Votre titre a ete supprime.");
				return true;
			}
			
			// Vérification de la longueur du titre
			if (newTitle.length() < 3)
			{
				activeChar.sendMessage("Le titre doit contenir au moins 3 caracteres ou etre vide pour supprimer le titre.");
				return false;
			}
			if (newTitle.length() > 16)
			{
				activeChar.sendMessage("Le titre ne peut pas depasser 16 caracteres.");
				return false;
			}
			
			// Vérification des caractères interdits (exemple : caractères spéciaux)
			if (!newTitle.matches("[a-zA-ZÀ-ÿ0-9 '-]+")) // Lettres, chiffres, apostrophe et tiret autorisés
			{
				activeChar.sendMessage("Le titre contient des caracteres non autorises.");
				return false;
			}
			
			// Appliquer le nouveau titre
			activeChar.setTitle(newTitle);
			activeChar.broadcastTitleInfo(); // Met à jour l'affichage
			activeChar.sendMessage("Votre titre a ete change avec succes en : " + newTitle);
			return true;
		}
		catch (Exception e)
		{
			activeChar.sendMessage("Une erreur s'est produite lors du changement de titre.");
			LOGGER.log(Level.WARNING, "Erreur dans la commande .titre", e);
			return false;
		}
	}
	
	@Override
	public String[] getVoicedCommandList()
	{
		return VOICED_COMMANDS;
	}
}