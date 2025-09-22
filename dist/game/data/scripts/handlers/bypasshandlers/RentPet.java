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
 * IN CONNECTION WITH THE SOFTWARE OR USE OR OTHER DEALINGS IN THE SOFTWARE.
 */
package handlers.bypasshandlers;

import java.util.StringTokenizer;

import org.l2jmobius.Config;
import org.l2jmobius.gameserver.handler.IBypassHandler;
import org.l2jmobius.gameserver.model.actor.Creature;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.actor.instance.Merchant;
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;
import org.l2jmobius.gameserver.network.serverpackets.SetupGauge;

public class RentPet implements IBypassHandler
{
	private static final String[] COMMANDS =
	{
		"RentPet"
	};
	
	@Override
	public boolean useBypass(String command, Player player, Creature target)
	{
		if (!(target instanceof Merchant))
		{
			return false;
		}
		
		if (!Config.ALLOW_RENTPET)
		{
			return false;
		}
		
		if (!Config.LIST_PET_RENT_NPC.contains(target.getId()))
		{
			return false;
		}
		
		try
		{
			final StringTokenizer st = new StringTokenizer(command, " ");
			st.nextToken();
			
			if (st.countTokens() < 1)
			{
				final NpcHtmlMessage msg = new NpcHtmlMessage(target.asNpc().getObjectId());
				msg.setHtml("<html><body>" + "<title>Gestionnaire de Montures</title>" + "<center>Gestionnaire de Montures</center><br>" + "Bonjour ! Je peux vous louer un Strider pour vos déplacements.<br>" + "Voici mes tarifs :<br><br>" + "<table border=0 width=280>" + "<tr><td width=140>Durée</td><td width=140>Prix</td></tr>" + "<tr><td><a action=\"bypass -h npc_%objectId%_RentPet 1\">30 secondes</a></td><td>900 adena</td></tr>" + "<tr><td><a action=\"bypass -h npc_%objectId%_RentPet 2\">1 minute</a></td><td>3600 adena</td></tr>" + "<tr><td><a action=\"bypass -h npc_%objectId%_RentPet 3\">10 minutes</a></td><td>360000 adena</td></tr>" + "<tr><td><a action=\"bypass -h npc_%objectId%_RentPet 4\">30 minutes</a></td><td>1080000 adena</td></tr>" + "</table><br>" + "<font color=\"LEVEL\">Attention :</font> Vous devez désarmer vos armes avant de monter !<br>" + "</body></html>");
				msg.replace("%objectId%", String.valueOf(target.asNpc().getObjectId()));
				player.sendPacket(msg);
			}
			else
			{
				tryRentPet(player, Integer.parseInt(st.nextToken()));
			}
			
			return true;
		}
		catch (Exception e)
		{
			LOGGER.info("Exception in " + getClass().getSimpleName());
		}
		return false;
	}
	
	public static void tryRentPet(Player player, int petValue)
	{
		if ((player == null) || player.hasSummon() || player.isMounted() || player.isRentedPet() || player.isTransformed() || player.isCursedWeaponEquipped())
		{
			return;
		}
		if (!player.disarmWeapons())
		{
			return;
		}
		
		// Uniquement le Strider maintenant (ID 12526)
		final int petId = 12526;
		
		// Prix pour Strider (anciens prix Wyvern divisés par 2)
		final int[] cost =
		{
			900, // 30 sec
			3600, // 1 min
			360000, // 10 min
			1080000 // 30 min
		};
		final int[] ridetime =
		{
			30, // 30 sec
			60, // 1 min
			600, // 10 min
			1800 // 30 min
		};
		
		// Vérification de la valeur
		if ((petValue < 1) || (petValue > 4))
		{
			return;
		}
		
		final int price = cost[petValue - 1];
		final int time = ridetime[petValue - 1];
		
		if (!player.reduceAdena(ItemProcessType.FEE, price, player.getLastFolkNPC(), true))
		{
			return;
		}
		
		player.mount(petId, 0, false);
		player.sendPacket(new SetupGauge(player.getObjectId(), 3, time * 1000));
		player.startRentPet(time);
	}
	
	@Override
	public String[] getBypassList()
	{
		return COMMANDS;
	}
}