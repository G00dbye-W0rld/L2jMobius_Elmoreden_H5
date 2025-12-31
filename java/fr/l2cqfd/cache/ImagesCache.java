package fr.l2cqfd.cache;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

import org.l2jmobius.Config;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.network.serverpackets.PledgeCrest;
import org.l2jmobius.gameserver.util.DDSConverter;

public class ImagesCache
{
	private static final Logger LOGGER = Logger.getLogger(ImagesCache.class.getName());
	
	private static final Pattern IMG_PATTERN = Pattern.compile("<img\\s+src=\"img://([^\"]+)\"([^>]*)>", Pattern.CASE_INSENSITIVE);
	
	private static final int[] VALID_SIZES =
	{
		1,
		2,
		4,
		8,
		16,
		32,
		64,
		128,
		256
	};
	private static final int MAX_SIZE = 256;
	private static final int ID_OFFSET = 50000;
	
	private final Map<String, ImageData> _images = new HashMap<>();
	
	private final Map<Integer, ImageData> _imagesById = new HashMap<>();
	
	public static class ImageData
	{
		public final String name;
		public final int id;
		public final byte[] ddsData;
		public final int width;
		public final int height;
		
		public ImageData(String name, int id, byte[] ddsData, int width, int height)
		{
			this.name = name;
			this.id = id;
			this.ddsData = ddsData;
			this.width = width;
			this.height = height;
		}
	}
	
	protected ImagesCache()
	{
		load();
	}
	
	public void load()
	{
		_images.clear();
		_imagesById.clear();
		
		final File imageDir = new File(Config.DATAPACK_ROOT, "images");
		if (!imageDir.exists())
		{
			LOGGER.info("ImageCache: Creating directory: " + imageDir.getAbsolutePath());
			imageDir.mkdirs();
			return;
		}
		
		final File[] files = imageDir.listFiles();
		if ((files == null) || (files.length == 0))
		{
			LOGGER.info("ImageCache: No images found.");
			return;
		}
		
		int count = 0;
		for (File file : files)
		{
			if (file.isDirectory() || file.getName().startsWith("."))
			{
				continue;
			}
			
			final String fileName = file.getName();
			final String fileNameLower = fileName.toLowerCase();
			
			if (!fileNameLower.matches(".*\\.(jpg|jpeg|png|bmp|gif)$"))
			{
				continue;
			}
			
			try
			{
				final BufferedImage img = ImageIO.read(file);
				if (img == null)
				{
					LOGGER.warning("ImageCache: Failed to load: " + fileName);
					continue;
				}
				
				final BufferedImage processed = processImage(img);
				
				final ByteBuffer dds = DDSConverter.convertToDDS(processed);
				if (dds == null)
				{
					LOGGER.warning("ImageCache: DDS conversion failed: " + fileName);
					continue;
				}
				
				dds.rewind();
				final byte[] ddsData = new byte[dds.remaining()];
				dds.get(ddsData);
				
				final String nameNoExt = fileNameLower.substring(0, fileNameLower.lastIndexOf('.'));
				final int id = generateId(nameNoExt);
				
				final ImageData imageData = new ImageData(nameNoExt, id, ddsData, processed.getWidth(), processed.getHeight());
				
				_images.put(fileNameLower, imageData);
				_images.put(nameNoExt, imageData);
				_imagesById.put(id, imageData);
				
				count++;
				LOGGER.info(String.format("ImageCache: Loaded '%s' -> ID:%d (%dx%d)", fileName, id, imageData.width, imageData.height));
			}
			catch (Exception e)
			{
				LOGGER.log(Level.WARNING, "ImageCache: Error loading " + fileName, e);
			}
		}
		
		LOGGER.info("ImageCache: Loaded " + count + " images.");
	}
	
	private int generateId(String name)
	{
		int hash = name.hashCode();
		hash = Math.abs(hash) % 10000;
		return ID_OFFSET + hash;
	}
	
	private BufferedImage processImage(BufferedImage source)
	{
		final int w = Math.min(source.getWidth(), MAX_SIZE);
		final int h = Math.min(source.getHeight(), MAX_SIZE);
		final int targetW = getNextPowerOfTwo(w);
		final int targetH = getNextPowerOfTwo(h);
		
		if ((w == targetW) && (h == targetH) && !source.getColorModel().hasAlpha())
		{
			return source;
		}
		
		final BufferedImage result = new BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_RGB);
		final Graphics2D g = result.createGraphics();
		g.setColor(Color.BLACK);
		g.fillRect(0, 0, targetW, targetH);
		g.drawImage(source, 0, 0, Math.min(w, targetW), Math.min(h, targetH), null);
		g.dispose();
		
		return result;
	}
	
	private int getNextPowerOfTwo(int value)
	{
		for (int size : VALID_SIZES)
		{
			if (size >= value)
			{
				return size;
			}
		}
		return MAX_SIZE;
	}
	
	public String processHtml(Player player, String html)
	{
		if ((player == null) || (html == null) || html.isEmpty())
		{
			return html;
		}
		
		LOGGER.info("ImageCache.processHtml called for player: " + player.getName());
		LOGGER.info("HTML before: " + html.substring(0, Math.min(200, html.length())));
		
		final Matcher matcher = IMG_PATTERN.matcher(html);
		final StringBuffer result = new StringBuffer();
		int replacements = 0;
		
		while (matcher.find())
		{
			final String fileName = matcher.group(1);
			final String attributes = matcher.group(2);
			
			LOGGER.info("ImageCache: Found img:// tag for file: " + fileName);
			
			final String fileNameLower = fileName.toLowerCase();
			final ImageData imageData = _images.get(fileNameLower);
			
			if (imageData != null)
			{
				player.sendPacket(new PledgeCrest(imageData.id, imageData.ddsData));
				
				final String replacement = "<img src=\"Crest.crest_" + Config.SERVER_ID + "_" + imageData.id + "\"" + attributes + ">";
				matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
				
				replacements++;
				LOGGER.info("ImageCache: Replaced '" + fileName + "' with crest ID " + imageData.id);
			}
			else
			{
				
				LOGGER.warning("ImageCache: Image not found: " + fileName);
				matcher.appendReplacement(result, Matcher.quoteReplacement(matcher.group(0)));
			}
		}
		
		matcher.appendTail(result);
		
		LOGGER.info("ImageCache: Made " + replacements + " replacements");
		LOGGER.info("HTML after: " + result.substring(0, Math.min(200, result.length())));
		
		return result.toString();
	}
	
	public ImageData getImage(String name)
	{
		return _images.get(name.toLowerCase());
	}
	
	public ImageData getImageById(int id)
	{
		return _imagesById.get(id);
	}
	
	public void reload()
	{
		LOGGER.info("ImageCache: Reloading...");
		load();
	}
	
	public int getImageCount()
	{
		return _imagesById.size();
	}
	
	public static ImagesCache getInstance()
	{
		return SingletonHolder.INSTANCE;
	}
	
	private static class SingletonHolder
	{
		protected static final ImagesCache INSTANCE = new ImagesCache();
	}
}