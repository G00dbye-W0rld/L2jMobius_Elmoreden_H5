package fr.l2cqfd.election;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Logger;

import org.l2jmobius.commons.database.DatabaseFactory;
import fr.l2cqfd.election.ElectionManager.ElectionState;
import fr.l2cqfd.election.ElectionManager.CandidateInfo;


/**
 * Classe gérant le stockage et les opérations de base de données pour le système d'élection
 */

public class ElectionStorage {
    private static final Logger LOGGER = Logger.getLogger(ElectionStorage.class.getName());
    
    // Instance unique (Singleton)
    private static ElectionStorage _instance;
    
    // Constructeur privé (Singleton)
    private ElectionStorage() {
    }
    
    // Méthode pour obtenir l'instance unique
    public static ElectionStorage getInstance() {
        if (_instance == null) {
            _instance = new ElectionStorage();
        }
        return _instance;
    }
    
    /**
     * Classe pour stocker les données d'état de l'élection
     */
    public static class ElectionStateData {
        public ElectionState state;
        public long nextChangeTime;
        public int mayorId;
        public String mayorName;
    }
    
    /**
     * Initialise la structure de la base de données si nécessaire
     */
    public void initDatabase() {
        try (Connection con = DatabaseFactory.getConnection()) {
            // Table des candidats
            try (PreparedStatement ps = con.prepareStatement(
                    "CREATE TABLE IF NOT EXISTS elections (" +
                    "candidate_id INT PRIMARY KEY, " +
                    "candidate_name VARCHAR(35), " +
                    "votes INT DEFAULT 0, " +
                    "registration_time BIGINT)"
            )) {
                ps.execute();
            }
            
            // Table des votes
            try (PreparedStatement ps = con.prepareStatement(
                    "CREATE TABLE IF NOT EXISTS election_votes (" +
                    "voter_id INT, " +
                    "candidate_id INT, " +
                    "vote_time BIGINT, " +
                    "PRIMARY KEY (voter_id))"
            )) {
                ps.execute();
            }
            
            // Table de l'état de l'élection
            try (PreparedStatement ps = con.prepareStatement(
                    "CREATE TABLE IF NOT EXISTS election_state (" +
                    "state INT, " +
                    "next_change_time BIGINT, " +
                    "current_mayor_id INT, " +
                    "current_mayor_name VARCHAR(35), " +
                    "mayor_special_item_id INT DEFAULT 0)"
            )) {
                ps.execute();
            }
            
            // Vérifier si la table election_state est vide, si oui, l'initialiser
            try (PreparedStatement ps = con.prepareStatement("SELECT COUNT(*) FROM election_state")) {
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next() && rs.getInt(1) == 0) {
                        // Initialiser l'état du système d'élection
                        try (PreparedStatement insert = con.prepareStatement(
                                "INSERT INTO election_state (state, next_change_time, current_mayor_id, current_mayor_name) VALUES (?, ?, 0, '')"
                        )) {
                            insert.setInt(1, ElectionState.REGISTRATION.ordinal());
                            insert.setLong(2, System.currentTimeMillis() + (2 * 24 * 60 * 60 * 1000L)); // 1 semaine
                            insert.execute();
                        }
                    }
                }
            }

         // Table des récompenses du maire
            try (PreparedStatement ps = con.prepareStatement(
                    "CREATE TABLE IF NOT EXISTS mayor_rewards (" +
                    "player_id INT PRIMARY KEY, " +
                    "adena BIGINT, " +
                    "item_id INT, " +
                    "name_color INT, " +
                    "received TINYINT DEFAULT 0)"
            )) {
                ps.execute();
            }
        } catch (SQLException e) {
            LOGGER.warning("ElectionStorage: Error initializing database. " + e.getMessage());
            e.printStackTrace();
        }
    }
    
    /**
     * Charge l'état actuel du système d'élection depuis la base de données
     */
    public ElectionStateData loadElectionState() {
        try (Connection con = DatabaseFactory.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT state, next_change_time, current_mayor_id, current_mayor_name FROM election_state LIMIT 1")) {
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    ElectionStateData stateData = new ElectionStateData();
                    stateData.state = ElectionState.values()[rs.getInt("state")];
                    stateData.nextChangeTime = rs.getLong("next_change_time");
                    stateData.mayorId = rs.getInt("current_mayor_id");
                    stateData.mayorName = rs.getString("current_mayor_name");
                    return stateData;
                }
            }
        } catch (SQLException e) {
            LOGGER.warning("ElectionStorage: Error loading election state. " + e.getMessage());
            e.printStackTrace();
        }
        return null;
    }
    
    /**
     * Charge les candidats actuels depuis la base de données
     */
    public Map<Integer, CandidateInfo> loadCandidates() {
        Map<Integer, CandidateInfo> candidates = new HashMap<>();
        
        try (Connection con = DatabaseFactory.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT candidate_id, candidate_name, votes FROM elections")) {
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int candidateId = rs.getInt("candidate_id");
                    String candidateName = rs.getString("candidate_name");
                    int votes = rs.getInt("votes");
                    
                    candidates.put(candidateId, new CandidateInfo(candidateId, candidateName, votes));
                }
            }
        } catch (SQLException e) {
            LOGGER.warning("ElectionStorage: Error loading candidates. " + e.getMessage());
            e.printStackTrace();
        }
        
        return candidates;
    }
    
    /**
     * Enregistre les récompenses pour un maire hors ligne
     */
    public void storeOfflineMayorRewards(int mayorId, int adenaAmount, int specialItemId, int nameColor) {
        try (Connection con = DatabaseFactory.getConnection()) {
            // Stocker les récompenses dans la table mayor_rewards
            boolean exists = false;
            try (PreparedStatement ps = con.prepareStatement("SELECT 1 FROM mayor_rewards WHERE player_id = ?")) {
                ps.setInt(1, mayorId);
                try (ResultSet rs = ps.executeQuery()) {
                    exists = rs.next();
                }
            }
            
            if (exists) {
                // Mettre à jour l'entrée existante
                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE mayor_rewards SET adena = ?, item_id = ?, name_color = ?, received = 0 WHERE player_id = ?")) {
                    ps.setInt(1, adenaAmount);
                    ps.setInt(2, specialItemId);
                    ps.setInt(3, nameColor);
                    ps.setInt(4, mayorId);
                    ps.executeUpdate();
                }
            } else {
                // Créer une nouvelle entrée
                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO mayor_rewards (player_id, adena, item_id, name_color, received) VALUES (?, ?, ?, ?, 0)")) {
                    ps.setInt(1, mayorId);
                    ps.setInt(2, adenaAmount);
                    ps.setInt(3, specialItemId);
                    ps.setInt(4, nameColor);
                    ps.executeUpdate();
                }
            }
            
            LOGGER.info("ElectionStorage: Offline mayor rewards stored for player ID " + mayorId);
        } catch (SQLException e) {
            LOGGER.warning("ElectionStorage: Error storing offline mayor rewards: " + e.getMessage());
            e.printStackTrace();
        }
    }
    /**
     * Enregistre l'ID de l'item spécial du maire
     */
    public void storeMayorSpecialItem(int mayorId, int specialItemId) {
        try (Connection con = DatabaseFactory.getConnection();
             PreparedStatement ps = con.prepareStatement("UPDATE election_state SET mayor_special_item_id = ? WHERE current_mayor_id = ?")) {
            ps.setInt(1, specialItemId);
            ps.setInt(2, mayorId);
            ps.executeUpdate();
        } catch (SQLException e) {
            LOGGER.warning("ElectionStorage: Error storing mayor special item: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Retire les privilèges d'un maire hors ligne
     */
    public void removeOfflineMayorPrivileges(int mayorId, int specialItemId) {
        try (Connection con = DatabaseFactory.getConnection()) {
            // Supprimer l'item spécial (code inchangé)
            try (PreparedStatement ps = con.prepareStatement("DELETE FROM items WHERE owner_id = ? AND item_id = ?")) {
                ps.setInt(1, mayorId);
                ps.setInt(2, specialItemId);
                ps.executeUpdate();
            }
            
            // Réinitialiser la couleur du NOM (au lieu du titre)
            try (PreparedStatement ps = con.prepareStatement("UPDATE characters SET name_color = 0xFFFFFF WHERE charId = ?")) {
                ps.setInt(1, mayorId);
                ps.executeUpdate();
            }
            
            LOGGER.info("ElectionStorage: Offline mayor privileges removed for player ID " + mayorId);
        } catch (SQLException e) {
            LOGGER.warning("ElectionStorage: Error removing offline mayor privileges: " + e.getMessage());
            e.printStackTrace();
        }
    }
    
    /**
     * Vérifie si un joueur a déjà reçu ses récompenses de maire
     */
    public boolean hasReceivedMayorRewards(int playerId) {
        try (Connection con = DatabaseFactory.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT 1 FROM mayor_rewards WHERE player_id = ? AND received = 1")) {
            ps.setInt(1, playerId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            LOGGER.warning("ElectionStorage: Error checking if mayor received rewards: " + e.getMessage());
            e.printStackTrace();
        }
        return false;
    }

    /**
     * Récupère les récompenses en attente pour un maire
     */
    public Map<String, Object> getPendingMayorRewards(int playerId) {
        Map<String, Object> rewards = new HashMap<>();
        
        try (Connection con = DatabaseFactory.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT adena, item_id, name_color FROM mayor_rewards WHERE player_id = ? AND received = 0")) {
            ps.setInt(1, playerId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    rewards.put("adena", rs.getLong("adena"));
                    rewards.put("itemId", rs.getInt("item_id"));
                    rewards.put("nameColor", rs.getInt("name_color"));
                    return rewards;
                }
            }
        } catch (SQLException e) {
            LOGGER.warning("ElectionStorage: Error getting pending mayor rewards: " + e.getMessage());
            e.printStackTrace();
        }
        
        // Si aucune récompense n'est trouvée, initialiser avec des valeurs par défaut
        rewards.put("adena", (long) ElectionManager.MAYOR_ADENA_REWARD);
        rewards.put("itemId", ElectionManager.MAYOR_SPECIAL_ITEM_ID);
        rewards.put("nameColor", ElectionManager.MAYOR_NAME_COLOR);
        
        return rewards;
    }

    /**
     * Marque les récompenses comme reçues pour un maire
     */
    public void markMayorRewardsReceived(int playerId) {
        try (Connection con = DatabaseFactory.getConnection()) {
            // Vérifier si l'entrée existe déjà
            boolean exists = false;
            try (PreparedStatement ps = con.prepareStatement("SELECT 1 FROM mayor_rewards WHERE player_id = ?")) {
                ps.setInt(1, playerId);
                try (ResultSet rs = ps.executeQuery()) {
                    exists = rs.next();
                }
            }
            
            if (exists) {
                // Mettre à jour l'entrée existante
                try (PreparedStatement ps = con.prepareStatement("UPDATE mayor_rewards SET received = 1 WHERE player_id = ?")) {
                    ps.setInt(1, playerId);
                    ps.executeUpdate();
                }
            } else {
                // Créer une nouvelle entrée
                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO mayor_rewards (player_id, adena, item_id, name_color, received) VALUES (?, ?, ?, ?, 1)")) {
                    ps.setInt(1, playerId);
                    ps.setLong(2, ElectionManager.MAYOR_ADENA_REWARD);
                    ps.setInt(3, ElectionManager.MAYOR_SPECIAL_ITEM_ID);
                    ps.setInt(4, ElectionManager.MAYOR_NAME_COLOR);
                    ps.executeUpdate();
                }
            }
            
            LOGGER.info("ElectionStorage: Mayor rewards marked as received for player ID " + playerId);
        } catch (SQLException e) {
            LOGGER.warning("ElectionStorage: Error marking mayor rewards as received: " + e.getMessage());
            e.printStackTrace();
        }
    }
    /**
     * Met à jour l'état de l'élection dans la base de données
     */
    public void updateElectionState(ElectionState state, long nextChangeTime, int mayorId, String mayorName) {
        try (Connection con = DatabaseFactory.getConnection();
             PreparedStatement ps = con.prepareStatement("UPDATE election_state SET state = ?, next_change_time = ?, current_mayor_id = ?, current_mayor_name = ?")) {
            ps.setInt(1, state.ordinal());
            ps.setLong(2, nextChangeTime);
            ps.setInt(3, mayorId);
            ps.setString(4, mayorName);
            ps.executeUpdate();
        } catch (SQLException e) {
            LOGGER.warning("ElectionStorage: Error updating election state. " + e.getMessage());
            e.printStackTrace();
        }
    }
    
    /**
     * Vider les tables d'élection pour préparer la prochaine élection
     */
    public void clearElectionData() {
        try (Connection con = DatabaseFactory.getConnection()) {
            // Vider la table des candidats
            try (PreparedStatement ps = con.prepareStatement("DELETE FROM elections")) {
                ps.executeUpdate();
            }
            
            // Vider la table des votes
            try (PreparedStatement ps = con.prepareStatement("DELETE FROM election_votes")) {
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            LOGGER.warning("ElectionStorage: Error clearing election data. " + e.getMessage());
            e.printStackTrace();
        }
    }
    
    /**
     * Vérifie si un joueur est déjà inscrit comme candidat
     */
    public boolean isAlreadyCandidate(int playerId) {
        try (Connection con = DatabaseFactory.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT 1 FROM elections WHERE candidate_id = ?")) {
            ps.setInt(1, playerId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            LOGGER.warning("ElectionStorage: Error checking candidate. " + e.getMessage());
            e.printStackTrace();
        }
        return false;
    }
    
    /**
     * Ajoute un candidat à la base de données
     */
    public void addCandidateToDatabase(int playerId, String playerName) {
        try (Connection con = DatabaseFactory.getConnection();
             PreparedStatement ps = con.prepareStatement("INSERT INTO elections (candidate_id, candidate_name, votes, registration_time) VALUES (?, ?, 0, ?)")) {
            ps.setInt(1, playerId);
            ps.setString(2, playerName);
            ps.setLong(3, System.currentTimeMillis());
            ps.executeUpdate();
            
            LOGGER.info("ElectionStorage: Player " + playerName + " registered as candidate.");
        } catch (SQLException e) {
            LOGGER.warning("ElectionStorage: Error adding candidate. " + e.getMessage());
            e.printStackTrace();
        }
    }
    
    /**
     * Vérifie si un joueur a déjà voté
     */
    public boolean hasPlayerVoted(int playerId) {
        try (Connection con = DatabaseFactory.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT 1 FROM election_votes WHERE voter_id = ?")) {
            ps.setInt(1, playerId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            LOGGER.warning("ElectionStorage: Error checking if player voted. " + e.getMessage());
            e.printStackTrace();
        }
        return false;
    }
    
    /**
     * Vérifie si un candidat existe dans la base de données
     */
    public boolean candidateExistsInDatabase(int candidateId) {
        try (Connection con = DatabaseFactory.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT 1 FROM elections WHERE candidate_id = ?")) {
            ps.setInt(1, candidateId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            LOGGER.warning("ElectionStorage: Error checking candidate existence. " + e.getMessage());
            e.printStackTrace();
        }
        return false;
    }
    
    /**
     * Enregistre un vote pour un candidat
     * @return true si le vote a été enregistré avec succès
     */
    public boolean recordVote(int playerId, int candidateId) {
        boolean success = false;
        
        try (Connection con = DatabaseFactory.getConnection()) {
            // Utilisez une transaction pour garantir l'intégrité des données
            con.setAutoCommit(false);
            
            try {
                // Enregistrer le vote du joueur
                try (PreparedStatement ps = con.prepareStatement("INSERT INTO election_votes (voter_id, candidate_id, vote_time) VALUES (?, ?, ?)")) {
                    ps.setInt(1, playerId);
                    ps.setInt(2, candidateId);
                    ps.setLong(3, System.currentTimeMillis());
                    ps.executeUpdate();
                }

                // Mettre à jour le nombre de votes du candidat
                try (PreparedStatement ps = con.prepareStatement("UPDATE elections SET votes = votes + 1 WHERE candidate_id = ?")) {
                    ps.setInt(1, candidateId);
                    ps.executeUpdate();
                }
                
                // Valider la transaction
                con.commit();
                success = true;
                
                LOGGER.info("ElectionStorage: Vote recorded successfully for player " + playerId + " to candidate " + candidateId);
            } catch (SQLException e) {
                // En cas d'erreur, annuler la transaction
                con.rollback();
                LOGGER.warning("ElectionStorage: Error recording vote, transaction rolled back. " + e.getMessage());
                e.printStackTrace();
            } finally {
                // Restaurer le mode autocommit
                con.setAutoCommit(true);
            }
        } catch (SQLException e) {
            LOGGER.warning("ElectionStorage: Database connection error. " + e.getMessage());
            e.printStackTrace();
        }
        
        return success;
    }
    /**
     * Récupère un candidat par son ID
     */
    public CandidateInfo getCandidateById(int candidateId) {
        try (Connection con = DatabaseFactory.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT candidate_id, candidate_name, votes FROM elections WHERE candidate_id = ?")) {
            
            ps.setInt(1, candidateId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    int id = rs.getInt("candidate_id");
                    String name = rs.getString("candidate_name");
                    int votes = rs.getInt("votes");
                    
                    return new CandidateInfo(id, name, votes);
                }
            }
        } catch (SQLException e) {
            LOGGER.warning("ElectionStorage: Error getting candidate by ID: " + e.getMessage());
        }
        
        return null;
    }
    
    /**
     * Récupère le candidat ayant le plus de votes
     */
    public CandidateInfo getMayorCandidate() {
        try (Connection con = DatabaseFactory.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT candidate_id, candidate_name, votes FROM elections ORDER BY votes DESC LIMIT 1")) {
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    int votes = rs.getInt("votes");
                    
                    // S'il y a au moins un vote, retourner le candidat
                    if (votes > 0) {
                        int candidateId = rs.getInt("candidate_id");
                        String candidateName = rs.getString("candidate_name");
                        return new CandidateInfo(candidateId, candidateName, votes);
                    }
                }
            }
        } catch (SQLException e) {
            LOGGER.warning("ElectionStorage: Error determining mayor. " + e.getMessage());
            e.printStackTrace();
        }
        return null;
    }
    
    /**
     * Récupère tous les votants pour un candidat spécifique
     */
    public Map<Integer, Long> getVotersForCandidate(int candidateId) {
        Map<Integer, Long> voters = new HashMap<>();
        
        try (Connection con = DatabaseFactory.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT voter_id, vote_time FROM election_votes WHERE candidate_id = ?")) {
            ps.setInt(1, candidateId);
            
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int voterId = rs.getInt("voter_id");
                    long voteTime = rs.getLong("vote_time");
                    voters.put(voterId, voteTime);
                }
            }
        } catch (SQLException e) {
            LOGGER.warning("ElectionStorage: Error getting voters for candidate: " + e.getMessage());
            e.printStackTrace();
        }
        
        return voters;
    }
    
    /**
     * Obtient le nombre total de votes dans l'élection actuelle
     */
    public int getTotalVotes() {
        try (Connection con = DatabaseFactory.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT COUNT(*) FROM election_votes")) {
            
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        } catch (SQLException e) {
            LOGGER.warning("ElectionStorage: Error getting total votes: " + e.getMessage());
            e.printStackTrace();
        }
        
        return 0;
    }
}