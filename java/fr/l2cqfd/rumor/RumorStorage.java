package fr.l2cqfd.rumor;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

import org.l2jmobius.commons.database.DatabaseFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class RumorStorage {
	private static final Logger _log = LoggerFactory.getLogger(RumorStorage.class);
	public final RumorHolder _rumorHolder;
	
	public static final String SELECT = "SELECT text, tag, importance, player_name,timestamp FROM rumors ORDER BY timestamp";
	public static final String INSERT = "INSERT INTO rumors (player_name, text, tag, importance, timestamp) VALUES (?, ?, ?, ?, ?)";
	
	
	public RumorStorage(RumorHolder rumorHolder)
	{
		_rumorHolder = rumorHolder;
	}
	
	
	public void restore()
	{
		if(_rumorHolder == null)
		{
			_log.info("Could not restore display data _dressme.getCharDisplay() == null");
			return;
		}
		
		
		try (Connection con = DatabaseFactory.getConnection())
		{
			try (PreparedStatement statement = con.prepareStatement(SELECT))
			{
				ResultSet rset = statement.executeQuery();
				while (rset.next())
				{
					RumorHolder.getInstance().addRumor(
							new RumorEntry(
									rset.getString("player_name"),
									rset.getString("text"),
									rset.getString("tag"),
									rset.getString("importance"),
									rset.getLong("timestamp")),false);

				}
				
				statement.close();
			}
		}
		catch (Exception e)
		{
			_log.info("Could not restore Rumor Data " + e.getMessage(), e);
		}
	}
	
	public void store(RumorEntry rumorEntry)
	{
		if(_rumorHolder == null)
		{
			_log.info("Could not restore display data _dressme.getCharDisplay() == null");
			return;
		}
		
		try (Connection con = DatabaseFactory.getConnection())
		{
			try (PreparedStatement statement = con.prepareStatement(INSERT))
			{
				statement.setString(1, rumorEntry._playerName);
				statement.setString(2, rumorEntry._text);
				statement.setString(3, rumorEntry._tag);
				statement.setString(4, rumorEntry._importance);
				statement.setLong(5, rumorEntry._timestamp);
				statement.executeUpdate();
				statement.close();
			}
		}
		catch (Exception e)
		{
			_log.info("Could not store Rumor Data " + e.getMessage(), e);
		}
	}
}
