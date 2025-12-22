/*
 * Copyright (c) 2013 L2jMobius
 * 
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 * 
 * The above copyright notice and this permission notice shall be
 * included in all copies or substantial portions of the Software.
 * 
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR
 * IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */
package fr.l2cqfd.cache;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.l2jmobius.Config;
import org.l2jmobius.gameserver.managers.IdManager;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.network.serverpackets.PledgeCrest;
import org.l2jmobius.gameserver.util.DDSConverter;

import gnu.trove.TIntObjectHashMap;

/**
 * @author Krunchy a load dans : GameServer.java import fr.l2cqfd.cache.ImagesCache; printSection("ImagesCache"); ImagesCache.getInstance(); exemple d'utilisation dans la fonction : sendImage
 */
public class ImagesCache
{
	private static final Logger _log = LoggerFactory.getLogger(ImagesCache.class);
	private static final int[] SIZES =
	{
		1,
		2,
		4,
		8,
		16,
		32,
		64,
		128,
		256,
		512,
		1024
	};
	private static final int MAX_SIZE = SIZES[(SIZES.length - 1)];
	
	public static final Pattern HTML_PATTERN = Pattern.compile("\\%image\\(([^\\)]+)\\)\\%", 32);
	
	private static final ImagesCache _instance = new ImagesCache();
	
	private final Map<String, Integer> _imagesId = new HashMap<>();
	
	private final TIntObjectHashMap _images = new TIntObjectHashMap();
	
	private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
	private final Lock readLock = lock.readLock();
	// private final Lock writeLock = lock.writeLock();
	
	public static final ImagesCache getInstance()
	{
		return _instance;
	}
	
	private ImagesCache()
	{
		load();
	}
	
	public void load()
	{
		File dir = new File(Config.DATAPACK_ROOT, "images");
		if ((!dir.exists()) || (!dir.isDirectory()))
		{
			_log.info("ImagesCache: Files missing, loading aborted.");
			return;
		}
		
		int count = 0;
		for (File file : dir.listFiles())
		{
			if (!file.isDirectory())
			{
				file = resizeImage(file);
				if (file != null)
				{
					count++;
					
					String fileName = file.getName();
					ByteBuffer bf = DDSConverter.convertToDDS(file);
					byte[] image = bf.array();
					int imageId = IdManager.getInstance().getNextId();
					
					_imagesId.put(fileName.toLowerCase(), Integer.valueOf(imageId));
					_images.put(imageId, image);
				}
			}
		}
		_log.info("Loaded: " + count + " images");
	}
	
	private static File resizeImage(File file)
	{
		BufferedImage image;
		try
		{
			image = ImageIO.read(file);
		}
		catch (IOException ioe)
		{
			_log.error("ImagesCache: Error while resizing " + file.getName() + " image.");
			return null;
		}
		
		if (image == null)
		{
			return null;
		}
		int width = image.getWidth();
		int height = image.getHeight();
		
		boolean resizeWidth = true;
		if (width > MAX_SIZE)
		{
			image = image.getSubimage(0, 0, MAX_SIZE, height);
			resizeWidth = false;
		}
		
		boolean resizeHeight = true;
		if (height > MAX_SIZE)
		{
			image = image.getSubimage(0, 0, width, MAX_SIZE);
			resizeHeight = false;
		}
		
		int resizedWidth = width;
		if (resizeWidth)
		{
			for (int size : SIZES)
			{
				if (size >= width)
				{
					resizedWidth = size;
					break;
				}
			}
		}
		int resizedHeight = height;
		if (resizeHeight)
		{
			for (int size : SIZES)
			{
				if (size >= height)
				{
					resizedHeight = size;
					break;
				}
			}
		}
		if ((resizedWidth != width) || (resizedHeight != height))
		{
			for (int x = 0; x < resizedWidth; x++)
			{
				for (int y = 0; y < resizedHeight; y++)
				{
					image.setRGB(x, y, Color.BLACK.getRGB());
				}
			}
			String filename = file.getName();
			String format = filename.substring(filename.lastIndexOf("."));
			try
			{
				ImageIO.write(image, format, file);
			}
			catch (IOException ioe)
			{
				_log.error("ImagesCache: Error while resizing " + file.getName() + " image.");
				return null;
			}
		}
		return file;
	}
	
	public int getImageId(String val)
	{
		int imageId = 0;
		
		readLock.lock();
		try
		{
			if (_imagesId.get(val.toLowerCase()) != null)
			{
				imageId = _imagesId.get(val.toLowerCase()).intValue();
			}
		}
		finally
		{
			readLock.unlock();
		}
		
		return imageId;
	}
	
	public byte[] getImage(int imageId)
	{
		byte[] image = null;
		
		readLock.lock();
		try
		{
			image = (byte[]) _images.get(imageId);
		}
		finally
		{
			readLock.unlock();
		}
		
		return image;
	}
	
	public void sendImage(Player player, String _htmlCode)
	{
		Matcher m = ImagesCache.HTML_PATTERN.matcher(_htmlCode);
		while (m.find())
		{
			String imageName = m.group(1);
			int imageId = ImagesCache.getInstance().getImageId(imageName);
			_htmlCode = _htmlCode.replaceAll("%image:" + imageName + "%", "Crest.crest_" + Config.REQUEST_ID + "_" + imageId);
			byte[] image = ImagesCache.getInstance().getImage(imageId);
			if (image != null)
			{
				player.sendPacket(new PledgeCrest(imageId, image));
			}
		}
	}
}