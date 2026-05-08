package org.l2jmobius.gameserver.model.companions;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.logging.Logger;

import org.l2jmobius.commons.database.DatabaseFactory;

/**
 * Données de persistance d'un compagnon personnel.
 * @author Elmoreden II Staff
 */
public class CompanionHolder
{
	private static final Logger LOGGER = Logger.getLogger(CompanionHolder.class.getName());

	private static final String LOAD_SQL = "SELECT * FROM companion_data WHERE player_obj_id = ?";
	private static final String INSERT_SQL = "INSERT INTO companion_data (player_obj_id, class_id, hair, hair_color, face, sex, race, equip_rhand, equip_lhand, equip_chest, equip_legs, equip_feet, equip_gloves, equip_head, companion_name, background, active, equip_hair) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,0,?)";
	private static final String UPDATE_SQL = "UPDATE companion_data SET class_id=?, hair=?, hair_color=?, face=?, sex=?, race=?, equip_rhand=?, equip_lhand=?, equip_chest=?, equip_legs=?, equip_feet=?, equip_gloves=?, equip_head=?, companion_name=?, background=?, active=0, equip_hair=? WHERE player_obj_id=?";
	private static final String DELETE_SQL = "DELETE FROM companion_data WHERE player_obj_id = ?";

	private final int _playerObjId;
	private int _classId;
	private int _hair;
	private int _hairColor;
	private int _face;
	private int _sex;   // 0=Male, 1=Female
	private int _race;  // Race ordinal (0=Human, 1=Elf, 2=DarkElf, 3=Orc, 4=Dwarf, 5=Kamael)
	private int _equipRHand;
	private int _equipLHand;
	private int _equipChest;
	private int _equipLegs;
	private int _equipFeet;
	private int _equipGloves;
	private int _equipHead;
	private String _companionName;
	private String _background;
	private int _equipHair;

	private CompanionHolder(int playerObjId)
	{
		_playerObjId = playerObjId;
	}

	/**
	 * Charge les données du compagnon depuis la DB.
	 * @return CompanionHolder si trouvé, null sinon
	 */
	public static CompanionHolder loadFromDb(int playerObjId)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(LOAD_SQL))
		{
			ps.setInt(1, playerObjId);
			try (ResultSet rs = ps.executeQuery())
			{
				if (rs.next())
				{
					final CompanionHolder holder = new CompanionHolder(playerObjId);
					holder._classId = rs.getInt("class_id");
					holder._hair = rs.getInt("hair");
					holder._hairColor = rs.getInt("hair_color");
					holder._face = rs.getInt("face");
					holder._sex = rs.getInt("sex");
					holder._race = rs.getInt("race");
					holder._equipRHand = rs.getInt("equip_rhand");
					holder._equipLHand = rs.getInt("equip_lhand");
					holder._equipChest = rs.getInt("equip_chest");
					holder._equipLegs = rs.getInt("equip_legs");
					holder._equipFeet = rs.getInt("equip_feet");
					holder._equipGloves = rs.getInt("equip_gloves");
					holder._equipHead = rs.getInt("equip_head");
					holder._companionName = rs.getString("companion_name");
					holder._background = rs.getString("background");
					holder._equipHair = rs.getInt("equip_hair");
					return holder;
				}
			}
		}
		catch (Exception e)
		{
			LOGGER.warning("CompanionHolder: Erreur chargement playerObjId=" + playerObjId + " : " + e.getMessage());
		}
		return null;
	}

	/**
	 * Crée et insère un nouveau compagnon en DB.
	 */
	public static CompanionHolder createNew(int playerObjId, int classId, int sex, int race, String name)
	{
		final CompanionHolder holder = new CompanionHolder(playerObjId);
		holder._classId = classId;
		holder._hair = 0;
		holder._hairColor = 0;
		holder._face = 0;
		holder._sex = sex;
		holder._race = race;
		holder._equipRHand = 0;
		holder._equipLHand = 0;
		holder._equipChest = 0;
		holder._equipLegs = 0;
		holder._equipFeet = 0;
		holder._equipGloves = 0;
		holder._equipHead = 0;
		holder._companionName = name;
		holder._background = "";
		holder._equipHair = 0;

		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(INSERT_SQL))
		{
			ps.setInt(1, playerObjId);
			ps.setInt(2, classId);
			ps.setInt(3, 0);
			ps.setInt(4, 0);
			ps.setInt(5, 0);
			ps.setInt(6, sex);
			ps.setInt(7, race);
			ps.setInt(8, 0);
			ps.setInt(9, 0);
			ps.setInt(10, 0);
			ps.setInt(11, 0);
			ps.setInt(12, 0);
			ps.setInt(13, 0);
			ps.setInt(14, 0);
			ps.setString(15, name);
			ps.setString(16, "");
			// active=0 hardcodé, equip_hair param 17
			ps.setInt(17, 0);
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			LOGGER.warning("CompanionHolder: Erreur création playerObjId=" + playerObjId + " : " + e.getMessage());
		}
		return holder;
	}

	/**
	 * Supprime le compagnon de la DB (mort permanente).
	 */
	public static void deleteFromDb(int playerObjId)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(DELETE_SQL))
		{
			ps.setInt(1, playerObjId);
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			LOGGER.warning("CompanionHolder: Erreur suppression playerObjId=" + playerObjId + " : " + e.getMessage());
		}
	}

	/**
	 * Sauvegarde l'état courant en DB (UPDATE).
	 */
	public void saveToDb()
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(UPDATE_SQL))
		{
			ps.setInt(1, _classId);
			ps.setInt(2, _hair);
			ps.setInt(3, _hairColor);
			ps.setInt(4, _face);
			ps.setInt(5, _sex);
			ps.setInt(6, _race);
			ps.setInt(7, _equipRHand);
			ps.setInt(8, _equipLHand);
			ps.setInt(9, _equipChest);
			ps.setInt(10, _equipLegs);
			ps.setInt(11, _equipFeet);
			ps.setInt(12, _equipGloves);
			ps.setInt(13, _equipHead);
			ps.setString(14, _companionName);
			ps.setString(15, _background);
			// active=0 hardcodé, equip_hair param 16
			ps.setInt(16, _equipHair);
			ps.setInt(17, _playerObjId);
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			LOGGER.warning("CompanionHolder: Erreur sauvegarde playerObjId=" + _playerObjId + " : " + e.getMessage());
		}
	}

	// =========================================================================
	// Setters
	// =========================================================================

	public void setCompanionName(String name)
	{
		_companionName = name;
	}

	public void setBackground(String bg)
	{
		_background = bg;
	}

	public void setEquipHair(int hair)
	{
		_equipHair = hair;
	}

	public void setEquipment(int rhand, int lhand, int chest, int legs, int feet, int gloves, int head)
	{
		_equipRHand = rhand;
		_equipLHand = lhand;
		_equipChest = chest;
		_equipLegs = legs;
		_equipFeet = feet;
		_equipGloves = gloves;
		_equipHead = head;
	}

	// =========================================================================
	// Getters
	// =========================================================================

	public int getPlayerObjId()
	{
		return _playerObjId;
	}

	public int getClassId()
	{
		return _classId;
	}

	public int getHair()
	{
		return _hair;
	}

	public int getHairColor()
	{
		return _hairColor;
	}

	public int getFace()
	{
		return _face;
	}

	/** 0=Male, 1=Female */
	public int getSex()
	{
		return _sex;
	}

	/** Race ordinal (0=Human, 1=Elf, 2=DarkElf, 3=Orc, 4=Dwarf, 5=Kamael) */
	public int getRace()
	{
		return _race;
	}

	public int getEquipRHand()
	{
		return _equipRHand;
	}

	public int getEquipLHand()
	{
		return _equipLHand;
	}

	public int getEquipChest()
	{
		return _equipChest;
	}

	public int getEquipLegs()
	{
		return _equipLegs;
	}

	public int getEquipFeet()
	{
		return _equipFeet;
	}

	public int getEquipGloves()
	{
		return _equipGloves;
	}

	public int getEquipHead()
	{
		return _equipHead;
	}

	public String getCompanionName()
	{
		return _companionName;
	}

	public String getBackground()
	{
		return _background;
	}

	public int getEquipHair()
	{
		return _equipHair;
	}
}
