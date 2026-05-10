package org.l2jmobius.gameserver.managers;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.function.Consumer;
import java.util.logging.Logger;

import org.l2jmobius.commons.database.DatabaseFactory;
import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.gameserver.ai.Intention;
import org.l2jmobius.gameserver.ai.fakeplayer.CompanionPersistentMemory;
import org.l2jmobius.gameserver.ai.fakeplayer.FakePlayerMemory;
import org.l2jmobius.gameserver.ai.fakeplayer.FakePlayerRPProfile;
import org.l2jmobius.gameserver.ai.fakeplayer.FakePlayerRelationship;
import org.l2jmobius.gameserver.data.xml.FakePlayerProfileData;
import org.l2jmobius.gameserver.data.xml.NpcData;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Attackable;
import org.l2jmobius.gameserver.model.actor.Creature;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.actor.instance.CompanionGuard;
import org.l2jmobius.gameserver.model.actor.templates.NpcTemplate;
import org.l2jmobius.gameserver.model.companions.CompanionHolder;
import org.l2jmobius.gameserver.model.events.Containers;
import org.l2jmobius.gameserver.model.events.EventType;
import org.l2jmobius.gameserver.model.events.holders.actor.player.OnPlayerLogout;
import org.l2jmobius.gameserver.model.events.listeners.ConsumerEventListener;
import org.l2jmobius.gameserver.network.enums.ChatType;
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;
import org.l2jmobius.gameserver.network.serverpackets.SocialAction;
import org.l2jmobius.gameserver.util.LocationUtil;

/**
 * Gestionnaire des compagnons personnels.
 * @author Elmoreden II Staff
 */
public class CompanionManager
{
	private static final Logger LOGGER = Logger.getLogger(CompanionManager.class.getName());
	
	/** ID du template NPC compagnon de base. */
	public static final int COMPANION_NPC_ID = 90201;
	
	private static final String EXISTS_SQL = "SELECT 1 FROM companion_data WHERE player_obj_id = ?";
	private static final String LOAD_APPEARANCE_SQL = "SELECT appearance FROM character_profiles WHERE char_obj_id = ?";
	
	/** playerObjId → NPC actif */
	private final Map<Integer, Npc> _activeCompanions = new ConcurrentHashMap<>();
	/** playerObjId → tâche de suivi */
	private final Map<Integer, ScheduledFuture<?>> _followTasks = new ConcurrentHashMap<>();
	/** playerObjId → données en cache */
	private final Map<Integer, CompanionHolder> _holderCache = new ConcurrentHashMap<>();
	/** playerObjId → cible d'attaque courante */
	private final Map<Integer, Creature> _attackTargets = new ConcurrentHashMap<>();
	
	private final Consumer<OnPlayerLogout> _logoutHandler = event -> onPlayerDisconnect(event.getPlayer());
	
	protected CompanionManager()
	{
		Containers.Players().addListener(new ConsumerEventListener(Containers.Players(), EventType.ON_PLAYER_LOGOUT, _logoutHandler, this));
		LOGGER.info("CompanionManager: Initialisé.");
	}
	
	// =========================================================================
	// API publique
	// =========================================================================
	
	/**
	 * Vérifie si un joueur possède déjà un compagnon en DB.
	 */
	public boolean hasCompanion(int playerObjId)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(EXISTS_SQL))
		{
			ps.setInt(1, playerObjId);
			try (ResultSet rs = ps.executeQuery())
			{
				return rs.next();
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("CompanionManager.hasCompanion: " + e.getMessage());
		}
		return false;
	}
	
	/**
	 * Retourne le NPC actif du compagnon, ou null.
	 */
	public Npc getActiveCompanion(int playerObjId)
	{
		return _activeCompanions.get(playerObjId);
	}
	
	/**
	 * Retourne la map complète des compagnons actifs (lecture seule). Utilisé par CompanionNpcAI pour retrouver le propriétaire d'un NPC.
	 */
	public Map<Integer, Npc> getActiveCompanionsMap()
	{
		return _activeCompanions;
	}
	
	/**
	 * Charge ou retourne le holder en cache.
	 */
	public CompanionHolder getHolder(int playerObjId)
	{
		return _holderCache.computeIfAbsent(playerObjId, CompanionHolder::loadFromDb);
	}
	
	/**
	 * Spawne le compagnon à la position du joueur.
	 */
	public void spawnCompanion(Player player)
	{
		final int playerObjId = player.getObjectId();
		
		if (_activeCompanions.containsKey(playerObjId))
		{
			return;
		}
		
		final CompanionHolder holder = getHolder(playerObjId);
		if (holder == null)
		{
			LOGGER.warning("CompanionManager.spawnCompanion: holder null pour " + player.getName());
			return;
		}
		
		try
		{
			final NpcTemplate template = NpcData.getInstance().getTemplate(COMPANION_NPC_ID);
			if (template == null)
			{
				LOGGER.warning("CompanionManager: Template " + COMPANION_NPC_ID + " introuvable !");
				return;
			}
			
			// Créer directement un CompanionGuard (stat copiées sur le joueur) SANS passer
			// par Spawn.doSpawn(), pour définir nom/titre/holder AVANT le premier broadcastInfo.
			final CompanionGuard npc = new CompanionGuard(template, player);
			
			// Définir toutes les propriétés AVANT spawnMe (avant le premier broadcast)
			npc.setName(holder.getCompanionName());
			npc.setTitle(player.getName());
			npc.setTalkable(true);
			npc.setCompanionHolder(holder);
			npc.setCollisionHeight(getCollisionHeightForRace(holder.getRace(), holder.getSex()));
			npc.setHeading(player.getHeading());
			
			// Spawn dans le monde — le premier broadcastInfo verra déjà le bon nom
			npc.spawnMe(player.getX() + 50, player.getY(), player.getZ());
			
			// Fix HP : CreatureStatus._currentHp = 0 par défaut (non initialisé par spawnMe).
			// Sans cela le compagnon meurt au premier point de dégât reçu.
			npc.setCurrentHp(npc.getMaxHp());
			npc.setCurrentMp(npc.getMaxMp());
			
			_activeCompanions.put(playerObjId, npc);
			_holderCache.put(playerObjId, holder);
			
			// Enregistre le profil LLM dynamique
			registerLLMProfile(npc, holder, player);
			
			// Démarre la tâche de suivi
			final ScheduledFuture<?> task = ThreadPool.scheduleAtFixedRate(new FollowTask(player, npc, playerObjId), 500, 500);
			_followTasks.put(playerObjId, task);
		}
		catch (Exception e)
		{
			LOGGER.warning("CompanionManager.spawnCompanion: " + e.getMessage());
			e.printStackTrace();
		}
	}
	
	/**
	 * Fait disparaître le compagnon.
	 */
	public void despawnCompanion(Player player)
	{
		despawnCompanionById(player.getObjectId());
	}
	
	private void despawnCompanionById(int playerObjId)
	{
		final ScheduledFuture<?> task = _followTasks.remove(playerObjId);
		if (task != null)
		{
			task.cancel(false);
		}
		
		_attackTargets.remove(playerObjId);
		
		final Npc npc = _activeCompanions.remove(playerObjId);
		if (npc != null)
		{
			FakePlayerProfileData.getInstance().unregisterDynamicProfile("__companion_" + npc.getObjectId());
			if (npc.isSpawned() && !npc.isDead())
			{
				npc.deleteMe();
			}
		}
		
		_holderCache.remove(playerObjId);
	}
	
	/**
	 * Met à jour l'apparence et re-broadcaste le packet.
	 */
	public void updateAppearance(int playerObjId, CompanionHolder newHolder)
	{
		_holderCache.put(playerObjId, newHolder);
		newHolder.saveToDb();
		
		final Npc npc = _activeCompanions.get(playerObjId);
		if (npc != null)
		{
			npc.setCompanionHolder(newHolder);
			npc.setCollisionHeight(getCollisionHeightForRace(newHolder.getRace(), newHolder.getSex()));
			npc.broadcastInfo();
		}
	}
	
	/**
	 * Met à jour le profil LLM après changement de nom ou background.
	 */
	public void refreshLLMProfile(int playerObjId)
	{
		final Npc npc = _activeCompanions.get(playerObjId);
		final CompanionHolder holder = _holderCache.get(playerObjId);
		if ((npc == null) || (holder == null))
		{
			return;
		}
		
		final Player player = World.getInstance().getPlayer(playerObjId);
		if (player != null)
		{
			FakePlayerProfileData.getInstance().unregisterDynamicProfile("__companion_" + npc.getObjectId());
			registerLLMProfile(npc, holder, player);
		}
	}
	
	/**
	 * Appelé lors de la déconnexion d'un joueur.
	 */
	public void onPlayerDisconnect(Player player)
	{
		if (_activeCompanions.containsKey(player.getObjectId()))
		{
			despawnCompanionById(player.getObjectId());
		}
	}
	
	// =========================================================================
	// COMMANDES (.esclave <cmd>)
	// =========================================================================
	
	public void handleCommand(Player player, Npc npc, String cmd)
	{
		switch (cmd)
		{
			case "attaque" -> handleAttack(player, npc);
			case "reste", "stop" -> {
				_attackTargets.remove(player.getObjectId());
				npc.getAI().setIntention(Intention.IDLE);
				player.sendMessage("Votre compagnon s'immobilise.");
			}
			case "suit" -> {
				_attackTargets.remove(player.getObjectId());
				player.sendMessage("Votre compagnon vous suit.");
			}
			case "rapelle" -> {
				_attackTargets.remove(player.getObjectId());
				npc.getAI().setIntention(Intention.IDLE);
				npc.teleToLocation(player.getX(), player.getY(), player.getZ());
				player.sendMessage("Votre compagnon vous a rejoint.");
			}
			case "salut", "menace", "insulte", "seduire", "pardon" -> handleRP(player, npc, cmd);
			default -> player.sendMessage("Commandes : attaque, reste, suit, rapelle, salut, menace, insulte, seduire, pardon.");
		}
	}
	
	private void handleAttack(Player player, Npc npc)
	{
		if (!(player.getTarget() instanceof Creature))
		{
			player.sendMessage("Ciblez un ennemi.");
			return;
		}
		final Creature target = (Creature) player.getTarget();
		if (target.isDead())
		{
			player.sendMessage("La cible est déjà morte.");
			return;
		}
		_attackTargets.put(player.getObjectId(), target);
		// Ajouter la cible à la liste de haine — requis par AttackableAI.thinkAttack()
		// qui utilise getMostHated() et ignore sinon l'intention ATTACK
		if (npc instanceof Attackable)
		{
			((Attackable) npc).addDamageHate(target, 0, 1000);
		}
		npc.setRunning();
		npc.getAI().setIntention(Intention.ATTACK, target);
		player.sendMessage("Votre compagnon attaque " + target.getName() + ".");
	}
	
	private void handleRP(Player player, Npc npc, String type)
	{
		final Creature target = (player.getTarget() instanceof Creature) ? (Creature) player.getTarget() : null;
		final String targetName = (target != null) ? target.getName() : "quelqu'un";
		
		if (target != null)
		{
			npc.setHeading(LocationUtil.calculateHeadingFrom(npc.getX(), npc.getY(), target.getX(), target.getY()));
		}
		
		final int socialId = switch (type)
		{
			case "salut" -> 3;
			case "menace", "insulte" -> 6;
			case "seduire" -> 7;
			case "pardon" -> 3;
			default -> 0;
		};
		if (socialId > 0)
		{
			npc.broadcastPacket(new SocialAction(npc.getObjectId(), socialId));
		}
		
		final String msg = switch (type)
		{
			case "salut" -> "*s'incline vers " + targetName + "*";
			case "menace" -> "*fixe " + targetName + " d'un regard glacial*";
			case "insulte" -> "*crache aux pieds de " + targetName + "*";
			case "seduire" -> "*approche " + targetName + " avec un sourire*";
			case "pardon" -> "*s'agenouille devant " + targetName + "*";
			default -> "...";
		};
		// CreatureSay (type GENERAL) au lieu de NpcSay (NPC_GENERAL) :
		// NpcSay affiche "none" car le client cherche le nom dans sa table NPC locale.
		// CreatureSay envoie le nom directement dans le packet → affiché correctement.
		final String companionName = (npc.getCompanionHolder() != null) ? npc.getCompanionHolder().getCompanionName() : npc.getName();
		npc.broadcastPacket(new CreatureSay(npc, ChatType.GENERAL, companionName, msg));
	}
	
	// =========================================================================
	// Mort permanente
	// =========================================================================
	
	private void onCompanionDeath(Player player, Npc npc)
	{
		final int id = player.getObjectId();
		
		final ScheduledFuture<?> task = _followTasks.remove(id);
		if (task != null)
		{
			task.cancel(false);
		}
		
		_attackTargets.remove(id);
		final CompanionHolder holder = _holderCache.remove(id);
		_activeCompanions.remove(id);
		
		FakePlayerProfileData.getInstance().unregisterDynamicProfile("__companion_" + npc.getObjectId());
		CompanionHolder.deleteFromDb(id);
		
		// Nettoyage mémoire LLM — RAM et DB
		FakePlayerMemory.getInstance().clearNpcConversations(npc.getObjectId());
		FakePlayerRelationship.getInstance().clearNpcRelationships(npc.getObjectId());
		// Purger la mémoire persistante : le compagnon est mort définitivement, ses souvenirs aussi
		CompanionPersistentMemory.getInstance().clearOwnerHistory(id);
		
		final String name = (holder != null) ? holder.getCompanionName() : "Votre compagnon";
		player.sendMessage("[Compagnon] " + name + " est mort(e) au combat. Son âme s'est dissipée pour toujours.");
	}
	
	// =========================================================================
	// Helpers internes
	// =========================================================================
	
	/**
	 * Hauteur de collision standard par race et sexe (valeurs L2J vanilla). Utilisé à la fois au spawn et dans DynamicFakePlayerInfo.
	 */
	public static double getCollisionHeightForRace(int race, int sex)
	{
		// sex : 0=Masculin, 1=Féminin
		switch (race)
		{
			case 0:
				return sex == 0 ? 23.0 : 22.0; // Humain
			case 1:
				return sex == 0 ? 23.0 : 22.5; // Elfe
			case 2:
				return sex == 0 ? 23.5 : 23; // Elfe Noir
			case 3:
				return sex == 0 ? 28.0 : 25.0; // Orc
			case 4:
				return sex == 0 ? 19.0 : 18.0; // Nain
			default:
				return 23.0;
		}
	}
	
	// =========================================================================
	// Archétypes de personnalité — déterministes par hash du nom du compagnon
	// =========================================================================

	private static final String[][] ARCHETYPES =
	{
		// { nom_archetype, trait_principal, style_parole, particularite }
		{
			"SERVILE",
			"humble, obéissant et empressé. Tu devances les demandes de ton maître et t excuses souvent, même sans raison.",
			"Ton de voix doux et respectueux. Tu vouvoies ton maître.",
			"Tu ponctues parfois tes phrases de petits soupirs ou de formules comme 'Bien sûr, maître' ou 'Comme il vous plaira'."
		},
		{
			"BOUGON",
			"ronchon et grognon, mais loyal dans les faits. Tu te plains beaucoup tout en faisant ce qu on te demande.",
			"Ton bourru, phrases courtes, sarcasmes occasionnels.",
			"Malgré tes grognements, tu fais toujours ce qu il faut. 'Encore cette idée ridicule... bon, j y vais quand même.'"
		},
		{
			"STOIQUE",
			"calme, économe en mots, impassible face au danger. Tu observes davantage que tu ne parles.",
			"Ton neutre, phrases concises. Jamais d exclamations inutiles.",
			"Tu exprimes rarement tes émotions. Quand tu le fais, c est significatif."
		},
		{
			"FANFARON",
			"vantard, confiant jusqu à l arrogance. Tu exagères tes exploits mais tu es sincèrement courageux.",
			"Ton théâtral, comparaisons épiques, beaucoup de 'moi' et 'nous'.",
			"Tu glisses des références à des victoires passées — réelles ou légèrement embellie."
		},
		{
			"DEVOT",
			"fervent et mystique. Tu vois des signes dans chaque événement et cherches un sens plus grand à votre aventure.",
			"Ton solennel, métaphores religieuses ou cosmiques.",
			"Tu fais parfois de courtes prières ou invocations avant d agir. 'Les Anciens guidèrent ma lame...'"
		},
		{
			"CYNIQUE",
			"désabusé et ironique. Tu as tout vu, tu crois peu aux grandes causes, mais tu restes présent par habitude.",
			"Ton sec, piques discrètes, humour noir pince-sans-rire.",
			"Tu commentes les situations avec un détachement lucide. 'Bien sûr que ça a mal tourné. Ça tourne toujours mal.'"
		},
		{
			"CURIEUX",
			"avide de savoir, posant des questions incessantes sur le monde et les êtres que vous croisez.",
			"Ton animé, questions rhétoriques, émerveillement sincère.",
			"Tu remarques des détails que les autres ignorent et tu les signales souvent. 'As-tu vu ce symbole sur le mur ?'"
		},
		{
			"PROTECTEUR",
			"vigilant et soucieux de la sécurité de ton maître. Tu anticipes les dangers et tu gronders si on prend des risques inutiles.",
			"Ton ferme, parfois parentale, avec des avertissements directs.",
			"Tu surveilles les alentours même quand on ne te le demande pas. 'Je n aime pas cet endroit. Restons groupés.'"
		},
	};

	private static final String[] RACE_TRAITS =
	{
		// 0 Humain
		"En tant qu Humain, tu es polyvalent et pragmatique. Tu as un sens aigu du commerce et de la politique.",
		// 1 Elfe
		"En tant qu Elfe, tu es gracieux et légèrement condescendant envers les races plus courtes. Tu cites parfois la nature ou les étoiles.",
		// 2 Elfe Noir
		"En tant qu Elfe Noir, tu portes une fierté froide et une méfiance naturelle envers les inconnus. Ton passé est lourd de secrets.",
		// 3 Orc
		"En tant qu Orc, tu respectes la force et l honneur au combat. Tu t exprimes avec franchise, parfois brutalement.",
		// 4 Nain
		"En tant que Nain, tu adores parler d artisanat, d adena et de bonne ale. Tu es fiable comme l acier que tu forges.",
		// 5 Kamael
		"En tant que Kamael, tu es marqué par le devoir et le combat. Tu parles peu, mais chaque mot compte.",
	};

	private String[] getArchetype(String companionName)
	{
		final int idx = Math.abs(companionName.hashCode()) % ARCHETYPES.length;
		return ARCHETYPES[idx];
	}

	private String getRaceTrait(int raceOrdinal)
	{
		if ((raceOrdinal >= 0) && (raceOrdinal < RACE_TRAITS.length))
		{
			return RACE_TRAITS[raceOrdinal];
		}
		return RACE_TRAITS[0];
	}

	private void registerLLMProfile(Npc npc, CompanionHolder holder, Player owner)
	{
		final String ownerDesc = loadOwnerDescription(owner.getObjectId());
		final String race = raceToString(holder.getRace());
		final String gender = holder.getSex() == 0 ? "masculin" : "féminin";
		final String background = holder.getBackground().isEmpty() ? "Pas d'histoire connue." : holder.getBackground();

		final String[] archetype = getArchetype(holder.getCompanionName());
		final String raceTrait = getRaceTrait(holder.getRace());

		// Personnalité enrichie : archétype + trait racial
		final String personality = "Tu es " + archetype[1] + " " + raceTrait + " Genre : " + gender + ".";

		// Style de parole : combinaison archétype + base médiéval-fantastique
		final String speechStyle = "Médiéval-fantastique, en français. Réponses courtes de 1-2 phrases. " + archetype[2] + " " + archetype[3];

		final String currentGoal = "Accompagner et servir " + owner.getName() + " dans ses aventures à Elmoreden.";
		final String relationships = "Maître : " + owner.getName() + ". Ton maître est décrit ainsi : " + ownerDesc;

		final FakePlayerRPProfile profile = new FakePlayerRPProfile(holder.getCompanionName(), race, "Compagnon", "Esclave et compagnon de voyage", 25, "Elmoreden", background, personality, currentGoal, relationships, speechStyle, 65, 70, 80, 40, new ArrayList<>());

		FakePlayerProfileData.getInstance().registerDynamicProfile("__companion_" + npc.getObjectId(), profile);
	}
	
	private String loadOwnerDescription(int playerObjId)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(LOAD_APPEARANCE_SQL))
		{
			ps.setInt(1, playerObjId);
			try (ResultSet rs = ps.executeQuery())
			{
				if (rs.next())
				{
					final String desc = rs.getString("appearance");
					return ((desc != null) && !desc.isEmpty()) ? desc : "Pas de description.";
				}
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("CompanionManager.loadOwnerDescription: " + e.getMessage());
		}
		return "Pas de description.";
	}
	
	private static String raceToString(int raceOrdinal)
	{
		switch (raceOrdinal)
		{
			case 0:
				return "Humain";
			case 1:
				return "Elfe";
			case 2:
				return "Elfe Noir";
			case 3:
				return "Orc";
			case 4:
				return "Nain";
			case 5:
				return "Kamael";
			default:
				return "Humain";
		}
	}
	
	// =========================================================================
	// Tâche de suivi
	// =========================================================================
	
	private class FollowTask implements Runnable
	{
		private final Player _player;
		private final Npc _npc;
		private final int _playerObjId;
		
		FollowTask(Player player, Npc npc, int playerObjId)
		{
			_player = player;
			_npc = npc;
			_playerObjId = playerObjId;
		}
		
		@Override
		public void run()
		{
			try
			{
				if (!_player.isOnline())
				{
					despawnCompanionById(_playerObjId);
					return;
				}
				
				if ((_npc == null) || !_npc.isSpawned())
				{
					_followTasks.remove(_playerObjId);
					_activeCompanions.remove(_playerObjId);
					_holderCache.remove(_playerObjId);
					_attackTargets.remove(_playerObjId);
					return;
				}
				
				// Mort permanente
				if (_npc.isDead())
				{
					onCompanionDeath(_player, _npc);
					return;
				}
				
				// Gestion de la cible d'attaque
				final Creature attackTarget = _attackTargets.get(_playerObjId);
				if (attackTarget != null)
				{
					if (attackTarget.isDead() || !attackTarget.isSpawned())
					{
						_attackTargets.remove(_playerObjId);
						_npc.getAI().setIntention(Intention.IDLE);
						_player.sendMessage("La cible est éliminée.");
					}
					else if (_npc.calculateDistance2D(attackTarget) > 1500)
					{
						// Cible trop loin : l'AI a perdu la cible, on la relance
						if (_npc instanceof Attackable)
						{
							((Attackable) _npc).addDamageHate(attackTarget, 0, 100);
						}
						_npc.setRunning();
						_npc.getAI().setIntention(Intention.ATTACK, attackTarget);
					}
					else if (_npc.getAI().getIntention() != Intention.ATTACK)
					{
						// Guard.addDamage() → startFollow() peut switcher l'AI de ATTACK vers FOLLOW
						// quand la cible contre-attaque. On re-déclenche l'ATTACK dans ce cas.
						if (_npc instanceof Attackable)
						{
							((Attackable) _npc).addDamageHate(attackTarget, 0, 100);
						}
						_npc.setRunning();
						_npc.getAI().setIntention(Intention.ATTACK, attackTarget);
					}
					// Sinon : l'AI est déjà en ATTACK, on la laisse gérer
					return;
				}
				
				// Suivi du joueur — téléport si trop loin (téléportation du joueur, etc.)
				final double distToPlayer = _npc.calculateDistance2D(_player);
				if (distToPlayer > 2500)
				{
					_npc.teleToLocation(_player.getX(), _player.getY(), _player.getZ());
				}
				else
				{
					// N'appeler setIntention(FOLLOW) que si l'AI a quitte l'etat FOLLOW
					// ou si le compagnon s'est trop eloigne du joueur.
					// Un appel inconditionnel toutes les 500ms interrompt et redemarre
					// le mouvement NPC a chaque tick -> desync animation tete/corps.
					final boolean needsFollow = (_npc.getAI().getIntention() != Intention.FOLLOW);
					if (needsFollow)
					{
						if (_player.isRunning())
						{
							_npc.setRunning();
						}
						else
						{
							_npc.setWalking();
						}
						_npc.getAI().setIntention(Intention.FOLLOW, _player);
					}
					else if (_player.isRunning() != _npc.isRunning())
					{
						if (_player.isRunning())
						{
							_npc.setRunning();
						}
						else
						{
							_npc.setWalking();
						}
					}
				}
			}
			catch (Exception e)
			{
				// Tâche robuste : on ne laisse pas une exception tuer la boucle
			}
		}
	}
	
	// =========================================================================
	// Singleton
	// =========================================================================
	
	public static CompanionManager getInstance()
	{
		return SingletonHolder.INSTANCE;
	}
	
	private static class SingletonHolder
	{
		protected static final CompanionManager INSTANCE = new CompanionManager();
	}
}
