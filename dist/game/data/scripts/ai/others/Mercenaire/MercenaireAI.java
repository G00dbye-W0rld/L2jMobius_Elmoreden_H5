package ai.others.Mercenaire;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;

import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.gameserver.data.xml.SkillData;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.actor.Summon;
import org.l2jmobius.gameserver.model.skill.Skill;
import org.l2jmobius.gameserver.network.serverpackets.MagicSkillUse;

import ai.AbstractNpcAI;

public class MercenaireAI extends AbstractNpcAI
{
	private static final int MERCENAIRE_ID = 90101;
	
	private static final int HEAL_SKILL_ID = 10004; // ID du sort de soin HP
	private static final int HEAL_THRESHOLD = 50; // Seuil de PV pour soigner
	private static final int HEAL_COOLDOWN = 15000; // Cooldown du soin (15 sec)
	
	private static final int MANA_SKILL_ID = 10005; // ID du sort de regen MP
	private static final int MANA_THRESHOLD = 40; // Seuil de MP pour soigner
	private static final int MANA_COOLDOWN = 15000; // Cooldown de la regen (15 sec)
	
	private final Map<Integer, ScheduledFuture<?>> healTasks = new ConcurrentHashMap<>();
	private final Map<Integer, ScheduledFuture<?>> manaTasks = new ConcurrentHashMap<>();
	
	public MercenaireAI()
	{
		System.out.println("[MercenaireAI] Script chargé !");
		addSummonSpawnId(MERCENAIRE_ID);
	}
	
	@Override
	public void onSummonSpawn(Summon summon)
	{
		if ((summon == null) || (summon.getId() != MERCENAIRE_ID))
		{
			return;
		}
		
		Player owner = summon.getOwner();
		if (owner == null)
		{
			return;
		}
		
		System.out.println("[MercenaireAI] Mercenaire invoqué par " + owner.getName());
		
		adjustPetLevelBasedOnPlayer(owner, summon);
		resetPetStats(summon);
		startHealTask(summon, owner);
		startManaTask(summon, owner);
		
	}
	
	private void adjustPetLevelBasedOnPlayer(Player player, Summon pet)
	{
		int playerLevel = player.getLevel();
		int targetLevel = Math.min(playerLevel, 80);
		
		if (pet.getLevel() == targetLevel)
		{
			return;
		}
		
		long requiredExp = pet.getStat().getExpForLevel(targetLevel);
		pet.getStat().addExp(requiredExp - pet.getStat().getExp());
		
		pet.getAbnormalVisualEffects();
		pet.broadcastStatusUpdate();
		pet.sendInfo(player);
		
	}
	
	private void resetPetStats(Summon pet)
	{
		pet.setCurrentHp(pet.getMaxHp());
		pet.setCurrentMp(pet.getMaxMp());
		pet.broadcastStatusUpdate();
	}
	
	private void startHealTask(Summon pet, Player player)
	{
		if ((pet == null) || (player == null))
		{
			return;
		}
		
		int playerId = player.getObjectId();
		stopHealTask(playerId);
		
		ScheduledFuture<?> task = ThreadPool.scheduleAtFixedRate(() ->
		{
			if (player.isDead() || pet.isDead() || (pet.getOwner() == null) || !pet.getOwner().equals(player))
			{
				
				stopHealTask(playerId);
				return;
			}
			if (!player.isOnline() || (player.getSummon() == null) || !player.getSummon().equals(pet))
			{
				
				stopHealTask(playerId);
				return;
			}
			
			// Vérifications supplémentaires pour éviter les erreurs
			if (player.getCurrentHp() < (player.getMaxHp() * (HEAL_THRESHOLD / 100.0)))
			{
				Skill healSkill = SkillData.getInstance().getSkill(HEAL_SKILL_ID, 1);
				
				if ((healSkill == null) || pet.isSkillDisabled(healSkill) || pet.isCastingNow() || pet.isAttackingNow() || player.isInvul())
				{
					return;
				}
				
				pet.setTarget(player); // 🔹 Forcer la cible avant le sort de soin
				if (!healSkill.checkCondition(pet, player, false))
				{
					return;
				}
				
				pet.broadcastPacket(new MagicSkillUse(pet, player, healSkill.getId(), healSkill.getLevel(), 0, 0));
				
				if (!pet.useMagic(healSkill, false, false))
				{
					ThreadPool.schedule(() -> startHealTask(pet, player), 5000);
				}
			}
		}, 6000, HEAL_COOLDOWN);
		
		healTasks.put(playerId, task);
	}
	
	private void stopHealTask(int playerId)
	{
		ScheduledFuture<?> task = healTasks.remove(playerId);
		if (task != null)
		{
			task.cancel(true);
			
		}
	}
	
	private void startManaTask(Summon pet, Player player)
	{
		if ((pet == null) || (player == null))
		{
			return;
		}
		
		int playerId = player.getObjectId();
		stopManaTask(playerId);
		
		ScheduledFuture<?> task = ThreadPool.scheduleAtFixedRate(() ->
		{
			if (player.isDead() || pet.isDead() || (pet.getOwner() == null) || !pet.getOwner().equals(player))
			{
				
				stopManaTask(playerId);
				return;
			}
			if (!player.isOnline() || (player.getSummon() == null) || !player.getSummon().equals(pet))
			{
				
				stopManaTask(playerId);
				return;
			}
			
			// Vérifications supplémentaires pour éviter les erreurs
			if (player.getCurrentMp() < (player.getMaxMp() * (MANA_THRESHOLD / 100.0)))
			{
				Skill manaSkill = SkillData.getInstance().getSkill(MANA_SKILL_ID, 1);
				
				if ((manaSkill == null) || pet.isSkillDisabled(manaSkill) || pet.isCastingNow() || pet.isAttackingNow() || player.isInvul())
				{
					return;
				}
				pet.setTarget(player); // 🔹 Forcer la cible avant le sort de mana
				if (!manaSkill.checkCondition(pet, player, false))
				{
					
					return;
				}
				
				pet.broadcastPacket(new MagicSkillUse(pet, player, manaSkill.getId(), manaSkill.getLevel(), 0, 0));
				
				if (!pet.useMagic(manaSkill, false, false))
				{
					ThreadPool.schedule(() -> startManaTask(pet, player), 5000);
				}
			}
		}, 6000, MANA_COOLDOWN);
		
		manaTasks.put(playerId, task);
	}
	
	private void stopManaTask(int playerId)
	{
		ScheduledFuture<?> task = manaTasks.remove(playerId);
		if (task != null)
		{
			task.cancel(true);
			
		}
	}
	
	public static void main(String[] args)
	{
		new MercenaireAI();
	}
}
