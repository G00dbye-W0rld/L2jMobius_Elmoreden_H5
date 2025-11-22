package fr.l2cqfd.rumor;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.l2jmobius.commons.database.DatabaseFactory;

public class RumorStorage
{
	private static final Logger LOGGER = LoggerFactory.getLogger(RumorStorage.class);
	public final RumorHolder _rumorHolder;
	
	private static final String SELECT = "SELECT text, tag, importance, player_name, timestamp FROM rumors ORDER BY timestamp DESC";
	private static final String INSERT = "INSERT INTO rumors (player_name, text, tag, importance, timestamp) VALUES (?, ?, ?, ?, ?)";
	
	public RumorStorage(RumorHolder rumorHolder)
	{
		_rumorHolder = rumorHolder;
	}
	
	public void restore()
	{
		if (_rumorHolder == null)
		{
			LOGGER.error("Could not restore Rumor data: RumorHolder is null");
			return;
		}
		
		int count = 0;
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement statement = con.prepareStatement(SELECT);
			ResultSet rset = statement.executeQuery())
		{
			while (rset.next())
			{
				RumorEntry entry = new RumorEntry(rset.getString("player_name"), rset.getString("text"), rset.getString("tag"), rset.getString("importance"), rset.getLong("timestamp"));
				
				RumorHolder.getInstance().addRumor(entry, false);
				count++;
			}
			
			LOGGER.info("Loaded {} rumors from database", count);
		}
		catch (Exception e)
		{
			LOGGER.error("Error while restoring Rumor data: {}", e.getMessage(), e);
		}
	}
	
	public void store(RumorEntry rumorEntry)
	{
		if (_rumorHolder == null)
		{
			LOGGER.error("Could not store Rumor data: RumorHolder is null");
			return;
		}
		
		if (rumorEntry == null)
		{
			LOGGER.error("Could not store Rumor data: RumorEntry is null");
			return;
		}
		
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement statement = con.prepareStatement(INSERT))
		{
			statement.setString(1, rumorEntry._playerName);
			statement.setString(2, rumorEntry._text);
			statement.setString(3, rumorEntry._tag);
			statement.setString(4, rumorEntry._importance);
			statement.setLong(5, rumorEntry._timestamp);
			
			int result = statement.executeUpdate();
			
			if (result > 0)
			{
				String textPreview = rumorEntry._text.length() > 50 ? rumorEntry._text.substring(0, 50) + "..." : rumorEntry._text;
				LOGGER.info("Rumor saved to database: {} - {}", rumorEntry._playerName, textPreview);
			}
			else
			{
				LOGGER.warn("Failed to save rumor to database for player: {}", rumorEntry._playerName);
			}
		}
		catch (Exception e)
		{
			LOGGER.error("Error while storing Rumor data: {}", e.getMessage(), e);
			LOGGER.error("Rumor details - Player: {}, Text: {}, Tag: {}", rumorEntry._playerName, rumorEntry._text, rumorEntry._tag);
		}
	}
}