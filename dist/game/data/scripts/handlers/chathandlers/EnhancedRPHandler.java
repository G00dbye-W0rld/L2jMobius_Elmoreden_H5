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
import org.l2jmobius.gameserver.network.enums.ChatType;
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;

/**
 * Système RP Optimisé - Focus sur l'encouragement du roleplay pour les bas niveaux
 */
public class EnhancedRPHandler
{
	// Création de la table simplifiée
	static
	{
		try (Connection con = DatabaseFactory.getConnection();
			Statement stmt = con.createStatement())
		{
			stmt.executeUpdate("CREATE TABLE IF NOT EXISTS `character_rp_stats` (" + "`char_id` INT UNSIGNED NOT NULL, " + "`total_rp_messages` INT UNSIGNED NOT NULL DEFAULT 0, " + "`daily_count` INT UNSIGNED NOT NULL DEFAULT 0, " + "`weekly_bonus_used` TINYINT NOT NULL DEFAULT 0, " + "`last_reward` BIGINT UNSIGNED NOT NULL DEFAULT 0, " + "`last_weekly_reset` BIGINT UNSIGNED NOT NULL DEFAULT 0, " + "`quality_streak` INT NOT NULL DEFAULT 0, " + "PRIMARY KEY (`char_id`)" + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;");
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
		public static long COOLDOWN_MS = 5_000; // 8 secondes entre récompenses
		public static int MAX_DAILY = 80; // Limite quotidienne
		public static int MIN_WORDS = 3; // Minimum de mots requis
		public static int MAX_AUDIENCE = 12; // Audience maximale comptée
		
		// Niveau maximum pour bénéficier du système (focus bas niveau)
		public static int MAX_PLAYER_LEVEL = 87;
		
		// Récompenses de base (adaptées à la progression L2)
		public static long BASE_XP_LOW = 1600; // Niveaux 1-20
		public static long BASE_XP_MID = 2400; // Niveaux 21-40
		public static long BASE_SP_LOW = 1200;
		public static long BASE_SP_MID = 1800;
		
		// Bonus spéciaux
		public static double WEEKEND_MULTIPLIER = 1.5; // Bonus weekend
		public static double QUALITY_STREAK_BONUS = 0.1; // +10% par message de qualité consécutif
		public static int MAX_STREAK_BONUS = 5; // Maximum 50% de bonus
		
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
		public static long WEEKLY_BONUS_XP = 15000;
		public static long WEEKLY_BONUS_SP = 12000;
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
		if ((now - stats.lastWeeklyReset) > 604_800_000L) // 7 jours en ms
		{
			stats.weeklyBonusUsed = false;
			stats.lastWeeklyReset = now;
		}
		
		// Reset quotidien
		if ((now - stats.lastReward) > 86_400_000L)
		{
			stats.dailyCount = 0;
		}
		
		// Vérification du cooldown
		if ((now - stats.lastReward) < RPConfig.COOLDOWN_MS)
		{
			return;
		}
		
		// Vérification quota quotidien
		if (stats.dailyCount >= RPConfig.MAX_DAILY)
		{
			player.sendMessage("[RP] Limite quotidienne atteinte ! Revenez demain pour plus de récompenses.");
			return;
		}
		
		// Analyse de la qualité du message
		QualityAnalysis quality = analyzeMessage(msg);
		
		if (!quality.isValid)
		{
			// Reset du streak si message invalide
			if (stats.qualityStreak > 0)
			{
				stats.qualityStreak = 0;
				player.sendMessage("[RP] Streak de qualité perdu ! Maintenez un RP de qualité pour des bonus.");
			}
			return;
		}
		
		// Calcul de l'audience
		int radius = (chatType == ChatType.SHOUT) ? 2000 : 1200;
		List<Player> audience = World.getInstance().getVisibleObjectsInRange(player, Player.class, radius).stream().filter(p -> (p != player) && !p.isGM() && !p.isInOfflineMode() && !p.isDead()).limit(RPConfig.MAX_AUDIENCE).collect(Collectors.toList());
		
		// Calcul des récompenses
		RewardCalculation reward = calculateReward(player, quality, audience.size(), stats);
		
		// Attribution des gains
		player.addExpAndSp(reward.xp, reward.sp);
		
		// Messages de feedback détaillés
		sendDetailedFeedback(player, reward, quality, audience.size(), stats);
		
		// Mise à jour des statistiques
		updateStats(player, stats, quality.isHighQuality, now);
		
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
		String feedback = "";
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
		StringBuilder feedback = new StringBuilder();
		
		// Bonus pour la longueur appropriée
		if (analysis.wordCount >= 8)
		{
			score += 0.2;
			feedback.append("Longueur appropriée, ");
		}
		
		// Bonus pour les éléments RP multiples
		if (analysis.rpElements >= 2)
		{
			score += 0.3;
			feedback.append("RP riche, ");
		}
		else if (analysis.rpElements >= 1)
		{
			score += 0.1;
			feedback.append("Éléments RP, ");
		}
		
		// Bonus pour ponctuation
		if (msg.matches(".*[.!?…].*"))
		{
			score += 0.1;
			feedback.append("Bien ponctué, ");
		}
		
		// Malus pour répétitions excessives
		if (hasExcessiveRepetition(msg))
		{
			score -= 0.3;
			feedback.append("Répétitions détectées, ");
		}
		
		// Malus pour majuscules excessives
		if (msg.replaceAll("[^A-Z]", "").length() > (msg.length() * 0.3))
		{
			score -= 0.2;
			feedback.append("Trop de majuscules, ");
		}
		
		analysis.qualityScore = Math.max(0.5, Math.min(2.0, score));
		analysis.isHighQuality = score >= 1.3;
		analysis.feedback = feedback.toString().replaceAll(", $", ".");
		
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
		
		// XP/SP de base selon le niveau
		long baseXp = (player.getLevel() <= 20) ? RPConfig.BASE_XP_LOW : RPConfig.BASE_XP_MID;
		long baseSp = (player.getLevel() <= 20) ? RPConfig.BASE_SP_LOW : RPConfig.BASE_SP_MID;
		
		// Multiplicateur de base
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
		
		// Bonus progressif selon le niveau (encourage les très bas niveaux)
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
		
		reward.xp = Math.round(baseXp * multiplier);
		reward.sp = Math.round(baseSp * multiplier);
		reward.totalMultiplier = multiplier;
		reward.bonusDetails = bonusDetails.toString().replaceAll(", $", "");
		
		return reward;
	}
	
	private static void sendDetailedFeedback(Player player, RewardCalculation reward, QualityAnalysis quality, int audienceSize, RPStats stats)
	{
		// Message principal de récompense
		player.sendMessage(String.format("[RP] +%,d XP et +%,d SP (x%.1f)", reward.xp, reward.sp, reward.totalMultiplier));
		
		// Détails des bonus si présents
		if (!reward.bonusDetails.isEmpty())
		{
			player.sendMessage("[RP] Bonus: " + reward.bonusDetails);
		}
		
		// Feedback sur la qualité
		if (quality.isHighQuality)
		{
			player.sendMessage("[RP] ✦ RP de qualité détecté ! Streak actuel: " + (stats.qualityStreak + 1));
		}
		
		// Progression quotidienne
		int remaining = RPConfig.MAX_DAILY - stats.dailyCount - 1;
		if ((remaining <= 5) && (remaining > 0))
		{
			player.sendMessage(String.format("§e[RP] Plus que %d messages RP aujourd'hui !", remaining));
		}
		
		// Encouragement pour le bonus hebdomadaire
		if (!stats.weeklyBonusUsed && (stats.totalMessages >= (RPConfig.MIN_WEEKLY_MESSAGES - 5)))
		{
			int needed = RPConfig.MIN_WEEKLY_MESSAGES - stats.totalMessages;
			if (needed > 0)
			{
				player.sendMessage(String.format("[RP] Plus que %d messages RP pour le bonus hebdomadaire !", needed));
			}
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
	
	private static void checkWeeklyBonus(Player player, RPStats stats)
	{
		if (!stats.weeklyBonusUsed && (stats.totalMessages >= RPConfig.MIN_WEEKLY_MESSAGES))
		{
			stats.weeklyBonusUsed = true;
			player.addExpAndSp(RPConfig.WEEKLY_BONUS_XP, RPConfig.WEEKLY_BONUS_SP);
			player.sendPacket(new CreatureSay(player, ChatType.WHISPER, "[RP]", String.format("§6✦ BONUS HEBDOMADAIRE ! +%,d XP et +%,d SP pour votre engagement RP !", RPConfig.WEEKLY_BONUS_XP, RPConfig.WEEKLY_BONUS_SP)));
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
			PreparedStatement ps = con.prepareStatement("SELECT total_rp_messages, daily_count, weekly_bonus_used, last_reward, " + "last_weekly_reset, quality_streak FROM character_rp_stats WHERE char_id=?"))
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
				}
			}
		}
		catch (Exception e)
		{
			p.sendMessage("§cErreur chargement statistiques RP : " + e.getMessage());
		}
		return stats;
	}
	
	private static void save(Player p, RPStats stats)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("INSERT INTO character_rp_stats (char_id, total_rp_messages, daily_count, " + "weekly_bonus_used, last_reward, last_weekly_reset, quality_streak) " + "VALUES(?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE " + "total_rp_messages=VALUES(total_rp_messages), daily_count=VALUES(daily_count), " + "weekly_bonus_used=VALUES(weekly_bonus_used), last_reward=VALUES(last_reward), " + "last_weekly_reset=VALUES(last_weekly_reset), quality_streak=VALUES(quality_streak)"))
		{
			ps.setInt(1, p.getObjectId());
			ps.setInt(2, stats.totalMessages);
			ps.setInt(3, stats.dailyCount);
			ps.setBoolean(4, stats.weeklyBonusUsed);
			ps.setLong(5, stats.lastReward);
			ps.setLong(6, stats.lastWeeklyReset);
			ps.setInt(7, stats.qualityStreak);
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			p.sendMessage("§cErreur sauvegarde statistiques RP : " + e.getMessage());
		}
	}
	
	// Méthode pour consulter les statistiques
	public static void showRPStats(Player player)
	{
		RPStats stats = _cache.computeIfAbsent(player.getObjectId(), id -> load(player));
		
		player.sendMessage("=== Statistiques RP ===");
		player.sendMessage("Messages RP total: §a" + stats.totalMessages);
		player.sendMessage("Messages aujourd'hui: §a" + stats.dailyCount + "§f/§e" + RPConfig.MAX_DAILY);
		player.sendMessage("Streak qualité: §b" + stats.qualityStreak);
		
		if (!stats.weeklyBonusUsed)
		{
			int needed = Math.max(0, RPConfig.MIN_WEEKLY_MESSAGES - stats.totalMessages);
			if (needed == 0)
			{
				player.sendMessage("Bonus hebdomadaire disponible !");
			}
			else
			{
				player.sendMessage("Bonus hebdo dans: " + needed + " messages RP");
			}
		}
		else
		{
			player.sendMessage("Bonus hebdomadaire déjà récupéré cette semaine");
		}
		
		if (player.getLevel() > RPConfig.MAX_PLAYER_LEVEL)
		{
			player.sendMessage("Votre niveau dépasse la limite du système RP (niveau " + RPConfig.MAX_PLAYER_LEVEL + ")");
		}
	}
}