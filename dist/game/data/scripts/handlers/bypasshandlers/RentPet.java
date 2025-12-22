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
				msg.setHtml("<html><body>" + "<title>Gestionnaire de Montures</title>" + "<center>Gestionnaire de Montures</center><br>" + "Bonjour ! Je peux vous louer différentes montures pour vos déplacements.<br>" + "Choisissez votre monture :<br><br>" + "<table border=0 width=280>" + "<tr><td><a action=\"bypass -h npc_%objectId%_RentPet 1\">Strider Rouge</a></td><td>dès 500 adena</td></tr>" + "<tr><td><a action=\"bypass -h npc_%objectId%_RentPet 2\">Fenrir</a></td><td>dès 1000 adena</td></tr>" + "<tr><td><a action=\"bypass -h npc_%objectId%_RentPet 3\">Strider Guardien</a></td><td>dès 300 adena</td></tr>" + "<tr><td><a action=\"bypass -h npc_%objectId%_RentPet 4\">Fenrir Blanc</a></td><td>dès 700 adena</td></tr>" + "</table><br>" + "<font color=\"LEVEL\">Attention :</font> Vous devez désarmer vos armes avant de monter !<br>" + "</body></html>");
				msg.replace("%objectId%", String.valueOf(target.asNpc().getObjectId()));
				player.sendPacket(msg);
			}
			else if (st.countTokens() == 1)
			{
				final int mountChoice = Integer.parseInt(st.nextToken());
				showMountDurations(player, target, mountChoice);
			}
			else
			{
				final int mountChoice = Integer.parseInt(st.nextToken());
				final int durationChoice = Integer.parseInt(st.nextToken());
				tryRentPet(player, mountChoice, durationChoice);
			}
			
			return true;
		}
		catch (Exception e)
		{
			LOGGER.info("Exception in " + getClass().getSimpleName());
		}
		return false;
	}
	
	private void showMountDurations(Player player, Creature target, int mountChoice)
	{
		final String[] mountNames =
		{
			"Strider rouge",
			"Fenrir",
			"Strider Gardien",
			"Fenrir Blanc"
		};
		final int[][] mountCosts =
		{
			{
				500,
				1000,
				2500,
				5000
			}, // Strider
			{
				1000,
				2000,
				5000,
				10000
			}, // Wyvern
			{
				300,
				600,
				1500,
				3000
			}, // Loup
			{
				700,
				1400,
				3500,
				7000
			} // Lion
		};
		
		if ((mountChoice < 1) || (mountChoice > mountNames.length))
		{
			return;
		}
		
		final int idx = mountChoice - 1;
		final NpcHtmlMessage msg = new NpcHtmlMessage(target.asNpc().getObjectId());
		msg.setHtml("<html><body>" + "<title>Gestionnaire de Montures</title>" + "<center>Gestionnaire de Montures - " + mountNames[idx] + "</center><br>" + "Voici mes tarifs :<br><br>" + "<table border=0 width=280>" + "<tr><td width=140>Durée</td><td width=140>Prix</td></tr>" + "<tr><td><a action=\"bypass -h npc_%objectId%_RentPet " + mountChoice + " 1\">30 secondes</a></td><td>" + mountCosts[idx][0] + " adena</td></tr>" + "<tr><td><a action=\"bypass -h npc_%objectId%_RentPet " + mountChoice + " 2\">1 minute</a></td><td>" + mountCosts[idx][1] + " adena</td></tr>" + "<tr><td><a action=\"bypass -h npc_%objectId%_RentPet " + mountChoice + " 3\">10 minutes</a></td><td>" + mountCosts[idx][2] + " adena</td></tr>" + "<tr><td><a action=\"bypass -h npc_%objectId%_RentPet " + mountChoice + " 4\">30 minutes</a></td><td>" + mountCosts[idx][3] + " adena</td></tr>" + "</table><br>" + "<font color=\"LEVEL\">Attention :</font> Vous devez désarmer vos armes avant de monter !<br>" + "</body></html>");
		msg.replace("%objectId%", String.valueOf(target.asNpc().getObjectId()));
		player.sendPacket(msg);
	}
	
	public static void tryRentPet(Player player, int mountChoice, int petValue)
	{
		if ((player == null) || player.hasSummon() || player.isMounted() || player.isRentedPet() || player.isTransformed() || player.isCursedWeaponEquipped())
		{
			return;
		}
		if (!player.disarmWeapons())
		{
			return;
		}
		
		// IDs des montures
		final int[] petIds =
		{
			16039,
			16041,
			16068,
			16042
		}; // Strider, Wyvern, Loup, Lion
		
		// Prix par monture
		final int[][] costs =
		{
			{
				500,
				1000,
				2500,
				5000
			}, // Strider
			{
				1000,
				2000,
				5000,
				10000
			}, // Fenrir
			{
				300,
				600,
				1500,
				3000
			}, // Loup
			{
				700,
				1400,
				3500,
				7000
			} // Lion
		};
		
		final int[] ridetime =
		{
			30, // 30 sec
			60, // 1 min
			600, // 10 min
			1800 // 30 min
		};
		
		// Vérification des valeurs
		if ((mountChoice < 1) || (mountChoice > petIds.length) || (petValue < 1) || (petValue > 4))
		{
			return;
		}
		
		final int petId = petIds[mountChoice - 1];
		final int price = costs[mountChoice - 1][petValue - 1];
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