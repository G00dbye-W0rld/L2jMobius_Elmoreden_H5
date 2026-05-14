package handlers.actionhandlers;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

import org.l2jmobius.commons.database.DatabaseFactory;
import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.gameserver.data.xml.SkillData;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.events.EventType;
import org.l2jmobius.gameserver.model.events.ListenerRegisterType;
import org.l2jmobius.gameserver.model.events.annotations.RegisterEvent;
import org.l2jmobius.gameserver.model.events.annotations.RegisterType;
import org.l2jmobius.gameserver.model.events.holders.actor.player.OnPlayerLevelChanged;
import org.l2jmobius.gameserver.model.events.holders.actor.player.OnPlayerLogin;
import org.l2jmobius.gameserver.model.skill.AbnormalType;
import org.l2jmobius.gameserver.model.skill.Skill;
import org.l2jmobius.gameserver.model.skill.enums.SkillFinishType;
import org.l2jmobius.gameserver.network.enums.ChatType;
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;

import ai.AbstractNpcAI;

/**
 * Vérifie qu'un joueur a une fiche RP liée à son personnage.
 * <p>
 * Comportement :
 * </p>
 * <ul>
 * <li>Fiche liée (char_obj_id présent en BDD) → joueur libre.</li>
 * <li>Pas de fiche, première connexion → crée une deadline par personnage dans characters.profile_deadline (NOW + GRACE_PERIOD_HOURS), whisper.</li>
 * <li>Pas de fiche, dans le délai → whisper d'avertissement, pas de paralysie.</li>
 * <li>Pas de fiche, délai expiré → paralysie + whisper, re-check toutes les 5s.</li>
 * </ul>
 * <p>
 * Prérequis BDD :
 * </p>
 * 
 * <pre>
 * ALTER TABLE characters
 *     ADD COLUMN profile_deadline DATETIME NULL DEFAULT NULL;
 * </pre>
 * <p>
 * Pourquoi {@code characters} et pas {@code accounts} :
 * </p>
 * Le check se fait via {@code player.getObjectId()} (charId). Un compte peut avoir plusieurs personnages — chacun nécessite sa propre deadline indépendante.
 * @author Harda
 */
public class ProfileChecker extends AbstractNpcAI
{
	private static final Logger LOGGER = Logger.getLogger(ProfileChecker.class.getName());
	
	// -------------------------------------------------------------------------
	// Configuration
	// -------------------------------------------------------------------------
	
	/** ID du skill de paralysie appliqué hors délai. */
	private static final int PARALYZE_SKILL_ID = 4319;
	private static final int PARALYZE_SKILL_LEVEL = 1;
	
	/** Délai (secondes) avant le premier check après login. */
	private static final int CHECK_DELAY_SECONDS = 10;
	
	/** Intervalle (secondes) de re-vérification pour les personnages paralysés (réponse rapide). */
	private static final int RECHECK_INTERVAL_SECONDS = 5;

	/** Durée de la période de grâce en heures. */
	private static final int GRACE_PERIOD_HOURS = 48;

	/** Niveau minimum à partir duquel le freeze est appliqué en cas de délai expiré. */
	private static final int MIN_LEVEL_FOR_FREEZE = 70;
	
	/** Cooldown entre deux messages au joueur (en secondes). */
	private static final int MESSAGE_COOLDOWN_SECONDS = 900; // 5 minutes
	
	/** URL du site affichée dans les whispers. */
	private static final String SITE_URL = "www.elmoreden.fr";
	
	/** Nom affiché dans les whispers. */
	private static final String WHISPER_SENDER = "STAFF";
	
	// -------------------------------------------------------------------------
	// État en mémoire
	// -------------------------------------------------------------------------
	
	/** ObjectId des personnages actuellement paralysés (anti-doublon). */
	private final Set<Integer> _paralyzedPlayers = new HashSet<>();
	
	/** Timestamp du dernier message envoyé par joueur (anti-spam). */
	private final Map<Integer, Long> _lastMessageTime = new HashMap<>();
	// -------------------------------------------------------------------------
	// Constructeur
	// -------------------------------------------------------------------------
	
	public ProfileChecker()
	{
		LOGGER.info("ProfileChecker: Initialisé (délai de grâce = " + GRACE_PERIOD_HOURS + "h, vérification par charId dans characters).");
	}
	
	// =========================================================================
	// ÉVÉNEMENTS
	// =========================================================================

	@RegisterEvent(EventType.ON_PLAYER_LOGIN)
	@RegisterType(ListenerRegisterType.GLOBAL_PLAYERS)
	public void onPlayerLogin(OnPlayerLogin event)
	{
		final Player player = event.getPlayer();
		if ((player == null) || player.isGM())
		{
			return;
		}

		// On laisse quelques secondes pour que le client soit bien initialisé
		ThreadPool.schedule(() -> checkPlayerProfile(player), CHECK_DELAY_SECONDS * 1000L);
	}

	/**
	 * Déclenche un check immédiat quand un joueur franchit le seuil {@value MIN_LEVEL_FOR_FREEZE}.
	 * Pas de tâche planifiée pour les niveaux inférieurs : cet événement suffit.
	 */
	@RegisterEvent(EventType.ON_PLAYER_LEVEL_CHANGED)
	@RegisterType(ListenerRegisterType.GLOBAL_PLAYERS)
	public void onPlayerLevelChanged(OnPlayerLevelChanged event)
	{
		if (event.getOldLevel() < MIN_LEVEL_FOR_FREEZE && event.getNewLevel() >= MIN_LEVEL_FOR_FREEZE)
		{
			final Player player = event.getPlayer();
			if ((player == null) || player.isGM())
			{
				return;
			}
			checkPlayerProfile(player);
		}
	}
	
	// =========================================================================
	// LOGIQUE PRINCIPALE
	// =========================================================================

	/**
	 * Point d'entrée du check : fiche liée ou pas ?
	 */
	private void checkPlayerProfile(Player player)
	{
		if (!isOnline(player))
		{
			return;
		}

		if (hasLinkedProfile(player.getObjectId()))
		{
			// Fiche liée : on libère si besoin et on s'arrête
			freePlayer(player);
			return;
		}

		// Pas de fiche liée : premier check après login → on notifie
		handleMissingProfile(player, true);
	}

	/**
	 * Vérifie si on peut envoyer un message au joueur (cooldown anti-spam).
	 */
	private boolean canSendMessage(Player player)
	{
		final long now = System.currentTimeMillis();
		final long last = _lastMessageTime.getOrDefault(player.getObjectId(), 0L);
		
		if ((now - last) >= (MESSAGE_COOLDOWN_SECONDS * 1000L))
		{
			_lastMessageTime.put(player.getObjectId(), now);
			return true;
		}
		return false;
	}
	
	/**
	 * Gère un personnage sans fiche liée.
	 * <ul>
	 * <li>Niv. &lt; {@value MIN_LEVEL_FOR_FREEZE} → recheck lent (5 min), aucun message, aucune deadline créée.</li>
	 * <li>Niv. ≥ {@value MIN_LEVEL_FOR_FREEZE} + délai actif → whisper de grâce, recheck toutes les 5 min.</li>
	 * <li>Niv. ≥ {@value MIN_LEVEL_FOR_FREEZE} + délai expiré → paralysie + whisper, recheck rapide (5 s).</li>
	 * </ul>
	 * @param sendWarning {@code true} pour le premier check post-login (non utilisé ici, conservé pour compatibilité).
	 */
	private void handleMissingProfile(Player player, boolean sendWarning)
	{
		// Niveau insuffisant : on ne crée pas de deadline, pas de message.
		// La période de grâce de 48h ne démarre qu'à partir du niveau MIN_LEVEL_FOR_FREEZE.
		// Le handler ON_PLAYER_LEVEL_CHANGED se chargera du check au passage du seuil.
		if (player.getLevel() < MIN_LEVEL_FOR_FREEZE)
		{
			return;
		}

		final GraceStatus grace = getOrCreateGrace(player.getObjectId());

		if (grace == null)
		{
			// Erreur BDD : on ne bloque pas le joueur par défaut
			LOGGER.warning("ProfileChecker: Impossible de vérifier la grâce pour " + player.getName() + " (charId=" + player.getObjectId() + "). Accès autorisé par défaut.");
			return;
		}

		if (grace.isActive)
		{
			// Encore dans le délai → whisper au login uniquement, pas de recheck périodique.
			// Le joueur sera averti à chaque reconnexion jusqu'à expiration ou liaison de la fiche.
			sendGraceWarning(player, grace.hoursLeft);
		}
		else
		{
			// Délai expiré et niveau >= MIN_LEVEL_FOR_FREEZE → paralysie, recheck rapide (5 s)
			// pour libérer dès que la fiche est liée, sans attendre un relog.
			sendExpiredWarning(player, true);
			applyParalyze(player);
			_paralyzedPlayers.add(player.getObjectId());
			scheduleRecheck(player, RECHECK_INTERVAL_SECONDS * 1000L);
		}
	}
	
	/**
	 * Re-vérification périodique : libère le joueur dès que la fiche est liée.
	 * @param delayMs délai avant le prochain check (rapide pour les freezés, lent pour les < niv. {@value MIN_LEVEL_FOR_FREEZE})
	 */
	private void scheduleRecheck(Player player, long delayMs)
	{
		ThreadPool.schedule(() ->
		{
			if (!isOnline(player))
			{
				_paralyzedPlayers.remove(player.getObjectId());
				_lastMessageTime.remove(player.getObjectId());
				return;
			}

			if (hasLinkedProfile(player.getObjectId()))
			{
				freePlayer(player);
				sendPacket(player, "Fiche RP validée ! Bienvenue dans le monde d'Elmoreden, " + player.getName() + ".");
			}
			else
			{
				// Rechek silencieux : sendWarning = false pour ne pas respammer le joueur
				handleMissingProfile(player, false);
			}
		}, delayMs);
	}
	
	// =========================================================================
	// GESTION DE LA PÉRIODE DE GRÂCE — table characters, clé charId
	// =========================================================================
	
	/**
	 * Récupère la deadline du personnage dans {@code characters.profile_deadline}. Si elle est NULL (première connexion), la crée à NOW() + {@value GRACE_PERIOD_HOURS}h.
	 * @param charId le {@code getObjectId()} du joueur
	 * @return {@link GraceStatus} actif ou expiré, ou {@code null} en cas d'erreur BDD
	 */
	private GraceStatus getOrCreateGrace(int charId)
	{
		try (Connection con = DatabaseFactory.getConnection();
			// Lecture de la deadline pour CE personnage précis
			PreparedStatement ps = con.prepareStatement("SELECT profile_deadline FROM characters WHERE charId = ?"))
		{
			ps.setInt(1, charId);
			
			try (ResultSet rs = ps.executeQuery())
			{
				if (!rs.next())
				{
					LOGGER.warning("ProfileChecker: Personnage introuvable en BDD (charId=" + charId + ").");
					return null;
				}
				
				final Timestamp deadline = rs.getTimestamp("profile_deadline");
				
				if (deadline == null)
				{
					// Première connexion sans fiche pour ce personnage : on initialise
					return createGraceDeadline(charId);
				}
				
				// Deadline existante : calcul du temps restant
				final LocalDateTime deadlineTime = deadline.toLocalDateTime();
				final LocalDateTime now = LocalDateTime.now();
				
				if (now.isBefore(deadlineTime))
				{
					final long hoursLeft = Duration.between(now, deadlineTime).toHours();
					return GraceStatus.active(hoursLeft);
				}
				
				return GraceStatus.expired();
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("ProfileChecker: Erreur BDD getOrCreateGrace [charId=" + charId + "] : " + e.getMessage());
			return null;
		}
	}
	
	/**
	 * Crée la deadline dans {@code characters} : NOW() + {@value GRACE_PERIOD_HOURS}h.
	 * @param charId le {@code getObjectId()} du joueur
	 * @return {@link GraceStatus} actif avec {@value GRACE_PERIOD_HOURS}h restantes
	 */
	private GraceStatus createGraceDeadline(int charId)
	{
		try (Connection con = DatabaseFactory.getConnection();
			// Mise à jour sur CE personnage précis
			PreparedStatement ps = con.prepareStatement("UPDATE characters SET profile_deadline = DATE_ADD(NOW(), INTERVAL ? HOUR) WHERE charId = ?"))
		{
			ps.setInt(1, GRACE_PERIOD_HOURS);
			ps.setInt(2, charId);
			ps.executeUpdate();
			
			LOGGER.info("ProfileChecker: Période de grâce de " + GRACE_PERIOD_HOURS + "h créée pour charId=" + charId + ".");
		}
		catch (Exception e)
		{
			LOGGER.warning("ProfileChecker: Erreur création deadline [charId=" + charId + "] : " + e.getMessage());
		}
		
		// On retourne "actif" même si l'UPDATE a échoué, pour ne pas bloquer le joueur
		return GraceStatus.active(GRACE_PERIOD_HOURS);
	}
	
	// =========================================================================
	// MESSAGES WHISPER
	// =========================================================================
	
	/** Whisper pendant la période de grâce (sans paralysie). */
	private void sendGraceWarning(Player player, long hoursLeft)
	{
		if (!isOnline(player) || !canSendMessage(player))
		{
			return;
		}
		
		final String temps = (hoursLeft > 0) ? hoursLeft + " heure(s)" : "moins d'une heure";
		sendPacket(player, "Bienvenue, " + player.getName() + " ! Il vous reste " + temps + " pour créer votre fiche de personnage sur : " + SITE_URL);
		sendPacket(player, "Rendez-vous dans Mon Compte > Mes fiches RP, puis liez la fiche à votre personnage. Sans cela, vous serez immobilisé.");
	}
	
	/**
	 * Whisper quand le délai est expiré.
	 * @param frozen {@code true} si le joueur est/sera paralysé, {@code false} si seulement averti (niveau < {@value MIN_LEVEL_FOR_FREEZE})
	 */
	private void sendExpiredWarning(Player player, boolean frozen)
	{
		if (!isOnline(player) || !canSendMessage(player))
		{
			return;
		}

		if (frozen)
		{
			sendPacket(player, "Votre délai de création de fiche RP est écoulé. Vous êtes immobilisé.");
			sendPacket(player, "Créez et liez votre fiche sur " + SITE_URL + " (Mon Compte > Mes fiches RP) pour retrouver l'accès complet.");
		}
		else
		{
			sendPacket(player, "Votre délai de création de fiche RP est écoulé. Pensez à créer votre fiche sur : " + SITE_URL);
			sendPacket(player, "Rendez-vous dans Mon Compte > Mes fiches RP. Le freeze sera actif à partir du niveau " + MIN_LEVEL_FOR_FREEZE + ".");
		}
	}
	
	/** Envoie un whisper STAFF au joueur. */
	private void sendPacket(Player player, String message)
	{
		player.sendPacket(new CreatureSay(null, ChatType.WHISPER, WHISPER_SENDER, message));
	}
	
	// =========================================================================
	// PARALYSIE
	// =========================================================================
	
	private void applyParalyze(Player player)
	{
		if (!isOnline(player))
		{
			return;
		}
		try
		{
			final Skill skill = SkillData.getInstance().getSkill(PARALYZE_SKILL_ID, PARALYZE_SKILL_LEVEL);
			if (skill != null)
			{
				skill.applyEffects(player, player);
			}
			else
			{
				LOGGER.warning("ProfileChecker: Skill de paralysie introuvable (id=" + PARALYZE_SKILL_ID + ", lv=" + PARALYZE_SKILL_LEVEL + ").");
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("ProfileChecker: Erreur applyParalyze [" + player.getName() + "] : " + e.getMessage());
		}
	}
	
	private void freePlayer(Player player)
	{
		if (!isOnline(player))
		{
			_paralyzedPlayers.remove(player.getObjectId());
			return;
		}
		try
		{
			player.getEffectList().getEffects().stream().filter(buff -> (buff != null) && (buff.getSkill() != null) && (buff.getSkill().getAbnormalType() == AbnormalType.PARALYZE)).forEach(buff -> player.stopSkillEffects(SkillFinishType.REMOVED, buff.getSkill().getId()));
		}
		catch (Exception e)
		{
			LOGGER.warning("ProfileChecker: Erreur freePlayer [" + player.getName() + "] : " + e.getMessage());
		}
		_paralyzedPlayers.remove(player.getObjectId());
		_lastMessageTime.remove(player.getObjectId());
	}
	
	// =========================================================================
	// UTILITAIRES BDD
	// =========================================================================
	
	/**
	 * Vérifie si une fiche est liée à ce charId dans {@code character_profiles}.
	 */
	private boolean hasLinkedProfile(int charObjId)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("SELECT 1 FROM character_profiles WHERE char_obj_id = ? LIMIT 1"))
		{
			ps.setInt(1, charObjId);
			try (ResultSet rs = ps.executeQuery())
			{
				return rs.next();
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("ProfileChecker: Erreur DB hasLinkedProfile [charId=" + charObjId + "] : " + e.getMessage());
		}
		return false;
	}
	
	private boolean isOnline(Player player)
	{
		return (player != null) && player.isOnline();
	}
	
	// =========================================================================
	// CLASSE INTERNE : statut du délai de grâce
	// =========================================================================
	
	private static class GraceStatus
	{
		/** Vrai si le délai est encore actif. */
		final boolean isActive;
		/** Heures restantes (0 si expiré). */
		final long hoursLeft;
		
		private GraceStatus(boolean isActive, long hoursLeft)
		{
			this.isActive = isActive;
			this.hoursLeft = hoursLeft;
		}
		
		static GraceStatus active(long hoursLeft)
		{
			return new GraceStatus(true, hoursLeft);
		}
		
		static GraceStatus expired()
		{
			return new GraceStatus(false, 0);
		}
	}
	
	public static void main(String[] args)
	{
		new ProfileChecker();
	}
}