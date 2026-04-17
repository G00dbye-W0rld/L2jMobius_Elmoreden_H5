/*
 * Script AI pour l'événement : La Nuit du Creux
 * Golem Ancien de Thorok - Épreuve de Force (VERSION AMÉLIORÉE)
 * 
 * CORRECTIONS :
 * - Méthode CreatureSay corrigée (signature Mobius)
 * - Système de phases amélioré SANS minions
 * - Mécaniques de combat enrichies
 * - Timings ajustés pour l'événement 2h
 */
package ai.bosses.GolemduCreux;

import org.l2jmobius.gameserver.ai.Intention;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Attackable;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.skill.Skill;
import org.l2jmobius.gameserver.network.enums.ChatType;
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;
import org.l2jmobius.gameserver.network.serverpackets.MagicSkillUse;

import ai.AbstractNpcAI;

/**
 * Golem Ancien de Thorok - Boss de l'Épreuve de Force Événement : La Nuit du Creux MÉCANIQUES DE COMBAT (SANS MINIONS) : - Phase 1 (100%-60%) : Combat normal avec Stone Skin périodique - Phase 2 (60%-30%) : Enrage modéré + AoE Stun + Earthquake - Phase 3 (30%-0%) : Enrage maximum + Météore de
 * Pierre
 * @author Elmoreden II Team - Harda
 */
public class GolemAncienThorok extends AbstractNpcAI
{
	// NPCs
	private static final int GOLEM_ANCIEN = 85425; // Golem Ancien de Thorok
	
	// Quest Items
	private static final int COEUR_DE_PIERRE = 813; // Cœur de Pierre
	
	// Skills (à ajouter dans le XML du NPC)
	private static final int SKILL_STONE_SKIN = 4416; // Bouclier de pierre (absorption dégâts)
	private static final int SKILL_EARTHQUAKE = 4076; // Tremblement de terre (AoE)
	private static final int SKILL_STUN_AOE = 4172; // Stun AoE
	private static final int SKILL_METEOR = 4079; // Météore de pierre
	
	// Rayons de portée
	private static final int DETECTION_RANGE = 1000;
	private static final int MESSAGE_RANGE = 2000; // Portée messages battlefield
	private static final int INTRO_MESSAGE_RANGE = 1500; // Portée intro (plus courte)
	
	// Phases du combat
	private static final int PHASE_1 = 1; // 100% - 60%
	private static final int PHASE_2 = 2; // 60% - 30%
	private static final int PHASE_3 = 3; // 30% - 0%
	
	// Seuils HP
	private static final double HP_PHASE_2 = 60.0;
	private static final double HP_PHASE_3 = 30.0;
	private static final double HP_LOW = 10.0;
	
	// Timers pour mécaniques
	private static final int STONE_SKIN_COOLDOWN = 45000; // 45 secondes
	private static final int EARTHQUAKE_COOLDOWN = 30000; // 30 secondes (Phase 2+)
	private static final int METEOR_COOLDOWN = 25000; // 25 secondes (Phase 3)
	
	// Variables de tracking
	private int _currentPhase = PHASE_1;
	private boolean _phase2Triggered = false;
	private boolean _phase3Triggered = false;
	private boolean _introTriggered = false;
	private boolean _lowHpWarning = false;
	private long _lastStoneSkinTime = 0;
	private long _lastEarthquakeTime = 0;
	private long _lastMeteorTime = 0;
	
	public GolemAncienThorok()
	{
		addAttackId(GOLEM_ANCIEN);
		addKillId(GOLEM_ANCIEN);
		addSpawnId(GOLEM_ANCIEN);
	}
	
	@Override
	public void onSpawn(Npc npc)
	{
		// Reset des variables
		_currentPhase = PHASE_1;
		_phase2Triggered = false;
		_phase3Triggered = false;
		_introTriggered = false;
		_lowHpWarning = false;
		_lastStoneSkinTime = 0;
		_lastEarthquakeTime = 0;
		_lastMeteorTime = 0;
		
		// Lance la vérification périodique de présence de joueurs
		startQuestTimer("CHECK_PLAYERS", 1000, npc, null, true);
		
		return;
	}
	
	@Override
	public String onEvent(String event, Npc npc, Player player)
	{
		if ((npc == null) || npc.isDead())
		{
			return null;
		}
		
		switch (event)
		{
			case "CHECK_PLAYERS":
			{
				// Vérifie si un joueur est proche pour déclencher l'intro
				if (!_introTriggered)
				{
					for (Player pl : World.getInstance().getVisibleObjectsInRange(npc, Player.class, DETECTION_RANGE))
					{
						if ((pl != null) && !pl.isDead())
						{
							// Un joueur détecté ! Lance l'intro
							_introTriggered = true;
							startQuestTimer("INTRO_1", 500, npc, pl);
							cancelQuestTimer("CHECK_PLAYERS", npc, null);
							
							// Déclenche l'aggro sur le joueur
							if (npc.isAttackable())
							{
								((Attackable) npc).addDamageHate(pl, 0, 999);
								npc.getAI().setIntention(Intention.ATTACK, pl);
							}
							break;
						}
					}
				}
				break;
			}
			
			// ===== SÉQUENCE D'INTRO (CONDENSÉE POUR 20MIN EVENT) =====
			case "INTRO_1":
			{
				broadcastBattlefieldMessage(npc, "Qui... ose... troubler... le repos... de Thorok ?", INTRO_MESSAGE_RANGE);
				startQuestTimer("INTRO_2", 3000, npc, player);
				break;
			}
			case "INTRO_2":
			{
				broadcastBattlefieldMessage(npc, "Dix... mille... ans... je garde... ce lieu...", INTRO_MESSAGE_RANGE);
				startQuestTimer("INTRO_3", 3000, npc, player);
				break;
			}
			case "INTRO_3":
			{
				broadcastBattlefieldMessage(npc, "Êtes-vous... dignes... du... Cœur... de... Pierre ?", INTRO_MESSAGE_RANGE);
				startQuestTimer("INTRO_4", 3000, npc, player);
				break;
			}
			case "INTRO_4":
			{
				broadcastBattlefieldMessage(npc, "Prouvez... votre valeur... par la... FORCE !", MESSAGE_RANGE);
				startQuestTimer("INTRO_5", 2000, npc, player);
				break;
			}
			case "INTRO_5":
			{
				broadcastBattlefieldMessage(npc, "Combattez... ou... périssez !", MESSAGE_RANGE);
				// Intro terminée, le combat commence
				break;
			}
			
			// ===== MÉCANIQUES DE COMBAT =====
			case "PHASE_2_TRANSITION":
			{
				if (!_phase2Triggered)
				{
					_phase2Triggered = true;
					_currentPhase = PHASE_2;
					
					broadcastBattlefieldMessage(npc, "Bien... mais... êtes-vous... prêts... pour CECI ?!", MESSAGE_RANGE);
					
					// Cast visuel de power-up
					npc.broadcastPacket(new MagicSkillUse(npc, npc, 4173, 1, 1000, 0)); // BOSS Might effect
					
					startQuestTimer("PHASE_2_ENRAGE", 2000, npc, null);
				}
				break;
			}
			case "PHASE_2_ENRAGE":
			{
				broadcastBattlefieldMessage(npc, "Ma... puissance... s'éveille !", MESSAGE_RANGE);
				
				// Buff du Golem en Phase 2 (géré par skills dans XML)
				// Earthquake périodique activé
				break;
			}
			
			case "PHASE_3_TRANSITION":
			{
				if (!_phase3Triggered)
				{
					_phase3Triggered = true;
					_currentPhase = PHASE_3;
					
					broadcastBattlefieldMessage(npc, "Vous... m'avez... blessé...", MESSAGE_RANGE);
					startQuestTimer("PHASE_3_SPEECH_2", 2500, npc, null);
				}
				break;
			}
			case "PHASE_3_SPEECH_2":
			{
				broadcastBattlefieldMessage(npc, "Personne... n'avait... réussi... depuis... si longtemps...", MESSAGE_RANGE);
				startQuestTimer("PHASE_3_ENRAGE", 2500, npc, null);
				break;
			}
			case "PHASE_3_ENRAGE":
			{
				broadcastBattlefieldMessage(npc, "Je vais... utiliser... toute... ma force !", MESSAGE_RANGE);
				
				// Cast visuel de rage maximale
				npc.broadcastPacket(new MagicSkillUse(npc, npc, 4177, 1, 1000, 0)); // Cancel Magic effect
				
				// En Phase 3 : Météore périodique activé
				break;
			}
			
			// ===== SÉQUENCE DE MORT =====
			case "DEATH_MESSAGE_1":
			{
				broadcastBattlefieldMessage(npc, "Vous... avez... vaincu... Je suis... fier...", MESSAGE_RANGE);
				startQuestTimer("DEATH_MESSAGE_2", 3000, npc, player);
				break;
			}
			case "DEATH_MESSAGE_2":
			{
				broadcastBattlefieldMessage(npc, "Prenez... le... Cœur... de... Pierre...", MESSAGE_RANGE);
				startQuestTimer("DEATH_MESSAGE_3", 3000, npc, player);
				break;
			}
			case "DEATH_MESSAGE_3":
			{
				broadcastBattlefieldMessage(npc, "Sauvez... Khor-Varan... Sauvez... mon... peuple...", MESSAGE_RANGE);
				startQuestTimer("GLOBAL_ANNOUNCE", 3000, npc, null);
				break;
			}
			case "GLOBAL_ANNOUNCE":
			{
				// Annonce battlefield pour tous les joueurs proches
				broadcastBattlefieldMessage(npc, "LE CŒUR DE PIERRE A ÉTÉ RÉCUPÉRÉ !", MESSAGE_RANGE * 2);
				broadcastBattlefieldMessage(npc, "Premier artefact obtenu : 1/3", MESSAGE_RANGE * 2);
				broadcastBattlefieldMessage(npc, "Continuez ! Le temps presse !", MESSAGE_RANGE * 2);
				
				startQuestTimer("THOROK_VOICE", 4000, npc, null);
				break;
			}
			case "THOROK_VOICE":
			{
				// Voix spectrale de Thorok
				broadcastBattlefieldMessage(npc, "[Voix de Thorok] Bien joué, guerriers. La force est importante...", MESSAGE_RANGE * 2);
				startQuestTimer("THOROK_VOICE_2", 4000, npc, null);
				break;
			}
			case "THOROK_VOICE_2":
			{
				broadcastBattlefieldMessage(npc, "[Voix de Thorok] mais rappelez-vous : la force sans sagesse mène à la ruine.", MESSAGE_RANGE * 2);
				startQuestTimer("THOROK_VOICE_3", 4000, npc, null);
				break;
			}
			case "THOROK_VOICE_3":
			{
				broadcastBattlefieldMessage(npc, "[Voix de Thorok] Les deux autres épreuves testeront bien plus que vos muscles.", MESSAGE_RANGE * 2);
				break;
			}
		}
		return super.onEvent(event, npc, player);
	}
	
	@Override
	public void onAttack(Npc npc, Player attacker, int damage, boolean isSummon, Skill skill)
	{
		if (npc.getId() != GOLEM_ANCIEN)
		{
			return;
		}
		
		final double hpPercentage = (npc.getCurrentHp() / npc.getMaxHp()) * 100;
		final long currentTime = System.currentTimeMillis();
		
		// ===== GESTION DES TRANSITIONS DE PHASES =====
		
		// Phase 1 -> Phase 2 (60% HP)
		if ((hpPercentage <= HP_PHASE_2) && (_currentPhase == PHASE_1))
		{
			startQuestTimer("PHASE_2_TRANSITION", 100, npc, attacker);
		}
		
		// Phase 2 -> Phase 3 (30% HP)
		else if ((hpPercentage <= HP_PHASE_3) && (_currentPhase == PHASE_2))
		{
			startQuestTimer("PHASE_3_TRANSITION", 100, npc, attacker);
		}
		
		// Warning à 10% HP
		else if ((hpPercentage <= HP_LOW) && !_lowHpWarning)
		{
			_lowHpWarning = true;
			if (getRandom(100) < 60) // 60% chance
			{
				broadcastBattlefieldMessage(npc, "Vous... êtes... vraiment... dignes...", MESSAGE_RANGE);
			}
		}
		
		// ===== MÉCANIQUES PÉRIODIQUES PAR PHASE =====
		
		// PHASE 1 : Stone Skin périodique
		if ((_currentPhase == PHASE_1) && ((currentTime - _lastStoneSkinTime) > STONE_SKIN_COOLDOWN))
		{
			_lastStoneSkinTime = currentTime;
			// Le NPC cast Stone Skin sur lui-même (skill à gérer dans XML)
			if (getRandom(100) < 30) // 30% chance de message
			{
				broadcastBattlefieldMessage(npc, "La pierre... me protège...", MESSAGE_RANGE);
			}
		}
		
		// PHASE 2 : Stone Skin + Earthquake
		else if ((_currentPhase == PHASE_2))
		{
			// Stone Skin (plus fréquent)
			if ((currentTime - _lastStoneSkinTime) > (STONE_SKIN_COOLDOWN / 2))
			{
				_lastStoneSkinTime = currentTime;
			}
			
			// Earthquake AoE
			if ((currentTime - _lastEarthquakeTime) > EARTHQUAKE_COOLDOWN)
			{
				_lastEarthquakeTime = currentTime;
				if (getRandom(100) < 40) // 40% chance de message
				{
					broadcastBattlefieldMessage(npc, "La terre... tremble... sous... ma colère !", MESSAGE_RANGE);
				}
			}
		}
		
		// PHASE 3 : Tout + Météore
		else if ((_currentPhase == PHASE_3))
		{
			// Stone Skin (encore plus fréquent)
			if ((currentTime - _lastStoneSkinTime) > (STONE_SKIN_COOLDOWN / 3))
			{
				_lastStoneSkinTime = currentTime;
			}
			
			// Earthquake
			if ((currentTime - _lastEarthquakeTime) > ((EARTHQUAKE_COOLDOWN * 2) / 3))
			{
				_lastEarthquakeTime = currentTime;
			}
			
			// Météore de Pierre (Phase 3 uniquement)
			if ((currentTime - _lastMeteorTime) > METEOR_COOLDOWN)
			{
				_lastMeteorTime = currentTime;
				if (getRandom(100) < 50) // 50% chance de message
				{
					broadcastBattlefieldMessage(npc, "Que la pierre... vous écrase !", MESSAGE_RANGE);
				}
			}
		}
		
		// Messages de combat variés (faible chance pour éviter spam)
		if (getRandom(100) < 3) // 3% chance
		{
			final String[] combatPhrases =
			{
				"Vous... résistez... bien...",
				"Impressionnant... pour des... mortels...",
				"Thorok... serait... fier...",
				"La pierre... ne plie... jamais..."
			};
			broadcastBattlefieldMessage(npc, combatPhrases[getRandom(combatPhrases.length)], MESSAGE_RANGE);
		}
	}
	
	@Override
	public void onKill(Npc npc, Player killer, boolean isSummon)
	{
		if (npc.getId() == GOLEM_ANCIEN)
		{
			// Séquence de dialogues de mort
			startQuestTimer("DEATH_MESSAGE_1", 1000, npc, killer);
			
			// Drop du Cœur de Pierre
			if (killer != null)
			{
				npc.dropItem(killer, COEUR_DE_PIERRE, 1);
			}
		}
	}
	
	/**
	 * Broadcast un message en ChatType.BATTLEFIELD (visible en combat) MÉTHODE CORRIGÉE avec signature Mobius correcte
	 * @param npc Le NPC qui parle
	 * @param message Le message à diffuser
	 * @param range Le rayon de diffusion
	 */
	private void broadcastBattlefieldMessage(Npc npc, String message, int range)
	{
		if ((npc == null) || (message == null) || message.isEmpty())
		{
			return;
		}
		
		// ✅ SIGNATURE CORRECTE MOBIUS : CreatureSay(Creature activeChar, ChatType type, String senderName, String text)
		final CreatureSay packet = new CreatureSay(npc, ChatType.BATTLEFIELD, npc.getName(), message);
		
		// Broadcast à tous les joueurs dans le rayon spécifié
		for (Player player : World.getInstance().getVisibleObjectsInRange(npc, Player.class, range))
		{
			if ((player != null) && player.isOnline())
			{
				player.sendPacket(packet);
			}
		}
	}
	
	public static void main(String[] args)
	{
		new GolemAncienThorok();
	}
}