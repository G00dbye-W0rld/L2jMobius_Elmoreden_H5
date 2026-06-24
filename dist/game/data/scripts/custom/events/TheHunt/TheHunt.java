package custom.events.TheHunt;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledFuture;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.commons.util.Rnd;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.events.EventType;
import org.l2jmobius.gameserver.model.events.holders.actor.creature.OnCreatureDeath;
import org.l2jmobius.gameserver.model.events.listeners.AbstractEventListener;
import org.l2jmobius.gameserver.model.events.listeners.ConsumerEventListener;
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.model.quest.Event;
import org.l2jmobius.gameserver.network.SystemMessageId;
import org.l2jmobius.gameserver.network.enums.ChatType;
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;
import org.l2jmobius.gameserver.network.serverpackets.StatusUpdate;
import org.l2jmobius.gameserver.network.serverpackets.SystemMessage;
import org.l2jmobius.gameserver.util.Broadcast;

/**
 * The Hunt : systeme discret de chasse a la prime.
 * Cible et chasseur(s) sont designes secretement parmi les joueurs en ligne.
 * Seuls les membres de la Guilde des Assassins peuvent etre designes chasseurs.
 * @author Harda
 */
public class TheHunt extends Event
{
	private static final Logger LOGGER = Logger.getLogger(TheHunt.class.getName());

	// Configuration
	private static final int MIN_LEVEL = 35;
	private static final int HUNT_DURATION = 120; // minutes
	private static final int MIN_PLAYERS_ONLINE = 3;
	private static final int MAX_HUNTERS = 2;

	// Recompenses
	private static final int BASE_BOUNTY = 3_000_000;
	private static final int PK_BONUS = 300_000;
	private static final int SURVIVAL_BONUS = 1_500_000;
	private static final int IMPERIAL_COIN_ID = 46666;
	private static final int IMPERIAL_COIN_REWARD = 10;

	// Cooldown anti-repeat
	private int _lastTargetObjId = 0;

	// Etat
	private Player _target = null;
	private final List<Player> _hunters = new CopyOnWriteArrayList<>();
	private ScheduledFuture<?> _delayTask = null;
	private ScheduledFuture<?> _huntTask = null;
	private ScheduledFuture<?> _timerMsgTask = null;
	private final List<ScheduledFuture<?>> _rumorTasks = new ArrayList<>();
	private long _huntStartTime = 0;
	private volatile boolean _eventActive = false;
	private int _currentBounty = 0;

	private static final String[] GENERAL_RUMORS =
	{
		"Des murmures circulent dans les tavernes d'Elmoreden...",
		"On dit qu'un chasseur rode en ville ce soir.",
		"Les marchands parlent d'une prime importante.",
		"Un riche mecene aurait engage des mercenaires...",
		"L'atmosphere semble tendue dans les rues.",
		"Des regards suspicieux s'echangent entre aventuriers.",
		"On raconte que quelqu'un ne passera pas la nuit...",
		"Les ombres semblent plus epaisses que d'habitude.",
	};

	public TheHunt()
	{
	}

	// =========================================================================
	// Demarrage de l'event
	// =========================================================================

	@Override
	public boolean eventStart(Player eventMaker)
	{
		scheduleRandomStart();
		return true;
	}

	@Override
	public boolean eventStop()
	{
		if (_delayTask != null)
		{
			_delayTask.cancel(false);
			_delayTask = null;
		}
		endHunt();
		return true;
	}

	@Override
	public boolean eventBypass(Player player, String bypass)
	{
		return false;
	}

	private void scheduleRandomStart()
	{
		if (_eventActive) return;

		if (_delayTask != null)
		{
			LOGGER.info("TheHunt: Une chasse est deja programmee, pas de nouveau declenchement.");
			return;
		}

		final long delayMs = Rnd.get(0, 4 * 60) * 60 * 1000L;
		LOGGER.info("TheHunt: Chasse programmee dans " + (delayMs / 60_000) + " minutes.");
		_delayTask = ThreadPool.schedule(this::startEvent, delayMs);
	}

	public synchronized void startEvent()
	{
		_delayTask = null;

		if (_eventActive)
		{
			return;
		}

		final List<Player> allEligible = getEligiblePlayers();
		if (allEligible.size() < MIN_PLAYERS_ONLINE)
		{
			LOGGER.info("TheHunt: Pas assez de joueurs eligibles (" + allEligible.size() + "), event annule.");
			return;
		}

		// Chasseurs : uniquement les membres de la guilde parmi les joueurs en ligne
		final List<Player> eligibleHunters = allEligible.stream()
			.filter(p -> AssassinGuildManagerDB.isPlayerAssassin(p.getObjectId()))
			.collect(Collectors.toList());

		if (eligibleHunters.isEmpty())
		{
			LOGGER.info("TheHunt: Aucun assassin inscrit en ligne, event annule.");
			return;
		}

		// Selectionner les chasseurs d'abord
		_hunters.clear();
		final int hunterCount = Math.min(MAX_HUNTERS, Math.max(1, eligibleHunters.size()));
		final List<Player> hunterPool = new ArrayList<>(eligibleHunters);
		for (int i = 0; (i < hunterCount) && !hunterPool.isEmpty(); i++)
		{
			final Player hunter = hunterPool.get(Rnd.get(hunterPool.size()));
			_hunters.add(hunter);
			hunterPool.remove(hunter);
		}

		// Cible : tout joueur eligible sauf les chasseurs deja choisis
		final List<Player> eligibleTargets = allEligible.stream()
			.filter(p -> !_hunters.contains(p))
			.filter(p -> p.getObjectId() != _lastTargetObjId)
			.collect(Collectors.toList());

		if (eligibleTargets.isEmpty())
		{
			_hunters.clear();
			LOGGER.info("TheHunt: Aucune cible eligible, event annule.");
			return;
		}

		_target = eligibleTargets.get(Rnd.get(eligibleTargets.size()));
		_lastTargetObjId = _target.getObjectId();

		_currentBounty = BASE_BOUNTY + (_target.getPkKills() * PK_BONUS);
		_huntStartTime = System.currentTimeMillis();
		_eventActive = true;

		// Enregistrer les listeners de mort
		addDeathListener(_target);
		for (Player hunter : _hunters)
		{
			addDeathListener(hunter);
		}

		notifyTargetSecretly();
		notifyHuntersSecretly();
		startRumorSystem();
		startTimerMessages();

		_huntTask = ThreadPool.schedule(this::endHuntByTimeout, HUNT_DURATION * 60 * 1000L);

		LOGGER.info("TheHunt: Demarre - Cible: " + _target.getName() + ", Chasseurs: " + _hunters.size());
	}

	// =========================================================================
	// Joueurs eligibles
	// =========================================================================

	private List<Player> getEligiblePlayers()
	{
		return World.getInstance().getPlayers().stream()
			.filter(p -> p != null)
			.filter(Player::isOnline)
			.filter(p -> !p.isGM())
			.filter(p -> p.getLevel() >= MIN_LEVEL)
			.filter(p -> !p.isInOlympiadMode())
			.filter(p -> !p.isJailed())
			.filter(p -> !p.isInDuel())
			.collect(Collectors.toList());
	}

	// =========================================================================
	// Listeners de mort
	// =========================================================================

	private void addDeathListener(Player player)
	{
		player.addListener(new ConsumerEventListener(player, EventType.ON_CREATURE_DEATH, (OnCreatureDeath event) -> onCreatureDeath(event), this));
	}

	private void removeDeathListener(Player player)
	{
		if (player == null) return;
		for (AbstractEventListener listener : player.getListeners(EventType.ON_CREATURE_DEATH))
		{
			if (listener.getOwner() == this)
			{
				listener.unregisterMe();
			}
		}
	}

	private void removeAllListeners()
	{
		removeDeathListener(_target);
		for (Player hunter : _hunters)
		{
			removeDeathListener(hunter);
		}
	}

	// =========================================================================
	// Detection des morts
	// =========================================================================

	public void onCreatureDeath(OnCreatureDeath event)
	{
		if (!_eventActive || (_target == null))
		{
			return;
		}

		if (!event.getTarget().isPlayer())
		{
			return;
		}

		final Player victim = event.getTarget().asPlayer();
		final Player killer = (event.getAttacker() != null && event.getAttacker().isPlayer()) ? event.getAttacker().asPlayer() : null;

		if (victim.equals(_target))
		{
			if ((killer != null) && _hunters.contains(killer))
			{
				onHuntSuccess(killer);
			}
			else if ((killer != null) && !killer.equals(_target))
			{
				onHuntInterference(killer);
			}
			else
			{
				onHuntFailed("La cible a peri par d'autres circonstances...");
			}
			endHunt();
		}
		else if (_hunters.contains(victim))
		{
			onHunterKilled(victim, killer);
		}
	}

	// =========================================================================
	// Notifications secretes
	// =========================================================================

	private void notifyTargetSecretly()
	{
		if (_target == null) return;

		sendSecretMessage(_target, "");
		sendSecretMessage(_target, "[Message Confidentiel]");
		sendSecretMessage(_target, "Une prime a ete posee sur votre tete.");
		sendSecretMessage(_target, "Vous etes recherche(e).");
		sendSecretMessage(_target, "");
		sendSecretMessage(_target, "Quelqu'un vous traque dans l'ombre...");
		sendSecretMessage(_target, "Vous avez " + HUNT_DURATION + " minutes pour survivre.");
		sendSecretMessage(_target, "Mefiez-vous de tous. Ne faites confiance a personne.");
		sendSecretMessage(_target, "");
		sendSecretMessage(_target, "Prime sur votre tete: " + _currentBounty + " adena");
		sendSecretMessage(_target, "Bonus de survie: " + SURVIVAL_BONUS + " adena + " + IMPERIAL_COIN_REWARD + " pieces imperiales");
	}

	private void notifyHuntersSecretly()
	{
		for (Player hunter : _hunters)
		{
			if (hunter == null) continue;

			sendSecretMessage(hunter, "");
			sendSecretMessage(hunter, "[Contrat Confidentiel]");
			sendSecretMessage(hunter, "Un riche mecene vous offre une mission.");
			sendSecretMessage(hunter, "");
			sendSecretMessage(hunter, "Cible: " + _target.getName());
			sendSecretMessage(hunter, "Mission: Neutraliser la cible dans les " + HUNT_DURATION + " minutes");
			sendSecretMessage(hunter, "Recompense: " + _currentBounty + " adena + " + IMPERIAL_COIN_REWARD + " pieces imperiales");
			sendSecretMessage(hunter, "");
			sendSecretMessage(hunter, "ATTENTION: Gardez cette mission SECRETE.");
			sendSecretMessage(hunter, "La discretion est votre meilleure arme...");
		}
	}

	private void sendSecretMessage(Player player, String text)
	{
		if ((player == null) || !player.isOnline()) return;
		player.sendPacket(new CreatureSay(player, ChatType.WHISPER, "Guilde de la Main", text));
	}

	// =========================================================================
	// Rumeurs et messages de timer
	// =========================================================================

	private void startRumorSystem()
	{
		for (ScheduledFuture<?> task : _rumorTasks)
		{
			if (task != null) task.cancel(false);
		}
		_rumorTasks.clear();

		_rumorTasks.add(ThreadPool.schedule(() ->
		{
			if (_eventActive)
			{
				Broadcast.toAllOnlinePlayers(new CreatureSay(null, ChatType.BATTLEFIELD, "[Rumeur]", GENERAL_RUMORS[Rnd.get(GENERAL_RUMORS.length)]));
			}
		}, Rnd.get(5, 15) * 1000L));

		_rumorTasks.add(ThreadPool.schedule(() ->
		{
			if (_eventActive)
			{
				Broadcast.toAllOnlinePlayers(new CreatureSay(null, ChatType.BATTLEFIELD, "[Rumeur]", GENERAL_RUMORS[Rnd.get(GENERAL_RUMORS.length)]));
			}
		}, Rnd.get(50, 70) * 60 * 1000L));

		_rumorTasks.add(ThreadPool.schedule(() ->
		{
			if (_eventActive)
			{
				Broadcast.toAllOnlinePlayers(new CreatureSay(null, ChatType.BATTLEFIELD, "[Rumeur]", "L'air devient electrique... Quelque chose va se passer."));
			}
		}, (HUNT_DURATION - 15) * 60 * 1000L));
	}

	private void startTimerMessages()
	{
		if (_timerMsgTask != null)
		{
			_timerMsgTask.cancel(false);
		}

		_timerMsgTask = ThreadPool.scheduleAtFixedRate(() ->
		{
			if (!_eventActive) return;

			final long elapsed = System.currentTimeMillis() - _huntStartTime;
			final long remainMs = (HUNT_DURATION * 60 * 1000L) - elapsed;
			final long remainMin = remainMs / 60_000;

			if (remainMin == 60 || remainMin == 30 || remainMin == 15 || remainMin == 5 || remainMin == 1)
			{
				if (_target != null && _target.isOnline())
				{
					sendSecretMessage(_target, "[Chasse] Temps restant : " + remainMin + " min. Tenez bon.");
				}
				for (Player hunter : _hunters)
				{
					if (hunter != null && hunter.isOnline())
					{
						sendSecretMessage(hunter, "[Contrat] Temps restant : " + remainMin + " min. Hatez-vous.");
					}
				}
			}
		}, 60_000, 60_000);
	}

	// =========================================================================
	// Resultats de la chasse
	// =========================================================================

	private void onHuntSuccess(Player hunter)
	{
		giveReward(hunter, _currentBounty);

		sendSecretMessage(hunter, "[MISSION ACCOMPLIE]");
		sendSecretMessage(hunter, "Bravo ! Vous avez touche votre cible.");
		sendSecretMessage(hunter, "Recompense versee: " + _currentBounty + " adena + " + IMPERIAL_COIN_REWARD + " pieces imperiales");

		sendSecretMessage(_target, "[TRAQUE ET ELIMINE]");
		sendSecretMessage(_target, "Vous avez ete neutralise par " + hunter.getName());
		sendSecretMessage(_target, "La chasse est terminee... pour cette fois.");

		// Stats
		AssassinGuildManagerDB.recordHuntKill(hunter.getObjectId());

		ThreadPool.schedule(() ->
		{
			Broadcast.toAllOnlinePlayers(new CreatureSay(null, ChatType.BATTLEFIELD, "[Rumeur]", "On dit qu'une affaire a ete reglee discretement ce soir..."));
		}, Rnd.get(30, 90) * 1000L);
	}

	private void onHuntInterference(Player interferer)
	{
		sendSecretMessage(_target, "[MORT INATTENDUE]");
		sendSecretMessage(_target, "Vous avez ete tue, mais pas par votre chasseur...");

		for (Player hunter : _hunters)
		{
			if (hunter != null)
			{
				sendSecretMessage(hunter, "[MISSION ECHOUEE]");
				sendSecretMessage(hunter, interferer.getName() + " a tue votre cible !");
				sendSecretMessage(hunter, "Quelqu'un d'autre s'est occupe du travail...");
			}
		}

		ThreadPool.schedule(() ->
		{
			Broadcast.toAllOnlinePlayers(new CreatureSay(null, ChatType.BATTLEFIELD, "[Rumeur]", "Certains plans ont ete contraries ce soir..."));
		}, Rnd.get(30, 90) * 1000L);
	}

	private void onHunterKilled(Player hunter, Player killer)
	{
		if ((killer != null) && killer.equals(_target))
		{
			final int bonus = _currentBounty / 2;
			_currentBounty += bonus;

			sendSecretMessage(_target, "[CONTRE-ATTAQUE REUSSIE]");
			sendSecretMessage(_target, "Vous avez elimine l'un de vos poursuivants !");
			sendSecretMessage(_target, "La prime augmente: +" + bonus + " adena");

			for (Player remainingHunter : _hunters)
			{
				if ((remainingHunter != null) && !remainingHunter.equals(hunter))
				{
					sendSecretMessage(remainingHunter, "[CHASSEUR ABATTU]");
					sendSecretMessage(remainingHunter, hunter.getName() + " a ete tue par la cible !");
					sendSecretMessage(remainingHunter, "La recompense augmente: " + _currentBounty + " adena");
				}
			}
		}

		removeDeathListener(hunter);
		_hunters.remove(hunter);

		if (_hunters.isEmpty())
		{
			onHuntTimeout();
			endHunt();
		}
	}

	private void onHuntTimeout()
	{
		if ((_target != null) && _target.isOnline())
		{
			giveReward(_target, SURVIVAL_BONUS);

			sendSecretMessage(_target, "[SURVIE REUSSIE]");
			sendSecretMessage(_target, "Felicitations ! Vous avez survecu a la chasse.");
			sendSecretMessage(_target, "Bonus de survie: " + SURVIVAL_BONUS + " adena + " + IMPERIAL_COIN_REWARD + " pieces imperiales");

			AssassinGuildManagerDB.recordHuntSurvival(_target.getObjectId());
		}

		for (Player hunter : _hunters)
		{
			if (hunter != null)
			{
				sendSecretMessage(hunter, "[MISSION ECHOUEE]");
				sendSecretMessage(hunter, "Temps ecoule ! La cible vous a echappe.");
				sendSecretMessage(hunter, "Votre employeur n'est pas content...");
			}
		}

		ThreadPool.schedule(() ->
		{
			Broadcast.toAllOnlinePlayers(new CreatureSay(null, ChatType.BATTLEFIELD, "[Rumeur]", "Certains ont survecu a cette nuit dangereuse..."));
		}, Rnd.get(30, 60) * 1000L);
	}

	private void onHuntFailed(String reason)
	{
		for (Player hunter : _hunters)
		{
			if (hunter != null)
			{
				sendSecretMessage(hunter, "[MISSION ANNULEE]");
				sendSecretMessage(hunter, reason);
			}
		}
	}

	// =========================================================================
	// Recompenses
	// =========================================================================

	private void giveReward(Player player, int adenaAmount)
	{
		player.getInventory().addAdena(ItemProcessType.REWARD, adenaAmount, player, false);

		final SystemMessage smAdena = new SystemMessage(SystemMessageId.YOU_HAVE_EARNED_S1_ADENA);
		smAdena.addLong(adenaAmount);
		player.sendPacket(smAdena);

		final org.l2jmobius.gameserver.model.item.instance.Item coins = player.getInventory().addItem(ItemProcessType.REWARD, IMPERIAL_COIN_ID, IMPERIAL_COIN_REWARD, player, null);
		if (coins != null)
		{
			final SystemMessage smCoins = new SystemMessage(SystemMessageId.YOU_HAVE_EARNED_S2_S1_S);
			smCoins.addItemName(coins);
			smCoins.addLong(IMPERIAL_COIN_REWARD);
			player.sendPacket(smCoins);
		}

		final StatusUpdate su = new StatusUpdate(player);
		su.addAttribute(StatusUpdate.CUR_LOAD, player.getCurrentLoad());
		player.sendPacket(su);
	}

	// =========================================================================
	// Fin de l'event
	// =========================================================================

	private void endHuntByTimeout()
	{
		onHuntTimeout();
		endHunt();
	}

	public synchronized void endHunt()
	{
		if (!_eventActive) return;

		if (_huntTask != null)
		{
			_huntTask.cancel(false);
			_huntTask = null;
		}

		if (_timerMsgTask != null)
		{
			_timerMsgTask.cancel(false);
			_timerMsgTask = null;
		}

		for (ScheduledFuture<?> task : _rumorTasks)
		{
			if (task != null) task.cancel(false);
		}
		_rumorTasks.clear();

		removeAllListeners();

		_target = null;
		_hunters.clear();
		_eventActive = false;
		_huntStartTime = 0;
		_currentBounty = 0;

		LOGGER.info("TheHunt: Termine.");
	}

	// =========================================================================
	// Utilitaires
	// =========================================================================

	public boolean isEventActive() { return _eventActive; }
	public Player getCurrentTarget() { return _target; }
	public List<Player> getCurrentHunters() { return new ArrayList<>(_hunters); }
	public int getCurrentBounty() { return _currentBounty; }

	public int getTimeRemaining()
	{
		if (!_eventActive) return 0;
		final long elapsed = System.currentTimeMillis() - _huntStartTime;
		return (int) Math.max(0, ((HUNT_DURATION * 60 * 1000L) - elapsed) / 1000);
	}
}
