package quests.Q10506_Herborist;

import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.quest.Quest;
import org.l2jmobius.gameserver.model.quest.QuestState;
import org.l2jmobius.gameserver.model.quest.State;

/**
 * Quête : Le Masque de la Peste de Giran Version SOLO et RÉPÉTABLE
 * @author Harda
 */
public class Q10506_Herborist extends Quest
{
	// NPC
	private static final int HERBORISTE_GIRAN = 900400;
	
	// Mobs
	private static final int[] MOBS =
	{
		20156, // Drop plantes (Mandragore)
		20155, // Drop essences (Mandrake Sprout)
		20154 // Drop essences (Mandragora Sapling)
	};
	
	// Items
	private static final int INGREDIENT_PLANTE = 3121; // Fruits de Mandragore
	private static final int INGREDIENT_ESSENCE = 3265; // Pétales de Mandragore
	private static final int MASQUE_PESTE = 46667; // Masque de la Peste de Giran
	
	// Quantités requises
	private static final int REQUIRED_PLANTES = 50;
	private static final int REQUIRED_ESSENCES = 40;
	
	// Restrictions
	private static final int MIN_LEVEL = 20;
	
	// Taux de drop (ajustés pour le solo)
	private static final int DROP_CHANCE_PLANTES = 80; // 80% pour les plantes
	private static final int DROP_CHANCE_ESSENCES = 70; // 70% pour les essences
	
	public Q10506_Herborist()
	{
		super(10506);
		addStartNpc(HERBORISTE_GIRAN);
		addTalkId(HERBORISTE_GIRAN);
		addKillId(MOBS);
		registerQuestItems(INGREDIENT_PLANTE, INGREDIENT_ESSENCE);
	}
	
	@Override
	public String onEvent(String event, Npc npc, Player player)
	{
		final QuestState qs = getQuestState(player, false);
		if (qs == null)
		{
			return null;
		}
		
		String htmltext = null;
		
		switch (event)
		{
			case "900400-03.htm":
			case "900400-04.htm":
			{
				htmltext = event;
				break;
			}
			case "startQuest":
			{
				if (qs.isCreated())
				{
					qs.startQuest();
					htmltext = "900400-05.htm";
				}
				break;
			}
			case "exchange":
			{
				if (qs.isCond(2))
				{
					final long plantesCount = getQuestItemsCount(player, INGREDIENT_PLANTE);
					final long essencesCount = getQuestItemsCount(player, INGREDIENT_ESSENCE);
					
					if ((plantesCount >= REQUIRED_PLANTES) && (essencesCount >= REQUIRED_ESSENCES))
					{
						// Retire les ingrédients
						takeItems(player, INGREDIENT_PLANTE, REQUIRED_PLANTES);
						takeItems(player, INGREDIENT_ESSENCE, REQUIRED_ESSENCES);
						
						// Donne les récompenses
						giveItems(player, MASQUE_PESTE, 1);
						addExpAndSp(player, 500000, 50000);
						
						// Complète la quête en mode RÉPÉTABLE
						qs.exitQuest(true, true); // true = répétable
						htmltext = "900400-07.htm";
					}
					else
					{
						htmltext = "900400-06.htm"; // Pas assez d'ingrédients
					}
				}
				break;
			}
		}
		return htmltext;
	}
	
	@Override
	public String onTalk(Npc npc, Player player)
	{
		final QuestState qs = getQuestState(player, true);
		String htmltext = getNoQuestMsg(player);
		
		switch (qs.getState())
		{
			case State.CREATED:
			{
				// Vérification du niveau uniquement
				if (player.getLevel() < MIN_LEVEL)
				{
					htmltext = "900400-01.htm";
				}
				else
				{
					htmltext = "900400-02.htm";
				}
				break;
			}
			case State.STARTED:
			{
				if (qs.isCond(1))
				{
					htmltext = "900400-05.htm"; // En cours de collecte
				}
				else if (qs.isCond(2))
				{
					htmltext = "900400-06.htm"; // Collecte terminée
				}
				break;
			}
			case State.COMPLETED:
			{
				// Comme la quête est répétable, on ne devrait normalement pas arriver ici
				// Mais au cas où, on remet le joueur en état CREATED
				qs.setState(State.CREATED);
				htmltext = "900400-02.htm";
				break;
			}
		}
		return htmltext;
	}
	
	@Override
	public void onKill(Npc npc, Player killer, boolean isSummon)
	{
		final QuestState qs = getQuestState(killer, false);
		
		// Vérifie que le joueur a la quête active et est en condition 1
		if ((qs == null) || !qs.isCond(1))
		{
			return;
		}
		
		// Drop selon le type de mob
		switch (npc.getId())
		{
			case 20156: // Mob qui drop les Fruits de Mandragore
			{
				if (getQuestItemsCount(killer, INGREDIENT_PLANTE) < REQUIRED_PLANTES)
				{
					if (getRandom(100) < DROP_CHANCE_PLANTES)
					{
						giveItems(killer, INGREDIENT_PLANTE, 1);
						playSound(killer, "ItemSound.quest_itemget");
					}
				}
				break;
			}
			case 20155: // Mobs qui drop les Pétales de Mandragore
			case 20154:
			{
				if (getQuestItemsCount(killer, INGREDIENT_ESSENCE) < REQUIRED_ESSENCES)
				{
					if (getRandom(100) < DROP_CHANCE_ESSENCES)
					{
						giveItems(killer, INGREDIENT_ESSENCE, 1);
						playSound(killer, "ItemSound.quest_itemget");
					}
				}
				break;
			}
		}
		
		// Vérifie si la collecte est complète
		if ((getQuestItemsCount(killer, INGREDIENT_PLANTE) >= REQUIRED_PLANTES) && (getQuestItemsCount(killer, INGREDIENT_ESSENCE) >= REQUIRED_ESSENCES))
		{
			qs.setCond(2, true);
		}
	}
}