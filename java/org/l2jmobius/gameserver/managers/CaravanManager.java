package org.l2jmobius.gameserver.managers;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

import org.l2jmobius.commons.database.DatabaseFactory;
import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.gameserver.data.xml.SkillData;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.actor.Summon;
import org.l2jmobius.gameserver.model.actor.instance.Pet;
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.model.item.instance.Item;
import org.l2jmobius.gameserver.model.merchantguild.MerchantGuild;
import org.l2jmobius.gameserver.model.skill.Skill;
import org.l2jmobius.gameserver.model.skill.enums.SkillFinishType;
import org.l2jmobius.gameserver.network.SystemMessageId;
import org.l2jmobius.gameserver.network.serverpackets.PetInventoryUpdate;
import org.l2jmobius.gameserver.network.serverpackets.StatusUpdate;
import org.l2jmobius.gameserver.network.serverpackets.SystemMessage;

/**
 * Gestionnaire des caravanes marchandes. Gère les missions de convoi, les récompenses, les cooldowns hebdomadaires, et l'intégration avec le système de guildes marchandes.
 * @author Elmoreden II Staff
 */
public class CaravanManager
{
	private static final Logger LOGGER = Logger.getLogger(CaravanManager.class.getName());
	
	// =========================================================================
	// Constantes — Skill anti-TP
	// =========================================================================
	
	public static final int CARAVAN_BUFF_SKILL_ID = 10010;
	public static final int CARAVAN_BUFF_SKILL_LEVEL = 1;
	
	// =========================================================================
	// Constantes — Items de cargaison
	// =========================================================================
	
	public static final int CARGO_RAW_MATERIALS = 30140;
	public static final int CARGO_CRYSTALS = 30141;
	public static final int CARGO_WEAPONS = 30142;
	
	// =========================================================================
	// Constantes — Monnaies de récompense
	// =========================================================================
	
	public static final int IMPERIAL_COIN_ID = 46666;
	public static final int GOLD_BAR_ID = 3470;
	
	// =========================================================================
	// Constantes — NPC IDs
	// =========================================================================
	
	public static final int NPC_CARAVAN_MASTER = 90220;
	public static final int NPC_RECEIVER_DION = 90221;
	public static final int NPC_RECEIVER_OREN = 90222;
	public static final int NPC_RECEIVER_HEINE = 90223;
	public static final int NPC_RECEIVER_ADEN = 90224;
	public static final int NPC_RECEIVER_GODDARD = 90225;
	public static final int NPC_RECEIVER_GLUDIN = 90226;
	
	// =========================================================================
	// Constantes — Template ID du Buffle
	// =========================================================================
	
	public static final int BUFFALO_NPC_ID = 90101;
	
	// =========================================================================
	// Enums — Routes et Types de cargaison
	// =========================================================================
	
	public enum CargoType
	{
		RAW_MATERIALS(CARGO_RAW_MATERIALS, "Matières Premières", 0),
		CRYSTALS(CARGO_CRYSTALS, "Cristaux Enchantés", 1),
		WEAPONS(CARGO_WEAPONS, "Armes de Guerre", 2);
		
		private final int _itemId;
		private final String _label;
		private final int _difficultyIndex;
		
		CargoType(int itemId, String label, int difficultyIndex)
		{
			_itemId = itemId;
			_label = label;
			_difficultyIndex = difficultyIndex;
		}
		
		public int getItemId()
		{
			return _itemId;
		}
		
		public String getLabel()
		{
			return _label;
		}
		
		public int getDifficultyIndex()
		{
			return _difficultyIndex;
		}
		
		public static CargoType fromItemId(int itemId)
		{
			for (CargoType ct : values())
			{
				if (ct._itemId == itemId)
				{
					return ct;
				}
			}
			return null;
		}
	}
	
	public enum CaravanRoute
	{
		DION(NPC_RECEIVER_DION, "Dion", 0, 3_600_000L),
		OREN(NPC_RECEIVER_OREN, "Oren", 0, 3_600_000L),
		HEINE(NPC_RECEIVER_HEINE, "Heine", 1, 5_400_000L),
		ADEN(NPC_RECEIVER_ADEN, "Aden", 1, 9_400_000L),
		GODDARD(NPC_RECEIVER_GODDARD, "Goddard", 2, 7_200_000L),
		GLUDIN(NPC_RECEIVER_GLUDIN, "Gludin", 2, 7_200_000L);
		
		private final int _receiverNpcId;
		private final String _label;
		private final int _distanceIndex; // 0=courte, 1=moyenne, 2=longue
		private final long _timerMs;
		
		CaravanRoute(int receiverNpcId, String label, int distanceIndex, long timerMs)
		{
			_receiverNpcId = receiverNpcId;
			_label = label;
			_distanceIndex = distanceIndex;
			_timerMs = timerMs;
		}
		
		public int getReceiverNpcId()
		{
			return _receiverNpcId;
		}
		
		public String getLabel()
		{
			return _label;
		}
		
		public int getDistanceIndex()
		{
			return _distanceIndex;
		}
		
		public long getTimerMs()
		{
			return _timerMs;
		}
		
		public static CaravanRoute fromReceiverNpcId(int npcId)
		{
			for (CaravanRoute r : values())
			{
				if (r._receiverNpcId == npcId)
				{
					return r;
				}
			}
			return null;
		}
	}
	
	// =========================================================================
	// Matrice de récompenses [distanceIndex][cargoIndex]
	// =========================================================================
	
	public static final int[][] REWARD_IMPERIAL_COINS =
	{
		{
			1,
			3,
			5
		}, // courte (Dion/Oren)
		{
			4,
			7,
			10
		}, // moyenne (Heine/Aden)
		{
			9,
			11,
			15
		}, // longue (Goddard/Gludin)
	};
	
	public static final int[][] REWARD_GOLD_BARS =
	{
		{
			0,
			1,
			2
		}, // courte
		{
			1,
			2,
			3
		}, // moyenne
		{
			2,
			3,
			5
		}, // longue
	};
	
	private static final int[] PVP_REWARD_IMPERIAL_COINS =
	{
		2,
		4,
		7
	};
	
	// =========================================================================
	// Ingrédients requis par type de cargaison
	// =========================================================================
	
	public static final int[][] INGREDIENTS_RAW =
	{
		{
			1864,
			50
		}, // Stem ×50
		{
			1867,
			50
		}, // Animal Skin ×50
	};
	
	public static final int[][] INGREDIENTS_CRYSTALS =
	{
		{
			1460,
			80
		}, // Crystal B ×50
		{
			1461,
			50
		}, // Crystal A ×50
		{
			1462,
			25
		}, // Crystal S ×25
	};
	
	public static final int[][] INGREDIENTS_WEAPONS =
	{
		{
			142,
			1
		}, // Keshanberk ×1
		{
			81,
			1
		}, // Stormbringer ×1
		{
			729,
			5
		}, // Enchant Weapon A ×1
	};
	
	// =========================================================================
	// Données en RAM — Missions actives
	// =========================================================================
	
	private final Map<Integer, ActiveMission> _activeMissions = new ConcurrentHashMap<>();
	
	// =========================================================================
	// Classe interne — Mission active
	// =========================================================================
	
	public static class ActiveMission
	{
		private final int _playerObjId;
		private final CaravanRoute _route;
		private final CargoType _cargoType;
		private final long _startTime;
		private final long _deadline;
		
		public ActiveMission(int playerObjId, CaravanRoute route, CargoType cargoType)
		{
			_playerObjId = playerObjId;
			_route = route;
			_cargoType = cargoType;
			_startTime = System.currentTimeMillis();
			_deadline = _startTime + route.getTimerMs();
		}
		
		public int getPlayerObjId()
		{
			return _playerObjId;
		}
		
		public CaravanRoute getRoute()
		{
			return _route;
		}
		
		public CargoType getCargoType()
		{
			return _cargoType;
		}
		
		public long getStartTime()
		{
			return _startTime;
		}
		
		public long getDeadline()
		{
			return _deadline;
		}
		
		public boolean isExpired()
		{
			return System.currentTimeMillis() > _deadline;
		}
		
		public long getRemainingMs()
		{
			return Math.max(0, _deadline - System.currentTimeMillis());
		}
		
		public String getWeeklyKey()
		{
			return _route.getDistanceIndex() + "_" + _cargoType.getDifficultyIndex();
		}
	}
	
	// =========================================================================
	// Constructeur
	// =========================================================================
	
	protected CaravanManager()
	{
		initDatabase();
		purgeOldWeeklyData();
		startExpirationChecker();
		LOGGER.info("CaravanManager: Initialisé.");
	}
	
	// =========================================================================
	// 1. Initialisation DB
	// =========================================================================
	
	private void initDatabase()
	{
		try (Connection con = DatabaseFactory.getConnection();
			Statement st = con.createStatement())
		{
			st.executeUpdate("CREATE TABLE IF NOT EXISTS `caravan_weekly_log` (" + "  `player_obj_id` INT NOT NULL," + "  `mission_key` VARCHAR(8) NOT NULL," + "  `completed_at` BIGINT NOT NULL," + "  `week_number` INT NOT NULL," + "  PRIMARY KEY (`player_obj_id`, `mission_key`, `week_number`)" + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
		}
		catch (Exception e)
		{
			LOGGER.warning("CaravanManager.initDatabase: " + e.getMessage());
		}
	}
	
	// =========================================================================
	// 2. Vérifications pré-mission
	// =========================================================================
	
	public boolean hasActiveMission(int playerObjId)
	{
		return _activeMissions.containsKey(playerObjId);
	}
	
	public ActiveMission getActiveMission(int playerObjId)
	{
		return _activeMissions.get(playerObjId);
	}
	
	public boolean isBuffalo(Summon summon)
	{
		return (summon != null) && summon.isPet() && (summon.getTemplate().getId() == BUFFALO_NPC_ID);
	}
	
	public boolean hasCompletedThisWeek(int playerObjId, String missionKey)
	{
		final int currentWeek = getCurrentWeekNumber();
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("SELECT 1 FROM caravan_weekly_log WHERE player_obj_id = ? AND mission_key = ? AND week_number = ?"))
		{
			ps.setInt(1, playerObjId);
			ps.setString(2, missionKey);
			ps.setInt(3, currentWeek);
			try (ResultSet rs = ps.executeQuery())
			{
				return rs.next();
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("CaravanManager.hasCompletedThisWeek: " + e.getMessage());
		}
		return false;
	}
	
	private int getCurrentWeekNumber()
	{
		final java.util.Calendar cal = java.util.Calendar.getInstance();
		cal.setFirstDayOfWeek(java.util.Calendar.MONDAY);
		return (cal.get(java.util.Calendar.YEAR) * 100) + cal.get(java.util.Calendar.WEEK_OF_YEAR);
	}
	
	// =========================================================================
	// 3. Démarrage de mission
	// =========================================================================
	
	public boolean startMission(Player player, CaravanRoute route, CargoType cargoType)
	{
		if (hasActiveMission(player.getObjectId()))
		{
			player.sendMessage("[Caravane] Vous avez déjà une mission en cours.");
			return false;
		}
		
		if (!player.hasPet() || !isBuffalo(player.getSummon()))
		{
			player.sendMessage("[Caravane] Vous devez avoir un Buffle de Charge invoqué.");
			return false;
		}
		
		if (player.getSummon().isDead())
		{
			player.sendMessage("[Caravane] Votre Buffle est mort !");
			return false;
		}
		
		final String missionKey = route.getDistanceIndex() + "_" + cargoType.getDifficultyIndex();
		if (hasCompletedThisWeek(player.getObjectId(), missionKey))
		{
			player.sendMessage("[Caravane] Vous avez déjà accompli cette mission cette semaine.");
			return false;
		}
		
		if (!consumeIngredients(player, cargoType))
		{
			return false;
		}
		
		final Pet pet = (Pet) player.getSummon();
		final Item cargo = pet.getInventory().addItem(ItemProcessType.REWARD, cargoType.getItemId(), 1, player, null);
		if (cargo == null)
		{
			player.sendMessage("[Caravane] Impossible de placer la cargaison dans le Buffle.");
			return false;
		}
		pet.sendPacket(new PetInventoryUpdate(cargo));
		
		applyCaravanBuff(player);
		
		final ActiveMission mission = new ActiveMission(player.getObjectId(), route, cargoType);
		_activeMissions.put(player.getObjectId(), mission);
		
		final long minutes = route.getTimerMs() / 60_000;
		player.sendMessage("[Caravane] Mission acceptée ! Livrez la " + cargoType.getLabel() + " à " + route.getLabel() + " en moins de " + minutes + " minutes.");
		
		return true;
	}
	
	private boolean consumeIngredients(Player player, CargoType cargoType)
	{
		final int[][] ingredients;
		switch (cargoType)
		{
			case RAW_MATERIALS:
				ingredients = INGREDIENTS_RAW;
				break;
			case CRYSTALS:
				ingredients = INGREDIENTS_CRYSTALS;
				break;
			case WEAPONS:
				ingredients = INGREDIENTS_WEAPONS;
				break;
			default:
				return false;
		}
		
		for (int[] ing : ingredients)
		{
			if (player.getInventory().getInventoryItemCount(ing[0], -1) < ing[1])
			{
				player.sendMessage("[Caravane] Ingrédients insuffisants pour la " + cargoType.getLabel() + ".");
				return false;
			}
		}
		
		for (int[] ing : ingredients)
		{
			player.destroyItemByItemId(ItemProcessType.FEE, ing[0], ing[1], player, true);
		}
		return true;
	}
	
	// =========================================================================
	// 4. Livraison
	// =========================================================================
	
	public boolean deliverMission(Player player, int receiverNpcId)
	{
		final ActiveMission mission = _activeMissions.get(player.getObjectId());
		if (mission == null)
		{
			player.sendMessage("[Caravane] Vous n'avez aucune mission en cours.");
			return false;
		}
		
		if (mission.getRoute().getReceiverNpcId() != receiverNpcId)
		{
			player.sendMessage("[Caravane] Ce n'est pas votre destination. Vous devez vous rendre à " + mission.getRoute().getLabel() + ".");
			return false;
		}
		
		if (mission.isExpired())
		{
			cancelMission(player, "Temps écoulé ! La cargaison est perdue.");
			return false;
		}
		
		if (!player.hasPet() || !isBuffalo(player.getSummon()) || player.getSummon().isDead())
		{
			player.sendMessage("[Caravane] Votre Buffle doit être vivant et invoqué pour livrer.");
			return false;
		}
		
		final Pet pet = (Pet) player.getSummon();
		final Item cargo = pet.getInventory().getItemByItemId(mission.getCargoType().getItemId());
		if (cargo == null)
		{
			cancelMission(player, "La cargaison n'est plus dans le Buffle !");
			return false;
		}
		
		final PetInventoryUpdate petIU = new PetInventoryUpdate(cargo);
		pet.getInventory().destroyItem(ItemProcessType.FEE, cargo, player, null);
		pet.sendPacket(petIU);
		
		final int distIdx = mission.getRoute().getDistanceIndex();
		final int cargoIdx = mission.getCargoType().getDifficultyIndex();
		final int imperialCoins = REWARD_IMPERIAL_COINS[distIdx][cargoIdx];
		final int goldBars = REWARD_GOLD_BARS[distIdx][cargoIdx];
		
		giveItemWithSystemMsg(player, IMPERIAL_COIN_ID, imperialCoins);
		
		final MerchantGuild guild = MerchantGuildManager.getInstance().getGuildByPlayer(player.getObjectId());
		if ((guild != null) && (goldBars > 0))
		{
			giveItemWithSystemMsg(player, GOLD_BAR_ID, goldBars);
			guild.addToTreasury(goldBars * MerchantGuildManager.GOLD_BAR_VALUE);
			guild.recordTransaction(goldBars * MerchantGuildManager.GOLD_BAR_VALUE);
			MerchantGuildManager.getInstance().saveGuild(guild);
			player.sendMessage("[Caravane] " + goldBars + " Lingot(s) d'Or versé(s) au trésor de votre guilde '" + guild.getName() + "'.");
		}
		
		recordCompletion(player.getObjectId(), mission.getWeeklyKey());
		removeCaravanBuff(player);
		_activeMissions.remove(player.getObjectId());
		
		return true;
	}
	
	// =========================================================================
	// 5. Annulation / Échec
	// =========================================================================
	
	public void cancelMission(Player player, String reason)
	{
		final ActiveMission mission = _activeMissions.remove(player.getObjectId());
		if (mission == null)
		{
			return;
		}
		
		removeCargoFromPet(player, mission.getCargoType().getItemId());
		removeCaravanBuff(player);
		
		player.sendMessage("[Caravane] Mission annulée : " + reason);
	}
	
	public void onBuffaloDeath(Player owner, Player killer)
	{
		final ActiveMission mission = _activeMissions.remove(owner.getObjectId());
		if (mission == null)
		{
			return;
		}
		
		removeCargoFromPet(owner, mission.getCargoType().getItemId());
		removeCaravanBuff(owner);
		owner.sendMessage("[Caravane] Votre Buffle est mort ! La cargaison est perdue.");
		
		if ((killer != null) && (killer != owner))
		{
			final int pvpReward = PVP_REWARD_IMPERIAL_COINS[mission.getCargoType().getDifficultyIndex()];
			giveItemWithSystemMsg(killer, IMPERIAL_COIN_ID, pvpReward);
			killer.sendMessage("[Caravane] Vous avez intercepté une caravane !");
			
			killer.setKarma(killer.getKarma() + 500);
			killer.broadcastUserInfo();
		}
	}
	
	public void onPlayerLogout(Player player)
	{
		final ActiveMission mission = _activeMissions.remove(player.getObjectId());
		if (mission != null)
		{
			removeCargoFromPet(player, mission.getCargoType().getItemId());
			removeCaravanBuff(player);
		}
	}
	
	// =========================================================================
	// 6. Buff anti-TP
	// =========================================================================
	
	public static void applyCaravanBuff(Player player)
	{
		final Skill skill = SkillData.getInstance().getSkill(CARAVAN_BUFF_SKILL_ID, CARAVAN_BUFF_SKILL_LEVEL);
		if (skill != null)
		{
			skill.applyEffects(player, player);
		}
	}
	
	public static void removeCaravanBuff(Player player)
	{
		player.stopSkillEffects(SkillFinishType.REMOVED, CARAVAN_BUFF_SKILL_ID);
	}
	
	public static boolean hasCaravanBuff(Player player)
	{
		return player.isAffectedBySkill(CARAVAN_BUFF_SKILL_ID);
	}
	
	// =========================================================================
	// 7. Utilitaires
	// =========================================================================
	
	private void removeCargoFromPet(Player player, int cargoItemId)
	{
		if (player.hasPet() && isBuffalo(player.getSummon()))
		{
			final Pet pet = (Pet) player.getSummon();
			final Item cargo = pet.getInventory().getItemByItemId(cargoItemId);
			if (cargo != null)
			{
				final PetInventoryUpdate petIU = new PetInventoryUpdate(cargo);
				pet.getInventory().destroyItem(ItemProcessType.FEE, cargo, player, null);
				pet.sendPacket(petIU);
			}
		}
	}
	
	private static void giveItemWithSystemMsg(Player player, int itemId, long count)
	{
		final Item item = player.getInventory().addItem(ItemProcessType.REWARD, itemId, count, player, null);
		if (item == null)
		{
			return;
		}
		
		if (count > 1)
		{
			final SystemMessage sm = new SystemMessage(SystemMessageId.YOU_HAVE_EARNED_S2_S1_S);
			sm.addItemName(item);
			sm.addLong(count);
			player.sendPacket(sm);
		}
		else
		{
			final SystemMessage sm = new SystemMessage(SystemMessageId.YOU_HAVE_EARNED_S1);
			sm.addItemName(item);
			player.sendPacket(sm);
		}
		
		final StatusUpdate su = new StatusUpdate(player);
		su.addAttribute(StatusUpdate.CUR_LOAD, player.getCurrentLoad());
		player.sendPacket(su);
	}
	
	private void recordCompletion(int playerObjId, String missionKey)
	{
		final int currentWeek = getCurrentWeekNumber();
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("INSERT IGNORE INTO caravan_weekly_log (player_obj_id, mission_key, completed_at, week_number) VALUES (?, ?, ?, ?)"))
		{
			ps.setInt(1, playerObjId);
			ps.setString(2, missionKey);
			ps.setLong(3, System.currentTimeMillis());
			ps.setInt(4, currentWeek);
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			LOGGER.warning("CaravanManager.recordCompletion: " + e.getMessage());
		}
	}
	
	private void purgeOldWeeklyData()
	{
		final int currentWeek = getCurrentWeekNumber();
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("DELETE FROM caravan_weekly_log WHERE week_number < ?"))
		{
			ps.setInt(1, currentWeek - 1);
			final int purged = ps.executeUpdate();
			if (purged > 0)
			{
				LOGGER.info("CaravanManager: " + purged + " ancienne(s) entree(s) hebdomadaire(s) purgee(s).");
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("CaravanManager.purgeOldWeeklyData: " + e.getMessage());
		}
	}
	
	private void startExpirationChecker()
	{
		ThreadPool.scheduleAtFixedRate(() ->
		{
			final List<Integer> expiredIds = new ArrayList<>();
			for (Map.Entry<Integer, ActiveMission> entry : _activeMissions.entrySet())
			{
				if (entry.getValue().isExpired())
				{
					expiredIds.add(entry.getKey());
				}
			}
			
			for (int playerObjId : expiredIds)
			{
				final Player player = org.l2jmobius.gameserver.model.World.getInstance().getPlayer(playerObjId);
				if (player != null)
				{
					cancelMission(player, "Temps écoulé ! La cargaison est perdue.");
				}
				else
				{
					_activeMissions.remove(playerObjId);
				}
			}
		}, 60_000, 60_000);
	}
	
	public int getCompletedCountThisWeek(int playerObjId)
	{
		final int currentWeek = getCurrentWeekNumber();
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement("SELECT COUNT(*) FROM caravan_weekly_log WHERE player_obj_id = ? AND week_number = ?"))
		{
			ps.setInt(1, playerObjId);
			ps.setInt(2, currentWeek);
			try (ResultSet rs = ps.executeQuery())
			{
				if (rs.next())
				{
					return rs.getInt(1);
				}
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("CaravanManager.getCompletedCountThisWeek: " + e.getMessage());
		}
		return 0;
	}
	
	// =========================================================================
	// Singleton
	// =========================================================================
	
	public static CaravanManager getInstance()
	{
		return SingletonHolder.INSTANCE;
	}
	
	private static class SingletonHolder
	{
		protected static final CaravanManager INSTANCE = new CaravanManager();
	}
}
