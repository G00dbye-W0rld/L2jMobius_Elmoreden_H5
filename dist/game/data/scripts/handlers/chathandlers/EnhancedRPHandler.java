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
import org.l2jmobius.gameserver.network.serverpackets.CreatureSay;

/**
 * Système RP Optimisé - Focus sur l'encouragement du roleplay pour les bas niveaux Version avec récompense item pour sessions RP de qualité avec audience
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
		
		// Configuration récompense item (NOUVEAU)
		public static int ITEM_REWARD_ID = 46666; // ID de l'item à donner
		public static int REQUIRED_RP_WITH_AUDIENCE = 10; // Nombre de messages RP requis
		public static int MIN_AUDIENCE_FOR_ITEM = 2; // Audience minimale requise
		public static int MAX_DAILY_ITEM_REWARDS = 2; // Maximum d'items par jour
		public static long ITEM_REWARD_COOLDOWN = 7_200_000L; // 2 heures entre items (en ms)
		public static long SESSION_TIMEOUT = 600_000L; // 10 minutes max entre messages (en ms)
		public static int MIN_HIGH_QUALITY_FOR_ITEM = 6; // 6/10 messages doivent être de haute qualité
		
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
		
		// Nouveaux champs pour tracking item rewards
		int consecutiveWithAudience = 0;
		long lastMessageWithAudience = 0;
		int itemRewardsToday = 0;
		long lastItemReward = 0;
		int highQualityCount = 0; // Compteur pour qualité dans session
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
		
		// NOUVEAU : Tracking pour récompense item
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
	
	// NOUVELLE MÉTHODE : Tracking pour récompense item
	private static void trackItemRewardProgress(Player player, RPStats stats, QualityAnalysis quality, int audienceSize, long now)
	{
		// Reset du compteur quotidien d'items
		if ((now - stats.lastItemReward) > 86_400_000L)
		{
			stats.itemRewardsToday = 0;
		}
		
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
			// Reset si timeout de session dépassé (plus de 10 min depuis dernier message)
			if ((now - stats.lastMessageWithAudience) > RPConfig.SESSION_TIMEOUT)
			{
				// Informer le joueur si une session était en cours
				if (stats.consecutiveWithAudience > 0)
				{
					player.sendMessage("§c[RP] Session expirée ! Reprenez le RP pour une nouvelle tentative.");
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
			
			// Feedback de progression (jalons)
			if (stats.consecutiveWithAudience == 1)
			{
				player.sendMessage("§a[RP] Session RP avec audience démarrée ! (1/" + RPConfig.REQUIRED_RP_WITH_AUDIENCE + ")");
			}
			else if (stats.consecutiveWithAudience == 5)
			{
				player.sendMessage("§e[RP] À mi-chemin ! Continuez ce RP de qualité (" + stats.consecutiveWithAudience + "/" + RPConfig.REQUIRED_RP_WITH_AUDIENCE + ") - Qualité: " + stats.highQualityCount + "/" + stats.consecutiveWithAudience);
			}
			else if (stats.consecutiveWithAudience == 8)
			{
				player.sendMessage("§6[RP] Presque terminé ! (" + stats.consecutiveWithAudience + "/" + RPConfig.REQUIRED_RP_WITH_AUDIENCE + ") - Qualité: " + stats.highQualityCount + "/" + stats.consecutiveWithAudience);
			}
			else if ((stats.consecutiveWithAudience > 1) && (stats.consecutiveWithAudience < RPConfig.REQUIRED_RP_WITH_AUDIENCE))
			{
				// Feedback discret pour les autres messages
				player.sendMessage("§7[RP] Progression: " + stats.consecutiveWithAudience + "/" + RPConfig.REQUIRED_RP_WITH_AUDIENCE + " (Qualité: " + stats.highQualityCount + ")");
			}
			
			// Vérifier si objectif atteint
			if (stats.consecutiveWithAudience >= RPConfig.REQUIRED_RP_WITH_AUDIENCE)
			{
				// Vérifier ratio de qualité (6/10 minimum)
				if (stats.highQualityCount >= RPConfig.MIN_HIGH_QUALITY_FOR_ITEM)
				{
					grantItemReward(player, stats, now);
				}
				else
				{
					player.sendMessage("§c[RP] Objectif de 10 messages atteint, mais seulement " + stats.highQualityCount + "/" + RPConfig.REQUIRED_RP_WITH_AUDIENCE + " messages de haute qualité !");
					player.sendMessage("§c[RP] Minimum requis: " + RPConfig.MIN_HIGH_QUALITY_FOR_ITEM + "/" + RPConfig.REQUIRED_RP_WITH_AUDIENCE + ". Continuez vos efforts !");
				}
				
				// Reset du compteur pour une nouvelle session
				stats.consecutiveWithAudience = 0;
				stats.highQualityCount = 0;
			}
		}
		else
		{
			// Si pas assez d'audience et qu'une session était en cours
			if (stats.consecutiveWithAudience > 0)
			{
				// Ne pas reset immédiatement, laisser le timeout faire son travail
				// Cela évite de perdre la progression si l'audience diminue temporairement
			}
		}
	}
	
	// NOUVELLE MÉTHODE : Attribution de l'item
	private static void grantItemReward(Player player, RPStats stats, long now)
	{
		// Donner l'item au joueur
		// Utilisation correcte de addItem avec les bons paramètres
		player.addItem(ItemProcessType.REWARD, RPConfig.ITEM_REWARD_ID, 1, player, true);
		
		// Message de succès immersif avec effet visuel
		player.sendPacket(new CreatureSay(player, ChatType.WHISPER, "[RP System]", "§6✦✦✦ RÉCOMPENSE RP EXCEPTIONNELLE ✦✦✦"));
		player.sendPacket(new CreatureSay(player, ChatType.WHISPER, "[RP System]", "§eVotre performance roleplay a été remarquée !"));
		player.sendPacket(new CreatureSay(player, ChatType.WHISPER, "[RP System]", "§aVous avez reçu un item spécial pour " + stats.consecutiveWithAudience + " messages RP de qualité !"));
		
		// Mettre à jour les stats
		stats.itemRewardsToday++;
		stats.lastItemReward = now;
		
		// Message d'encouragement selon les récompenses restantes
		if (stats.itemRewardsToday < RPConfig.MAX_DAILY_ITEM_REWARDS)
		{
			int remaining = RPConfig.MAX_DAILY_ITEM_REWARDS - stats.itemRewardsToday;
			long cooldownMinutes = RPConfig.ITEM_REWARD_COOLDOWN / 60_000;
			player.sendMessage("§a[RP] Encore " + remaining + " récompense(s) possible(s) aujourd'hui !");
			player.sendMessage("§7[RP] Prochaine disponible dans " + cooldownMinutes + " minutes.");
		}
		else
		{
			player.sendMessage("§e[RP] Limite quotidienne d'items atteinte. Revenez demain pour plus de récompenses !");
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
	
	// Méthodes de base de données - MISE À JOUR avec nouveaux champs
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
			p.sendMessage("§cErreur chargement statistiques RP : " + e.getMessage());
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
			p.sendMessage("§cErreur sauvegarde statistiques RP : " + e.getMessage());
		}
	}
	
	// Méthode pour consulter les statistiques - MISE À JOUR avec infos item
	public static void showRPStats(Player player)
	{
		RPStats stats = _cache.computeIfAbsent(player.getObjectId(), id -> load(player));
		
		player.sendMessage("§6=== Statistiques RP ===");
		player.sendMessage("Messages RP total: §a" + stats.totalMessages);
		player.sendMessage("Messages aujourd'hui: §a" + stats.dailyCount + "§f/§e" + RPConfig.MAX_DAILY);
		player.sendMessage("Streak qualité: §b" + stats.qualityStreak);
		
		// Informations sur la session item en cours
		player.sendMessage("");
		player.sendMessage("§6=== Session RP avec Audience ===");
		if (stats.consecutiveWithAudience > 0)
		{
			long timeSinceLastMsg = System.currentTimeMillis() - stats.lastMessageWithAudience;
			long minutesRemaining = (RPConfig.SESSION_TIMEOUT - timeSinceLastMsg) / 60_000;
			
			player.sendMessage("§aSession en cours: §e" + stats.consecutiveWithAudience + "§f/§e" + RPConfig.REQUIRED_RP_WITH_AUDIENCE);
			player.sendMessage("Messages haute qualité: §b" + stats.highQualityCount + "§f/§a" + RPConfig.MIN_HIGH_QUALITY_FOR_ITEM + " requis");
			player.sendMessage("Temps restant: §e" + Math.max(0, minutesRemaining) + " minutes");
		}
		else
		{
			player.sendMessage("§7Aucune session en cours");
			player.sendMessage("§7Faites du RP devant au moins " + RPConfig.MIN_AUDIENCE_FOR_ITEM + " personnes pour commencer !");
		}
		
		// Informations sur les items reçus
		player.sendMessage("");
		player.sendMessage("§6=== Récompenses Item ===");
		player.sendMessage("Items reçus aujourd'hui: §a" + stats.itemRewardsToday + "§f/§e" + RPConfig.MAX_DAILY_ITEM_REWARDS);
		
		if (stats.itemRewardsToday < RPConfig.MAX_DAILY_ITEM_REWARDS)
		{
			long timeSinceLastItem = System.currentTimeMillis() - stats.lastItemReward;
			if (timeSinceLastItem < RPConfig.ITEM_REWARD_COOLDOWN)
			{
				long minutesRemaining = (RPConfig.ITEM_REWARD_COOLDOWN - timeSinceLastItem) / 60_000;
				player.sendMessage("§eProchain item disponible dans: §a" + minutesRemaining + " minutes");
			}
			else
			{
				player.sendMessage("§aProchain item disponible maintenant !");
			}
		}
		else
		{
			player.sendMessage("§cLimite quotidienne atteinte");
		}
		
		// Bonus hebdomadaire
		player.sendMessage("");
		player.sendMessage("§6=== Bonus Hebdomadaire ===");
		if (!stats.weeklyBonusUsed)
		{
			int needed = Math.max(0, RPConfig.MIN_WEEKLY_MESSAGES - stats.totalMessages);
			if (needed == 0)
			{
				player.sendMessage("§a✦ Bonus hebdomadaire disponible !");
			}
			else
			{
				player.sendMessage("Bonus hebdo dans: §e" + needed + " messages RP");
			}
		}
		else
		{
			player.sendMessage("§7Bonus hebdomadaire déjà récupéré cette semaine");
		}
		
		// Avertissement niveau
		if (player.getLevel() > RPConfig.MAX_PLAYER_LEVEL)
		{
			player.sendMessage("");
			player.sendMessage("§c⚠ Votre niveau dépasse la limite du système RP (niveau " + RPConfig.MAX_PLAYER_LEVEL + ")");
		}
		
		player.sendMessage("§6=====================");
	}
	
	// NOUVELLE MÉTHODE : Reset manuel de la session (utile pour les GMs)
	public static void resetSession(Player player)
	{
		RPStats stats = _cache.get(player.getObjectId());
		if (stats != null)
		{
			stats.consecutiveWithAudience = 0;
			stats.highQualityCount = 0;
			stats.lastMessageWithAudience = 0;
			player.sendMessage("§a[RP] Session réinitialisée avec succès.");
			save(player, stats);
		}
		else
		{
			player.sendMessage("§c[RP] Aucune session à réinitialiser.");
		}
	}
	
	// NOUVELLE MÉTHODE : Reset des récompenses quotidiennes (pour les GMs)
	public static void resetDailyRewards(Player player)
	{
		RPStats stats = _cache.get(player.getObjectId());
		if (stats != null)
		{
			stats.dailyCount = 0;
			stats.itemRewardsToday = 0;
			player.sendMessage("§a[RP] Récompenses quotidiennes réinitialisées.");
			save(player, stats);
		}
	}
	
	// NOUVELLE MÉTHODE : Afficher la configuration actuelle (pour les admins)
	public static void showConfig(Player player)
	{
		player.sendMessage("§6=== Configuration Système RP ===");
		player.sendMessage("Système activé: " + (RPConfig.ENABLED ? "§aOUI" : "§cNON"));
		player.sendMessage("Niveau max: §e" + RPConfig.MAX_PLAYER_LEVEL);
		player.sendMessage("Cooldown: §e" + (RPConfig.COOLDOWN_MS / 1000) + "s");
		player.sendMessage("Max quotidien: §e" + RPConfig.MAX_DAILY);
		player.sendMessage("");
		player.sendMessage("§6=== Config Item Reward ===");
		player.sendMessage("Item ID: §e" + RPConfig.ITEM_REWARD_ID);
		player.sendMessage("Messages requis: §e" + RPConfig.REQUIRED_RP_WITH_AUDIENCE);
		player.sendMessage("Audience min: §e" + RPConfig.MIN_AUDIENCE_FOR_ITEM + " joueurs");
		player.sendMessage("Qualité requise: §e" + RPConfig.MIN_HIGH_QUALITY_FOR_ITEM + "/" + RPConfig.REQUIRED_RP_WITH_AUDIENCE);
		player.sendMessage("Max items/jour: §e" + RPConfig.MAX_DAILY_ITEM_REWARDS);
		player.sendMessage("Cooldown entre items: §e" + (RPConfig.ITEM_REWARD_COOLDOWN / 60_000) + " minutes");
		player.sendMessage("Timeout session: §e" + (RPConfig.SESSION_TIMEOUT / 60_000) + " minutes");
		player.sendMessage("§6===========================");
	}
}