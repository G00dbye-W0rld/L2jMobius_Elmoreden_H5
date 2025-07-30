package fr.l2cqfd.election;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledFuture;
import java.util.logging.Logger;

import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.commons.util.Rnd;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.events.holders.actor.player.OnPlayerLogin;
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;
import org.l2jmobius.gameserver.util.Broadcast;

/**
 * Gestionnaire du système d'élection du bourgmestre de Gludin
 */
public class ElectionManager
{
	private static final Logger LOGGER = Logger.getLogger(ElectionManager.class.getName());
	private static final boolean DEBUG = true;
	
	// Instance unique (Singleton)
	private static ElectionManager _instance;
	
	// Constants
	public static final int NPC_ELECTION_OFFICER = 90014; // ID du PNJ
	public static final int CANDIDATE_FEE = 150000; // Coût en Adena pour s'inscrire
	// Récompenses pour le maire
	static final int MAYOR_ADENA_REWARD = 5000000; // 5 millions d'Adena
	static final int MAYOR_SPECIAL_ITEM_ID = 17006; // Item spécial
	static final int MAYOR_NAME_COLOR = 0x3B2077; // Format Decimal
	
	// Ajouter ces constantes dans la classe ElectionManager
	private static final long ANNOUNCEMENT_INTERVAL = 2 * 60 * 60 * 1000L; // 4 heures en millisecondes
	private ScheduledFuture<?> _announcementTask = null;
	
	// Périodes d'élection (en millisecondes)
	private static final long REGISTRATION_PERIOD = 4 * 24 * 60 * 60 * 1000L; // 2 jours pour s'inscrire
	private static final long VOTING_PERIOD = 4 * 24 * 60 * 60 * 1000L; // 2 jours pour voter
	private static final long MAYOR_PERIOD = 10 * 24 * 60 * 60 * 1000L; // 10 jours de mandat
	// private static final long REGISTRATION_PERIOD = 30 * 60 * 1000L; // 30 minutes pour s'inscrire- Pour test du Script
	// private static final long VOTING_PERIOD = 30 * 60 * 1000L; // 30 minutes pour voter - Pour test du Script
	// private static final long MAYOR_PERIOD = 30 * 60 * 1000L; // 30 minutes de mandat - Pour test du Script
	
	// États du système d'élection
	public enum ElectionState
	{
		REGISTRATION, // Période d'inscription des candidats
		VOTING, // Période de vote
		MAYOR_ACTIVE // Période de mandat du bourgmestre
	}
	
	// État actuel de l'élection
	private ElectionState _currentState = ElectionState.REGISTRATION;
	
	// Date de la prochaine transition
	private long _nextStateChangeTime = 0;
	
	// ID du bourgmestre actuel (0 si aucun)
	private int _currentMayorId = 0;
	private String _currentMayorName = "";
	
	// Map des candidats et leurs votes (utilisé pendant la période de vote)
	private final Map<Integer, CandidateInfo> _candidates = new HashMap<>();
	
	// Timer pour le changement de période
	private ScheduledFuture<?> _electionTimer = null;
	
	// Classe pour stocker les informations des candidats
	public static class CandidateInfo
	{
		private final int _candidateId;
		private final String _candidateName;
		private int _votes;
		
		public CandidateInfo(int id, String name)
		{
			this._candidateId = id;
			this._candidateName = name;
			this._votes = 0;
		}
		
		public CandidateInfo(int id, String name, int votes)
		{
			this._candidateId = id;
			this._candidateName = name;
			this._votes = votes;
		}
		
		public int getCandidateId()
		{
			return _candidateId;
		}
		
		public String getCandidateName()
		{
			return _candidateName;
		}
		
		public int getVotes()
		{
			return _votes;
		}
		
		public void incrementVotes()
		{
			_votes++;
		}
	}
	
	// Constructeur privé (Singleton)
	private ElectionManager()
	{
		// Initialisation de la base de données
		ElectionStorage.getInstance().initDatabase();
		
		// Chargement de l'état actuel des élections
		loadElectionState();
		
		// Démarrage du timer pour la prochaine transition
		scheduleNextStateChange();
		initPeriodicAnnouncements();
		
		LOGGER.info("ElectionManager: Initialized. Current state: " + _currentState);
	}
	
	// Méthode pour obtenir l'instance unique
	public static ElectionManager getInstance()
	{
		if (_instance == null)
		{
			_instance = new ElectionManager();
		}
		return _instance;
	}
	
	/**
	 * Initialise le système d'annonces périodiques sur l'état des élections
	 */
	private void initPeriodicAnnouncements()
	{
		// Annuler la tâche précédente si elle existe
		if (_announcementTask != null)
		{
			_announcementTask.cancel(false);
		}
		
		// Programmer une nouvelle tâche d'annonce périodique
		_announcementTask = ThreadPool.scheduleAtFixedRate(this::announceElectionStatus, ANNOUNCEMENT_INTERVAL, ANNOUNCEMENT_INTERVAL);
		
		LOGGER.info("ElectionManager: Periodic announcements initialized (every " + (ANNOUNCEMENT_INTERVAL / (60 * 60 * 1000)) + " hours).");
	}
	
	/**
	 * Diffuse une annonce sur l'état actuel des élections à tous les joueurs
	 */
	private void announceElectionStatus()
	{
		long remainingTime = _nextStateChangeTime - System.currentTimeMillis();
		String timeRemaining = formatTimeRemaining(remainingTime);
		String message = "";
		
		switch (_currentState)
		{
			case REGISTRATION:
				// Obtenir le nombre de candidats
				Map<Integer, CandidateInfo> registeredCandidates = ElectionStorage.getInstance().loadCandidates();
				int candidatesCount = (registeredCandidates != null) ? registeredCandidates.size() : 0;
				
				message = "Les inscriptions pour l'election du bourgmestre de Gludin sont ouvertes ! " + "Il y a actuellement " + candidatesCount + " candidat(s). " + "Temps restant: " + timeRemaining + ".";
				break;
			
			case VOTING:
				// Obtenir le candidat en tête
				CandidateInfo leadingCandidate = ElectionStorage.getInstance().getMayorCandidate();
				String leaderInfo = "";
				
				if (leadingCandidate != null)
				{
					leaderInfo = "Actuellement en tete: " + leadingCandidate.getCandidateName() + " avec " + leadingCandidate.getVotes() + " votes. ";
				}
				
				message = "Les elections du bourgmestre de Gludin sont en cours ! " + leaderInfo + "Temps restant pour voter: " + timeRemaining + ".";
				break;
			
			case MAYOR_ACTIVE:
				if (_currentMayorId > 0)
				{
					message = _currentMayorName + " est l'actuel bourgmestre de Gludin. " + "Prochain cycle electoral dans: " + timeRemaining + ".";
				}
				else
				{
					message = "Gludin n'a pas de bourgmestre actuellement. " + "Prochain cycle electoral dans: " + timeRemaining + ".";
				}
				break;
		}
		
		// Diffuser le message à tous les joueurs en ligne
		Broadcast.toAllOnlinePlayers(message);
	}
	
	/**
	 * Charge l'état actuel du système d'élection depuis la base de données
	 */
	private void loadElectionState()
	{
		ElectionStorage.ElectionStateData stateData = ElectionStorage.getInstance().loadElectionState();
		if (stateData != null)
		{
			_currentState = stateData.state;
			_nextStateChangeTime = stateData.nextChangeTime;
			_currentMayorId = stateData.mayorId;
			_currentMayorName = stateData.mayorName;
			
			// Si on est en période de vote, charger les candidats
			if (_currentState == ElectionState.VOTING)
			{
				loadCandidates();
			}
		}
	}
	
	/**
	 * Charge les candidats actuels depuis la base de données
	 */
	private void loadCandidates()
	{
		// Vider la map existante avant de charger
		_candidates.clear();
		
		Map<Integer, CandidateInfo> candidates = ElectionStorage.getInstance().loadCandidates();
		if ((candidates != null) && !candidates.isEmpty())
		{
			_candidates.putAll(candidates);
			LOGGER.info("ElectionManager: " + candidates.size() + " candidats chargés.");
		}
		else
		{
			LOGGER.warning("ElectionManager: Aucun candidat n'a pu être chargé depuis la base de données.");
			
			// Si nous sommes en période de vote sans candidats, forcer le passage à la période suivante
			if (_currentState == ElectionState.VOTING)
			{
				LOGGER.warning("ElectionManager: Période de vote sans candidats, passage à la période suivante.");
				_nextStateChangeTime = System.currentTimeMillis();
				scheduleNextStateChange();
			}
		}
	}
	
	/**
	 * Programme la prochaine transition d'état
	 */
	private void scheduleNextStateChange()
	{
		// Annuler le timer précédent s'il existe
		if (_electionTimer != null)
		{
			_electionTimer.cancel(false);
		}
		
		// Vérifier si la date de transition est déjà passée
		long currentTime = System.currentTimeMillis();
		if (_nextStateChangeTime <= currentTime)
		{
			// Si la date est déjà passée, effectuer le changement d'état immédiatement
			LOGGER.warning("ElectionManager: La date de transition prévue est déjà passée, changement d'état immédiat.");
			changeState();
			return;
		}
		
		// Calculer le délai jusqu'à la prochaine transition
		long delay = _nextStateChangeTime - currentTime;
		
		// Programmer la prochaine transition
		_electionTimer = ThreadPool.schedule(this::changeState, delay);
		
		LOGGER.info("ElectionManager: Next state change scheduled in " + (delay / 1000 / 60) + " minutes.");
	}
	
	/**
	 * Change l'état du système d'élection
	 */
	private void changeState()
	{
		LOGGER.info("ElectionManager: Changing state from " + _currentState);
		
		switch (_currentState)
		{
			case REGISTRATION:
				// Passer à la période de vote
				_currentState = ElectionState.VOTING;
				_nextStateChangeTime = System.currentTimeMillis() + VOTING_PERIOD;
				
				// Charger les candidats pour la période de vote
				loadCandidates();
				
				// Annoncer le début des votes
				
				break;
			
			case VOTING:
				// Passer à la période de mandat
				_currentState = ElectionState.MAYOR_ACTIVE;
				_nextStateChangeTime = System.currentTimeMillis() + MAYOR_PERIOD;
				
				// Déterminer le vainqueur
				determineMayor();
				
				// Annoncer le nouveau bourgmestre
				if (_currentMayorId > 0)
				{
					Broadcast.toAllOnlinePlayers(_currentMayorName + " a ete elu(e) comme nouveau bourgmestre de Gludin !");
				}
				else
				{
					Broadcast.toAllOnlinePlayers("Aucun candidat n'a ete elu comme bourgmestre de Gludin.");
				}
				
				// Vider la table des candidats et des votes pour la prochaine élection
				ElectionStorage.getInstance().clearElectionData();
				break;
			
			case MAYOR_ACTIVE:
				removeMayorPrivileges();
				
				// Passer à la période d'inscription
				_currentState = ElectionState.REGISTRATION;
				_nextStateChangeTime = System.currentTimeMillis() + REGISTRATION_PERIOD;
				
				break;
		}
		
		// Mettre à jour l'état dans la base de données
		ElectionStorage.getInstance().updateElectionState(_currentState, _nextStateChangeTime, _currentMayorId, _currentMayorName);
		
		// Programmer la prochaine transition
		scheduleNextStateChange();
		
		LOGGER.info("ElectionManager: State changed to " + _currentState);
		initPeriodicAnnouncements();
	}
	
	// Pour les messages à la connexion d'un joueur
	public void onPlayerLogin(OnPlayerLogin event)
	{
		Player player = event.getPlayer();
		
		// Vérifier si le joueur est le maire élu hors ligne
		if ((player.getObjectId() == _currentMayorId) && (_currentState == ElectionState.MAYOR_ACTIVE))
		{
			// Vérifier si le joueur a déjà reçu ses récompenses
			if (!ElectionStorage.getInstance().hasReceivedMayorRewards(player.getObjectId()))
			{
				// Appliquer les récompenses du maire
				applyPendingMayorRewards(player);
			}
		}
		
		// Envoyer le message de statut des élections
		sendElectionStatusMessage(player);
	}
	
	private void applyPendingMayorRewards(Player player)
	{
		// Vérifier l'espace d'inventaire
		if (player.getInventory().getSize() >= (player.getInventoryLimit() - 2))
		{
			player.sendMessage("Vous ne pouvez pas recevoir vos recompenses de Bourgmestre. Votre inventaire est plein.");
			return;
		}
		
		// Récupérer les récompenses en attente
		Map<String, Object> pendingRewards = ElectionStorage.getInstance().getPendingMayorRewards(player.getObjectId());
		if (pendingRewards != null)
		{
			// Ajouter l'Adena
			long adenaReward = (Long) pendingRewards.get("adena");
			if (adenaReward > 0)
			{
				player.addAdena(ItemProcessType.REWARD, (int) adenaReward, null, true);
			}
			
			// Ajouter l'item spécial
			int itemId = (Integer) pendingRewards.get("itemId");
			if (itemId > 0)
			{
				player.addItem(ItemProcessType.REWARD, itemId, 1, null, true);
			}
			
			// Appliquer la couleur du nom
			int nameColor = (Integer) pendingRewards.get("nameColor");
			if (nameColor > 0)
			{
				player.getAppearance().setNameColor(nameColor);
				player.broadcastUserInfo();
			}
			
			// Marquer les récompenses comme reçues
			ElectionStorage.getInstance().markMayorRewardsReceived(player.getObjectId());
			
			player.sendMessage("Felicitations! Vous avez reçu vos recompenses de Bourgmestre de Gludin.");
		}
	}
	
	// Méthode pour envoyer un message individuel selon l'état actuel
	public void sendElectionStatusMessage(Player player)
	{
		switch (_currentState)
		{
			case REGISTRATION:
				long remainingRegTime = getNextStateChangeTime() - System.currentTimeMillis();
				int regMinutes = (int) Math.ceil(remainingRegTime / 60000.0);
				player.sendMessage("Les inscriptions pour l'election du bourgmestre de Gludin sont ouvertes ! " + "Il reste " + regMinutes + " minute" + (regMinutes > 1 ? "s" : "") + ".");
				break;
			case VOTING:
				long remainingVoteTime = getNextStateChangeTime() - System.currentTimeMillis();
				int voteMinutes = (int) Math.ceil(remainingVoteTime / 60000.0);
				player.sendMessage("Les elections du bourgmestre de Gludin sont ouvertes ! " + "Il reste " + voteMinutes + " minute" + (voteMinutes > 1 ? "s" : "") + " pour voter.");
				break;
			case MAYOR_ACTIVE:
				if (_currentMayorId > 0)
				{
					player.sendMessage(_currentMayorName + " est l'actuel bourgmestre de Gludin.");
				}
				break;
		}
	}
	
	/**
	 * Détermine le candidat ayant le plus de votes pour devenir bourgmestre
	 */
	
	private void determineMayor()
	{
		loadCandidates();
		
		CandidateInfo mayorCandidate = ElectionStorage.getInstance().getMayorCandidate();
		
		if ((mayorCandidate != null) && (mayorCandidate.getVotes() > 0))
		{
			// Vérifier s'il y a égalité au niveau des votes les plus élevés
			int maxVotes = mayorCandidate.getVotes();
			List<CandidateInfo> tiedCandidates = new ArrayList<>();
			
			// Obtenir tous les candidats ayant le même nombre maximum de votes
			for (CandidateInfo candidate : _candidates.values())
			{
				if (candidate.getVotes() == maxVotes)
				{
					tiedCandidates.add(candidate);
				}
			}
			
			// S'il y a égalité (plus d'un candidat avec le max de votes)
			if (tiedCandidates.size() > 1)
			{
				// Choisir un candidat aléatoirement parmi ceux à égalité
				int randomIndex = Rnd.get(tiedCandidates.size());
				CandidateInfo selectedCandidate = tiedCandidates.get(randomIndex);
				
				_currentMayorId = selectedCandidate.getCandidateId();
				_currentMayorName = selectedCandidate.getCandidateName();
				
				// Enregistrer qu'il y a eu égalité (optionnel, pour historique)
				LOGGER.info("ElectionManager: egalite entre " + tiedCandidates.size() + " candidats avec " + maxVotes + " votes. " + _currentMayorName + " a ete choisi aléatoirement comme bourgmestre.");
			}
			else
			{
				// Pas d'égalité, procéder normalement
				_currentMayorId = mayorCandidate.getCandidateId();
				_currentMayorName = mayorCandidate.getCandidateName();
			}
			
			// Attribuer les récompenses au maire élu
			if (_currentMayorId > 0)
			{
				grantMayorRewards(_currentMayorId);
			}
		}
		else
		{
			// MODIFICATION: Aucun candidat ou aucun vote, vérifier si un bourgmestre est déjà en poste
			if (_currentMayorId > 0)
			{
				
				LOGGER.info("ElectionManager: Aucun candidat ou vote, le bourgmestre actuel " + _currentMayorName + " reste en fonction pour une période supplémentaire.");
				
				// Optionnel: Accorder de nouvelles récompenses pour la période supplémentaire
				// Si vous souhaitez accorder de nouvelles récompenses, décommentez la ligne suivante
				grantMayorRewards(_currentMayorId);
				
				// Annoncer la continuation du mandat
				Broadcast.toAllOnlinePlayers("En l'absence de candidats, " + _currentMayorName + " reste bourgmestre de Gludin pour 5 jours supplementaire !");
			}
			else
			{
				// Aucun bourgmestre en poste et aucun candidat, période sans bourgmestre
				_currentMayorId = 0;
				_currentMayorName = "";
				LOGGER.info("ElectionManager: Aucun candidat ou vote, et aucun bourgmestre en poste. " + "La ville reste sans bourgmestre.");
			}
		}
	}
	
	/**
	 * Attribue les récompenses au maire élu
	 */
	private void grantMayorRewards(int mayorId)
	{
		// Récupérer le joueur (qu'il soit en ligne ou non)
		Player mayor = World.getInstance().getPlayer(mayorId);
		
		if (mayor != null)
		{
			// Le joueur est en ligne
			// Vérifier l'espace d'inventaire
			if (mayor.getInventory().getSize() >= (mayor.getInventoryLimit() - 2))
			{
				LOGGER.warning("ElectionManager: Le maire élu " + mayor.getName() + " n'a pas assez d'espace dans son inventaire pour recevoir ses récompenses.");
				// Stocker les récompenses pour une attribution ultérieure
				ElectionStorage.getInstance().storeOfflineMayorRewards(mayorId, MAYOR_ADENA_REWARD, MAYOR_SPECIAL_ITEM_ID, MAYOR_NAME_COLOR);
				mayor.sendMessage("Vous avez ete elu Bourgmestre de Gludin mais votre inventaire est plein. Libérez de l'espace et reconnectez-vous pour recevoir vos récompenses.");
				return;
			}
			
			mayor.addAdena(ItemProcessType.REWARD, MAYOR_ADENA_REWARD, null, true);
			mayor.addItem(ItemProcessType.REWARD, MAYOR_SPECIAL_ITEM_ID, 1, null, true);
			
			// Changer la couleur du nom au lieu du titre
			mayor.getAppearance().setNameColor(MAYOR_NAME_COLOR);
			mayor.broadcastUserInfo();
			
			mayor.sendMessage("Felicitations! Vous avez ete elu Bourgmestre de Gludin.");
			
			// Marquer les récompenses comme reçues
			ElectionStorage.getInstance().markMayorRewardsReceived(mayorId);
		}
		else
		{
			// Le joueur est hors ligne, utiliser la base de données
			ElectionStorage.getInstance().storeOfflineMayorRewards(mayorId, MAYOR_ADENA_REWARD, MAYOR_SPECIAL_ITEM_ID, MAYOR_NAME_COLOR);
		}
		
		// Enregistrer l'ID de l'item spécial pour pouvoir le supprimer plus tard
		ElectionStorage.getInstance().storeMayorSpecialItem(mayorId, MAYOR_SPECIAL_ITEM_ID);
	}
	
	/**
	 * Retire les privilèges du maire en fin de mandat
	 */
	private void removeMayorPrivileges()
	{
		if (_currentMayorId > 0)
		{
			Player exMayor = World.getInstance().getPlayer(_currentMayorId);
			
			if (exMayor != null)
			{
				// Le joueur est en ligne
				// Supprimer l'item spécial
				exMayor.destroyItemByItemId(ItemProcessType.DESTROY, MAYOR_SPECIAL_ITEM_ID, 1, exMayor, true);
				
				// Réinitialiser la couleur du nom au lieu du titre
				exMayor.getAppearance().setNameColor(0xFFFFFF); // Couleur par défaut (blanc)
				exMayor.broadcastUserInfo();
				
				exMayor.sendMessage("Votre mandat de Bourgmestre de Gludin est termine.");
			}
			else
			{
				// Le joueur est hors ligne
				ElectionStorage.getInstance().removeOfflineMayorPrivileges(_currentMayorId, MAYOR_SPECIAL_ITEM_ID);
			}
		}
	}
	
	/**
	 * Remplace toutes les variables communes dans un objet NpcHtmlMessage
	 */
	private void replaceCommonVariables(NpcHtmlMessage html, Npc npc)
	{
		html.replace("%objectId%", String.valueOf(npc.getObjectId()));
		html.replace("%npcname%", npc.getName());
		html.replace("%remainingTime%", formatTimeRemaining(_nextStateChangeTime - System.currentTimeMillis()));
		html.replace("%fee%", String.valueOf(CANDIDATE_FEE));
		
		// État actuel
		String state = "";
		switch (_currentState)
		{
			case REGISTRATION:
				state = "Periode d'inscription des candidats";
				break;
			case VOTING:
				state = "Periode de vote";
				break;
			case MAYOR_ACTIVE:
				state = "Periode de mandat du bourgmestre";
				break;
		}
		html.replace("%state%", state);
		
		// Bourgmestre actuel
		if (_currentMayorId > 0)
		{
			html.replace("%mayor%", _currentMayorName);
		}
		else
		{
			html.replace("%mayor%", "Aucun");
		}
	}
	
	/**
	 * Charge un fichier HTML depuis le dossier html/ElectionManager/
	 * @param htmlName Nom du fichier HTML (sans extension)
	 * @return Le contenu du fichier HTML
	 */
	public String getHtml(String htmlName, Npc npc, Player player)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		String filePath = "data/html/ElectionManager/" + htmlName + ".htm";
		
		if (DEBUG)
		{
			LOGGER.info("ElectionManager: Attempting to load HTML file: " + filePath);
		}
		
		boolean fileExists = html.setFile(player, filePath);
		
		if (DEBUG)
		{
			if (fileExists)
			{
				LOGGER.info("ElectionManager: HTML file successfully loaded: " + filePath);
			}
			else
			{
				LOGGER.warning("ElectionManager: HTML file NOT found: " + filePath);
			}
		}
		
		// Remplacer les variables communes
		replaceCommonVariables(html, npc);
		
		return html.getHtml();
	}
	
	/**
	 * Affiche la liste des candidats aux élections
	 */
	public String showCandidates(Player player, Npc npc)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		
		if (_currentState == ElectionState.REGISTRATION)
		{
			html.setFile(player, "data/html/ElectionManager/election_registration_period.htm");
			
			// Ajouter la liste des candidats
			Map<Integer, CandidateInfo> registeredCandidates = ElectionStorage.getInstance().loadCandidates();
			StringBuilder candidatesList = new StringBuilder();
			
			if ((registeredCandidates != null) && !registeredCandidates.isEmpty())
			{
				candidatesList.append("<table width=270 border=0>");
				candidatesList.append("<tr><td>Candidat</td></tr>");
				
				for (CandidateInfo candidate : registeredCandidates.values())
				{
					candidatesList.append("<tr><td>").append(candidate.getCandidateName()).append("</td></tr>");
				}
				
				candidatesList.append("</table>");
			}
			else
			{
				candidatesList.append("Aucun candidat inscrit pour le moment.");
			}
			
			html.replace("%candidates%", candidatesList.toString());
			
		}
		else if (_currentState == ElectionState.VOTING)
		{
			html.setFile(player, "data/html/ElectionManager/election_voting_period.htm");
			
			// Vérifier si le joueur a déjà voté
			boolean hasVoted = ElectionStorage.getInstance().hasPlayerVoted(player.getObjectId());
			
			// Utiliser la liste en mémoire pour les candidats pendant la période de vote
			if (_candidates.isEmpty())
			{
				loadCandidates();
			}
			
			StringBuilder candidatesList = new StringBuilder();
			if (!_candidates.isEmpty())
			{
				candidatesList.append("<table width=270 border=0>");
				candidatesList.append("<tr><td width=200>Candidat</td><td width=70>Votes</td></tr>");
				
				for (CandidateInfo candidate : _candidates.values())
				{
					candidatesList.append("<tr><td>").append(candidate.getCandidateName()).append("</td>");
					candidatesList.append("<td>").append(candidate.getVotes()).append("</td>");
					
					if (!hasVoted)
					{
						candidatesList.append("<td><button value=\"Voter\" action=\"bypass -h npc_").append(npc.getObjectId()).append("_Election vote ").append(candidate.getCandidateId()).append("\" width=65 height=20 back=\"L2UI_ch3.BigButton3_over\" fore=\"L2UI_ch3.BigButton3\"></td>");
					}
					
					candidatesList.append("</tr>");
				}
				
				candidatesList.append("</table>");
			}
			else
			{
				candidatesList.append("Aucun candidat disponible.");
			}
			
			html.replace("%candidates%", candidatesList.toString());
			
			if (hasVoted)
			{
				html.replace("%votestatus%", "Vous avez deja vote pour cette election.");
			}
			else
			{
				html.replace("%votestatus%", "Vous pouvez voter pour un candidat.");
			}
			
		}
		else if (_currentState == ElectionState.MAYOR_ACTIVE)
		{
			html.setFile(player, "data/html/ElectionManager/election_mayor_active.htm");
		}
		
		// Remplacer les variables communes
		replaceCommonVariables(html, npc);
		
		return html.getHtml();
	}
	
	/**
	 * Inscrit un joueur comme candidat
	 */
	public String registerCandidate(Player player, Npc npc)
	{
		// Vérifier que nous sommes en période d'inscription
		if (_currentState != ElectionState.REGISTRATION)
		{
			return null;
		}
		
		// Vérifier si le joueur est déjà candidat
		if (ElectionStorage.getInstance().isAlreadyCandidate(player.getObjectId()))
		{
			return null;
		}
		
		// Vérifier si le joueur a assez d'Adena
		if (player.getAdena() < CANDIDATE_FEE)
		{
			return null;
		}
		
		// Prélever l'Adena
		player.reduceAdena(ItemProcessType.FEE, CANDIDATE_FEE, npc, true);
		
		// Enregistrer le candidat
		ElectionStorage.getInstance().addCandidateToDatabase(player.getObjectId(), player.getName());
		
		return player.getName();
	}
	
	/**
	 * Gère le vote pour un candidat (version avec NPC)
	 */
	// Dans ElectionManager.java
	public String voteForCandidate(Player player, int candidateId, Npc npc)
	{
		StringBuilder html = new StringBuilder();
		html.append("<html><body>");
		html.append("<center>Vote pour l'election</center><br>");
		
		if (_currentState != ElectionState.VOTING)
		{
			html.append("La periode de vote n'est pas ouverte actuellement.");
		}
		else if (ElectionStorage.getInstance().hasPlayerVoted(player.getObjectId()))
		{
			html.append("Vous avez deja vote pour cette election.");
		}
		else
		{
			// Effectuer le vote
			boolean success = voteForCandidate(player, candidateId);
			
			if (success)
			{
				String candidateName = "";
				if (_candidates.containsKey(candidateId))
				{
					candidateName = _candidates.get(candidateId).getCandidateName();
				}
				else
				{
					CandidateInfo candidate = ElectionStorage.getInstance().getCandidateById(candidateId);
					if (candidate != null)
					{
						candidateName = candidate.getCandidateName();
					}
				}
				
				html.append("Votre vote pour ").append(candidateName).append(" a ete enregistre avec succes.");
			}
			else
			{
				html.append("Une erreur s'est produite lors de l'enregistrement de votre vote. Veuillez reessayer.");
			}
		}
		
		html.append("<br><br><button value=\"Retour\" action=\"bypass -h npc_").append(npc.getObjectId()).append("_election_showCandidates\" width=80 height=27 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
		
		html.append("</body></html>");
		return html.toString();
	}
	
	/**
	 * Affiche le statut actuel des élections
	 */
	public String showElectionStatus(Player player, Npc npc)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		html.setFile(player, "data/html/ElectionManager/election_status.htm");
		
		// Remplacer les variables communes
		replaceCommonVariables(html, npc);
		
		return html.getHtml();
	}
	
	/**
	 * Retourne le menu principal du système d'élection
	 */
	public String getMainHtml(Player player, Npc npc)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		html.setFile(player, "data/html/ElectionManager/election_main.htm");
		
		// Remplacer les variables communes
		replaceCommonVariables(html, npc);
		
		return html.getHtml();
	}
	
	/**
	 * Vote pour un candidat
	 */
	public boolean voteForCandidate(Player player, int candidateId)
	{
		// Vérifier que nous sommes en période de vote
		if (_currentState != ElectionState.VOTING)
		{
			return false;
		}
		
		// Vérifier si le joueur a déjà voté
		if (ElectionStorage.getInstance().hasPlayerVoted(player.getObjectId()))
		{
			return false;
		}
		
		// Vérifier que le candidat existe
		if (!_candidates.containsKey(candidateId) && !ElectionStorage.getInstance().candidateExistsInDatabase(candidateId))
		{
			return false;
		}
		
		boolean success = ElectionStorage.getInstance().recordVote(player.getObjectId(), candidateId);
		
		if (!success)
		{
			LOGGER.warning("ElectionManager: Échec de l'enregistrement du vote pour le joueur ID=" + player.getObjectId());
			return false;
		}
		
		// Vote bien enregistré en BDD, on met à jour la mémoire
		if (_candidates.containsKey(candidateId))
		{
			_candidates.get(candidateId).incrementVotes();
		}
		
		return true;
	}
	
	/**
	 * Formate le temps restant en jours, heures, minutes
	 */
	public String formatTimeRemaining(long timeMs)
	{
		if (timeMs < 0)
		{
			return "Changement imminent";
		}
		
		long seconds = timeMs / 1000;
		long minutes = seconds / 60;
		long hours = minutes / 60;
		long days = hours / 24;
		
		hours %= 24;
		minutes %= 60;
		
		StringBuilder sb = new StringBuilder();
		
		if (days > 0)
		{
			sb.append(days).append(" jour").append(days > 1 ? "s" : "").append(" ");
		}
		
		if ((hours > 0) || (days > 0))
		{
			sb.append(hours).append(" heure").append(hours > 1 ? "s" : "").append(" ");
		}
		
		sb.append(minutes).append(" minute").append(minutes > 1 ? "s" : "");
		
		return sb.toString();
	}
	
	// Getters
	public ElectionState getCurrentState()
	{
		return _currentState;
	}
	
	public long getNextStateChangeTime()
	{
		return _nextStateChangeTime;
	}
	
	public int getCurrentMayorId()
	{
		return _currentMayorId;
	}
	
	public String getCurrentMayorName()
	{
		return _currentMayorName;
	}
	
	public Map<Integer, CandidateInfo> getCandidates()
	{
		return _candidates;
	}
}