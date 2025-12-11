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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * General Public License for more details.
 * 
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 */
/*
 * This file is part of the L2J Mobius project.
 * 
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package ai.others;

import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;

import ai.AbstractNpcAI;

/**
 * Gardiens du Trésor AI - Système de cartes aux trésors Chaque gardien est lié à une carte spécifique et donne des récompenses uniques
 */
public class TreasureMap extends AbstractNpcAI
{
	// IDs des Gardiens du Trésor
	private static final int[] GUARDIAN_IDS =
	{
		77001, // Gardien #1 - Phare de Gludin
		77002, // Gardien #2 - Derrière le cabanon
		77003, // Gardien #3 - Les petites ruines
		77004, // Gardien #4 - Le campement tipis
		77005, // Gardien #5 - Entre les deux lacs
		77006, // Gardien #6 - Au-dessus des Mahums
		77007, // Gardien #7 - Au pied du plus haut moulin
		77008, // Gardien #8 - Dans les ruines
		77009, // Gardien #9 - Au pied des rochers
		77010, // Gardien #10 - Forgotten Temple côté eau
		77011, // Gardien #11 - Petit campement de Dion
		77012, // Gardien #12 - Maison abandonnée
		77013, // Gardien #13 - A côté de la cata
		77014, // Gardien #14 - Maison calcinée de Gludio
		77015, // Gardien #15 - Ruine elfique
		77016, // Gardien #16 - La colline vers le chemin en S
		77017, // Gardien #17 - La maison vers le presque pont de pierre
		77018, // Gardien #18 - Sur l'île
		77019, // Gardien #19 - Dans la grange de foin
		77020 // Gardien #20 - Comme un sac de farine!
	};
	
	// IDs des cartes correspondantes (même index que les gardiens)
	private static final int[] MAP_IDS =
	{
		30110,
		30111,
		30112,
		30113,
		30114,
		30115,
		30116,
		30117,
		30118,
		30119,
		30120,
		30121,
		30122,
		30123,
		30124,
		30125,
		30126,
		30127,
		30128,
		30129
	};
	
	private TreasureMap()
	{
		addKillId(GUARDIAN_IDS);
		addSpawnId(GUARDIAN_IDS);
	}
	
	@Override
	public void onSpawn(Npc npc)
	{
		npc.setRandomWalking(false);
		return;
	}
	
	@Override
	public void onKill(Npc npc, Player killer, boolean isSummon)
	{
		// Trouver l'index du gardien
		final int guardianIndex = getGuardianIndex(npc.getId());
		if (guardianIndex == -1)
		{
			return;
		}
		
		// Vérifier si le tueur possède la carte correspondante
		final int requiredMapId = MAP_IDS[guardianIndex];
		
		if (hasQuestItems(killer, requiredMapId))
		{
			// Le joueur possède la carte - Détruire la carte
			takeItems(killer, requiredMapId, 1);
			
			// Donner les récompenses spécifiques à ce coffre
			giveRewards(killer, guardianIndex);
			
			// Message de succès
			killer.sendMessage("Vous avez trouvé le trésor ! La carte disparaît dans vos mains.");
			
			// Le NPC ne respawn pas (despawn définitif)
			npc.deleteMe();
		}
		else
		{
			// Le joueur n'a pas la carte - Le NPC respawn normalement
			killer.sendMessage("Ce coffre ne s'ouvrira pas sans l'objet appropriée.");
		}
		
		return;
	}
	
	/**
	 * Donne les récompenses spécifiques selon le coffre
	 */
	private void giveRewards(Player player, int treasureIndex)
	{
		switch (treasureIndex)
		{
			case 0: // Trésor #1 - Phare de Gludin
				giveItems(player, 57, 500000); // 500k Adena
				giveItems(player, 6673, 5); // 5x Blessed Scroll of Escape
				giveItems(player, 46666, 1); //
				break;
			
			case 1: // Trésor #2 - Derrière le cabanon
				giveItems(player, 57, 50000); // 750k Adena
				giveItems(player, 6573, 5); // BSeW C
				giveItems(player, 46666, 1); //
				break;
			
			case 2: // Trésor #3 - Les petites ruines
				giveItems(player, 57, 1000000); // 1M Adena
				giveItems(player, 959, 20);
				giveItems(player, 7696, 1);
				giveItems(player, 46666, 1);
				break;
			
			case 3: // Trésor #4 - Le campement tipis
				giveItems(player, 57, 800000); // 800k Adena
				giveItems(player, 8185, 1);
				giveItems(player, 46666, 1);
				break;
			
			case 4: // Trésor #5 - Entre les deux lacs
				giveItems(player, 46666, 10);
				break;
			
			case 5: // Trésor #6 - Au-dessus des Mahums
				giveItems(player, 57, 900000); // 900k Adena
				giveItems(player, 8913, 1);
				giveItems(player, 46666, 1);
				break;
			
			case 6: // Trésor #7 - Au pied du plus haut moulin
				giveItems(player, 57, 1000000); // 1.5M Adena
				giveItems(player, 6649, 1);
				giveItems(player, 46666, 1);
				break;
			
			case 7: // Trésor #8 - Dans les ruines
				giveItems(player, 57, 1000000); // 1M Adena
				giveItems(player, 21134, 30);
				giveItems(player, 728, 15);
				giveItems(player, 46666, 1);
				break;
			
			case 8: // Trésor #9 - Au pied des rochers
				giveItems(player, 57, 2000000); // 2M Adena
				giveItems(player, 961, 5);
				giveItems(player, 46666, 1);
				break;
			
			case 9: // Trésor #10 - Forgotten Temple côté eau
				giveItems(player, 57, 1800000); // 1.8M Adena
				giveItems(player, 7695, 1);
				giveItems(player, 46666, 1);
				break;
			
			case 10: // Trésor #11 - Petit campement de Dion
				giveItems(player, 57, 1300000); // 1.3M Adena
				giveItems(player, 9894, 1);
				giveItems(player, 4666, 1);
				break;
			
			case 11: // Trésor #12 - Maison abandonnée
				giveItems(player, 57, 2500000); // 2.5M Adena
				giveItems(player, 959, 3);
				giveItems(player, 46666, 1);
				break;
			
			case 12: // Trésor #13 - A côté de la cata
				giveItems(player, 57, 1600000); // 1.6M Adena
				giveItems(player, 8188, 1);
				giveItems(player, 46666, 1);
				break;
			
			case 13: // Trésor #14 - Maison calcinée de Gludio
				giveItems(player, 57, 22000); // 22k Adena
				giveItems(player, 7125, 20);
				giveItems(player, 46666, 1);
				break;
			
			case 14: // Trésor #15 - Ruine elfique
				giveItems(player, 57, 300000); // 300k Adena
				giveItems(player, 726, 12);
				giveItems(player, 46666, 1);
				break;
			
			case 15: // Trésor #16 - La colline vers le chemin en S
				giveItems(player, 57, 170000); // 170k Adena
				giveItems(player, 8186, 1);
				giveItems(player, 46666, 1);
				break;
			
			case 16: // Trésor #17 - La maison vers le presque pont de pierre
				giveItems(player, 57, 2800000); // 2.8M Adena
				giveItems(player, 4, 1);
				giveItems(player, 10242, 1);
				giveItems(player, 46666, 1);
				break;
			
			case 17: // Trésor #18 - Sur l'île
				giveItems(player, 57, 350000); // 350k Adena
				giveItems(player, 1374, 50);
				giveItems(player, 46666, 1);
				break;
			
			case 18: // Trésor #19 - Dans la grange de foin
				giveItems(player, 57, 2000000); // 2M Adena
				giveItems(player, 6648, 1);
				giveItems(player, 46666, 1);
				break;
			
			case 19: // Trésor #20 - Comme un sac de farine!
				giveItems(player, 57, 5000000); // 5M Adena (Jackpot!)
				giveItems(player, 6650, 1);
				giveItems(player, 950, 10); // 10x Scroll: Enchant Weapon (A-Grade)
				giveItems(player, 1538, 10); // 10x Blessed Scroll of Resurrection
				giveItems(player, 46666, 1); // 20x Blessed Scroll of Escape
				break;
		}
	}
	
	/**
	 * Trouve l'index du gardien dans le tableau
	 */
	private int getGuardianIndex(int npcId)
	{
		for (int i = 0; i < GUARDIAN_IDS.length; i++)
		{
			if (GUARDIAN_IDS[i] == npcId)
			{
				return i;
			}
		}
		return -1;
	}
	
	public static void main(String[] args)
	{
		new TreasureMap();
	}
}