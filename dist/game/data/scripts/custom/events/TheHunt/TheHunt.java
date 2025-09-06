package custom.events.TheHunt;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledFuture;
import java.util.stream.Collectors;

import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.commons.util.Rnd;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.events.holders.actor.creature.OnCreatureDeath;
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.model.quest.Event;
import org.l2jmobius.gameserver.util.Broadcast;

/**
 * The Hunt Système discret où cible et chasseur(s) sont désignés secrètement Les autres joueurs ne connaissent pas les identités, créant paranoia et interactions RP
 */

public class TheHunt extends Event
{
	// Configuration - peut être rendu configurable via XML (exemple plus bas)
	private static int MIN_LEVEL = 35; // Niveau minimum
	private static int HUNT_DURATION = 120; // Durée en minutes
	private static int MIN_PLAYERS_ONLINE = 3; // Minimum joueurs pour lancer l'event
	private static int MAX_HUNTERS = 2; // Maximum chasseurs simultanés
	
	// Récompenses
	private static int BASE_BOUNTY = 3_000_000; // 3M adena de base
	private static int PK_BONUS = 300_000; // Bonus par PK de la cible
	private static int SURVIVAL_BONUS = 1_500_000; // Bonus si la cible survit
	
	// Variables d'état
	private Player _target = null;
	private final List<Player> _hunters = new CopyOnWriteArrayList<>();
	private ScheduledFuture<?> _huntTask = null;
	private final List<ScheduledFuture<?>> _rumorTasks = new ArrayList<>();
	private long _huntStartTime = 0;
	private volatile boolean _eventActive = false;
	private int _currentBounty = 0;
	
	// Messages de rumeurs générales
	private static final String[] GENERAL_RUMORS =
	{
		"Des murmures circulent dans les tavernes d'Elmoreden...",
		"On dit qu'un chasseur rode en ville ce soir.",
		"Les marchands parlent d'une prime importante.",
		"Un riche mécène aurait engagé des mercenaires...",
		"L'atmosphère semble tendue dans les rues.",
		"Des regards suspicieux s'échangent entre aventuriers."
	};
	
	public TheHunt()
	{
		// Event registration si besoin (annoté ici)
	}
	
	/**
	 * Lance discrètement l'event
	 */
	public synchronized void startEvent()
	{
		if (_eventActive)
		{
			return;
		}
		
		List<Player> eligiblePlayers = getEligiblePlayers();
		if (eligiblePlayers.size() < MIN_PLAYERS_ONLINE)
		{
			System.out.println("Bounty Hunt: Pas assez de joueurs éligibles (" + eligiblePlayers.size() + ")");
			return;
		}
		
		// Sélection de la cible
		_target = eligiblePlayers.get(Rnd.get(eligiblePlayers.size()));
		eligiblePlayers.remove(_target);
		
		// Sélection des chasseurs (1 ou 2 selon le nombre de joueurs)
		_hunters.clear();
		int hunterCount = Math.min(MAX_HUNTERS, Math.max(1, eligiblePlayers.size() / 3));
		
		for (int i = 0; (i < hunterCount) && !eligiblePlayers.isEmpty(); i++)
		{
			Player hunter = eligiblePlayers.get(Rnd.get(eligiblePlayers.size()));
			_hunters.add(hunter);
			eligiblePlayers.remove(hunter);
		}
		
		// Calcul de la récompense
		_currentBounty = BASE_BOUNTY + (_target.getPkKills() * PK_BONUS);
		
		_huntStartTime = System.currentTimeMillis();
		_eventActive = true;
		
		// Messages privés discrets
		notifyTargetSecretly();
		notifyHuntersSecretly();
		
		// Rumeurs générales pour créer l'atmosphère
		startRumorSystem();
		
		// Timer de fin (en millisecondes)
		_huntTask = ThreadPool.schedule(this::endHuntByTimeout, HUNT_DURATION * 60 * 1000L);
		
		System.out.println("Bounty Hunt démarré: " + _target.getName() + " traqué par " + _hunters.size() + " chasseur(s)");
	}
	
	/**
	 * Obtient la liste des joueurs éligibles
	 * @return
	 */
	private List<Player> getEligiblePlayers()
	{
		return World.getInstance().getPlayers().stream().filter(p -> p != null).filter(p -> p.isOnline()).filter(p -> !p.isGM()).filter(p -> p.getLevel() >= MIN_LEVEL).filter(p -> !p.isInOlympiadMode()).filter(p -> !p.isJailed()).filter(p -> !p.isInDuel()).collect(Collectors.toList());
	}
	
	/**
	 * Notification discrète à la cible
	 */
	private void notifyTargetSecretly()
	{
		if (_target == null)
		{
			return;
		}
		
		_target.sendMessage(""); // Ligne vide pour attirer l'attention
		_target.sendMessage("[Message Confidentiel]");
		_target.sendMessage("Une prime a été posée sur votre tête.");
		_target.sendMessage("Vous êtes recherché(e).");
		_target.sendMessage("");
		_target.sendMessage("Quelqu'un vous traque dans l'ombre...");
		_target.sendMessage("Vous avez " + HUNT_DURATION + " minutes pour survivre.");
		_target.sendMessage("Méfiez-vous de tous. Ne faites confiance à personne.");
		_target.sendMessage("");
		_target.sendMessage("Prime sur votre tête: " + _currentBounty + " adena");
		_target.sendMessage("Bonus de survie: " + SURVIVAL_BONUS + " adena");
	}
	
	/**
	 * Notification discrète aux chasseurs
	 */
	private void notifyHuntersSecretly()
	{
		for (Player hunter : _hunters)
		{
			if (hunter == null)
			{
				continue;
			}
			
			hunter.sendMessage(""); // Ligne vide
			hunter.sendMessage("[Contrat Confidentiel]");
			hunter.sendMessage("Un riche mécène vous offre une mission.");
			hunter.sendMessage("");
			hunter.sendMessage("Cible: " + _target.getName());
			hunter.sendMessage("Mission: Neutraliser la cible dans les " + HUNT_DURATION + " minutes");
			hunter.sendMessage("Récompense: " + _currentBounty + " adena");
			hunter.sendMessage("");
			hunter.sendMessage("ATTENTION: Gardez cette mission SECRÈTE.");
			hunter.sendMessage("Personne d'autre ne doit savoir que vous êtes un chasseur.");
			hunter.sendMessage("");
			hunter.sendMessage("La discrétion est votre meilleure arme...");
		}
	}
	
	/**
	 * Système de rumeurs pour créer l'atmosphère
	 */
	private void startRumorSystem()
	{
		// Nettoyer les anciennes tâches éventuelles
		for (ScheduledFuture<?> task : _rumorTasks)
		{
			if (task != null)
			{
				task.cancel(false);
			}
		}
		_rumorTasks.clear();
		
		// Rumeur immédiate (5-15 secondes)
		_rumorTasks.add(ThreadPool.schedule(() ->
		{
			if (_eventActive)
			{
				String rumor = GENERAL_RUMORS[Rnd.get(GENERAL_RUMORS.length)];
				Broadcast.toAllOnlinePlayers("[Rumeur] " + rumor);
			}
		}, Rnd.get(5, 15) * 1000L));
		
		// Rumeur à mi-parcours (50-70 minutes)
		_rumorTasks.add(ThreadPool.schedule(() ->
		{
			if (_eventActive)
			{
				String rumor = GENERAL_RUMORS[Rnd.get(GENERAL_RUMORS.length)];
				Broadcast.toAllOnlinePlayers("[Rumeur] " + rumor);
			}
		}, Rnd.get(50, 70) * 60 * 1000L));
		
		// Rumeur finale (HUNT_DURATION - 15 minutes)
		_rumorTasks.add(ThreadPool.schedule(() ->
		{
			if (_eventActive)
			{
				Broadcast.toAllOnlinePlayers("[Rumeur] L'air devient électrique... Quelque chose va se passer.");
			}
		}, (HUNT_DURATION - 15) * 60 * 1000L));
	}
	
	/**
	 * Gère les morts pendant l'event
	 * @param event
	 */
	public void onCreatureDeath(OnCreatureDeath event)
	{
		if (!_eventActive || (_target == null))
		{
			return;
		}
		
		if (!(event.getTarget() instanceof Player))
		{
			return;
		}
		
		Player victim = (Player) event.getTarget();
		Player killer = event.getAttacker() instanceof Player ? (Player) event.getAttacker() : null;
		
		// La cible est morte
		if (victim.equals(_target))
		{
			if ((killer != null) && _hunters.contains(killer))
			{
				// Succès : un chasseur a tué la cible
				onHuntSuccess(killer);
			}
			else if ((killer != null) && !killer.equals(_target))
			{
				// Quelqu'un d'autre a tué la cible
				onHuntInterference(killer);
			}
			else
			{
				// Mort par autre cause (monstre, suicide, etc.)
				onHuntFailed("La cible a péri par d'autres circonstances...");
			}
			endHunt();
		}
		// Un chasseur est mort
		else if (_hunters.contains(victim))
		{
			onHunterKilled(victim, killer);
		}
	}
	
	/**
	 * Succès : chasseur a tué la cible
	 * @param hunter
	 */
	private void onHuntSuccess(Player hunter)
	{
		// Récompenser le chasseur
		hunter.getInventory().addAdena(ItemProcessType.REWARD, _currentBounty, hunter, true);
		
		// Messages secrets
		hunter.sendMessage("[MISSION ACCOMPLIE]");
		hunter.sendMessage("Bravo ! Vous avez touché votre cible.");
		hunter.sendMessage("Récompense versée: " + _currentBounty + " adena");
		hunter.sendMessage("Votre employeur est satisfait...");
		
		_target.sendMessage("[TRAQUÉ ET ÉLIMINÉ]");
		_target.sendMessage("Vous avez été neutralisé par " + hunter.getName());
		_target.sendMessage("La chasse est terminée... pour cette fois.");
		
		// Message très vague au monde
		ThreadPool.schedule(() ->
		{
			Broadcast.toAllOnlinePlayers("[Rumeur] On dit qu'une affaire a été réglée discrètement ce soir...");
		}, Rnd.get(30, 90) * 1000L);
	}
	
	/**
	 * Interférence : quelqu'un d'autre a tué la cible
	 * @param interferer
	 */
	private void onHuntInterference(Player interferer)
	{
		_target.sendMessage("[MORT INATTENDUE]");
		_target.sendMessage("Vous avez été tué par " + interferer.getName() + " !");
		_target.sendMessage("Mais ce n'était pas votre chasseur...");
		
		for (Player hunter : _hunters)
		{
			if (hunter != null)
			{
				hunter.sendMessage("[MISSION ÉCHOUÉE]");
				hunter.sendMessage(interferer.getName() + " a tué votre cible !");
				hunter.sendMessage("Quelqu'un d'autre s'est occupé du travail...");
			}
		}
		
		ThreadPool.schedule(() ->
		{
			Broadcast.toAllOnlinePlayers("[Rumeur] Certains plans ont été contrariés ce soir...");
		}, Rnd.get(30, 90) * 1000L);
	}
	
	/**
	 * Un chasseur a été tué
	 * @param hunter
	 * @param killer
	 */
	private void onHunterKilled(Player hunter, Player killer)
	{
		if ((killer != null) && killer.equals(_target))
		{
			// La cible a tué son chasseur ! Augmenter la prime
			int bonus = _currentBounty / 2;
			_currentBounty += bonus;
			
			_target.sendMessage("[CONTRE-ATTAQUE RÉUSSIE]");
			_target.sendMessage("Vous avez éliminé l'un de vos poursuivants !");
			_target.sendMessage("La prime sur votre tête augmente: +" + bonus + " adena");
			_target.sendMessage("Mais d'autres chasseurs peuvent encore vous traquer...");
			
			for (Player remainingHunter : _hunters)
			{
				if ((remainingHunter != null) && !remainingHunter.equals(hunter))
				{
					remainingHunter.sendMessage("[CHASSEUR ABATTU]");
					remainingHunter.sendMessage(hunter.getName() + " a été tué par la cible !");
					remainingHunter.sendMessage("La récompense augmente: " + _currentBounty + " adena");
					remainingHunter.sendMessage("Soyez plus prudent...");
				}
			}
		}
		
		_hunters.remove(hunter);
		
		if (_hunters.isEmpty())
		{
			onHuntTimeout();
			endHunt();
		}
	}
	
	/**
	 * Fin par timeout - la cible survit
	 */
	private void endHuntByTimeout()
	{
		onHuntTimeout();
		endHunt();
	}
	
	private void onHuntTimeout()
	{
		if ((_target != null) && _target.isOnline())
		{
			_target.getInventory().addAdena(ItemProcessType.REWARD, SURVIVAL_BONUS, _target, true);
			
			_target.sendMessage("[SURVIE RÉUSSIE]");
			_target.sendMessage("Félicitations ! Vous avez survécu à la chasse.");
			_target.sendMessage("Bonus de survie: " + SURVIVAL_BONUS + " adena");
			_target.sendMessage("Vous pouvez dormir sur vos deux oreilles... pour ce soir.");
		}
		
		for (Player hunter : _hunters)
		{
			if (hunter != null)
			{
				hunter.sendMessage("[MISSION ÉCHOUÉE]");
				hunter.sendMessage("Temps écoulé ! La cible vous a échappé.");
				hunter.sendMessage("Votre employeur n'est pas content...");
			}
		}
		
		ThreadPool.schedule(() ->
		{
			Broadcast.toAllOnlinePlayers("[Rumeur] Certains ont survécu à cette nuit dangereuse...");
		}, Rnd.get(30, 60) * 1000L);
	}
	
	/**
	 * Échec pour autre raison
	 * @param reason
	 */
	private void onHuntFailed(String reason)
	{
		for (Player hunter : _hunters)
		{
			if (hunter != null)
			{
				hunter.sendMessage("[MISSION ANNULÉE]");
				hunter.sendMessage(reason);
			}
		}
	}
	
	/**
	 * Termine l'event
	 */
	public synchronized void endHunt()
	{
		if (!_eventActive)
		{
			return;
		}
		
		if (_huntTask != null)
		{
			_huntTask.cancel(false);
			_huntTask = null;
		}
		
		for (ScheduledFuture<?> task : _rumorTasks)
		{
			if (task != null)
			{
				task.cancel(false);
			}
		}
		_rumorTasks.clear();
		
		_target = null;
		_hunters.clear();
		_eventActive = false;
		_huntStartTime = 0;
		_currentBounty = 0;
		
		System.out.println("Bounty Hunt terminé");
	}
	
	// ═══ MÉTHODES UTILITAIRES ═══
	
	public boolean isEventActive()
	{
		return _eventActive;
	}
	
	public Player getCurrentTarget()
	{
		return _target;
	}
	
	public List<Player> getCurrentHunters()
	{
		return new ArrayList<>(_hunters);
	}
	
	public int getTimeRemaining()
	{
		if (!_eventActive)
		{
			return 0;
		}
		long elapsed = System.currentTimeMillis() - _huntStartTime;
		return (int) Math.max(0, ((HUNT_DURATION * 60 * 1000L) - elapsed) / 1000);
	}
	
	public int getCurrentBounty()
	{
		return _currentBounty;
	}
	
	// Méthodes d'interface Event
	
	@Override
	public boolean eventStart(Player eventMaker)
	{
		startEvent();
		return true;
	}
	
	@Override
	public boolean eventStop()
	{
		endHunt();
		return true;
	}
	
	@Override
	public boolean eventBypass(Player player, String bypass)
	{
		// Ici gérer les commandes éventuelles liées à l’event
		return false;
	}
}
