package org.l2jmobius.gameserver.network.serverpackets;

import org.l2jmobius.commons.network.WritableBuffer;
import org.l2jmobius.gameserver.managers.CompanionManager;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.companions.CompanionHolder;
import org.l2jmobius.gameserver.model.zone.ZoneId;
import org.l2jmobius.gameserver.network.GameClient;
import org.l2jmobius.gameserver.network.ServerPackets;

/**
 * Packet CHAR_INFO dynamique pour les compagnons personnels.
 * Même structure que FakePlayerInfo mais lit l'apparence depuis CompanionHolder
 * plutôt que depuis le template NPC statique.
 * @author Elmoreden II Staff
 */
public class DynamicFakePlayerInfo extends ServerPacket
{
	private final Npc _npc;
	private final int _objId;
	private final int _x;
	private final int _y;
	private final int _z;
	private final int _heading;
	private final int _mAtkSpd;
	private final int _pAtkSpd;
	private final int _runSpd;
	private final int _walkSpd;
	private final int _swimRunSpd;
	private final int _swimWalkSpd;
	private final int _flyRunSpd;
	private final int _flyWalkSpd;
	private final double _moveMultiplier;
	private final float _attackSpeedMultiplier;
	private final CompanionHolder _holder;

	public DynamicFakePlayerInfo(Npc npc, CompanionHolder holder)
	{
		_npc = npc;
		_holder = holder;
		_objId = npc.getObjectId();
		_x = npc.getX();
		_y = npc.getY();
		_z = npc.getZ();
		_heading = npc.getHeading();
		_mAtkSpd = npc.getMAtkSpd();
		_pAtkSpd = (int) npc.getPAtkSpd();
		_attackSpeedMultiplier = npc.getAttackSpeedMultiplier();
		_moveMultiplier = npc.getMovementSpeedMultiplier();
		_runSpd = (int) Math.round(npc.getRunSpeed() / _moveMultiplier);
		_walkSpd = (int) Math.round(npc.getWalkSpeed() / _moveMultiplier);
		_swimRunSpd = (int) Math.round(npc.getSwimRunSpeed() / _moveMultiplier);
		_swimWalkSpd = (int) Math.round(npc.getSwimWalkSpeed() / _moveMultiplier);
		_flyRunSpd = npc.isFlying() ? _runSpd : 0;
		_flyWalkSpd = npc.isFlying() ? _walkSpd : 0;
	}

	@Override
	public void writeImpl(GameClient client, WritableBuffer buffer)
	{
		ServerPackets.CHAR_INFO.writeId(this, buffer);
		buffer.writeInt(_x);
		buffer.writeInt(_y);
		buffer.writeInt(_z);
		buffer.writeInt(0); // vehicleId
		buffer.writeInt(_objId);
		buffer.writeString(_holder.getCompanionName()); // nom réel du compagnon (Npc.getName() retourne toujours le template)
		buffer.writeInt(_holder.getRace());
		buffer.writeInt(_holder.getSex()); // 0=Male, 1=Female
		buffer.writeInt(_holder.getClassId());
		buffer.writeInt(0); // Inventory.PAPERDOLL_UNDER
		buffer.writeInt(_holder.getEquipHead());
		buffer.writeInt(_holder.getEquipRHand());
		buffer.writeInt(_holder.getEquipLHand());
		buffer.writeInt(_holder.getEquipGloves());
		buffer.writeInt(_holder.getEquipChest());
		buffer.writeInt(_holder.getEquipLegs());
		buffer.writeInt(_holder.getEquipFeet());
		buffer.writeInt(0); // cloak
		buffer.writeInt(_holder.getEquipRHand()); // dual hand
		buffer.writeInt(_holder.getEquipHair()); // hair accessory 1
		buffer.writeInt(0); // hair accessory 2
		buffer.writeInt(0); // Inventory.PAPERDOLL_RBRACELET
		buffer.writeInt(0); // Inventory.PAPERDOLL_LBRACELET
		buffer.writeInt(0); // Inventory.PAPERDOLL_DECO1
		buffer.writeInt(0); // Inventory.PAPERDOLL_DECO2
		buffer.writeInt(0); // Inventory.PAPERDOLL_DECO3
		buffer.writeInt(0); // Inventory.PAPERDOLL_DECO4
		buffer.writeInt(0); // Inventory.PAPERDOLL_DECO5
		buffer.writeInt(0); // Inventory.PAPERDOLL_DECO6
		buffer.writeInt(0); // Inventory.PAPERDOLL_BELT
		for (int i = 0; i < 21; i++)
		{
			buffer.writeInt(0);
		}
		buffer.writeInt(0); // getTalismanSlots
		buffer.writeInt(1); // canEquipCloak
		buffer.writeInt(_npc.getScriptValue()); // pvpFlag
		buffer.writeInt(_npc.getKarma());
		buffer.writeInt(_mAtkSpd);
		buffer.writeInt(_pAtkSpd);
		buffer.writeInt(0);
		buffer.writeInt(_runSpd);
		buffer.writeInt(_walkSpd);
		buffer.writeInt(_swimRunSpd);
		buffer.writeInt(_swimWalkSpd);
		buffer.writeInt(_flyRunSpd);
		buffer.writeInt(_flyWalkSpd);
		buffer.writeInt(_flyRunSpd);
		buffer.writeInt(_flyWalkSpd);
		buffer.writeDouble(_moveMultiplier);
		buffer.writeDouble(_attackSpeedMultiplier);
		buffer.writeDouble(_npc.getCollisionRadius());
		buffer.writeDouble(CompanionManager.getCollisionHeightForRace(_holder.getRace(), _holder.getSex()));
		buffer.writeInt(_holder.getHair());
		buffer.writeInt(_holder.getHairColor());
		buffer.writeInt(_holder.getFace());
		buffer.writeString(_npc.getTitle()); // titre = nom du propriétaire
		buffer.writeInt(0); // clanId
		buffer.writeInt(0); // crestId
		buffer.writeInt(0); // allyId
		buffer.writeInt(0); // allyCrestId
		buffer.writeByte(1); // isRunning (pas assis)
		buffer.writeByte(_npc.isRunning());
		buffer.writeByte(_npc.isInCombat());
		buffer.writeByte(_npc.isAlikeDead());
		buffer.writeByte(_npc.isInvisible());
		buffer.writeByte(0); // mount type
		buffer.writeByte(0); // privateStoreType
		buffer.writeShort(0); // cubics
		buffer.writeByte(0); // isInPartyMatchRoom
		buffer.writeInt(_npc.getAbnormalVisualEffects());
		buffer.writeByte(_npc.isInsideZone(ZoneId.WATER));
		buffer.writeShort(0); // recommends
		buffer.writeInt(0); // mountNpcId
		buffer.writeInt(_holder.getClassId());
		buffer.writeInt(0);
		buffer.writeByte(0); // weaponEnchantLevel
		buffer.writeByte(_npc.getTeam().getId());
		buffer.writeInt(0); // largeCrestId
		buffer.writeByte(0); // nobleLevel
		buffer.writeByte(0); // isHero
		buffer.writeByte(0); // isFishing
		buffer.writeInt(0); // baitX
		buffer.writeInt(0); // baitY
		buffer.writeInt(0); // baitZ
		buffer.writeInt(0xFFFFFF); // nameColor blanc
		buffer.writeInt(_heading);
		buffer.writeInt(0); // pledgeStatus
		buffer.writeInt(0); // pledgeType
		buffer.writeInt(0xECF9A2); // titleColor
		buffer.writeInt(0); // cursedWeapon
		buffer.writeInt(0); // clanReputation
		// T1
		buffer.writeInt(0); // transformationDisplayId
		buffer.writeInt(0); // agathionId
		// T2
		buffer.writeInt(1);
		// T2.3
		buffer.writeInt(_npc.getAbnormalVisualEffectSpecial());
	}
}
