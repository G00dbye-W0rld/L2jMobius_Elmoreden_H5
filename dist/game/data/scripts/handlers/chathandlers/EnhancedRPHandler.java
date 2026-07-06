package handlers.chathandlers;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.l2jmobius.commons.database.DatabaseFactory;
import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.events.Containers;
import org.l2jmobius.gameserver.model.events.EventType;
import org.l2jmobius.gameserver.model.events.holders.actor.player.OnPlayerLogin;
import org.l2jmobius.gameserver.model.events.holders.actor.player.OnPlayerLogout;
import org.l2jmobius.gameserver.model.events.listeners.ConsumerEventListener;
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.network.enums.ChatType;
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;
import org.l2jmobius.gameserver.util.Broadcast;

/**
 * Systeme RP - Encourage le roleplay via XP/SP, items, grades et recompenses de scene.
 * Corrections : weekly bonus (compteur hebdo), cache purge, feedback session, pattern pensee, anti-doublon.
 * Nouveautes : recompense spectateurs, grades RP progressifs, classement hebdomadaire.
 */
public class EnhancedRPHandler
{
	// =========================================================================
	// Cache (déclaré avant le bloc static pour éviter les forward references)
	// =========================================================================

	private static final Map<Integer, RPStats> _cache = new ConcurrentHashMap<>();

	// =========================================================================
	// Initialisation de la base de données
	// =========================================================================

	static
	{
		// --- Création / migration de la table DB ---
		try (Connection con = DatabaseFactory.getConnection();
			Statement stmt = con.createStatement())
		{
			stmt.executeUpdate(
				"CREATE TABLE IF NOT EXISTS `character_rp_stats` (" +
				"  `char_id` INT UNSIGNED NOT NULL," +
				"  `total_rp_messages` INT UNSIGNED NOT NULL DEFAULT 0," +
				"  `daily_count` INT UNSIGNED NOT NULL DEFAULT 0," +
				"  `weekly_bonus_used` TINYINT NOT NULL DEFAULT 0," +
				"  `weekly_messages` INT NOT NULL DEFAULT 0," +
				"  `last_reward` BIGINT UNSIGNED NOT NULL DEFAULT 0," +
				"  `last_weekly_reset` BIGINT UNSIGNED NOT NULL DEFAULT 0," +
				"  `quality_streak` INT NOT NULL DEFAULT 0," +
				"  `consecutive_with_audience` INT NOT NULL DEFAULT 0," +
				"  `last_message_with_audience` BIGINT UNSIGNED NOT NULL DEFAULT 0," +
				"  `item_rewards_today` INT NOT NULL DEFAULT 0," +
				"  `last_item_reward` BIGINT UNSIGNED NOT NULL DEFAULT 0," +
				"  `high_quality_count` INT NOT NULL DEFAULT 0," +
				"  PRIMARY KEY (`char_id`)" +
				") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"
			);
			// Migration douce : ajoute weekly_messages si colonne absente (serveurs existants)
			try
			{
				stmt.executeUpdate("ALTER TABLE `character_rp_stats` ADD COLUMN `weekly_messages` INT NOT NULL DEFAULT 0");
			}
			catch (Exception ignored) {}
		}
		catch (Exception e)
		{
			System.err.println("Erreur creation table character_rp_stats : " + e.getMessage());
		}

		// --- Enregistrement des écouteurs d'événements joueur ---
		// Purge du cache + sauvegarde synchrone à la déconnexion pour éviter les pertes de données.
		Containers.Players().addListener(new ConsumerEventListener(
			Containers.Players(),
			EventType.ON_PLAYER_LOGOUT,
			(Consumer<OnPlayerLogout>) event -> onPlayerLogout(event.getPlayer()),
			EnhancedRPHandler.class
		));

		// Pré-chargement des stats dès la connexion pour éviter un hit DB au 1er message.
		Containers.Players().addListener(new ConsumerEventListener(
			Containers.Players(),
			EventType.ON_PLAYER_LOGIN,
			(Consumer<OnPlayerLogin>) event ->
			{
				final Player p = event.getPlayer();
				_cache.computeIfAbsent(p.getObjectId(), id -> load(p));
			},
			EnhancedRPHandler.class
		));
	}

	// =========================================================================
	// Patterns de détection RP
	// =========================================================================

	private static final Pattern P_ACTION      = Pattern.compile("\\*([^\\*]{5,120})\\*");
	/** FIX : lookbehind/lookahead pour eviter les mots composes (peut-etre, c-a-d...) + 10 chars min */
	private static final Pattern P_THOUGHT     = Pattern.compile("(?<![\\p{L}\\d])-([^\\-]{10,120})-(?![\\p{L}\\d])");
	private static final Pattern P_DESCRIPTION = Pattern.compile("\\(([^\\)]{5,120})\\)");
	private static final Pattern P_DIALOGUE    = Pattern.compile("\"([^\"]{8,120})\"");
	private static final Pattern P_EMOTE       = Pattern.compile("\\[([^\\]]{3,80})\\]");
	private static final Pattern P_WORD        = Pattern.compile("\\b[\\p{L}]{3,}\\b");

	// =========================================================================
	// Configuration
	// =========================================================================

	public static class RPConfig
	{
		public static boolean ENABLED           = true;
		public static long    COOLDOWN_MS       = 5_000;
		public static int     MAX_DAILY         = 1000;
		public static int     MIN_WORDS         = 3;
		public static int     MAX_AUDIENCE      = 15;
		public static int     MAX_PLAYER_LEVEL  = 87;

		// Récompenses de base par palier de niveau
		public static long BASE_XP_TIER1 = 3_800;
		public static long BASE_XP_TIER2 = 5_600;
		public static long BASE_XP_TIER3 = 75_000;   // Niv 41-60 : XP augmenté pour rester significatif
		public static long BASE_XP_TIER4 = 200_000;  // Niv 61-75 : ~0.02% du niveau 70
		public static long BASE_XP_TIER5 = 400_000;  // Niv 76-87 : ~0.02% du niveau 80

		public static long BASE_SP_TIER1 = 2_400;
		public static long BASE_SP_TIER2 = 3_600;
		public static long BASE_SP_TIER3 = 50_000;
		public static long BASE_SP_TIER4 = 140_000;
		public static long BASE_SP_TIER5 = 280_000;

		// Bonus spéciaux
		public static double WEEKEND_MULTIPLIER   = 1.5;
		public static double QUALITY_STREAK_BONUS = 0.1;
		public static int    MAX_STREAK_BONUS     = 5;
		public static boolean ENABLE_BEGINNER_BONUS = true;

		// Récompense item (session RP avec audience)
		public static int  ITEM_REWARD_ID              = 46666;
		public static int  REQUIRED_RP_WITH_AUDIENCE   = 6;
		public static int  MIN_AUDIENCE_FOR_ITEM        = 2;
		public static int  MAX_DAILY_ITEM_REWARDS       = 2;
		public static long ITEM_REWARD_COOLDOWN         = 7_200_000L; // 2h
		public static long SESSION_TIMEOUT              = 600_000L;   // 10 min
		public static int  MIN_HIGH_QUALITY_FOR_ITEM    = 2;

		// --- NOUVEAU : Recompense spectateurs ---
		// Pourcentage des gains du RPeur reversé aux spectateurs (haute qualité uniquement)
		public static double AUDIENCE_REWARD_PCT      = 0.25; // 25% de ce que gagne le RPeur
		public static long   AUDIENCE_MIN_XP          = 1_000; // minimum garanti
		public static long   AUDIENCE_MIN_SP          = 500;

		// --- NOUVEAU : Grades RP ---
		// Seuils en nombre de messages totaux. 5 grades.
		public static int[]    RP_GRADE_THRESHOLDS = { 50, 200, 500, 1_000, 2_000 };
		public static String[] RP_GRADE_NAMES      = { "Ame Naissante", "Voix Reconnue", "Presence Marquante", "Figure Legendaire", "Legende d'Elmoreden" };
		// A partir de quel grade l'annonce est diffusee a tout le serveur (vs locale)
		public static int RP_GLOBAL_ANNOUNCE_FROM_GRADE = 3; // Presence Marquante+

		// --- NOUVEAU : Classement ---
		public static int LEADERBOARD_SIZE = 10;

		// Bonus hebdomadaire (FIX : desormais base sur messages de la semaine, pas total)
		public static long WEEKLY_BONUS_XP      = 25_000;
		public static long WEEKLY_BONUS_SP      = 22_000;
		public static int  MIN_WEEKLY_MESSAGES  = 25;

		// Mots interdits
		public static String[] FORBIDDEN =
		{
			"test", "lol", "mdr", "ptdr", "spam",
			"azerty", "qwerty", "aaaaa", "bbbbb", "cccc", "dddd", "eeee"
		};
	}

	// =========================================================================
	// Cache et stats
	// =========================================================================

	private static class RPStats
	{
		// Persisté en DB
		int  totalMessages           = 0;
		int  dailyCount              = 0;
		boolean weeklyBonusUsed      = false;
		int  weeklyMessages          = 0;  // FIX : compteur hebdomadaire dédié
		long lastReward              = 0;
		long lastWeeklyReset         = 0;
		int  qualityStreak           = 0;
		int  consecutiveWithAudience = 0;
		long lastMessageWithAudience = 0;
		int  itemRewardsToday        = 0;
		long lastItemReward          = 0;
		int  highQualityCount        = 0;

		// En mémoire uniquement (non persisté)
		String lastMessageHash = "";  // FIX anti-doublon
		int    rpGrade         = 0;   // grade courant, recalculé au chargement
	}

	// =========================================================================
	// Méthode principale
	// =========================================================================

	public static void process(Player player, String msg, ChatType chatType)
	{
		if (!RPConfig.ENABLED || (player.getLevel() > RPConfig.MAX_PLAYER_LEVEL))
		{
			return;
		}

		// Mots interdits
		final String lower = msg.toLowerCase();
		for (String forbidden : RPConfig.FORBIDDEN)
		{
			if (lower.contains(forbidden))
			{
				return;
			}
		}

		final RPStats stats = _cache.computeIfAbsent(player.getObjectId(), id -> load(player));
		final long now = System.currentTimeMillis();

		// FIX : reset hebdomadaire du COMPTEUR HEBDO + bonus
		if ((now - stats.lastWeeklyReset) > 604_800_000L)
		{
			stats.weeklyBonusUsed = false;
			stats.weeklyMessages  = 0; // reset du compteur hebdo
			stats.lastWeeklyReset = now;
		}

		// Reset quotidien du compteur de messages
		if ((stats.lastReward > 0) && isDifferentDay(stats.lastReward, now))
		{
			stats.dailyCount = 0;
		}

		// Reset quotidien pour les items
		if ((stats.lastItemReward > 0) && isDifferentDay(stats.lastItemReward, now))
		{
			stats.itemRewardsToday = 0;
		}

		// Cooldown
		if ((now - stats.lastReward) < RPConfig.COOLDOWN_MS)
		{
			return;
		}

		// Quota quotidien
		if (stats.dailyCount >= RPConfig.MAX_DAILY)
		{
			if ((now - stats.lastReward) > 300_000L)
			{
				player.sendMessage("[RP] Limite quotidienne atteinte (reset a minuit).");
			}
			stats.lastReward = now;
			return;
		}

		// FIX : anti-doublon (même message que le précédent)
		final String msgHash = Integer.toHexString(msg.trim().toLowerCase().hashCode());
		if (msgHash.equals(stats.lastMessageHash))
		{
			return;
		}
		stats.lastMessageHash = msgHash;

		// Analyse de la qualité
		final QualityAnalysis quality = analyzeMessage(msg);
		if (!quality.isValid)
		{
			stats.qualityStreak = 0;
			return;
		}

		// Calcul de l'audience
		final int radius = (chatType == ChatType.SHOUT) ? 2000 : 1200;
		final List<Player> audience = World.getInstance()
			.getVisibleObjectsInRange(player, Player.class, radius)
			.stream()
			.filter(p -> (p != player) && !p.isGM() && !p.isInOfflineMode() && !p.isDead())
			.limit(RPConfig.MAX_AUDIENCE)
			.collect(Collectors.toList());

		// Calcul et attribution des récompenses
		final RewardCalculation reward = calculateReward(player, quality, audience.size(), stats);
		player.addExpAndSp(reward.xp, reward.sp);

		// NOUVEAU : récompense des spectateurs (haute qualité uniquement)
		if (quality.isHighQuality && !audience.isEmpty())
		{
			rewardAudience(player, audience, reward);
		}

		// Feedback
		sendSimplifiedFeedback(player, reward, quality, audience.size(), stats);

		// Mise à jour des statistiques
		updateStats(player, stats, quality.isHighQuality, now);

		// NOUVEAU : vérification des grades RP
		checkRpGrade(player, stats);

		// Tracking session item
		trackItemRewardProgress(player, stats, quality, audience.size(), now);

		// Bonus hebdomadaire (FIX : utilise weeklyMessages)
		checkWeeklyBonus(player, stats);

		// Sauvegarde asynchrone
		ThreadPool.schedule(() -> save(player, stats), 2000);
	}

	// =========================================================================
	// Analyse de qualité
	// =========================================================================

	private static class QualityAnalysis
	{
		boolean isValid       = false;
		boolean isHighQuality = false;
		int     wordCount     = 0;
		int     rpElements    = 0;
		double  qualityScore  = 1.0;
	}

	private static QualityAnalysis analyzeMessage(String msg)
	{
		final QualityAnalysis a = new QualityAnalysis();

		final Matcher wordMatcher = P_WORD.matcher(msg);
		while (wordMatcher.find())
		{
			a.wordCount++;
		}

		a.rpElements += countMatches(P_ACTION, msg, 5);
		a.rpElements += countMatches(P_THOUGHT, msg, 10);
		a.rpElements += countMatches(P_DESCRIPTION, msg, 5);
		a.rpElements += countMatches(P_DIALOGUE, msg, 8);
		a.rpElements += countMatches(P_EMOTE, msg, 3);

		if ((a.wordCount >= RPConfig.MIN_WORDS) || (a.rpElements >= 1))
		{
			a.isValid = true;
		}
		if (!a.isValid)
		{
			return a;
		}

		double score = 1.0;

		if (a.wordCount >= 8)        score += 0.2;
		if (a.rpElements >= 2)       score += 0.3;
		else if (a.rpElements >= 1)  score += 0.1;
		if (msg.matches(".*[.!?...].*")) score += 0.1;
		if (hasExcessiveRepetition(msg)) score -= 0.3;
		if (msg.replaceAll("[^A-Z]", "").length() > (msg.length() * 0.3)) score -= 0.2;

		a.qualityScore  = Math.max(0.5, Math.min(2.0, score));
		a.isHighQuality = (score >= 1.3);

		return a;
	}

	// =========================================================================
	// Calcul des récompenses
	// =========================================================================

	private static class RewardCalculation
	{
		long   xp;
		long   sp;
		double totalMultiplier;
		String bonusDetails;
	}

	private static RewardCalculation calculateReward(Player player, QualityAnalysis quality, int audienceSize, RPStats stats)
	{
		final RewardCalculation reward = new RewardCalculation();

		final int    tier        = getLevelTier(player.getLevel());
		final long[] base        = getBaseRewards(tier);
		double       multiplier  = quality.qualityScore;
		final StringBuilder details = new StringBuilder();

		// Bonus audience
		final double audienceBonus = Math.min(audienceSize, RPConfig.MAX_AUDIENCE) * 0.08;
		multiplier += audienceBonus;
		if (audienceSize > 0)
		{
			details.append(String.format("Audience +%.0f%%, ", audienceBonus * 100));
		}

		// Bonus streak
		if (quality.isHighQuality && (stats.qualityStreak > 0))
		{
			final double streakBonus = Math.min(stats.qualityStreak * RPConfig.QUALITY_STREAK_BONUS,
				RPConfig.MAX_STREAK_BONUS * RPConfig.QUALITY_STREAK_BONUS);
			multiplier += streakBonus;
			details.append(String.format("Streak x%d +%.0f%%, ", stats.qualityStreak, streakBonus * 100));
		}

		// Bonus weekend
		if (isWeekend())
		{
			multiplier *= RPConfig.WEEKEND_MULTIPLIER;
			details.append("Weekend +50%, ");
		}

		// Bonus débutant
		if (RPConfig.ENABLE_BEGINNER_BONUS)
		{
			if (player.getLevel() <= 10)
			{
				multiplier *= 1.5;
				details.append("Debutant +50%, ");
			}
			else if (player.getLevel() <= 25)
			{
				multiplier *= 1.2;
				details.append("Bas niveau +20%, ");
			}
		}

		reward.xp             = Math.round(base[0] * multiplier);
		reward.sp             = Math.round(base[1] * multiplier);
		reward.totalMultiplier = multiplier;
		reward.bonusDetails   = details.toString().replaceAll(", $", "");

		return reward;
	}

	// =========================================================================
	// Récompense des spectateurs (NOUVEAU)
	// =========================================================================

	/**
	 * Donne une petite récompense aux joueurs qui assistent à une scène RP de haute qualité.
	 * Crée une dynamique sociale : les joueurs ont intérêt à rester regarder le RP.
	 */
	private static void rewardAudience(Player rper, List<Player> audience, RewardCalculation rperReward)
	{
		final long specXp = Math.max(RPConfig.AUDIENCE_MIN_XP, Math.round(rperReward.xp * RPConfig.AUDIENCE_REWARD_PCT));
		final long specSp = Math.max(RPConfig.AUDIENCE_MIN_SP, Math.round(rperReward.sp * RPConfig.AUDIENCE_REWARD_PCT));

		for (Player spectator : audience)
		{
			spectator.addExpAndSp(specXp, specSp);
			spectator.sendMessage(String.format(
				"[RP] +%,d XP / +%,d SP (scene de RP de %s)", specXp, specSp, rper.getName()));
		}
	}

	// =========================================================================
	// Grades RP (NOUVEAU)
	// =========================================================================

	/**
	 * Calcule le grade courant d'un joueur selon son nombre total de messages.
	 * Grade 0 = aucun, 1 à 5 = Ame Naissante → Legende d'Elmoreden.
	 */
	private static int computeGrade(int totalMessages)
	{
		for (int i = RPConfig.RP_GRADE_THRESHOLDS.length - 1; i >= 0; i--)
		{
			if (totalMessages >= RPConfig.RP_GRADE_THRESHOLDS[i])
			{
				return i + 1;
			}
		}
		return 0;
	}

	/**
	 * Vérifie si le joueur vient de franchir un seuil de grade.
	 * Annonce aux proches (et au serveur pour les hauts grades).
	 */
	private static void checkRpGrade(Player player, RPStats stats)
	{
		final int newGrade = computeGrade(stats.totalMessages);
		if (newGrade <= stats.rpGrade)
		{
			return;
		}

		// Nouveau grade atteint
		stats.rpGrade = newGrade;
		final String gradeName = RPConfig.RP_GRADE_NAMES[newGrade - 1];

		player.sendMessage("[RP] Felicitations ! Vous avez atteint le grade : " + gradeName + " !");

		final String announce = "[RP] " + player.getName() + " est desormais reconnu(e) comme " + gradeName + " !";

		if (newGrade >= RPConfig.RP_GLOBAL_ANNOUNCE_FROM_GRADE)
		{
			// Annonce serveur pour Barde et au-dessus
			Broadcast.toAllOnlinePlayers(new CreatureSay(null, ChatType.BATTLEFIELD, "Grades RP", announce));
		}
		else
		{
			// Annonce locale pour les petits grades
			for (Player nearby : World.getInstance().getVisibleObjectsInRange(player, Player.class, 1500))
			{
				nearby.sendMessage(announce);
			}
		}
	}

	// =========================================================================
	// Feedback joueur
	// =========================================================================

	private static void sendSimplifiedFeedback(Player player, RewardCalculation reward, QualityAnalysis quality, int audienceSize, RPStats stats)
	{
		player.sendMessage(String.format("[RP] +%,d XP / +%,d SP", reward.xp, reward.sp));

		if (quality.isHighQuality)
		{
			player.sendMessage("[RP] RP de qualite ! Streak: " + (stats.qualityStreak + 1));
		}

		final int remaining = RPConfig.MAX_DAILY - stats.dailyCount - 1;
		if (remaining == 5)
		{
			player.sendMessage("[RP] Plus que 5 messages RP aujourd'hui.");
		}
		else if (remaining == 1)
		{
			player.sendMessage("[RP] Dernier message RP recompense aujourd'hui !");
		}
	}

	// =========================================================================
	// Mise à jour des statistiques
	// =========================================================================

	private static void updateStats(Player player, RPStats stats, boolean wasHighQuality, long now)
	{
		stats.totalMessages++;
		stats.dailyCount++;
		stats.weeklyMessages++; // FIX : incrément du compteur hebdomadaire dédié
		stats.lastReward = now;

		if (wasHighQuality)
		{
			stats.qualityStreak = Math.min(stats.qualityStreak + 1, RPConfig.MAX_STREAK_BONUS);
		}
		else
		{
			stats.qualityStreak = 0;
		}
	}

	// =========================================================================
	// Tracking session item
	// =========================================================================

	private static void trackItemRewardProgress(Player player, RPStats stats, QualityAnalysis quality, int audienceSize, long now)
	{
		if (stats.itemRewardsToday >= RPConfig.MAX_DAILY_ITEM_REWARDS)
		{
			return;
		}

		if ((now - stats.lastItemReward) < RPConfig.ITEM_REWARD_COOLDOWN)
		{
			return;
		}

		if (audienceSize < RPConfig.MIN_AUDIENCE_FOR_ITEM)
		{
			return;
		}

		// Expiration de session
		if ((now - stats.lastMessageWithAudience) > RPConfig.SESSION_TIMEOUT)
		{
			if (stats.consecutiveWithAudience > 0)
			{
				player.sendMessage("[RP Session] Session expiree. Recommencez pour obtenir l'item.");
			}
			stats.consecutiveWithAudience = 0;
			stats.highQualityCount        = 0;
		}

		stats.lastMessageWithAudience = now;
		stats.consecutiveWithAudience++;

		if (quality.isHighQuality)
		{
			stats.highQualityCount++;
		}

		// FIX : feedback dynamique basé sur REQUIRED_RP_WITH_AUDIENCE (plus de valeurs hardcodées)
		final int required = RPConfig.REQUIRED_RP_WITH_AUDIENCE;
		final int current  = stats.consecutiveWithAudience;
		final int halfway  = required / 2;
		final int lastStep = required - 1;

		if (current == 1)
		{
			player.sendMessage("[RP Session] Session demarree ! (1/" + required + ")");
		}
		else if (current == halfway)
		{
			player.sendMessage("[RP Session] Mi-parcours (" + current + "/" + required +
				") - Qualite: " + stats.highQualityCount + "/" + current);
		}
		else if (current == lastStep)
		{
			player.sendMessage("[RP Session] Dernier message ! (" + current + "/" + required +
				") - Qualite: " + stats.highQualityCount + "/" + RPConfig.MIN_HIGH_QUALITY_FOR_ITEM + " requis");
		}

		// Objectif atteint
		if (current >= required)
		{
			if (stats.highQualityCount >= RPConfig.MIN_HIGH_QUALITY_FOR_ITEM)
			{
				grantItemReward(player, stats, now);
			}
			else
			{
				player.sendMessage("[RP] Objectif atteint mais qualite insuffisante (" +
					stats.highQualityCount + "/" + RPConfig.MIN_HIGH_QUALITY_FOR_ITEM + " requis).");
			}
			stats.consecutiveWithAudience = 0;
			stats.highQualityCount        = 0;
		}
	}

	private static void grantItemReward(Player player, RPStats stats, long now)
	{
		player.addItem(ItemProcessType.REWARD, RPConfig.ITEM_REWARD_ID, 1, player, true);
		player.sendMessage("[RP] RECOMPENSE : item recu pour votre session RP de qualite !");

		stats.itemRewardsToday++;
		stats.lastItemReward = now;

		if (stats.itemRewardsToday < RPConfig.MAX_DAILY_ITEM_REWARDS)
		{
			player.sendMessage("[RP] Prochaine recompense dans " + (RPConfig.ITEM_REWARD_COOLDOWN / 60_000) + " minutes.");
		}
	}

	// =========================================================================
	// Bonus hebdomadaire (FIX)
	// =========================================================================

	/**
	 * FIX : utilise stats.weeklyMessages (compteur de la semaine uniquement)
	 * au lieu de stats.totalMessages (compteur cumulatif depuis la creation).
	 */
	private static void checkWeeklyBonus(Player player, RPStats stats)
	{
		if (!stats.weeklyBonusUsed && (stats.weeklyMessages >= RPConfig.MIN_WEEKLY_MESSAGES))
		{
			stats.weeklyBonusUsed = true;
			player.addExpAndSp(RPConfig.WEEKLY_BONUS_XP, RPConfig.WEEKLY_BONUS_SP);
			player.sendMessage(String.format("[RP] BONUS HEBDO ! +%,d XP / +%,d SP", RPConfig.WEEKLY_BONUS_XP, RPConfig.WEEKLY_BONUS_SP));
		}
	}

	// =========================================================================
	// Gestion du cycle de vie du joueur (NOUVEAU)
	// =========================================================================

	/**
	 * A appeler depuis l'evenement onPlayerLogout.
	 * Supprime du cache et sauvegarde de maniere synchrone pour ne perdre aucune donnee.
	 */
	public static void onPlayerLogout(Player player)
	{
		final RPStats stats = _cache.remove(player.getObjectId());
		if (stats != null)
		{
			save(player, stats); // save synchrone a la deconnexion
		}
	}

	// =========================================================================
	// Classement hebdomadaire (NOUVEAU)
	// =========================================================================

	/**
	 * Affiche le classement des joueurs par messages RP cette semaine.
	 * A exposer via commande .rp top ou NPC.
	 */
	public static void showLeaderboard(Player player)
	{
		player.sendMessage("=== Classement RP - Cette semaine ===");

		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"SELECT r.char_id, r.weekly_messages, r.total_rp_messages, c.char_name " +
				"FROM character_rp_stats r " +
				"LEFT JOIN characters c ON c.charId = r.char_id " +
				"ORDER BY r.weekly_messages DESC " +
				"LIMIT ?"))
		{
			ps.setInt(1, RPConfig.LEADERBOARD_SIZE);
			try (ResultSet rs = ps.executeQuery())
			{
				int rank = 1;
				boolean found = false;

				while (rs.next())
				{
					found = true;
					final String name     = rs.getString("char_name");
					final int    weekly   = rs.getInt("weekly_messages");
					final int    total    = rs.getInt("total_rp_messages");
					final int    grade    = computeGrade(total);
					final String gradeTxt = (grade > 0) ? " [" + RPConfig.RP_GRADE_NAMES[grade - 1] + "]" : "";
					final String prefix   = (rank == 1) ? ">>" : "  ";

					player.sendMessage(String.format("%s %d. %s%s - %d msg cette semaine",
						prefix, rank, (name != null ? name : "?"), gradeTxt, weekly));
					rank++;
				}
				if (!found)
				{
					player.sendMessage("  Aucun classement disponible.");
				}
			}
		}
		catch (Exception e)
		{
			player.sendMessage("[RP] Erreur chargement classement.");
		}

		player.sendMessage("=====================================");
	}

	// =========================================================================
	// Commandes de stats et admin
	// =========================================================================

	public static void showRPStats(Player player)
	{
		final RPStats stats = _cache.computeIfAbsent(player.getObjectId(), id -> load(player));
		final long now  = System.currentTimeMillis();
		final int  tier = getLevelTier(player.getLevel());

		player.sendMessage("=== Stats RP ===");
		player.sendMessage("Messages total : " + stats.totalMessages);
		player.sendMessage("Cette semaine  : " + stats.weeklyMessages + " / " + RPConfig.MIN_WEEKLY_MESSAGES + " (bonus hebdo)");
		player.sendMessage("Aujourd'hui    : " + stats.dailyCount + "/" + RPConfig.MAX_DAILY);
		player.sendMessage("Palier         : Tier " + tier + " (niv. " + player.getLevel() + ")");

		// Grade RP
		if (stats.rpGrade > 0)
		{
			player.sendMessage("Grade RP       : " + RPConfig.RP_GRADE_NAMES[stats.rpGrade - 1]);
		}
		else
		{
			final int toNext = RPConfig.RP_GRADE_THRESHOLDS[0] - stats.totalMessages;
			player.sendMessage("Grade RP       : Aucun (encore " + Math.max(0, toNext) + " messages pour " + RPConfig.RP_GRADE_NAMES[0] + ")");
		}
		if (stats.rpGrade < RPConfig.RP_GRADE_THRESHOLDS.length)
		{
			final int toNext = RPConfig.RP_GRADE_THRESHOLDS[stats.rpGrade] - stats.totalMessages;
			if (toNext > 0)
			{
				player.sendMessage("  -> Prochain grade dans " + toNext + " messages");
			}
		}

		// Reset quotidien
		if (stats.dailyCount >= RPConfig.MAX_DAILY)
		{
			final long nextMidnight    = getStartOfDay(now) + 86_400_000L;
			final long hoursUntilReset = (nextMidnight - now) / 3_600_000L;
			final long minsUntilReset  = ((nextMidnight - now) % 3_600_000L) / 60_000L;
			player.sendMessage("Reset dans     : " + hoursUntilReset + "h" + minsUntilReset + "min");
		}

		player.sendMessage("Streak qualite : " + stats.qualityStreak);

		// Session item
		player.sendMessage("");
		player.sendMessage("=== Session Item ===");
		if (stats.consecutiveWithAudience > 0)
		{
			final long timeSince       = now - stats.lastMessageWithAudience;
			final long minutesLeft     = (RPConfig.SESSION_TIMEOUT - timeSince) / 60_000;
			if (timeSince > RPConfig.SESSION_TIMEOUT)
			{
				player.sendMessage("Session : expiree (envoyez un message pour relancer)");
			}
			else
			{
				player.sendMessage("Progression : " + stats.consecutiveWithAudience + "/" + RPConfig.REQUIRED_RP_WITH_AUDIENCE);
				player.sendMessage("Qualite     : " + stats.highQualityCount + "/" + RPConfig.MIN_HIGH_QUALITY_FOR_ITEM + " requis");
				player.sendMessage("Expire dans : " + Math.max(0, minutesLeft) + " min");
			}
		}
		else
		{
			player.sendMessage("Aucune session en cours");
			player.sendMessage("RP devant " + RPConfig.MIN_AUDIENCE_FOR_ITEM + "+ personnes pour commencer");
		}

		// Items
		player.sendMessage("");
		player.sendMessage("=== Items Reçus ===");
		player.sendMessage("Aujourd'hui : " + stats.itemRewardsToday + "/" + RPConfig.MAX_DAILY_ITEM_REWARDS);
		if (stats.itemRewardsToday < RPConfig.MAX_DAILY_ITEM_REWARDS)
		{
			final long timeSinceItem = now - stats.lastItemReward;
			if (timeSinceItem < RPConfig.ITEM_REWARD_COOLDOWN)
			{
				player.sendMessage("Prochain item dans : " + ((RPConfig.ITEM_REWARD_COOLDOWN - timeSinceItem) / 60_000) + " min");
			}
			else
			{
				player.sendMessage("Prochain item : disponible !");
			}
		}
		else
		{
			final long next  = getStartOfDay(now) + 86_400_000L;
			final long h     = (next - now) / 3_600_000L;
			final long m     = ((next - now) % 3_600_000L) / 60_000L;
			player.sendMessage("Limite atteinte - Reset dans : " + h + "h" + m + "min");
		}

		// Bonus hebdo
		player.sendMessage("");
		player.sendMessage("=== Bonus Hebdo ===");
		if (!stats.weeklyBonusUsed)
		{
			final int needed = Math.max(0, RPConfig.MIN_WEEKLY_MESSAGES - stats.weeklyMessages);
			player.sendMessage(needed == 0 ? "Bonus disponible !" : "Encore " + needed + " messages requis cette semaine");
		}
		else
		{
			player.sendMessage("Deja recupere cette semaine");
		}

		if (player.getLevel() > RPConfig.MAX_PLAYER_LEVEL)
		{
			player.sendMessage("");
			player.sendMessage("[!] Niveau trop eleve (max " + RPConfig.MAX_PLAYER_LEVEL + ")");
		}

		player.sendMessage("================");
	}

	public static void resetSession(Player player)
	{
		final RPStats stats = _cache.get(player.getObjectId());
		if (stats != null)
		{
			stats.consecutiveWithAudience = 0;
			stats.highQualityCount        = 0;
			stats.lastMessageWithAudience = 0;
			player.sendMessage("[RP] Session reinitalisee.");
			save(player, stats);
		}
		else
		{
			player.sendMessage("[RP] Aucune session a reinitialiser.");
		}
	}

	public static void resetDailyRewards(Player player)
	{
		final RPStats stats = _cache.get(player.getObjectId());
		if (stats != null)
		{
			stats.dailyCount       = 0;
			stats.itemRewardsToday = 0;
			player.sendMessage("[RP] Recompenses quotidiennes reinitialisees.");
			save(player, stats);
		}
	}

	public static void showConfig(Player player)
	{
		player.sendMessage("=== Config Systeme RP ===");
		player.sendMessage("Active     : " + (RPConfig.ENABLED ? "OUI" : "NON"));
		player.sendMessage("Niveau max : " + RPConfig.MAX_PLAYER_LEVEL);
		player.sendMessage("Cooldown   : " + (RPConfig.COOLDOWN_MS / 1000) + "s");
		player.sendMessage("Max/jour   : " + RPConfig.MAX_DAILY);
		player.sendMessage("");
		player.sendMessage("=== Recompenses par Palier ===");
		player.sendMessage("Tier 1 (1-20)   : " + RPConfig.BASE_XP_TIER1 + " XP / " + RPConfig.BASE_SP_TIER1 + " SP");
		player.sendMessage("Tier 2 (21-40)  : " + RPConfig.BASE_XP_TIER2 + " XP / " + RPConfig.BASE_SP_TIER2 + " SP");
		player.sendMessage("Tier 3 (41-60)  : " + RPConfig.BASE_XP_TIER3 + " XP / " + RPConfig.BASE_SP_TIER3 + " SP");
		player.sendMessage("Tier 4 (61-75)  : " + RPConfig.BASE_XP_TIER4 + " XP / " + RPConfig.BASE_SP_TIER4 + " SP");
		player.sendMessage("Tier 5 (76-87)  : " + RPConfig.BASE_XP_TIER5 + " XP / " + RPConfig.BASE_SP_TIER5 + " SP");
		player.sendMessage("");
		player.sendMessage("=== Spectateurs ===");
		player.sendMessage("Part reversee    : " + (int) (RPConfig.AUDIENCE_REWARD_PCT * 100) + "% des gains du RPeur");
		player.sendMessage("Minimum XP/SP    : " + RPConfig.AUDIENCE_MIN_XP + " XP / " + RPConfig.AUDIENCE_MIN_SP + " SP");
		player.sendMessage("");
		player.sendMessage("=== Grades RP ===");
		for (int i = 0; i < RPConfig.RP_GRADE_THRESHOLDS.length; i++)
		{
			player.sendMessage("  " + RPConfig.RP_GRADE_NAMES[i] + " : " + RPConfig.RP_GRADE_THRESHOLDS[i] + " messages");
		}
		player.sendMessage("Annonce globale  : grade " + RPConfig.RP_GLOBAL_ANNOUNCE_FROM_GRADE + "+ (" +
			RPConfig.RP_GRADE_NAMES[RPConfig.RP_GLOBAL_ANNOUNCE_FROM_GRADE - 1] + "+)");
		player.sendMessage("");
		player.sendMessage("=== Config Item ===");
		player.sendMessage("Item ID          : " + RPConfig.ITEM_REWARD_ID);
		player.sendMessage("Messages requis  : " + RPConfig.REQUIRED_RP_WITH_AUDIENCE);
		player.sendMessage("Audience min     : " + RPConfig.MIN_AUDIENCE_FOR_ITEM);
		player.sendMessage("Qualite requise  : " + RPConfig.MIN_HIGH_QUALITY_FOR_ITEM + "/" + RPConfig.REQUIRED_RP_WITH_AUDIENCE);
		player.sendMessage("Max items/jour   : " + RPConfig.MAX_DAILY_ITEM_REWARDS);
		player.sendMessage("Cooldown items   : " + (RPConfig.ITEM_REWARD_COOLDOWN / 60_000) + " min");
		player.sendMessage("Timeout session  : " + (RPConfig.SESSION_TIMEOUT / 60_000) + " min");
		player.sendMessage("=====================");
	}

	// =========================================================================
	// Utilitaires
	// =========================================================================

	private static int getLevelTier(int level)
	{
		if (level <= 20) return 1;
		if (level <= 40) return 2;
		if (level <= 60) return 3;
		if (level <= 75) return 4;
		return 5;
	}

	private static long[] getBaseRewards(int tier)
	{
		switch (tier)
		{
			case 1:  return new long[] { RPConfig.BASE_XP_TIER1, RPConfig.BASE_SP_TIER1 };
			case 2:  return new long[] { RPConfig.BASE_XP_TIER2, RPConfig.BASE_SP_TIER2 };
			case 3:  return new long[] { RPConfig.BASE_XP_TIER3, RPConfig.BASE_SP_TIER3 };
			case 4:  return new long[] { RPConfig.BASE_XP_TIER4, RPConfig.BASE_SP_TIER4 };
			case 5:  return new long[] { RPConfig.BASE_XP_TIER5, RPConfig.BASE_SP_TIER5 };
			default: return new long[] { RPConfig.BASE_XP_TIER1, RPConfig.BASE_SP_TIER1 };
		}
	}

	private static long getStartOfDay(long timestamp)
	{
		final java.util.Calendar cal = java.util.Calendar.getInstance();
		cal.setTimeInMillis(timestamp);
		cal.set(java.util.Calendar.HOUR_OF_DAY, 0);
		cal.set(java.util.Calendar.MINUTE, 0);
		cal.set(java.util.Calendar.SECOND, 0);
		cal.set(java.util.Calendar.MILLISECOND, 0);
		return cal.getTimeInMillis();
	}

	private static boolean isDifferentDay(long t1, long t2)
	{
		return getStartOfDay(t1) != getStartOfDay(t2);
	}

	private static boolean isWeekend()
	{
		final java.util.Calendar cal = java.util.Calendar.getInstance();
		final int day = cal.get(java.util.Calendar.DAY_OF_WEEK);
		return (day == java.util.Calendar.SATURDAY) || (day == java.util.Calendar.SUNDAY);
	}

	private static int countMatches(Pattern pattern, String text, int minLength)
	{
		int count = 0;
		final Matcher matcher = pattern.matcher(text);
		while (matcher.find())
		{
			if (matcher.group(1).trim().length() >= minLength) count++;
		}
		return count;
	}

	private static boolean hasExcessiveRepetition(String msg)
	{
		final Map<String, Integer> wordCount = new HashMap<>();
		for (String word : msg.toLowerCase().split("\\s+"))
		{
			if (word.length() > 3)
			{
				final int count = wordCount.getOrDefault(word, 0) + 1;
				wordCount.put(word, count);
				if (count > 2) return true;
			}
		}
		return false;
	}

	// =========================================================================
	// Persistance
	// =========================================================================

	private static RPStats load(Player p)
	{
		final RPStats stats = new RPStats();
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"SELECT total_rp_messages, daily_count, weekly_bonus_used, weekly_messages, " +
				"last_reward, last_weekly_reset, quality_streak, consecutive_with_audience, " +
				"last_message_with_audience, item_rewards_today, last_item_reward, high_quality_count " +
				"FROM character_rp_stats WHERE char_id = ?"))
		{
			ps.setInt(1, p.getObjectId());
			try (ResultSet rs = ps.executeQuery())
			{
				if (rs.next())
				{
					stats.totalMessages           = rs.getInt("total_rp_messages");
					stats.dailyCount              = rs.getInt("daily_count");
					stats.weeklyBonusUsed         = rs.getBoolean("weekly_bonus_used");
					stats.weeklyMessages          = rs.getInt("weekly_messages");
					stats.lastReward              = rs.getLong("last_reward");
					stats.lastWeeklyReset         = rs.getLong("last_weekly_reset");
					stats.qualityStreak           = rs.getInt("quality_streak");
					stats.consecutiveWithAudience = rs.getInt("consecutive_with_audience");
					stats.lastMessageWithAudience = rs.getLong("last_message_with_audience");
					stats.itemRewardsToday        = rs.getInt("item_rewards_today");
					stats.lastItemReward          = rs.getLong("last_item_reward");
					stats.highQualityCount        = rs.getInt("high_quality_count");
				}
			}
		}
		catch (Exception e)
		{
			System.err.println("[RP] Erreur chargement stats " + p.getName() + " : " + e.getMessage());
		}

		// Calcul du grade en mémoire depuis le total persisté
		stats.rpGrade = computeGrade(stats.totalMessages);
		return stats;
	}

	private static void save(Player p, RPStats stats)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(
				"INSERT INTO character_rp_stats " +
				"(char_id, total_rp_messages, daily_count, weekly_bonus_used, weekly_messages, " +
				"last_reward, last_weekly_reset, quality_streak, consecutive_with_audience, " +
				"last_message_with_audience, item_rewards_today, last_item_reward, high_quality_count) " +
				"VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?) " +
				"ON DUPLICATE KEY UPDATE " +
				"total_rp_messages = VALUES(total_rp_messages), " +
				"daily_count = VALUES(daily_count), " +
				"weekly_bonus_used = VALUES(weekly_bonus_used), " +
				"weekly_messages = VALUES(weekly_messages), " +
				"last_reward = VALUES(last_reward), " +
				"last_weekly_reset = VALUES(last_weekly_reset), " +
				"quality_streak = VALUES(quality_streak), " +
				"consecutive_with_audience = VALUES(consecutive_with_audience), " +
				"last_message_with_audience = VALUES(last_message_with_audience), " +
				"item_rewards_today = VALUES(item_rewards_today), " +
				"last_item_reward = VALUES(last_item_reward), " +
				"high_quality_count = VALUES(high_quality_count)"))
		{
			ps.setInt(1,     p.getObjectId());
			ps.setInt(2,     stats.totalMessages);
			ps.setInt(3,     stats.dailyCount);
			ps.setBoolean(4, stats.weeklyBonusUsed);
			ps.setInt(5,     stats.weeklyMessages);
			ps.setLong(6,    stats.lastReward);
			ps.setLong(7,    stats.lastWeeklyReset);
			ps.setInt(8,     stats.qualityStreak);
			ps.setInt(9,     stats.consecutiveWithAudience);
			ps.setLong(10,   stats.lastMessageWithAudience);
			ps.setInt(11,    stats.itemRewardsToday);
			ps.setLong(12,   stats.lastItemReward);
			ps.setInt(13,    stats.highQualityCount);
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			System.err.println("[RP] Erreur sauvegarde stats " + p.getName() + " : " + e.getMessage());
		}
	}
}
