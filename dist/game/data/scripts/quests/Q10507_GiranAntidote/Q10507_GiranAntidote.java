package quests.Q10507_GiranAntidote;

import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.quest.Quest;
import org.l2jmobius.gameserver.model.quest.QuestState;
import org.l2jmobius.gameserver.model.quest.State;

/**
 * Quête : L'Antidote de Devil Isle Objectif : Créer un antidote permanent contre la Pestilence de Giran Flow de la quête : 1. Herboriste (Dion) - Début, envoie vers Durok 2. Durok (Giran) - Explique Devil Isle 3. Farm Pirate Zombies (Devil Isle) - 50x Plague Dust 4. Durok - Validation 5. Herboriste
 * - Demande 100x Fish Oil 6. Herboriste - Choix du Forgotten Scroll 7. Récompenses finales
 * @author Harda
 * @version 2.0 - Flow révisé
 */
public class Q10507_GiranAntidote extends Quest
{
	// NPCs
	private static final int HERBORISTE = 900400; // Herboriste à Dion (début)
	private static final int DUROK = 85205; // Marchand à Giran Port
	
	// Mobs
	private static final int PIRATE_ZOMBIE = 20836; // Devil Isle
	
	// Items de quête
	private static final int PLAGUE_DUST = 1035; // Poussière de Peste (drop des Pirate Zombies)
	private static final int FISH_OIL = 6908; // Huile de Poisson (à acheter/farmer)
	private static final int MASK = 46667; // Masque (prérequis)
	
	// Récompenses
	private static final int ANTIDOTE_GIRAN = 46668; // Antidote permanent
	private static final long REWARD_ADENA = 1500000; // 1M5 Adena
	// Quantités requises
	private static final int REQUIRED_PLAGUE_DUST = 50;
	private static final int REQUIRED_FISH_OIL = 100;
	
	// Restrictions
	private static final int MIN_LEVEL = 45;
	
	// Taux de drop (50% - Devil Isle est dangereux)
	private static final int DROP_CHANCE = 50;
	
	// Forgotten Scrolls au choix (IDs des items)
	private static final int SCROLL_PROTECTION_RUNE = 10549; // Protection of Rune
	private static final int SCROLL_FIGHTER_WILL = 10552; // Fighter's Will
	private static final int SCROLL_ARCHER_WILL = 10553; // Archer's Will
	private static final int SCROLL_ANTI_MAGIC_ARMOR = 10554; // Anti-Magic Armor
	private static final int SCROLL_SIXTH_SENSE = 10559; // Sixth Sense
	private static final int SCROLL_EXPOSE_WEAK = 10560; // Expose Weak Point
	private static final int SCROLL_SUBLIME_SACRIFICE = 10585; // Sublime Self Sacrifice
	private static final int SCROLL_BLESSING_EVA = 10586; // Blessing of Eva
	private static final int SCROLL_LORD_VAMPIRE = 10587; // Lord of Vampire
	private static final int SCROLL_SPIRIT_PHOENIX = 10591; // Spirit of Phoenix
	
	public Q10507_GiranAntidote()
	{
		super(10507);
		addStartNpc(HERBORISTE); // La quête commence chez l'Herboriste à Dion
		addTalkId(HERBORISTE, DUROK);
		addKillId(PIRATE_ZOMBIE);
		registerQuestItems(PLAGUE_DUST);
		// Fish Oil n'est pas enregistré car c'est un item normal du jeu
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
			case "900400-11.htm":
			case "900400-12.htm":
			case "900400-13.htm":
			case "900400-14.htm":
			case "85205-02.htm":
			case "85205-02a.htm":
			{
				htmltext = event;
				break;
			}
			case "startQuest":
			{
				if (qs.isCreated())
				{
					qs.startQuest(); // Cond 1 : Aller voir Durok
					htmltext = "900400-11.htm";
				}
				break;
			}
			case "acceptFromDurok":
			{
				if (qs.isCond(1))
				{
					qs.setCond(2, true); // Cond 2 : Farm Plague Dust
					htmltext = "85205-02.htm";
				}
				break;
			}
			case "returnToDurok":
			{
				if (qs.isCond(3))
				{
					qs.setCond(4, true); // Cond 4 : Retour à l'herboriste
					htmltext = "85205-03.htm";
				}
				break;
			}
			case "bringFishOil":
			{
				if (qs.isCond(4))
				{
					qs.setCond(5, true); // Cond 5 : Obtenir Fish Oil
					htmltext = "900400-12.htm";
				}
				break;
			}
			// Choix des Forgotten Scrolls
			case "reward_protection_rune":
			{
				giveReward(player, qs, SCROLL_PROTECTION_RUNE);
				htmltext = "900400-15.htm";
				break;
			}
			case "reward_fighter_will":
			{
				giveReward(player, qs, SCROLL_FIGHTER_WILL);
				htmltext = "900400-15.htm";
				break;
			}
			case "reward_archer_will":
			{
				giveReward(player, qs, SCROLL_ARCHER_WILL);
				htmltext = "900400-15.htm";
				break;
			}
			case "reward_anti_magic":
			{
				giveReward(player, qs, SCROLL_ANTI_MAGIC_ARMOR);
				htmltext = "900400-15.htm";
				break;
			}
			case "reward_sixth_sense":
			{
				giveReward(player, qs, SCROLL_SIXTH_SENSE);
				htmltext = "900400-15.htm";
				break;
			}
			case "reward_expose_weak":
			{
				giveReward(player, qs, SCROLL_EXPOSE_WEAK);
				htmltext = "900400-15.htm";
				break;
			}
			case "reward_sublime_sacrifice":
			{
				giveReward(player, qs, SCROLL_SUBLIME_SACRIFICE);
				htmltext = "900400-15.htm";
				break;
			}
			case "reward_blessing_eva":
			{
				giveReward(player, qs, SCROLL_BLESSING_EVA);
				htmltext = "900400-15.htm";
				break;
			}
			case "reward_lord_vampire":
			{
				giveReward(player, qs, SCROLL_LORD_VAMPIRE);
				htmltext = "900400-15.htm";
				break;
			}
			case "reward_spirit_phoenix":
			{
				giveReward(player, qs, SCROLL_SPIRIT_PHOENIX);
				htmltext = "900400-15.htm";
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
		
		// PRIORITÉ : Si Q10506 (Masque) est ACTIVEMENT en cours (cond > 0), laisser passer
		// Note: Q10506 est répétable, donc elle retourne à State.CREATED après completion
		final QuestState qs10506 = player.getQuestState("Q10506_Herborist");
		if ((qs10506 != null) && qs10506.isStarted() && (qs10506.getCond() > 0))
		{
			return null; // Q10506 en cours active, laisser la gérer
		}
		
		switch (qs.getState())
		{
			case State.CREATED:
			{
				if (npc.getId() == HERBORISTE)
				{
					// Vérification du niveau
					if (player.getLevel() < MIN_LEVEL)
					{
						htmltext = "900400-lowlevel.htm"; // Niveau insuffisant
					}
					// Vérification du prérequis (masque)
					else if (!hasQuestItems(player, MASK))
					{
						htmltext = "900400-nomask.htm"; // Pas de masque
					}
					else
					{
						htmltext = "900400-10.htm"; // Dialogue d'introduction
					}
				}
				break;
			}
			case State.STARTED:
			{
				if (npc.getId() == HERBORISTE)
				{
					if (qs.isCond(1))
					{
						htmltext = "900400-11.htm"; // Rappel : aller voir Durok
					}
					else if (qs.isCond(4))
					{
						htmltext = "900400-12.htm"; // Demande Fish Oil
					}
					else if (qs.isCond(5))
					{
						// Vérification du Fish Oil
						final long fishOilCount = getQuestItemsCount(player, FISH_OIL);
						if (fishOilCount >= REQUIRED_FISH_OIL)
						{
							htmltext = "900400-14.htm"; // Menu de choix des scrolls
						}
						else
						{
							htmltext = "900400-13.htm"; // Pas assez de Fish Oil
						}
					}
				}
				else if (npc.getId() == DUROK)
				{
					if (qs.isCond(1))
					{
						htmltext = "85205.htm"; // Première visite à Durok
					}
					else if (qs.isCond(2))
					{
						htmltext = "85205-02a.htm"; // En cours de collecte
					}
					else if (qs.isCond(3))
					{
						// Collecte terminée
						htmltext = "85205-03.htm";
					}
					else if (qs.isCond(4))
					{
						htmltext = "85205-04.htm"; // Déjà validé, retour à l'herboriste
					}
				}
				break;
			}
			case State.COMPLETED:
			{
				htmltext = getAlreadyCompletedMsg(player);
				break;
			}
		}
		return htmltext;
	}
	
	@Override
	public void onKill(Npc npc, Player killer, boolean isSummon)
	{
		final QuestState qs = getQuestState(killer, false);
		
		// Vérifie que le joueur a la quête active et est en condition 2
		if ((qs == null) || !qs.isCond(2))
		{
			return;
		}
		
		// Drop Plague Dust
		if (npc.getId() == PIRATE_ZOMBIE)
		{
			if (getQuestItemsCount(killer, PLAGUE_DUST) < REQUIRED_PLAGUE_DUST)
			{
				if (getRandom(100) < DROP_CHANCE)
				{
					giveItems(killer, PLAGUE_DUST, 1);
					playSound(killer, "ItemSound.quest_itemget");
				}
			}
			
			// Vérifie si la collecte est complète
			if (getQuestItemsCount(killer, PLAGUE_DUST) >= REQUIRED_PLAGUE_DUST)
			{
				qs.setCond(3, true); // Cond 3 : Retour à Durok
			}
		}
	}
	
	/**
	 * Donne les récompenses au joueur et complète la quête
	 */
	private void giveReward(Player player, QuestState qs, int scrollId)
	{
		// Vérifie que le joueur a bien le Fish Oil
		final long fishOilCount = getQuestItemsCount(player, FISH_OIL);
		if (fishOilCount < REQUIRED_FISH_OIL)
		{
			return;
		}
		
		// Retire les ingrédients
		takeItems(player, PLAGUE_DUST, -1); // Retire tout
		takeItems(player, FISH_OIL, REQUIRED_FISH_OIL);
		
		// Donne les récompenses
		giveItems(player, ANTIDOTE_GIRAN, 1);
		giveAdena(player, REWARD_ADENA, true);
		addExpAndSp(player, 200000, 20000);
		giveItems(player, scrollId, 1); // Forgotten Scroll choisi
		
		// Complète la quête (NON répétable)
		qs.exitQuest(false, true);
	}
}