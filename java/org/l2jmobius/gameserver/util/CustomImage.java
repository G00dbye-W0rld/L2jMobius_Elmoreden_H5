package org.l2jmobius.gameserver.util;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.l2jmobius.Config;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;
import org.l2jmobius.gameserver.network.serverpackets.PledgeCrest;

/**
 * Système d'affichage d'images personnalisées dans les dialogues HTML Utilise la syntaxe: [img]nom_largeur_hauteur.dds[/img]
 */
public class CustomImage
{
	private static final Logger LOGGER = Logger.getLogger(CustomImage.class.getName());
	
	// Compteur atomique pour générer des IDs uniques
	// Utilise un timestamp pour éviter les collisions après restart
	private static final AtomicInteger CREST_ID_COUNTER = new AtomicInteger((int) (System.currentTimeMillis() / 1000));
	
	// Regex pour détecter les balises [img]fichier_largeur_hauteur.dds[/img]
	private static final Pattern PATTERN = Pattern.compile("\\[img\\](\\w+_(\\d+)_(\\d+)\\.dds)\\[\\/img\\]", Pattern.CASE_INSENSITIVE);
	
	// Format de la balise img L2
	private static final String CREST_FORMAT = "<img src=\"Crest.crest_%d_%d\" width=%d height=%d>";
	
	/**
	 * Envoie les images DDS au client via PledgeCrest
	 * @param player Le joueur qui reçoit le message
	 * @param html Le message HTML contenant les balises [img]
	 */
	public static void sendPackets(Player player, NpcHtmlMessage html)
	{
		if (html.getHtml() == null)
		{
			return;
		}
		
		final Matcher matcher = PATTERN.matcher(html.getHtml());
		while (matcher.find())
		{
			try
			{
				final String imageTag = matcher.group(0);
				final String filename = matcher.group(1);
				final int width = Integer.parseInt(matcher.group(2));
				final int height = Integer.parseInt(matcher.group(3));
				
				// Vérification: dimensions doivent être des puissances de 2
				if (!isPowerOfTwo(width) || !isPowerOfTwo(height))
				{
					LOGGER.warning("CustomImage: " + filename + " doit avoir des dimensions en puissance de 2 (2, 4, 8, 16, 32, 64, 128, 256...)");
					continue;
				}
				
				// Récupération des données de l'image
				final byte[] data = ImagesManager.getBytes(filename);
				if (data == null)
				{
					LOGGER.warning("CustomImage: Image " + filename + " introuvable dans data/images/");
					continue;
				}
				
				// Génération d'un ID unique pour le crest
				final int crestId = CREST_ID_COUNTER.getAndIncrement();
				
				// Remplacement de la balise [img] par la balise <img> L2
				final String replacement = String.format(CREST_FORMAT, Config.REQUEST_ID, crestId, width, height);
				html.replace(imageTag, replacement);
				
				// Envoi du packet PledgeCrest au client
				player.sendPacket(new PledgeCrest(crestId, data));
			}
			catch (Exception e)
			{
				LOGGER.warning("CustomImage: Erreur lors du traitement de l'image - " + e.getMessage());
			}
		}
	}
	
	/**
	 * Vérifie si un nombre est une puissance de 2
	 * @param n Le nombre à vérifier
	 * @return true si c'est une puissance de 2
	 */
	private static boolean isPowerOfTwo(int n)
	{
		return (n > 0) && ((n & (n - 1)) == 0);
	}
}