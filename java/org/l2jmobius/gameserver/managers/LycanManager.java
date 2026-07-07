/*
 * Elmoreden II — Système Lycanthrope
 * Auteur : Elmoreden II Staff
 */
package org.l2jmobius.gameserver.managers;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.logging.Logger;

import org.l2jmobius.commons.database.DatabaseFactory;
import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.gameserver.data.sql.ClanTable;
import org.l2jmobius.gameserver.data.xml.SkillData;
import org.l2jmobius.gameserver.managers.MapRegionManager;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.clan.Clan;
import org.l2jmobius.gameserver.model.clan.ClanMember;
import org.l2jmobius.gameserver.model.events.Containers;
import org.l2jmobius.gameserver.model.events.EventType;
import org.l2jmobius.gameserver.model.events.holders.actor.player.OnPlayerLogin;
import org.l2jmobius.gameserver.model.events.holders.actor.player.OnPlayerLogout;
import org.l2jmobius.gameserver.model.events.holders.actor.player.OnPlayerTransform;
import org.l2jmobius.gameserver.model.events.listeners.ConsumerEventListener;
import org.l2jmobius.gameserver.model.skill.Skill;
import org.l2jmobius.gameserver.network.serverpackets.ExShowScreenMessage;
import org.l2jmobius.gameserver.util.Broadcast;

/**
 * Gère le système Lycanthrope d'Elmoreden II :
 * <ul>
 * <li>Inscription des joueurs dans la Meute (clan "Lycan").</li>
 * <li>Activation automatique du flag PK (karma) pendant la transformation 10001.</li>
 * <li>Restauration du karma à la fin de la transformation.</li>
 * <li>Élection automatique de l'Alpha (meilleur niveau > plus ancien connecté).</li>
 * <li>Ré-affiliation au clan Lycan à chaque connexion (la malédiction est permanente).</li>
 * </ul>
 * <p>
 * Tables DB requises :
 * </p>
 * 
 * <pre>
 * -- Créées automatiquement au démarrage.
 * lycan_players (char_id, join_date, last_transform)
 * lycan_config  (config_key, config_value)
 * </pre>
 */
public class LycanManager
{
	private static final Logger LOGGER = Logger.getLogger(LycanManager.class.getName());
	
	// =========================================================================
	// Constantes
	// =========================================================================
	
	public static final int LYCAN_NPC_ID = 900060;
	public static final int LYCAN_SKILL_ID = 10006;
	public static final int LYCAN_SKILL_LEVEL = 1;
	public static final int LYCAN_TRANSFORM_ID = 10001;
	public static final long TRANSFORM_COOLDOWN_MS = 2L * 3_600_000L; // 2 heures
	public static final String LYCAN_CLAN_NAME = "LaMeute";
	
	// =========================================================================
	// État
	// =========================================================================
	
	/** charId → date d'inscription (ms) */
	private final Map<Integer, Long> _lycans = new ConcurrentHashMap<>();
	
	/** charId → timestamp de la dernière transformation (ms) */
	private final Map<Integer, Long> _lastTransform = new ConcurrentHashMap<>();
	
	/**
	 * charId → karma sauvegardé avant la transformation. Présent UNIQUEMENT pendant une transformation active.
	 */
	private final Map<Integer, Integer> _savedKarma = new ConcurrentHashMap<>();
	
	/** Le clan de la Meute — null jusqu'au premier membre. */
	private Clan _lycanClan = null;
	
	/** ObjectId du joueur actuellement Alpha de la Meute (-1 = aucun en ligne). */
	private int _alphaCharId = -1;
	
	// =========================================================================
	// Constructeur / initialisation
	// =========================================================================
	
	protected LycanManager()
	{
		initDatabase();
		loadLycans();
		loadClan();
		registerListeners();
		LOGGER.info("LycanManager: Initialise avec " + _lycans.size() + " lycanthrope(s)." + (_lycanClan != null ? " Clan ID=" + _lycanClan.getId() + "." : " (clan pas encore cree)"));
	}
	
	// -------------------------------------------------------------------------
	
	private void initDatabase()
	{
		try (Connection con = DatabaseFactory.getConnection();
			Statement stmt = con.createStatement())
		{
			stmt.executeUpdate("CREATE TABLE IF NOT EXISTS `lycan_players` (" + "  `char_id` INT UNSIGNED NOT NULL," + "  `join_date` BIGINT UNSIGNED NOT NULL DEFAULT 0," + "  `last_transform` BIGINT UNSIGNED NOT NULL DEFAULT 0," + "  PRIMARY KEY (`char_id`)" + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
			
			stmt.executeUpdate("CREATE TABLE IF NOT EXISTS `lycan_config` (" + "  `config_key` VARCHAR(64) NOT NULL," + "  `config_value` VARCHAR(255) NOT NULL DEFAULT ''," + "  PRIMARY KEY (`config_key`)" + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
		}
		catch (Exception e)
		{
			LOGGER.warning("LycanManager: Erreur creation tables : " + e.getMessage());
		}
	}
	
	private void loadLycans()
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("SELECT char_id, join_date, last_transform FROM lycan_players"))
		{
			try (ResultSet rs = ps.executeQuery())
			{
				while (rs.next())
				{
					final int charId = rs.getInt("char_id");
					_lycans.put(charId, rs.getLong("join_date"));
					_lastTransform.put(charId, rs.getLong("last_transform"));
				}
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("LycanManager: Erreur chargement lycanthropes : " + e.getMessage());
		}
	}
	
	private void loadClan()
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("SELECT config_value FROM lycan_config WHERE config_key = 'clan_id'"))
		{
			try (ResultSet rs = ps.executeQuery())
			{
				if (rs.next())
				{
					final int clanId = Integer.parseInt(rs.getString("config_value"));
					_lycanClan = ClanTable.getInstance().getClan(clanId);
					if (_lycanClan == null)
					{
						LOGGER.warning("LycanManager: Clan ID " + clanId + " stocke mais introuvable — recherche par nom.");
						_lycanClan = ClanTable.getInstance().getClanByName(LYCAN_CLAN_NAME);
						if (_lycanClan != null)
						{
							saveClanId(_lycanClan.getId());
							LOGGER.info("LycanManager: Clan '" + LYCAN_CLAN_NAME + "' retrouve par nom (ID=" + _lycanClan.getId() + "), clan_id mis a jour.");
						}
						else
						{
							LOGGER.warning("LycanManager: Clan '" + LYCAN_CLAN_NAME + "' introuvable par nom non plus — sera recrée au prochain enrolement.");
						}
					}
					else
					{
						LOGGER.info("LycanManager: Clan '" + LYCAN_CLAN_NAME + "' charge (ID=" + clanId + ", " + _lycanClan.getMembersCount() + " membres).");
					}
				}
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("LycanManager: Erreur chargement clan : " + e.getMessage());
		}
	}
	
	private void registerListeners()
	{
		final var container = Containers.Players();
		
		// Connexion : réaffilier au clan, redonner le skill, déclencher élection Alpha
		container.addListener(new ConsumerEventListener(container, EventType.ON_PLAYER_LOGIN, (Consumer<OnPlayerLogin>) event -> onPlayerLogin(event.getPlayer()), this));
		
		// Déconnexion : nettoyer PK state, relancer élection si Alpha partant
		container.addListener(new ConsumerEventListener(container, EventType.ON_PLAYER_LOGOUT, (Consumer<OnPlayerLogout>) event -> onPlayerLogout(event.getPlayer()), this));
		
		// Transformation : activer/désactiver le flag PK
		container.addListener(new ConsumerEventListener(container, EventType.ON_PLAYER_TRANSFORM, (Consumer<OnPlayerTransform>) event -> onTransform(event.getPlayer(), event.getTransformId()), this));
	}
	
	// =========================================================================
	// API publique
	// =========================================================================
	
	public boolean isLycan(int charId)
	{
		return _lycans.containsKey(charId);
	}
	
	public boolean isLycan(Player player)
	{
		return isLycan(player.getObjectId());
	}

	public void removeLycan(int charId)
	{
		_lycans.remove(charId);
	}
	
	/** true si le cooldown de 2h est écoulé. */
	public boolean canTransform(Player player)
	{
		final long last = _lastTransform.getOrDefault(player.getObjectId(), 0L);
		return (System.currentTimeMillis() - last) >= TRANSFORM_COOLDOWN_MS;
	}
	
	/** Temps restant en ms avant de pouvoir se retransformer (0 si disponible). */
	public long getRemainingCooldownMs(Player player)
	{
		final long last = _lastTransform.getOrDefault(player.getObjectId(), 0L);
		return Math.max(0L, TRANSFORM_COOLDOWN_MS - (System.currentTimeMillis() - last));
	}
	
	public Clan getLycanClan()
	{
		return _lycanClan;
	}
	
	public int getAlphaCharId()
	{
		return _alphaCharId;
	}
	
	public int getLycanCount()
	{
		return _lycans.size();
	}
	
	/** Nom de l'Alpha actuel, ou "Aucun" s'il n'y en a pas. */
	public String getAlphaName()
	{
		if (_alphaCharId < 0)
		{
			return "Aucun (personne en ligne)";
		}
		final Player alpha = World.getInstance().getPlayer(_alphaCharId);
		return (alpha != null) ? alpha.getName() : "Inconnu";
	}
	
	/** Liste des lycanthropes actuellement connectés. */
	public List<Player> getOnlineLycans()
	{
		final List<Player> online = new ArrayList<>();
		for (int charId : _lycans.keySet())
		{
			final Player p = World.getInstance().getPlayer(charId);
			if (p != null)
			{
				online.add(p);
			}
		}
		return online;
	}
	
	// =========================================================================
	// Enrôlement
	// =========================================================================
	
	/**
	 * Enrôle un joueur dans la Meute : persiste en DB, ajoute au clan "Lycan", donne le skill 10006, élit l'Alpha.
	 * @return true si l'inscription a réussi, false si le joueur est déjà lycan ou en cas d'erreur DB.
	 */
	public boolean joinLycan(Player player)
	{
		if (isLycan(player.getObjectId()))
		{
			return false;
		}

		if (VampireManager.getInstance().isVampire(player.getObjectId()))
		{
			player.sendMessage("[Meute] Le sang vampirique en vous rejette la malediction lycanthrope.");
			return false;
		}
		
		final long joinDate = System.currentTimeMillis();
		
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("INSERT INTO lycan_players (char_id, join_date, last_transform) VALUES (?, ?, 0)"))
		{
			ps.setInt(1, player.getObjectId());
			ps.setLong(2, joinDate);
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			LOGGER.warning("LycanManager: Erreur inscription lycan [" + player.getName() + "] : " + e.getMessage());
			return false;
		}
		
		_lycans.put(player.getObjectId(), joinDate);
		_lastTransform.put(player.getObjectId(), 0L);
		
		// Affiliation au clan
		enforceClanMembership(player, true);
		
		// Octroi du skill de transformation
		giveTransformationSkill(player);
		
		// Réévaluation de l'Alpha (ce joueur peut directement en être le meilleur candidat)
		electAlpha();
		
		LOGGER.info("LycanManager: " + player.getName() + " (niv. " + player.getLevel() + ") a rejoint la Meute.");
		return true;
	}
	
	// =========================================================================
	// Gestion du clan
	// =========================================================================
	
	/**
	 * S'assure que le joueur est dans le clan Lycan. Crée le clan si c'est le premier membre.
	 * @param firstJoin true pour le message d'accueil
	 */
	private void enforceClanMembership(Player player, boolean firstJoin)
	{
		// Détecter une référence périmée (clan supprimé de ClanTable mais encore en mémoire)
		if ((_lycanClan != null) && (ClanTable.getInstance().getClan(_lycanClan.getId()) == null))
		{
			LOGGER.warning("LycanManager: Reference clan perimee (ID=" + _lycanClan.getId() + ") — reset.");
			_lycanClan = null;
		}

		// Création du clan lors du premier enrôlement (ou après disparition)
		if (_lycanClan == null)
		{
			player.setClanCreateExpiryTime(0L);
			_lycanClan = ClanTable.getInstance().createClan(player, LYCAN_CLAN_NAME);
			if (_lycanClan != null)
			{
				saveClanId(_lycanClan.getId());
				_lycanClan.changeLevel(8); // Niveau maximum
				LOGGER.info("LycanManager: Clan '" + LYCAN_CLAN_NAME + "' cree par " + player.getName() + " (ID=" + _lycanClan.getId() + ", niveau 8).");
			}
			// Le joueur est automatiquement chef via createClan() — pas besoin d'addClanMember
			return;
		}
		
		// Joueur déjà dans le bon clan
		if (player.getClanId() == _lycanClan.getId())
		{
			return;
		}
		
		// Forcer la sortie de l'éventuel autre clan
		if (player.getClan() != null)
		{
			player.getClan().removeClanMember(player.getObjectId(), 0);
		}
		
		// Ajouter au clan Lycan
		_lycanClan.addClanMember(player);
		
		if (firstJoin)
		{
			player.sendMessage("[Meute] La malédiction vous lie à vos semblables pour l'éternité.");
		}
	}
	
	private void saveClanId(int clanId)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("INSERT INTO lycan_config (config_key, config_value) VALUES ('clan_id', ?) " + "ON DUPLICATE KEY UPDATE config_value = VALUES(config_value)"))
		{
			ps.setString(1, String.valueOf(clanId));
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			LOGGER.warning("LycanManager: Erreur sauvegarde clan_id : " + e.getMessage());
		}
	}
	
	private void giveTransformationSkill(Player player)
	{
		if (player.getKnownSkill(LYCAN_SKILL_ID) == null)
		{
			final Skill skill = SkillData.getInstance().getSkill(LYCAN_SKILL_ID, LYCAN_SKILL_LEVEL);
			if (skill != null)
			{
				player.addSkill(skill, true);
				player.sendSkillList();
			}
			else
			{
				LOGGER.warning("LycanManager: Skill " + LYCAN_SKILL_ID + " introuvable — verifie la configuration du skill.");
			}
		}
	}
	
	// =========================================================================
	// Élection de l'Alpha
	// =========================================================================
	
	/**
	 * Élit l'Alpha parmi les lycanthropes connectés :
	 * <ol>
	 * <li>Plus haut niveau.</li>
	 * <li>En cas d'égalité : plus ancienne date d'inscription.</li>
	 * </ol>
	 * Transfère le leadership du clan en jeu si nécessaire et annonce à la meute.
	 */
	public void electAlpha()
	{
		if (_lycanClan == null)
		{
			return;
		}
		
		final List<Player> online = getOnlineLycans();
		if (online.isEmpty())
		{
			_alphaCharId = -1;
			return;
		}
		
		// Tri : niveau décroissant, ancienneté croissante en cas d'égalité
		online.sort(Comparator.comparingInt(Player::getLevel).reversed().thenComparingLong(p -> _lycans.getOrDefault(p.getObjectId(), Long.MAX_VALUE)));
		
		final Player newAlpha = online.get(0);
		if (newAlpha.getObjectId() == _alphaCharId)
		{
			return; // Pas de changement
		}
		
		_alphaCharId = newAlpha.getObjectId();
		
		// Transfert du leadership in-game
		if (_lycanClan.getLeaderId() != _alphaCharId)
		{
			transferClanLeadership(newAlpha);
		}
		
		// Annonce à la meute
		for (Player lycan : online)
		{
			lycan.sendMessage("[Meute] " + newAlpha.getName() + " (Niv." + newAlpha.getLevel() + ") est desormais l'Alpha de la Meute.");
		}
		
		LOGGER.info("LycanManager: Nouvel Alpha : " + newAlpha.getName() + " (niv." + newAlpha.getLevel() + ").");
	}
	
	private void transferClanLeadership(Player newAlpha)
	{
		try
		{
			ClanMember alphaMember = null;
			for (ClanMember member : _lycanClan.getMembers())
			{
				if (member.getObjectId() == newAlpha.getObjectId())
				{
					alphaMember = member;
					break;
				}
			}
			
			if (alphaMember == null)
			{
				LOGGER.warning("LycanManager: Membre clan introuvable pour l'Alpha " + newAlpha.getName());
				return;
			}
			
			// setNewLeader gère DB, privilèges et broadcast
			_lycanClan.setNewLeader(alphaMember);
		}
		catch (Exception e)
		{
			LOGGER.warning("LycanManager: Erreur transfert leadership vers " + newAlpha.getName() + " : " + e.getMessage());
		}
	}
	
	// =========================================================================
	// Gestion du flag PK
	// =========================================================================
	
	/**
	 * Active l'état PK : sauvegarde le karma actuel, monte karma à 1 minimum. Ne touche pas au karma si le joueur en a déjà (karma existant conservé).
	 */
	private void startPkState(Player player)
	{
		final int current = player.getKarma();
		_savedKarma.put(player.getObjectId(), current);
		if (current <= 0)
		{
			player.setKarma(999999);
		}
	}
	
	/**
	 * Désactive l'état PK : restaure le karma sauvegardé si c'est nous qui l'avions mis à 1.
	 */
	private void endPkState(Player player)
	{
		final Integer saved = _savedKarma.remove(player.getObjectId());
		if ((saved != null) && (player.getKarma() > 0) && (saved <= 0))
		{
			player.setKarma(0);
		}
	}
	
	// =========================================================================
	// Handlers d'événements
	// =========================================================================
	
	private void onTransform(Player player, int transformId)
	{
		if (!isLycan(player.getObjectId()))
		{
			return;
		}
		
		if (transformId == LYCAN_TRANSFORM_ID)
		{
			// Début de la transformation : activer le flag PK
			startPkState(player);
			
			// Mémoriser et persister la date (pour le cooldown affiché dans le HTML)
			final long now = System.currentTimeMillis();
			_lastTransform.put(player.getObjectId(), now);
			persistLastTransform(player.getObjectId(), now);
			
			player.sendMessage("[Lycanthrope] La bete en vous s'eveille. Vous etes marque comme predateur !");
			
			// Annonce mondiale (style Zariche)
			final String region = MapRegionManager.getInstance().getClosestTownName(player);
			Broadcast.toAllOnlinePlayers(new ExShowScreenMessage("La Meute rugit ! Un Lycanthrope rode pres de " + region + " !", ExShowScreenMessage.TOP_CENTER, 7000));
		}
		else if ((transformId == 0) && _savedKarma.containsKey(player.getObjectId()))
		{
			// Fin de la transformation : restaurer le karma
			endPkState(player);
			player.sendMessage("[Lycanthrope] La metamorphose se dissipe. Vous redevenez mortel.");
		}
	}
	
	private void onPlayerLogin(Player player)
	{
		if (!isLycan(player.getObjectId()))
		{
			return;
		}

		// Récupération crash : si le serveur s'est arrêté pendant une transformation active,
		// _savedKarma est vide mais le karma est toujours à 999999 en DB.
		// On détecte ce cas via la valeur magique 999999 sans entrée active dans _savedKarma.
		if ((player.getKarma() == 999999) && !_savedKarma.containsKey(player.getObjectId()))
		{
			final long lastTransform = _lastTransform.getOrDefault(player.getObjectId(), 0L);
			if (lastTransform > 0)
			{
				player.setKarma(0);
				player.sendMessage("[Lycanthrope] La metamorphose a ete interrompue. La marque rouge s'est dissipee.");
			}
		}

		// Ré-affiliation au clan si le joueur en est sorti ou si le clan a disparu
		if ((_lycanClan == null) || (player.getClanId() != _lycanClan.getId()))
		{
			player.sendMessage("[Meute] La malédiction vous rappelle à la Meute. Votre appartenance est irreversible.");
			enforceClanMembership(player, false);
		}
		
		// S'assurer que le skill de transformation est bien présent
		giveTransformationSkill(player);
		
		// Déclencher l'élection Alpha avec un léger délai (le joueur doit être pleinement initialisé)
		ThreadPool.schedule(this::electAlpha, 3_000L);
	}
	
	private void onPlayerLogout(Player player)
	{
		if (!isLycan(player.getObjectId()))
		{
			return;
		}
		
		// Si le joueur se déconnecte mid-transformation : nettoyer le PK state AVANT la sauvegarde finale
		if (_savedKarma.containsKey(player.getObjectId()))
		{
			endPkState(player); // Restaure karma → sauvegardé proprement par le moteur à la déco
		}
		
		// Si c'était l'Alpha, déclencher une nouvelle élection
		if (player.getObjectId() == _alphaCharId)
		{
			_alphaCharId = -1;
			ThreadPool.schedule(this::electAlpha, 2_000L);
		}
	}
	
	private void persistLastTransform(int charId, long timestamp)
	{
		ThreadPool.schedule(() ->
		{
			try (Connection con = DatabaseFactory.getConnection();
				PreparedStatement ps = con.prepareStatement("UPDATE lycan_players SET last_transform = ? WHERE char_id = ?"))
			{
				ps.setLong(1, timestamp);
				ps.setInt(2, charId);
				ps.executeUpdate();
			}
			catch (Exception e)
			{
				LOGGER.warning("LycanManager: Erreur persistance last_transform [" + charId + "] : " + e.getMessage());
			}
		}, 500L);
	}
	
	// =========================================================================
	// Singleton
	// =========================================================================
	
	public static LycanManager getInstance()
	{
		return SingletonHolder.INSTANCE;
	}
	
	private static class SingletonHolder
	{
		protected static final LycanManager INSTANCE = new LycanManager();
	}
}
