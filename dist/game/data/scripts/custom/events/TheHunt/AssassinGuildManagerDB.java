/*
 /*
 * This file is part of the L2J Mobius project.
 * 
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 * 
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * General Public License for more details.
 * 
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package custom.events.TheHunt;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.logging.Logger;

import org.l2jmobius.commons.database.DatabaseFactory;

/**
 * Gestionnaire de base de données pour la Guilde des Assassins
 * @author Harda
 */
public class AssassinGuildManagerDB
{
    private static final Logger LOGGER = Logger.getLogger(AssassinGuildManagerDB.class.getName());
    
    // Requêtes SQL
    private static final String SELECT_PLAYER_ASSASSIN = "SELECT COUNT(*) FROM rp_job WHERE player_id = ? AND job = 'assassin'";
    private static final String INSERT_PLAYER_ASSASSIN = "INSERT INTO rp_job (player_id, job) VALUES (?, 'assassin')";
    private static final String DELETE_PLAYER_ASSASSIN = "DELETE FROM rp_job WHERE player_id = ? AND job = 'assassin'";
    private static final String CREATE_TABLE_IF_NOT_EXISTS = "CREATE TABLE IF NOT EXISTS rp_job (player_id INT NOT NULL, job VARCHAR(50) NOT NULL, PRIMARY KEY (player_id, job))";
    
    static
    {
        // S'assurer que la table existe au chargement de la classe
        createTableIfNotExists();
    }
    
    /**
     * Crée la table rp_job si elle n'existe pas déjà
     */
    private static void createTableIfNotExists()
    {
        try (Connection con = DatabaseFactory.getConnection();
             PreparedStatement ps = con.prepareStatement(CREATE_TABLE_IF_NOT_EXISTS))
        {
            ps.execute();
            LOGGER.info("AssassinGuildManagerDB: Table rp_job checked/created successfully");
        }
        catch (SQLException e)
        {
            LOGGER.severe("AssassinGuildManagerDB: Error creating rp_job table: " + e.getMessage());
            e.printStackTrace();
        }
    }
    
    /**
     * Vérifie si un joueur est inscrit comme assassin
     * @param playerId L'ID du joueur
     * @return true si le joueur est assassin, false sinon
     */
    public static boolean isPlayerAssassin(int playerId)
    {
        try (Connection con = DatabaseFactory.getConnection();
             PreparedStatement ps = con.prepareStatement(SELECT_PLAYER_ASSASSIN))
        {
            ps.setInt(1, playerId);
            
            try (ResultSet rs = ps.executeQuery())
            {
                if (rs.next())
                {
                    boolean isAssassin = rs.getInt(1) > 0;
                    LOGGER.fine("AssassinGuildManagerDB: Player " + playerId + " assassin status: " + isAssassin);
                    return isAssassin;
                }
            }
        }
        catch (SQLException e)
        {
            LOGGER.warning("AssassinGuildManagerDB: Error checking player assassin status for player " + playerId + ": " + e.getMessage());
            e.printStackTrace();
        }
        
        return false;
    }
    
    /**
     * Ajoute un joueur à la guilde des assassins
     * @param playerId L'ID du joueur
     * @return true si l'ajout a réussi, false sinon
     */
    public static boolean addPlayerToGuild(int playerId)
    {
        // Vérifier d'abord si le joueur n'est pas déjà inscrit
        if (isPlayerAssassin(playerId))
        {
            LOGGER.info("AssassinGuildManagerDB: Player " + playerId + " is already an assassin");
            return false;
        }
        
        try (Connection con = DatabaseFactory.getConnection();
             PreparedStatement ps = con.prepareStatement(INSERT_PLAYER_ASSASSIN))
        {
            ps.setInt(1, playerId);
            
            int rowsAffected = ps.executeUpdate();
            boolean success = rowsAffected > 0;
            
            if (success)
            {
                LOGGER.info("AssassinGuildManagerDB: Player " + playerId + " successfully added to assassin guild");
            }
            else
            {
                LOGGER.warning("AssassinGuildManagerDB: Failed to add player " + playerId + " to assassin guild - no rows affected");
            }
            
            return success;
        }
        catch (SQLException e)
        {
            LOGGER.severe("AssassinGuildManagerDB: Error adding player " + playerId + " to assassin guild: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }
    
    /**
     * Retire un joueur de la guilde des assassins
     * @param playerId L'ID du joueur
     * @return true si la suppression a réussi, false sinon
     */
    public static boolean removePlayerFromGuild(int playerId)
    {
        // Vérifier d'abord si le joueur est bien inscrit
        if (!isPlayerAssassin(playerId))
        {
            LOGGER.info("AssassinGuildManagerDB: Player " + playerId + " is not an assassin");
            return false;
        }
        
        try (Connection con = DatabaseFactory.getConnection();
             PreparedStatement ps = con.prepareStatement(DELETE_PLAYER_ASSASSIN))
        {
            ps.setInt(1, playerId);
            
            int rowsAffected = ps.executeUpdate();
            boolean success = rowsAffected > 0;
            
            if (success)
            {
                LOGGER.info("AssassinGuildManagerDB: Player " + playerId + " successfully removed from assassin guild");
            }
            else
            {
                LOGGER.warning("AssassinGuildManagerDB: Failed to remove player " + playerId + " from assassin guild - no rows affected");
            }
            
            return success;
        }
        catch (SQLException e)
        {
            LOGGER.severe("AssassinGuildManagerDB: Error removing player " + playerId + " from assassin guild: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }
    
    /**
     * Compte le nombre total d'assassins inscrits
     * @return Le nombre d'assassins inscrits
     */
    public static int getTotalAssassinsCount()
    {
        try (Connection con = DatabaseFactory.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT COUNT(*) FROM rp_job WHERE job = 'assassin'"))
        {
            try (ResultSet rs = ps.executeQuery())
            {
                if (rs.next())
                {
                    int count = rs.getInt(1);
                    LOGGER.fine("AssassinGuildManagerDB: Total assassins count: " + count);
                    return count;
                }
            }
        }
        catch (SQLException e)
        {
            LOGGER.warning("AssassinGuildManagerDB: Error getting total assassins count: " + e.getMessage());
            e.printStackTrace();
        }
        
        return 0;
    }
}