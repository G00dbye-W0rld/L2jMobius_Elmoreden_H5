package org.l2jmobius.gameserver.util;

import java.io.File;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Gestionnaire des images personnalisées au format DDS
 * @author Harda
 */
public class ImagesManager
{
	private static final Logger LOGGER = Logger.getLogger(ImagesManager.class.getName());
	private static final String IMAGES_PATH = "data/images/"; // Chemin vers vos images
	private static final Map<String, byte[]> IMAGES_CACHE = new HashMap<>();
	
	/**
	 * Charge toutes les images DDS au démarrage du serveur
	 */
	public static void load()
	{
		IMAGES_CACHE.clear();
		
		final File imagesDir = new File(IMAGES_PATH);
		if (!imagesDir.exists())
		{
			imagesDir.mkdirs();
			LOGGER.info("ImagesManager: Dossier " + IMAGES_PATH + " créé.");
			return;
		}
		
		final File[] files = imagesDir.listFiles((dir, name) -> name.toLowerCase().endsWith(".dds"));
		if ((files == null) || (files.length == 0))
		{
			LOGGER.info("ImagesManager: Aucune image trouvée dans " + IMAGES_PATH);
			return;
		}
		
		int count = 0;
		for (File file : files)
		{
			try
			{
				byte[] data = Files.readAllBytes(file.toPath());
				IMAGES_CACHE.put(file.getName(), data);
				count++;
			}
			catch (Exception e)
			{
				LOGGER.log(Level.WARNING, "ImagesManager: Erreur lors du chargement de " + file.getName(), e);
			}
		}
		
		LOGGER.info("ImagesManager: " + count + " image(s) chargée(s).");
	}
	
	/**
	 * Récupère les données binaires d'une image
	 * @param filename Nom du fichier (ex: logo_256_128.dds)
	 * @return byte array de l'image ou null si introuvable
	 */
	public static byte[] getBytes(String filename)
	{
		return IMAGES_CACHE.get(filename);
	}
	
	/**
	 * Vérifie si une image existe
	 * @param filename Nom du fichier
	 * @return true si l'image existe
	 */
	public static boolean exists(String filename)
	{
		return IMAGES_CACHE.containsKey(filename);
	}
}