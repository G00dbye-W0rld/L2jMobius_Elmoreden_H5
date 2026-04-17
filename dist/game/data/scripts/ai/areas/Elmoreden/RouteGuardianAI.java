/**
 * Route Guardian AI avec portée configurable (méthode CreatureSay)
 */
package ai.areas.Elmoreden;

import java.util.HashMap;
import java.util.Map;

import org.l2jmobius.gameserver.ai.Intention;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Attackable;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.skill.Skill;
import org.l2jmobius.gameserver.network.enums.ChatType;
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;

import ai.AbstractNpcAI;

/**
 * Route Guardian AI - Système d'IA réutilisable pour les boss des routes d'Elmoreden II Gère l'aggro automatique et les dialogues immersifs RP pour donner vie aux boss. Les déplacements sont gérés via routes.xml. NPCs gérés: - Mercenaire de Rune (Lvl 15): Mercenaire brutal cherchant à dépouiller
 * les voyageurs - Imperial Déserteur (Lvl 20): Ancien soldat déchu de l'Empire - Cultiste Kainiste (Lvl 40): Adorateur de Kain en quête de sacrifices - Berserkr Orc (Lvl 60): Guerrier orc sombré dans la folie du combat - Esclavagiste (Lvl 80): Chasseur d'esclaves pour le Marché des Lanternes Rouges
 * - Geôlier de Schuttgart: Gardien strict des prisons de la cité - Exécuteur de Schuttgart: Bourreau impitoyable au service de Schuttgart
 * @author Harda
 */
public class RouteGuardianAI extends AbstractNpcAI
{
	// Configuration des NPC et leurs phrases
	private static final Map<Integer, BossConfig> BOSS_CONFIGS = new HashMap<>();
	
	// Configuration des timers et portées
	private static final int DEFAULT_IDLE_MIN_DELAY = 300000; // 300 secondes
	private static final int DEFAULT_IDLE_MAX_DELAY = 600000; // 600 secondes
	private static final int HIT_SPEECH_CHANCE = 40; // 40% de chance de parler quand frappé
	private static final int LOW_HP_THRESHOLD = 40; // Seuil HP pour phrases de désespoir
	
	// Portées configurables pour les différents types de messages
	private static final int IDLE_SPEECH_RANGE = 150; // Portée des phrases idle (murmures)
	private static final int AGGRO_SPEECH_RANGE = 300; // Portée des phrases d'aggro
	private static final int COMBAT_SPEECH_RANGE = 450; // Portée des phrases de combat
	
	// IDs des boss des routes
	private static final int MERCENAIRE_RUNE = 900030;
	private static final int IMPERIAL_DESERTEUR = 900031;
	private static final int CULTISTE_KAINISTE = 900032;
	private static final int BERSERKR_ORC = 900033;
	private static final int ESCLAVAGISTE = 900034;
	private static final int GEOLIER_SCHUTTGART = 900035;
	private static final int EXECUTEUR_SCHUTTGART = 900036;
	
	static
	{
		// Configuration du Mercenaire de Rune (Lvl 15)
		// Mercenaire brutal et opportuniste qui s'en prend aux voyageurs imprudents
		BOSS_CONFIGS.put(MERCENAIRE_RUNE, new BossConfig("Mercenaire de Rune", new String[]
		{
			"Rune est pleine d'idiots à dépouiller...",
			"Ma lame n'a pas goûté au sang depuis ce matin...",
			"Rune ne paie plus... il faut bien survivre...",
			"Les voyageurs sont si naïfs dans cette ville...",
			"Ma bourse est vide... mais plus pour longtemps...",
			"Un mercenaire sans contrat reste un guerrier..."
		}, new String[]
		{
			"Tiens, tiens ! Une bourse qui se balade toute seule !",
			"Tu as regardé de travers le mauvais type, ami !",
			"Ton équipement m'intéresse... beaucoup !",
			"File-moi tes adenas ou je les prendrai sur ton cadavre !",
			"Mauvais endroit, mauvais moment pour toi !",
			"Tu vas regretter d'avoir croisé ma route !"
		}, new String[]
		{
			"Tu sais te battre ! Dommage pour toi !",
			"Argh ! Tu commences à m'énerver sérieusement !",
			"Cette douleur... tu vas la payer cher !",
			"Je vais te faire ravaler ton arrogance !",
			"Tu crois vraiment pouvoir me battre ?!",
			"Chaque coup ne fait qu'augmenter ta dette !"
		}, new String[]
		{
			"Non... pas comme ça... c'était censé être facile...",
			"Maudit sois-tu... voyageur...",
			"Je... je n'aurais pas dû... le provoquer..."
		}, 35000, 70000));
		
		// Configuration de l'Imperial Déserteur (Lvl 20)
		// Ancien soldat tombé en disgrâce, hanté par son passé
		BOSS_CONFIGS.put(IMPERIAL_DESERTEUR, new BossConfig("Imperial Déserteur", new String[]
		{
			"Ils m'ont abandonné... tous...",
			"L'honneur... quelle illusion...",
			"Je n'ai plus rien à perdre.",
			"Ces routes... mon seul royaume désormais.",
			"Ma lame se souvient encore des batailles..."
		}, new String[]
		{
			"Un voyageur ! Parfait pour défouler ma rage !",
			"Ton équipement sera le mien !",
			"Je n'ai rien perdu de ma force !",
			"Tes possessions seront ma rédemption !",
			"Je suis peut-être déchu, mais toujours dangereux !"
		}, new String[]
		{
			"Argh ! Tu te bats bien pour un voyageur...",
			"Cette douleur... elle me rappelle les champs de bataille !",
			"Je ne céderai pas si facilement !",
			"Mes années de service valent plus que ça !",
			"Tu vas regretter de m'avoir défié !"
		}, new String[]
		{
			"Non... pas comme ça... pas ici...",
			"On... m'avait pourtant promis...",
			"Je meurs... comme un chien des routes..."
		}, DEFAULT_IDLE_MIN_DELAY, DEFAULT_IDLE_MAX_DELAY));
		
		// Configuration du Cultiste Kainiste (Lvl 40)
		// Fanatique sombre cherchant des sacrifices pour Kain
		BOSS_CONFIGS.put(CULTISTE_KAINISTE, new BossConfig("Cultiste Kainiste", new String[]
		{
			"Kain... guide mes pas dans les ténèbres...",
			"Le sang doit couler pour notre seigneur...",
			"Les sacrifices ne sont jamais assez nombreux...",
			"Les ombres murmurent... elles appellent des âmes...",
			"Bientôt, très bientôt, un nouveau rituel..."
		}, new String[]
		{
			"Une offrande s'avance vers moi ! Gloire à Kain !",
			"Ton sang ornera l'autel de notre Seigneur !",
			"Kain réclame ton âme, mortel !",
			"Tu seras le prochain sacrifice ! Prépare-toi !",
			"Les ténèbres t'accueillent, ignorant !"
		}, new String[]
		{
			"Kain me protège ! Ta résistance est vaine !",
			"Le pouvoir des ténèbres coule dans mes veines !",
			"Tu oses frapper un serviteur de Kain ?!",
			"Cette douleur ne fait que renforcer ma foi !",
			"Les ombres me guériront !"
		}, new String[]
		{
			"Kain... pourquoi m'abandonnes-tu...",
			"Les ténèbres... m'engloutissent...",
			"Mon sacrifice... sera le dernier..."
		}, 30000, 60000));
		
		// Configuration du Berserkr Orc (Lvl 60)
		// Guerrier orc ayant sombré dans la folie du combat, mais gardant sa fierté tribale
		BOSS_CONFIGS.put(BERSERKR_ORC, new BossConfig("Berserkr Orc", new String[]
		{
			"La rage coule dans mes veines... brûlante...",
			"Mes ancêtres... j'entends leurs cris de guerre...",
			"Le sang de mes ennemis... mon seul apaisement...",
			"Ma tribu m'a banni... mais je reste un guerrier !",
			"La folie est ma force... le combat ma raison d'être...",
			"Chaque bataille... me rapproche de mes ancêtres..."
		}, new String[]
		{
			"Enfin ! Un adversaire digne de mon attention !",
			"Tu vas regretter d'avoir croisé ma route !",
			"Mon clan m'a rejeté, mais ma hache reste affamée !",
			"Viens ! Prouve ta valeur face à un vrai guerrier !",
			"Ton sang honorera mes lames !",
			"La mort au combat est la seule gloire !"
		}, new String[]
		{
			"Bien ! Tu es plus fort que les autres lâches !",
			"Cette douleur... elle attise ma rage !",
			"Tu te bats avec honneur... mais tu tomberas !",
			"Ma fureur ne fait que commencer !",
			"Les esprits de mes ancêtres me protègent !",
			"Tu n'as pas encore vu ma vraie puissance !"
		}, new String[]
		{
			"Mes ancêtres... je viens vous rejoindre...",
			"Enfin... la paix du guerrier...",
			"Mon dernier combat... avec honneur..."
		}, 20000, 35000));
		
		// Configuration de l'Esclavagiste (Lvl 80)
		// Chasseur d'esclaves cruel qui parcourt le continent pour alimenter le Marché des Lanternes Rouges
		BOSS_CONFIGS.put(ESCLAVAGISTE, new BossConfig("Esclavagiste", new String[]
		{
			"Le marché est toujours avide de nouvelles marchandises...",
			"Les chaînes n'attendent que leurs prochaines victimes...",
			"Tant de voyageurs imprudents sur ces routes...",
			"Les Lanternes Rouges brilleront ce soir...",
			"La chair se vend cher en ces temps troubles...",
			"Ma cage est vide... pour l'instant..."
		}, new String[]
		{
			"Parfait ! Une nouvelle acquisition pour ma collection !",
			"Tu feras un excellent esclave ! Ne résiste pas !",
			"Le marché paiera cher pour toi !",
			"Tes compétences seront mises à profit aux Lanternes Rouges !",
			"Tu viens de croiser le mauvais chasseur, voyageur !",
			"Ta liberté vient de prendre fin !"
		}, new String[]
		{
			"Les esclaves rebelles se vendent moins cher !",
			"Cette résistance ne fait qu'augmenter ton prix !",
			"Tu paies cher ton insolence !",
			"Les chaînes te briseront bientôt !",
			"Je t'apprendrai l'obéissance !"
		}, new String[]
		{
			"Non... mes chaînes... se brisent...",
			"Le marché... attendait ma livraison...",
			"Je ne verrai pas... les Lanternes Rouges...",
			"Ma dernière chasse... fut un échec..."
		}, 40000, 90000));
		
		// Configuration du Geôlier de Schuttgart
		// Gardien strict et incorruptible des prisons de Schuttgart
		BOSS_CONFIGS.put(GEOLIER_SCHUTTGART, new BossConfig("Geôlier de Schuttgart", new String[]
		{
			"Ces cellules sont mon royaume...",
			"Personne n'échappe à ma vigilance...",
			"La justice de Schuttgart est inflexible...",
			"Les chaînes résonnent... un son familier...",
			"Chaque prisonnier porte son poids de fautes...",
			"Les murs de pierre gardent bien des secrets..."
		}, new String[]
		{
			"Vous n'avez rien à faire ici.",
			"Entrée interdite ! Faites demi-tour immédiatement !",
			"Vous osez défier l'autorité de Schuttgart ?",
			"Cette zone est strictement surveillée !",
			"Vous venez de franchir une ligne dangereuse !"
		}, new String[]
		{
			"Reculez, maintenant !",
			"Vous allez trop loin !",
			"L'ordre sera maintenu, coûte que coûte !",
			"Vous regretterez votre insolence !",
			"Ma vigilance ne faillit jamais !"
		}, new String[]
		{
			"La cité… ne laissera pas passer ça…",
			"Les prisons... resteront... gardées...",
			"Schuttgart... vengera... son geôlier..."
		}, DEFAULT_IDLE_MIN_DELAY, DEFAULT_IDLE_MAX_DELAY));
		
		// Configuration de l'Exécuteur de Schuttgart
		// Bourreau impitoyable et redoutable au service de la justice de Schuttgart
		BOSS_CONFIGS.put(EXECUTEUR_SCHUTTGART, new BossConfig("Exécuteur de Schuttgart", new String[]
		{
			"Ma lame a déjà tranché tant de têtes...",
			"La justice de Schuttgart est sans appel...",
			"Chaque condamné supplie... mais en vain...",
			"L'échafaud m'attend pour sa prochaine victime...",
			"Mon travail est sombre... mais nécessaire...",
			"La mort est mon métier... et j'excelle..."
		}, new String[]
		{
			"Vous avez signé votre arrêt de mort.",
			"Votre exécution sera rapide... ou longue, selon mon humeur !",
			"Un nouveau condamné pour ma collection !",
			"La lame du bourreau ne rate jamais sa cible !",
			"Préparez-vous à rencontrer votre fin !"
		}, new String[]
		{
			"Vous pensez être des héros ?",
			"On va nettoyer après vous.",
			"Votre résistance ne fait que prolonger l'agonie !",
			"J'ai exécuté des centaines comme vous !",
			"La douleur n'est que le début !"
		}, new String[]
		{
			"Impossible... le bourreau... ne peut tomber...",
			"Ma lame... échappera... à jamais...",
			"Schuttgart... perdra... son exécuteur...",
			"La mort... me prend... ironiquement..."
		}, 35000, 75000));
	}
	
	public RouteGuardianAI()
	{
		// Enregistrer tous les événements pour les boss configurés
		addAttackId(BOSS_CONFIGS.keySet().stream().mapToInt(Integer::intValue).toArray());
		addAggroRangeEnterId(BOSS_CONFIGS.keySet().stream().mapToInt(Integer::intValue).toArray());
		addSpawnId(BOSS_CONFIGS.keySet().stream().mapToInt(Integer::intValue).toArray());
		addKillId(BOSS_CONFIGS.keySet().stream().mapToInt(Integer::intValue).toArray());
	}
	
	@Override
	public String onEvent(String event, Npc npc, Player player)
	{
		if ((npc == null) || npc.isDead())
		{
			return null;
		}
		
		if (event.startsWith("IDLE_SPEECH_"))
		{
			final int npcId = Integer.parseInt(event.replace("IDLE_SPEECH_", ""));
			handleIdleSpeech(npc, npcId);
		}
		
		return super.onEvent(event, npc, player);
	}
	
	@Override
	public void onSpawn(Npc npc)
	{
		final BossConfig config = BOSS_CONFIGS.get(npc.getId());
		if (config != null)
		{
			// Forcer le nom personnalisé du NPC
			npc.setName(config.name);
			npc.setTitle(npc.getTemplate().getTitle());
			
			// Démarrer le timer pour les phrases idle avec un délai aléatoire
			final int initialDelay = getRandom(config.idleMinDelay, config.idleMaxDelay);
			startQuestTimer("IDLE_SPEECH_" + npc.getId(), initialDelay, npc, null);
		}
	}
	
	@Override
	public void onAggroRangeEnter(Npc npc, Player player, boolean isSummon)
	{
		if ((npc != null) && !npc.isDead() && !npc.isInCombat() && (player != null))
		{
			final BossConfig config = BOSS_CONFIGS.get(npc.getId());
			if (config != null)
			{
				// Diffuser la phrase d'aggro avec portée personnalisée
				broadcastNpcSayInRange(npc, ChatType.NPC_SHOUT, getRandomPhrase(config.aggroSpeech), AGGRO_SPEECH_RANGE);
				
				// Attaquer le joueur
				final Attackable mob = (Attackable) npc;
				mob.addDamageHate(player, 0, 999);
				mob.getAI().setIntention(Intention.ATTACK, player);
			}
		}
	}
	
	@Override
	public void onAttack(Npc npc, Player attacker, int damage, boolean isSummon, Skill skill)
	{
		if ((npc != null) && !npc.isDead())
		{
			final BossConfig config = BOSS_CONFIGS.get(npc.getId());
			if (config != null)
			{
				// Vérifier si le NPC est en HP bas pour une phrase de désespoir
				final double hpPercentage = (npc.getCurrentHp() / npc.getMaxHp()) * 100;
				
				if ((hpPercentage < LOW_HP_THRESHOLD) && (getRandom(100) < 25))
				{
					// 25% de chance de dire une phrase de mort imminente
					broadcastNpcSayInRange(npc, ChatType.NPC_GENERAL, getRandomPhrase(config.deathSpeech), COMBAT_SPEECH_RANGE);
				}
				else if (getRandom(100) < HIT_SPEECH_CHANCE)
				{
					// Chance normale de parler quand frappé
					broadcastNpcSayInRange(npc, ChatType.NPC_GENERAL, getRandomPhrase(config.hitSpeech), COMBAT_SPEECH_RANGE);
				}
			}
		}
	}
	
	@Override
	public void onKill(Npc npc, Player killer, boolean isSummon)
	{
		// Phrase finale de mort
		final BossConfig config = BOSS_CONFIGS.get(npc.getId());
		if (config != null)
		{
			broadcastNpcSayInRange(npc, ChatType.NPC_GENERAL, getRandomPhrase(config.deathSpeech), COMBAT_SPEECH_RANGE);
		}
		
		// Annuler les timers idle quand le boss meurt
		cancelQuestTimer("IDLE_SPEECH_" + npc.getId(), npc, null);
	}
	
	/**
	 * Gère les phrases idle du boss
	 * @param npc Le NPC concerné
	 * @param npcId L'ID du NPC
	 */
	private void handleIdleSpeech(Npc npc, int npcId)
	{
		if ((npc == null) || npc.isDead() || npc.isInCombat())
		{
			return;
		}
		
		final BossConfig config = BOSS_CONFIGS.get(npcId);
		if (config == null)
		{
			return;
		}
		
		// Diffuser une phrase idle aléatoire avec portée limitée
		broadcastNpcSayInRange(npc, ChatType.NPC_GENERAL, getRandomPhrase(config.idleSpeech), IDLE_SPEECH_RANGE);
		
		// Relancer le timer avec un nouveau délai aléatoire
		final int nextDelay = getRandom(config.idleMinDelay, config.idleMaxDelay);
		startQuestTimer("IDLE_SPEECH_" + npcId, nextDelay, npc, null);
	}
	
	/**
	 * Diffuse un message NPC dans un rayon limité (méthode identique au système Camp) Utilise CreatureSay avec World.getVisibleObjectsInRange pour contrôler la portée
	 * @param npc Le NPC qui parle
	 * @param chatType Le type de message (GENERAL, SHOUT, etc.)
	 * @param message Le message à diffuser
	 * @param range La portée en unités de jeu
	 */
	private void broadcastNpcSayInRange(Npc npc, ChatType chatType, String message, int range)
	{
		if ((npc == null) || (message == null) || message.isEmpty())
		{
			return;
		}
		
		// Créer le packet CreatureSay avec la signature Mobius
		// Constructor: CreatureSay(Creature activeChar, ChatType type, String senderName, String text)
		final CreatureSay packet = new CreatureSay(npc, chatType, npc.getName(), message);
		
		// Diffuser aux joueurs dans le rayon spécifié (même approche que Camp.java)
		for (Player player : World.getInstance().getVisibleObjectsInRange(npc, Player.class, range))
		{
			if ((player != null) && player.isOnline())
			{
				player.sendPacket(packet);
			}
		}
	}
	
	/**
	 * Retourne une phrase aléatoire parmi un tableau
	 * @param phrases Le tableau de phrases
	 * @return Une phrase aléatoire
	 */
	private String getRandomPhrase(String[] phrases)
	{
		if ((phrases == null) || (phrases.length == 0))
		{
			return "";
		}
		return phrases[getRandom(phrases.length)];
	}
	
	/**
	 * Classe de configuration pour chaque boss
	 */
	private static class BossConfig
	{
		public final String name;
		public final String[] idleSpeech;
		public final String[] aggroSpeech;
		public final String[] hitSpeech;
		public final String[] deathSpeech;
		public final int idleMinDelay;
		public final int idleMaxDelay;
		
		public BossConfig(String name, String[] idleSpeech, String[] aggroSpeech, String[] hitSpeech, String[] deathSpeech, int idleMinDelay, int idleMaxDelay)
		{
			this.name = name;
			this.idleSpeech = idleSpeech;
			this.aggroSpeech = aggroSpeech;
			this.hitSpeech = hitSpeech;
			this.deathSpeech = deathSpeech;
			this.idleMinDelay = idleMinDelay;
			this.idleMaxDelay = idleMaxDelay;
		}
	}
	
	public static void main(String[] args)
	{
		new RouteGuardianAI();
	}
}