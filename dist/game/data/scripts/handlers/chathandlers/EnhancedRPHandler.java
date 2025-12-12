package handlers.chathandlers;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.l2jmobius.commons.database.DatabaseFactory;
import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.network.enums.ChatType;

/**
 * Système RP Optimisé - Encouragement du roleplay pour tous les niveaux Version avec paliers progressifs et récompense item pour sessions RP de qualité
 */
public class EnhancedRPHandler
{
	// Création de la table avec nouveaux champs pour tracking item rewards
	static
	{
		try (Connection con = DatabaseFactory.getConnection();
			Statement stmt = con.createStatement())
		{
			stmt.executeUpdate("CREATE TABLE IF NOT EXISTS `character_rp_stats` (" + "`char_id` INT UNSIGNED NOT NULL, " + "`total_rp_messages` INT UNSIGNED NOT NULL DEFAULT 0, " + "`daily_count` INT UNSIGNED NOT NULL DEFAULT 0, " + "`weekly_bonus_used` TINYINT NOT NULL DEFAULT 0, " + "`last_reward` BIGINT UNSIGNED NOT NULL DEFAULT 0, " + "`last_weekly_reset` BIGINT UNSIGNED NOT NULL DEFAULT 0, " + "`quality_streak` INT NOT NULL DEFAULT 0, " + "`consecutive_with_audience` INT NOT NULL DEFAULT 0, " + "`last_message_with_audience` BIGINT UNSIGNED NOT NULL DEFAULT 0, " + "`item_rewards_today` INT NOT NULL DEFAULT 0, " + "`last_item_reward` BIGINT UNSIGNED NOT NULL DEFAULT 0, " + "`high_quality_count` INT NOT NULL DEFAULT 0, " + "PRIMARY KEY (`char_id`)" + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;");
		}
		catch (Exception e)
		{
			System.err.println("Erreur création table character_rp_stats : " + e.getMessage());
		}
	}
	
	// Patterns pour détecter différents types de RP
	private static final Pattern P_ACTION = Pattern.compile("\\*([^\\*]{5,120})\\*");
	private static final Pattern P_THOUGHT = Pattern.compile("\\-([^\\-]{5,120})\\-");
	private static final Pattern P_DESCRIPTION = Pattern.compile("\\(([^\\)]{5,120})\\)");
	private static final Pattern P_DIALOGUE = Pattern.compile("\"([^\"]{8,120})\"");
	private static final Pattern P_EMOTE = Pattern.compile("\\[([^\\]]{3,80})\\]");
	
	// Pattern pour mots significatifs
	private static final Pattern P_WORD = Pattern.compile("\\b[\\p{L}]{3,}\\b");
	
	public static class RPConfig
	{
		// Configuration générale
		public static boolean ENABLED = true;
		public static long COOLDOWN_MS = 5_000; // 5 secondes entre récompenses
		public static int MAX_DAILY = 1000; // Limite quotidienne
		public static int MIN_WORDS = 3; // Minimum de mots requis
		public static int MAX_AUDIENCE = 15; // Audience maximale comptée
		
		// Niveau maximum pour bénéficier du système
		public static int MAX_PLAYER_LEVEL = 87;
		
		// Récompenses de base par paliers de niveau
		public static long BASE_XP_TIER1 = 3800; // Niveaux 1-20
		public static long BASE_XP_TIER2 = 5600; // Niveaux 21-40
		public static long BASE_XP_TIER3 = 9500; // Niveaux 41-60
		public static long BASE_XP_TIER4 = 18000; // Niveaux 61-75
		public static long BASE_XP_TIER5 = 32000; // Niveaux 76-87
		
		public static long BASE_SP_TIER1 = 2400; // Niveaux 1-20
		public static long BASE_SP_TIER2 = 3600; // Niveaux 21-40
		public static long BASE_SP_TIER3 = 6500; // Niveaux 41-60
		public static long BASE_SP_TIER4 = 12000; // Niveaux 61-75
		public static long BASE_SP_TIER5 = 20000; // Niveaux 76-87
		
		// Bonus spéciaux
		public static double WEEKEND_MULTIPLIER = 1.5; // Bonus weekend
		public static double QUALITY_STREAK_BONUS = 0.1; // +10% par message de qualité consécutif
		public static int MAX_STREAK_BONUS = 5; // Maximum 50% de bonus
		
		// Bonus débutant progressif (diminue avec le niveau)
		public static boolean ENABLE_BEGINNER_BONUS = true;
		
		// Configuration récompense item
		public static int ITEM_REWARD_ID = 46666; // ID de l'item à donner
		public static int REQUIRED_RP_WITH_AUDIENCE = 6; // Nombre de messages RP requis
		public static int MIN_AUDIENCE_FOR_ITEM = 2; // Audience minimale requise
		public static int MAX_DAILY_ITEM_REWARDS = 2; // Maximum d'items par jour
		public static long ITEM_REWARD_COOLDOWN = 7_200_000L; // 2 heures entre items (en ms)
		public static long SESSION_TIMEOUT = 600_000L; // 10 minutes max entre messages (en ms)
		public static int MIN_HIGH_QUALITY_FOR_ITEM = 2; // 6/10 messages doivent être de haute qualité
		
		// Mots/phrases interdits
		public static String[] FORBIDDEN =
		{
			"test",
			"lol",
			"mdr",
			"ptdr",
			"spam",
			"azerty",
			"qwerty",
			"aaaaa",
			"bbbbb",
			"cccc",
			"dddd",
			"eeee"
		};
		
		// Récompenses spéciales hebdomadaires
		public static long WEEKLY_BONUS_XP = 25000;
		public static long WEEKLY_BONUS_SP = 22000;
		public static int MIN_WEEKLY_MESSAGES = 25; // Messages RP requis pour le bonus hebdo
	}
	
	private static final Map<Integer, RPStats> _cache = new ConcurrentHashMap<>();
	
	private static class RPStats
	{
		int totalMessages = 0;
		int dailyCount = 0;
		boolean weeklyBonusUsed = false;
		long lastReward = 0;
		long lastWeeklyReset = 0;
		int qualityStreak = 0;
		
		// Nouveaux champs pour tracking item rewards
		int consecutiveWithAudience = 0;
		long lastMessageWithAudience = 0;
		int itemRewardsToday = 0;
		long lastItemReward = 0;
		int highQualityCount = 0;
	}
	
	/**
	 * Obtient le début du jour actuel (minuit) en millisecondes
	 * @param timestamp
	 * @return
	 */
	private static long getStartOfDay(long timestamp)
	{
		java.util.Calendar cal = java.util.Calendar.getInstance();
		cal.setTimeInMillis(timestamp);
		cal.set(java.util.Calendar.HOUR_OF_DAY, 0);
		cal.set(java.util.Calendar.MINUTE, 0);
		cal.set(java.util.Calendar.SECOND, 0);
		cal.set(java.util.Calendar.MILLISECOND, 0);
		return cal.getTimeInMillis();
	}
	
	/**
	 * Vérifie si deux timestamps sont dans des jours différents
	 * @param timestamp1
	 * @param timestamp2
	 * @return
	 */
	private static boolean isDifferentDay(long timestamp1, long timestamp2)
	{
		return getStartOfDay(timestamp1) != getStartOfDay(timestamp2);
	}
	
	/**
	 * Obtient le palier de niveau du joueur pour calculer les récompenses
	 * @param level
	 * @return
	 */
	private static int getLevelTier(int level)
	{
		if (level <= 20)
		{
			return 1;
		}
		if (level <= 40)
		{
			return 2;
		}
		if (level <= 60)
		{
			return 3;
		}
		if (level <= 75)
		{
			return 4;
		}
		return 5; // 76-87
	}
	
	/**
	 * Obtient les récompenses de base selon le palier
	 * @param tier
	 * @return
	 */
	private static long[] getBaseRewards(int tier)
	{
		switch (tier)
		{
			case 1:
				return new long[]
				{
					RPConfig.BASE_XP_TIER1,
					RPConfig.BASE_SP_TIER1
				};
			case 2:
				return new long[]
				{
					RPConfig.BASE_XP_TIER2,
					RPConfig.BASE_SP_TIER2
				};
			case 3:
				return new long[]
				{
					RPConfig.BASE_XP_TIER3,
					RPConfig.BASE_SP_TIER3
				};
			case 4:
				return new long[]
				{
					RPConfig.BASE_XP_TIER4,
					RPConfig.BASE_SP_TIER4
				};
			case 5:
				return new long[]
				{
					RPConfig.BASE_XP_TIER5,
					RPConfig.BASE_SP_TIER5
				};
			default:
				return new long[]
				{
					RPConfig.BASE_XP_TIER1,
					RPConfig.BASE_SP_TIER1
				};
		}
	}
	
	public static void process(Player player, String msg, ChatType chatType)
	{
		if (!RPConfig.ENABLED || (player.getLevel() > RPConfig.MAX_PLAYER_LEVEL))
		{
			return;
		}
		
		// Vérification des mots interdits
		String lower = msg.toLowerCase();
		for (String forbidden : RPConfig.FORBIDDEN)
		{
			if (lower.contains(forbidden))
			{
				return;
			}
		}
		
		RPStats stats = _cache.computeIfAbsent(player.getObjectId(), id -> load(player));
		long now = System.currentTimeMillis();
		
		// Reset hebdomadaire (7 jours)
		if ((now - stats.lastWeeklyReset) > 604_800_000L)
		{
			stats.weeklyBonusUsed = false;
			stats.lastWeeklyReset = now;
		}
		
		// Reset quotidien basé sur le changement de jour (minuit)
		if ((stats.lastReward > 0) && isDifferentDay(stats.lastReward, now))
		{
			stats.dailyCount = 0;
		}
		
		// Reset quotidien pour les items
		if ((stats.lastItemReward > 0) && isDifferentDay(stats.lastItemReward, now))
		{
			stats.itemRewardsToday = 0;
		}
		
		// Vérification du cooldown
		if ((now - stats.lastReward) < RPConfig.COOLDOWN_MS)
		{
			return;
		}
		
		// Vérification quota quotidien
		if (stats.dailyCount >= RPConfig.MAX_DAILY)
		{
			// Message simplifié - seulement si pas encore affiché récemment
			if ((now - stats.lastReward) > 300_000L) // Afficher max toutes les 5 min
			{
				player.sendMessage("[RP] Limite quotidienne atteinte (reset à minuit).");
			}
			stats.lastReward = now;
			return;
		}
		
		// Analyse de la qualité du message
		QualityAnalysis quality = analyzeMessage(msg);
		
		if (!quality.isValid)
		{
			// Reset du streak si message invalide (silencieux)
			stats.qualityStreak = 0;
			return;
		}
		
		// Calcul de l'audience
		int radius = (chatType == ChatType.SHOUT) ? 2000 : 1200;
		List<Player> audience = World.getInstance().getVisibleObjectsInRange(player, Player.class, radius).stream().filter(p -> (p != player) && !p.isGM() && !p.isInOfflineMode() && !p.isDead()).limit(RPConfig.MAX_AUDIENCE).collect(Collectors.toList());
		
		// Calcul des récompenses
		RewardCalculation reward = calculateReward(player, quality, audience.size(), stats);
		
		// Attribution des gains
		player.addExpAndSp(reward.xp, reward.sp);
		
		// Messages de feedback simplifiés
		sendSimplifiedFeedback(player, reward, quality, audience.size(), stats);
		
		// Mise à jour des statistiques
		updateStats(player, stats, quality.isHighQuality, now);
		
		// Tracking pour récompense item
		trackItemRewardProgress(player, stats, quality, audience.size(), now);
		
		// Vérification bonus hebdomadaire
		checkWeeklyBonus(player, stats);
		
		// Sauvegarde asynchrone
		ThreadPool.schedule(() -> save(player, stats), 2000);
	}
	
	private static class QualityAnalysis
	{
		boolean isValid = false;
		boolean isHighQuality = false;
		int wordCount = 0;
		int rpElements = 0;
		double qualityScore = 1.0;
	}
	
	private static QualityAnalysis analyzeMessage(String msg)
	{
		QualityAnalysis analysis = new QualityAnalysis();
		
		// Comptage des mots
		Matcher wordMatcher = P_WORD.matcher(msg);
		while (wordMatcher.find())
		{
			analysis.wordCount++;
		}
		
		// Comptage des éléments RP
		analysis.rpElements += countMatches(P_ACTION, msg, 5);
		analysis.rpElements += countMatches(P_THOUGHT, msg, 5);
		analysis.rpElements += countMatches(P_DESCRIPTION, msg, 5);
		analysis.rpElements += countMatches(P_DIALOGUE, msg, 8);
		analysis.rpElements += countMatches(P_EMOTE, msg, 3);
		
		// Validation de base
		if ((analysis.wordCount >= RPConfig.MIN_WORDS) || (analysis.rpElements >= 1))
		{
			analysis.isValid = true;
		}
		
		if (!analysis.isValid)
		{
			return analysis;
		}
		
		// Calcul du score de qualité
		double score = 1.0;
		
		// Bonus pour la longueur appropriée
		if (analysis.wordCount >= 8)
		{
			score += 0.2;
		}
		
		// Bonus pour les éléments RP multiples
		if (analysis.rpElements >= 2)
		{
			score += 0.3;
		}
		else if (analysis.rpElements >= 1)
		{
			score += 0.1;
		}
		
		// Bonus pour ponctuation
		if (msg.matches(".*[.!?…].*"))
		{
			score += 0.1;
		}
		
		// Malus pour répétitions excessives
		if (hasExcessiveRepetition(msg))
		{
			score -= 0.3;
		}
		
		// Malus pour majuscules excessives
		if (msg.replaceAll("[^A-Z]", "").length() > (msg.length() * 0.3))
		{
			score -= 0.2;
		}
		
		analysis.qualityScore = Math.max(0.5, Math.min(2.0, score));
		analysis.isHighQuality = score >= 1.3;
		
		return analysis;
	}
	
	private static class RewardCalculation
	{
		long xp;
		long sp;
		double totalMultiplier;
		String bonusDetails;
	}
	
	private static RewardCalculation calculateReward(Player player, QualityAnalysis quality, int audienceSize, RPStats stats)
	{
		RewardCalculation reward = new RewardCalculation();
		
		// Récupération des récompenses de base selon le palier
		int tier = getLevelTier(player.getLevel());
		long[] baseRewards = getBaseRewards(tier);
		long baseXp = baseRewards[0];
		long baseSp = baseRewards[1];
		
		// Multiplicateur de base (qualité du message)
		double multiplier = quality.qualityScore;
		StringBuilder bonusDetails = new StringBuilder();
		
		// Bonus audience (plafond à MAX_AUDIENCE)
		double audienceBonus = Math.min(audienceSize, RPConfig.MAX_AUDIENCE) * 0.08;
		multiplier += audienceBonus;
		if (audienceSize > 0)
		{
			bonusDetails.append(String.format("Audience +%.0f%%, ", audienceBonus * 100));
		}
		
		// Bonus streak de qualité
		if (quality.isHighQuality && (stats.qualityStreak > 0))
		{
			double streakBonus = Math.min(stats.qualityStreak * RPConfig.QUALITY_STREAK_BONUS, RPConfig.MAX_STREAK_BONUS * RPConfig.QUALITY_STREAK_BONUS);
			multiplier += streakBonus;
			bonusDetails.append(String.format("Streak x%d +%.0f%%, ", stats.qualityStreak, streakBonus * 100));
		}
		
		// Bonus weekend
		if (isWeekend())
		{
			multiplier *= RPConfig.WEEKEND_MULTIPLIER;
			bonusDetails.append("Weekend +50%, ");
		}
		
		// Bonus débutant progressif (seulement si activé)
		if (RPConfig.ENABLE_BEGINNER_BONUS)
		{
			if (player.getLevel() <= 10)
			{
				multiplier *= 1.5;
				bonusDetails.append("Débutant +50%, ");
			}
			else if (player.getLevel() <= 25)
			{
				multiplier *= 1.2;
				bonusDetails.append("Bas niveau +20%, ");
			}
		}
		
		reward.xp = Math.round(baseXp * multiplier);
		reward.sp = Math.round(baseSp * multiplier);
		reward.totalMultiplier = multiplier;
		reward.bonusDetails = bonusDetails.toString().replaceAll(", $", "");
		
		return reward;
	}
	
	private static void sendSimplifiedFeedback(Player player, RewardCalculation reward, QualityAnalysis quality, int audienceSize, RPStats stats)
	{
		// Message principal simplifié en système
		player.sendMessage(String.format("[RP] +%,d XP / +%,d SP", reward.xp, reward.sp));
		
		// Afficher bonus seulement si significatif
		if (quality.isHighQuality)
		{
			player.sendMessage("[RP] RP de qualité ! Streak: " + (stats.qualityStreak + 1));
		}
		
		// Avertissement proche de la limite (plus discret)
		int remaining = RPConfig.MAX_DAILY - stats.dailyCount - 1;
		if (remaining == 5)
		{
			player.sendMessage("[RP] Plus que 5 messages RP aujourd'hui.");
		}
		else if (remaining == 1)
		{
			player.sendMessage("[RP] Dernier message RP récompensé aujourd'hui !");
		}
	}
	
	private static void updateStats(Player player, RPStats stats, boolean wasHighQuality, long now)
	{
		stats.totalMessages++;
		stats.dailyCount++;
		stats.lastReward = now;
		
		// Gestion du streak de qualité
		if (wasHighQuality)
		{
			stats.qualityStreak = Math.min(stats.qualityStreak + 1, RPConfig.MAX_STREAK_BONUS);
		}
		else
		{
			stats.qualityStreak = 0;
		}
	}
	
	private static void trackItemRewardProgress(Player player, RPStats stats, QualityAnalysis quality, int audienceSize, long now)
	{
		// Vérifier limite quotidienne d'items
		if (stats.itemRewardsToday >= RPConfig.MAX_DAILY_ITEM_REWARDS)
		{
			return;
		}
		
		// Vérifier cooldown entre items
		if ((now - stats.lastItemReward) < RPConfig.ITEM_REWARD_COOLDOWN)
		{
			return;
		}
		
		// Vérifier audience minimale
		if (audienceSize >= RPConfig.MIN_AUDIENCE_FOR_ITEM)
		{
			// Reset si timeout de session dépassé
			if ((now - stats.lastMessageWithAudience) > RPConfig.SESSION_TIMEOUT)
			{
				if (stats.consecutiveWithAudience > 0)
				{
					player.sendMessage("[RP] Session expirée. Recommencez pour obtenir l'item.");
				}
				stats.consecutiveWithAudience = 0;
				stats.highQualityCount = 0;
			}
			
			stats.lastMessageWithAudience = now;
			stats.consecutiveWithAudience++;
			
			// Compter les messages de haute qualité
			if (quality.isHighQuality)
			{
				stats.highQualityCount++;
			}
			
			// Feedback de progression (jalons simplifiés)
			if (stats.consecutiveWithAudience == 1)
			{
				player.sendMessage("[RP Session] Session démarrée (1/" + RPConfig.REQUIRED_RP_WITH_AUDIENCE + ")");
			}
			else if (stats.consecutiveWithAudience == 5)
			{
				player.sendMessage("[RP Session] Mi-parcours (" + stats.consecutiveWithAudience + "/" + RPConfig.REQUIRED_RP_WITH_AUDIENCE + ") - Qualité: " + stats.highQualityCount + "/" + stats.consecutiveWithAudience);
			}
			else if (stats.consecutiveWithAudience == 9)
			{
				player.sendMessage("[RP Session] Dernier message ! (" + stats.consecutiveWithAudience + "/" + RPConfig.REQUIRED_RP_WITH_AUDIENCE + ")");
			}
			
			// Vérifier si objectif atteint
			if (stats.consecutiveWithAudience >= RPConfig.REQUIRED_RP_WITH_AUDIENCE)
			{
				// Vérifier ratio de qualité
				if (stats.highQualityCount >= RPConfig.MIN_HIGH_QUALITY_FOR_ITEM)
				{
					grantItemReward(player, stats, now);
				}
				else
				{
					player.sendMessage("[RP] Objectif atteint mais qualité insuffisante (" + stats.highQualityCount + "/" + RPConfig.MIN_HIGH_QUALITY_FOR_ITEM + " requis).");
				}
				
				// Reset du compteur
				stats.consecutiveWithAudience = 0;
				stats.highQualityCount = 0;
			}
		}
	}
	
	private static void grantItemReward(Player player, RPStats stats, long now)
	{
		// Donner l'item au joueur
		player.addItem(ItemProcessType.REWARD, RPConfig.ITEM_REWARD_ID, 1, player, true);
		
		// Message de succès simplifié
		player.sendMessage("[RP System] RÉCOMPENSE SPÉCIALE");
		player.sendMessage("[RP System] Item reçu pour votre session RP de qualité !");
		
		// Mettre à jour les stats
		stats.itemRewardsToday++;
		stats.lastItemReward = now;
		
		// Info sur prochaine récompense
		if (stats.itemRewardsToday < RPConfig.MAX_DAILY_ITEM_REWARDS)
		{
			long cooldownMinutes = RPConfig.ITEM_REWARD_COOLDOWN / 60_000;
			player.sendMessage("[RP] Prochaine récompense dans " + cooldownMinutes + " minutes.");
		}
	}
	
	private static void checkWeeklyBonus(Player player, RPStats stats)
	{
		if (!stats.weeklyBonusUsed && (stats.totalMessages >= RPConfig.MIN_WEEKLY_MESSAGES))
		{
			stats.weeklyBonusUsed = true;
			player.addExpAndSp(RPConfig.WEEKLY_BONUS_XP, RPConfig.WEEKLY_BONUS_SP);
			player.sendMessage(String.format("[RP] BONUS HEBDO ! +%,d XP / +%,d SP", RPConfig.WEEKLY_BONUS_XP, RPConfig.WEEKLY_BONUS_SP));
		}
	}
	
	// Méthodes utilitaires
	private static int countMatches(Pattern pattern, String text, int minLength)
	{
		int count = 0;
		Matcher matcher = pattern.matcher(text);
		while (matcher.find())
		{
			if (matcher.group(1).trim().length() >= minLength)
			{
				count++;
			}
		}
		return count;
	}
	
	private static boolean hasExcessiveRepetition(String msg)
	{
		Map<String, Integer> wordCount = new HashMap<>();
		String[] words = msg.toLowerCase().split("\\s+");
		
		for (String word : words)
		{
			if (word.length() > 3)
			{
				int count = wordCount.getOrDefault(word, 0) + 1;
				wordCount.put(word, count);
				if (count > 2)
				{
					return true;
				}
			}
		}
		return false;
	}
	
	private static boolean isWeekend()
	{
		java.util.Calendar cal = java.util.Calendar.getInstance();
		int dayOfWeek = cal.get(java.util.Calendar.DAY_OF_WEEK);
		return (dayOfWeek == java.util.Calendar.SATURDAY) || (dayOfWeek == java.util.Calendar.SUNDAY);
	}
	
	// Méthodes de base de données
	private static RPStats load(Player p)
	{
		RPStats stats = new RPStats();
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("SELECT total_rp_messages, daily_count, weekly_bonus_used, last_reward, " + "last_weekly_reset, quality_streak, consecutive_with_audience, " + "last_message_with_audience, item_rewards_today, last_item_reward, high_quality_count " + "FROM character_rp_stats WHERE char_id=?"))
		{
			ps.setInt(1, p.getObjectId());
			try (ResultSet rs = ps.executeQuery())
			{
				if (rs.next())
				{
					stats.totalMessages = rs.getInt("total_rp_messages");
					stats.dailyCount = rs.getInt("daily_count");
					stats.weeklyBonusUsed = rs.getBoolean("weekly_bonus_used");
					stats.lastReward = rs.getLong("last_reward");
					stats.lastWeeklyReset = rs.getLong("last_weekly_reset");
					stats.qualityStreak = rs.getInt("quality_streak");
					stats.consecutiveWithAudience = rs.getInt("consecutive_with_audience");
					stats.lastMessageWithAudience = rs.getLong("last_message_with_audience");
					stats.itemRewardsToday = rs.getInt("item_rewards_today");
					stats.lastItemReward = rs.getLong("last_item_reward");
					stats.highQualityCount = rs.getInt("high_quality_count");
				}
			}
		}
		catch (Exception e)
		{
			p.sendMessage("[RP] Erreur chargement stats: " + e.getMessage());
		}
		return stats;
	}
	
	private static void save(Player p, RPStats stats)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("INSERT INTO character_rp_stats (char_id, total_rp_messages, daily_count, " + "weekly_bonus_used, last_reward, last_weekly_reset, quality_streak, " + "consecutive_with_audience, last_message_with_audience, item_rewards_today, " + "last_item_reward, high_quality_count) " + "VALUES(?,?,?,?,?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE " + "total_rp_messages=VALUES(total_rp_messages), daily_count=VALUES(daily_count), " + "weekly_bonus_used=VALUES(weekly_bonus_used), last_reward=VALUES(last_reward), " + "last_weekly_reset=VALUES(last_weekly_reset), quality_streak=VALUES(quality_streak), " + "consecutive_with_audience=VALUES(consecutive_with_audience), " + "last_message_with_audience=VALUES(last_message_with_audience), " + "item_rewards_today=VALUES(item_rewards_today), last_item_reward=VALUES(last_item_reward), " + "high_quality_count=VALUES(high_quality_count)"))
		{
			ps.setInt(1, p.getObjectId());
			ps.setInt(2, stats.totalMessages);
			ps.setInt(3, stats.dailyCount);
			ps.setBoolean(4, stats.weeklyBonusUsed);
			ps.setLong(5, stats.lastReward);
			ps.setLong(6, stats.lastWeeklyReset);
			ps.setInt(7, stats.qualityStreak);
			ps.setInt(8, stats.consecutiveWithAudience);
			ps.setLong(9, stats.lastMessageWithAudience);
			ps.setInt(10, stats.itemRewardsToday);
			ps.setLong(11, stats.lastItemReward);
			ps.setInt(12, stats.highQualityCount);
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			p.sendMessage("[RP] Erreur sauvegarde stats: " + e.getMessage());
		}
	}
	
	// Méthode pour consulter les statistiques (version simplifiée)
	public static void showRPStats(Player player)
	{
		RPStats stats = _cache.computeIfAbsent(player.getObjectId(), id -> load(player));
		long now = System.currentTimeMillis();
		int tier = getLevelTier(player.getLevel());
		
		player.sendMessage("=== Stats RP ===");
		player.sendMessage("Messages total: " + stats.totalMessages);
		player.sendMessage("Aujourd'hui: " + stats.dailyCount + "/" + RPConfig.MAX_DAILY);
		player.sendMessage("Palier niveau: Tier " + tier + " (niv " + player.getLevel() + ")");
		
		// Temps jusqu'au reset
		if (stats.dailyCount >= RPConfig.MAX_DAILY)
		{
			long nextMidnight = getStartOfDay(now) + 86_400_000L;
			long hoursUntilReset = (nextMidnight - now) / 3_600_000L;
			long minutesUntilReset = ((nextMidnight - now) % 3_600_000L) / 60_000L;
			player.sendMessage("Reset dans: " + hoursUntilReset + "h" + minutesUntilReset + "min");
		}
		
		player.sendMessage("Streak qualité: " + stats.qualityStreak);
		
		// Session item en cours
		player.sendMessage("");
		player.sendMessage("=== Session Item ===");
		if (stats.consecutiveWithAudience > 0)
		{
			long timeSinceLastMsg = now - stats.lastMessageWithAudience;
			long minutesRemaining = (RPConfig.SESSION_TIMEOUT - timeSinceLastMsg) / 60_000;
			
			player.sendMessage("Progression: " + stats.consecutiveWithAudience + "/" + RPConfig.REQUIRED_RP_WITH_AUDIENCE);
			player.sendMessage("Qualité: " + stats.highQualityCount + "/" + RPConfig.MIN_HIGH_QUALITY_FOR_ITEM + " requis");
			player.sendMessage("Expire dans: " + Math.max(0, minutesRemaining) + " min");
		}
		else
		{
			player.sendMessage("Aucune session en cours");
			player.sendMessage("RP devant " + RPConfig.MIN_AUDIENCE_FOR_ITEM + "+ personnes pour commencer");
		}
		
		// Items reçus
		player.sendMessage("");
		player.sendMessage("=== Items Reçus ===");
		player.sendMessage("Aujourd'hui: " + stats.itemRewardsToday + "/" + RPConfig.MAX_DAILY_ITEM_REWARDS);
		
		if (stats.itemRewardsToday < RPConfig.MAX_DAILY_ITEM_REWARDS)
		{
			long timeSinceLastItem = now - stats.lastItemReward;
			if (timeSinceLastItem < RPConfig.ITEM_REWARD_COOLDOWN)
			{
				long minutesRemaining = (RPConfig.ITEM_REWARD_COOLDOWN - timeSinceLastItem) / 60_000;
				player.sendMessage("Prochain item dans: " + minutesRemaining + " min");
			}
			else
			{
				player.sendMessage("Prochain item disponible !");
			}
		}
		else
		{
			long nextMidnight = getStartOfDay(now) + 86_400_000L;
			long hoursUntilReset = (nextMidnight - now) / 3_600_000L;
			long minutesUntilReset = ((nextMidnight - now) % 3_600_000L) / 60_000L;
			player.sendMessage("Limite atteinte - Reset dans: " + hoursUntilReset + "h" + minutesUntilReset + "min");
		}
		
		// Bonus hebdo
		player.sendMessage("");
		player.sendMessage("=== Bonus Hebdo ===");
		if (!stats.weeklyBonusUsed)
		{
			int needed = Math.max(0, RPConfig.MIN_WEEKLY_MESSAGES - stats.totalMessages);
			if (needed == 0)
			{
				player.sendMessage("✦ Bonus disponible !");
			}
			else
			{
				player.sendMessage("Encore " + needed + " messages requis");
			}
		}
		else
		{
			player.sendMessage("Déjà récupéré cette semaine");
		}
		
		// Avertissement niveau
		if (player.getLevel() > RPConfig.MAX_PLAYER_LEVEL)
		{
			player.sendMessage("");
			player.sendMessage("⚠ Niveau trop élevé (max " + RPConfig.MAX_PLAYER_LEVEL + ")");
		}
		
		player.sendMessage("================");
	}
	
	// Reset manuel de la session (pour les GMs)
	public static void resetSession(Player player)
	{
		RPStats stats = _cache.get(player.getObjectId());
		if (stats != null)
		{
			stats.consecutiveWithAudience = 0;
			stats.highQualityCount = 0;
			stats.lastMessageWithAudience = 0;
			player.sendMessage("[RP] Session réinitialisée.");
			save(player, stats);
		}
		else
		{
			player.sendMessage("[RP] Aucune session à réinitialiser.");
		}
	}
	
	// Reset des récompenses quotidiennes (pour les GMs)
	public static void resetDailyRewards(Player player)
	{
		RPStats stats = _cache.get(player.getObjectId());
		if (stats != null)
		{
			stats.dailyCount = 0;
			stats.itemRewardsToday = 0;
			player.sendMessage("[RP] Récompenses quotidiennes réinitialisées.");
			save(player, stats);
		}
	}
	
	// Afficher la configuration (pour les admins)
	public static void showConfig(Player player)
	{
		player.sendMessage("=== Config Système RP ===");
		player.sendMessage("Activé: " + (RPConfig.ENABLED ? "OUI" : "NON"));
		player.sendMessage("Niveau max: " + RPConfig.MAX_PLAYER_LEVEL);
		player.sendMessage("Cooldown: " + (RPConfig.COOLDOWN_MS / 1000) + "s");
		player.sendMessage("Max quotidien: " + RPConfig.MAX_DAILY);
		player.sendMessage("");
		player.sendMessage("=== Récompenses par Palier ===");
		player.sendMessage("Tier 1 (1-20): " + RPConfig.BASE_XP_TIER1 + " XP / " + RPConfig.BASE_SP_TIER1 + " SP");
		player.sendMessage("Tier 2 (21-40): " + RPConfig.BASE_XP_TIER2 + " XP / " + RPConfig.BASE_SP_TIER2 + " SP");
		player.sendMessage("Tier 3 (41-60): " + RPConfig.BASE_XP_TIER3 + " XP / " + RPConfig.BASE_SP_TIER3 + " SP");
		player.sendMessage("Tier 4 (61-75): " + RPConfig.BASE_XP_TIER4 + " XP / " + RPConfig.BASE_SP_TIER4 + " SP");
		player.sendMessage("Tier 5 (76-87): " + RPConfig.BASE_XP_TIER5 + " XP / " + RPConfig.BASE_SP_TIER5 + " SP");
		player.sendMessage("");
		player.sendMessage("=== Config Item ===");
		player.sendMessage("Item ID: " + RPConfig.ITEM_REWARD_ID);
		player.sendMessage("Messages requis: " + RPConfig.REQUIRED_RP_WITH_AUDIENCE);
		player.sendMessage("Audience min: " + RPConfig.MIN_AUDIENCE_FOR_ITEM);
		player.sendMessage("Qualité requise: " + RPConfig.MIN_HIGH_QUALITY_FOR_ITEM + "/" + RPConfig.REQUIRED_RP_WITH_AUDIENCE);
		player.sendMessage("Max items/jour: " + RPConfig.MAX_DAILY_ITEM_REWARDS);
		player.sendMessage("Cooldown items: " + (RPConfig.ITEM_REWARD_COOLDOWN / 60_000) + " min");
		player.sendMessage("Timeout session: " + (RPConfig.SESSION_TIMEOUT / 60_000) + " min");
		player.sendMessage("=====================");
	}
}