package quests.Q10506_Herborist;

import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.quest.Quest;
import org.l2jmobius.gameserver.model.quest.QuestState;
import org.l2jmobius.gameserver.model.quest.State;

/**
 * Quête : Le Masque de la Peste de Giran
 * @author Harda
 */
public class Q10506_Herborist extends Quest
{
	// NPC
	private static final int HERBORISTE_GIRAN = 900400;
	
	// Mobs
	private static final int[] MOBS =
	{
		20156, // Drop plantes
		20155, // Drop essences
		20154 // Drop essences
	};
	
	// Items
	private static final int INGREDIENT_PLANTE = 3121;
	private static final int INGREDIENT_ESSENCE = 3265;
	private static final int MASQUE_PESTE = 20022;
	
	// Quantités requises
	private static final int REQUIRED_PLANTES = 50;
	private static final int REQUIRED_ESSENCES = 40;
	
	// Restrictions
	private static final int MIN_LEVEL = 30;
	private static final int MIN_PARTY_SIZE = 3;
	private static final int PARTY_RANGE = 1500;
	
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
				// Double vérification au moment de l'acceptation
				if (player.getParty() == null)
				{
					return "900400-noparty.htm";
				}
				
				if (player.getParty().getMemberCount() < MIN_PARTY_SIZE)
				{
					return "900400-partysmall.htm";
				}
				
				qs.startQuest();
				htmltext = "900400-05.htm";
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
						// Retire les items du joueur qui échange
						takeItems(player, INGREDIENT_PLANTE, REQUIRED_PLANTES);
						takeItems(player, INGREDIENT_ESSENCE, REQUIRED_ESSENCES);
						
						// Récompense pour toute la party
						if (player.getParty() != null)
						{
							for (Player member : player.getParty().getMembers())
							{
								// Vérifie que le membre est à proximité
								if (member.isInsideRadius3D(player, PARTY_RANGE))
								{
									final QuestState memberQs = getQuestState(member, false);
									if ((memberQs != null) && (memberQs.isCond(2)))
									{
										// Retire les items de chaque membre
										takeItems(member, INGREDIENT_PLANTE, -1);
										takeItems(member, INGREDIENT_ESSENCE, -1);
										
										// Donne les récompenses
										giveItems(member, MASQUE_PESTE, 1);
										addExpAndSp(member, 500000, 50000);
										
										// Complète la quête
										memberQs.exitQuest(false, true);
									}
								}
							}
						}
						else
						{
							// Si le joueur n'est plus en party (cas rare)
							giveItems(player, MASQUE_PESTE, 1);
							addExpAndSp(player, 500000, 50000);
							qs.exitQuest(false, true);
						}
						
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
				// Vérification du niveau
				if (player.getLevel() < MIN_LEVEL)
				{
					htmltext = "900400-01.htm";
				}
				// Vérification de la party
				else if (player.getParty() == null)
				{
					htmltext = "900400-noparty.htm";
				}
				else if (player.getParty().getMemberCount() < MIN_PARTY_SIZE)
				{
					htmltext = "900400-partysmall.htm";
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
					htmltext = "900400-05.htm";
				}
				else if (qs.isCond(2))
				{
					htmltext = "900400-06.htm";
				}
				break;
			}
			case State.COMPLETED:
			{
				htmltext = "900400-08.htm";
				break;
			}
		}
		return htmltext;
	}
	
	@Override
	public void onKill(Npc npc, Player killer, boolean isSummon)
	{
		// Vérifie que le tueur est en groupe
		if (killer.getParty() == null)
		{
			return;
		}
		
		// Récupère un membre aléatoire de la party qui a la quête en cond=1
		final Player member = getRandomPartyMember(killer, 1);
		if (member == null)
		{
			return;
		}
		
		// Vérifie la distance
		if (!member.isInsideRadius3D(killer, PARTY_RANGE))
		{
			return;
		}
		
		final QuestState qs = getQuestState(member, false);
		if ((qs == null) || !qs.isCond(1))
		{
			return;
		}
		
		// Drop selon le type de mob
		switch (npc.getId())
		{
			case 20156: // Mob qui drop les plantes
			{
				if (getQuestItemsCount(member, INGREDIENT_PLANTE) < REQUIRED_PLANTES)
				{
					if (getRandom(100) < 70) // 70% de chance
					{
						giveItems(member, INGREDIENT_PLANTE, 1);
						playSound(member, "ItemSound.quest_itemget");
					}
				}
				break;
			}
			case 20155: // Mobs qui drop les essences
			case 20154:
			{
				if (getQuestItemsCount(member, INGREDIENT_ESSENCE) < REQUIRED_ESSENCES)
				{
					if (getRandom(100) < 50) // 50% de chance (plus rare)
					{
						giveItems(member, INGREDIENT_ESSENCE, 1);
						playSound(member, "ItemSound.quest_itemget");
					}
				}
				break;
			}
		}
		
		// Vérifie si la collecte est complète
		if ((getQuestItemsCount(member, INGREDIENT_PLANTE) >= REQUIRED_PLANTES) && (getQuestItemsCount(member, INGREDIENT_ESSENCE) >= REQUIRED_ESSENCES))
		{
			qs.setCond(2, true);
		}
		
		return;
	}
}