/*
 * VoteRewardDelivery.java — Elmoreden II
 * 
 * Script custom L2J Mobius H5 — Livraison automatique des récompenses de vote.
 * 
 * Fonctionnement :
 *   - À chaque connexion d'un joueur, vérifie la table vote_history
 *   - Si des récompenses sont en attente (delivered = 0), les donne via addItem()
 *   - Met à jour delivered = 1 et delivered_at en BDD
 *   - Envoie un message au joueur pour chaque récompense reçue
 * 
 * Chemin : gameserver/data/scripts/custom/VoteRewardDelivery/VoteRewardDelivery.java
 */
package custom.VoteRewardDelivery;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;

import org.l2jmobius.commons.database.DatabaseFactory;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.events.AbstractScript;
import org.l2jmobius.gameserver.model.events.EventType;
import org.l2jmobius.gameserver.model.events.ListenerRegisterType;
import org.l2jmobius.gameserver.model.events.annotations.RegisterEvent;
import org.l2jmobius.gameserver.model.events.annotations.RegisterType;
import org.l2jmobius.gameserver.model.events.holders.actor.player.OnPlayerLogin;
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;

/**
 * Livre les récompenses de vote en attente au joueur lorsqu'il se connecte. Les récompenses proviennent de la table vote_history (colonne delivered = 0).
 * @author Elmoreden II
 */

public class VoteRewardDelivery extends AbstractScript
{
	// --- Requêtes SQL ---
	
	/** Sélection des récompenses en attente pour un personnage */
	private static final String SELECT_PENDING = "SELECT id, reward_item_id, reward_count, reward_name " + "FROM vote_history " + "WHERE char_obj_id = ? AND delivered = 0 AND reward_item_id IS NOT NULL";
	
	/** Marquer une récompense comme livrée */
	private static final String UPDATE_DELIVERED = "UPDATE vote_history " + "SET delivered = 1, delivered_at = NOW() " + "WHERE id = ?";
	
	/**
	 * Constructeur — enregistrement automatique du listener via annotations.
	 */
	public VoteRewardDelivery()
	{
		LOGGER.info("[VoteReward] Système de livraison des récompenses de vote chargé.");
	}
	
	/**
	 * Listener déclenché à chaque connexion d'un joueur. Vérifie et livre les récompenses de vote en attente.
	 * @param event l'événement de connexion
	 */
	@RegisterEvent(EventType.ON_PLAYER_LOGIN)
	@RegisterType(ListenerRegisterType.GLOBAL_PLAYERS)
	public void onPlayerLogin(OnPlayerLogin event)
	{
		final Player player = event.getPlayer();
		if (player == null)
		{
			return;
		}
		
		// Récupérer les récompenses en attente depuis la BDD
		final List<PendingReward> pendingRewards = loadPendingRewards(player.getObjectId());
		if (pendingRewards.isEmpty())
		{
			return;
		}
		
		// Livrer chaque récompense
		int deliveredCount = 0;
		for (PendingReward reward : pendingRewards)
		{
			// Donner l'item au joueur
			// Note : ItemProcessType.QUEST affiche "Vous avez obtenu…" dans le chat.
			// Si votre build dispose de ItemProcessType.REWARD, vous pouvez l'utiliser à la place.
			player.addItem(ItemProcessType.QUEST, reward.itemId, reward.count, player, true);
			
			// Marquer comme livré en BDD
			if (markAsDelivered(reward.voteId))
			{
				deliveredCount++;
			}
			
			// Message personnalisé en français
			player.sendMessage("Vote : vous avez reçu " + reward.count + "x " + reward.name + " !");
		}
		
		// Message récapitulatif si plusieurs récompenses
		if (deliveredCount > 1)
		{
			player.sendMessage("Au total, " + deliveredCount + " récompense(s) de vote ont été livrées.");
		}
		else if (deliveredCount == 1)
		{
			player.sendMessage("Merci d'avoir voté pour Elmoreden !");
		}
		
		LOGGER.info("[VoteReward] " + deliveredCount + " récompense(s) livrée(s) à " + player.getName() + " (objId: " + player.getObjectId() + ")");
	}
	
	/**
	 * Charge les récompenses en attente pour un personnage donné.
	 * @param charObjId l'object ID du personnage
	 * @return liste des récompenses en attente
	 */
	private List<PendingReward> loadPendingRewards(int charObjId)
	{
		final List<PendingReward> rewards = new ArrayList<>();
		
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(SELECT_PENDING))
		{
			ps.setInt(1, charObjId);
			try (ResultSet rs = ps.executeQuery())
			{
				while (rs.next())
				{
					rewards.add(new PendingReward(rs.getInt("id"), rs.getInt("reward_item_id"), rs.getLong("reward_count"), rs.getString("reward_name")));
				}
			}
		}
		catch (Exception e)
		{
			LOGGER.log(Level.WARNING, "[VoteReward] Erreur lors du chargement des récompenses pour charObjId " + charObjId, e);
		}
		
		return rewards;
	}
	
	/**
	 * Marque une récompense comme livrée dans la BDD.
	 * @param voteId l'identifiant du vote dans vote_history
	 * @return true si la mise à jour a réussi
	 */
	private boolean markAsDelivered(int voteId)
	{
		try (Connection con = DatabaseFactory.getConnection();
			PreparedStatement ps = con.prepareStatement(UPDATE_DELIVERED))
		{
			ps.setInt(1, voteId);
			return ps.executeUpdate() > 0;
		}
		catch (Exception e)
		{
			LOGGER.log(Level.WARNING, "[VoteReward] Erreur lors de la mise à jour delivered pour voteId " + voteId, e);
			return false;
		}
	}
	
	/**
	 * Structure interne pour stocker une récompense en attente.
	 */
	private static class PendingReward
	{
		final int voteId;
		final int itemId;
		final long count;
		final String name;
		
		PendingReward(int voteId, int itemId, long count, String name)
		{
			this.voteId = voteId;
			this.itemId = itemId;
			this.count = count;
			this.name = name;
		}
	}
	
	@Override
	public String getScriptName()
	{
		return "VoteRewardDelivery";
	}
	
	/**
	 * Point d'entrée du script — appelé par le ScriptEngine de L2J Mobius.
	 * @param args non utilisé
	 */
	public static void main(String[] args)
	{
		new VoteRewardDelivery();
	}
}