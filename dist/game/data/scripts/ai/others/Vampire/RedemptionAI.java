package ai.others.Vampire;

import org.l2jmobius.gameserver.data.xml.SkillData;
import org.l2jmobius.gameserver.managers.LycanManager;
import org.l2jmobius.gameserver.managers.VampireManager;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.model.skill.Skill;
import org.l2jmobius.gameserver.network.serverpackets.MagicSkillUse;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;

import ai.AbstractNpcAI;

/**
 * IA de la Pretresse Lyara (NPC 90232).
 * Leve les maledictions vampiriques et lycanthropes.
 * Cooldown de 15 jours. Applique Silence 2h apres la redemption.
 * @author Elmoreden II Staff
 */
public class RedemptionAI extends AbstractNpcAI
{
	private static final int NPC_ID = 90232;
	private static final int SILENCE_SKILL_ID = 10015;
	private static final int SILENCE_SKILL_LEVEL = 1;
	private static final long COOLDOWN_MS = 15L * 24 * 60 * 60 * 1000;
	private static final long REDEMPTION_COST = 500_000L;
	private static final String HTML_PATH = "data/scripts/ai/others/Vampire/Redemption/";

	public RedemptionAI()
	{
		addStartNpc(NPC_ID);
		addFirstTalkId(NPC_ID);
		addTalkId(NPC_ID);
	}

	@Override
	public String onFirstTalk(Npc npc, Player player)
	{
		showPage(player, npc, getEntryPage(player));
		return null;
	}

	@Override
	public String onTalk(Npc npc, Player player)
	{
		showPage(player, npc, getEntryPage(player));
		return null;
	}

	@Override
	public String onEvent(String event, Npc npc, Player player)
	{
		switch (event)
		{
			case "main":
				showPage(player, npc, getEntryPage(player));
				break;
			case "page2":
				showPage(player, npc, "90232-2.htm");
				break;
			case "page3":
				showPage(player, npc, "90232-3.htm");
				break;
			case "do_redeem":
				handleRedemption(player, npc);
				break;
		}
		return null;
	}

	private String getEntryPage(Player player)
	{
		final boolean isVampire = VampireManager.getInstance().isVampire(player.getObjectId());
		final boolean isLycan = LycanManager.getInstance().isLycan(player.getObjectId());
		return (isVampire || isLycan) ? "90232-1.htm" : "90232.htm";
	}

	private void showPage(Player player, Npc npc, String fileName)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		html.setFile(player, HTML_PATH + fileName);

		final boolean isVampire = VampireManager.getInstance().isVampire(player.getObjectId());
		final String curseType = isVampire ? "vampirique" : "lycanthrope";

		html.replace("%playername%", player.getName());
		html.replace("%cursetype%", curseType);
		html.replace("%cost%", String.valueOf(REDEMPTION_COST));

		player.sendPacket(html);
	}

	private void handleRedemption(Player player, Npc npc)
	{
		final boolean isVampire = VampireManager.getInstance().isVampire(player.getObjectId());
		final boolean isLycan = LycanManager.getInstance().isLycan(player.getObjectId());

		if (!isVampire && !isLycan)
		{
			player.sendMessage("[Redemption] Vous ne portez aucune malediction.");
			showPage(player, npc, "90232.htm");
			return;
		}

		// Check cooldown
		final long lastRedemption = player.getVariables().getLong("last_redemption", 0);
		if ((System.currentTimeMillis() - lastRedemption) < COOLDOWN_MS)
		{
			final long remainDays = (COOLDOWN_MS - (System.currentTimeMillis() - lastRedemption)) / (24 * 60 * 60 * 1000L);
			player.sendMessage("[Redemption] Le rituel ne peut etre accompli qu'une fois tous les 15 jours. Il reste " + remainDays + " jour(s).");
			return;
		}

		// Check adenas
		if (player.getAdena() < REDEMPTION_COST)
		{
			player.sendMessage("[Redemption] Vous n'avez pas assez d'adenas (" + (REDEMPTION_COST / 1000) + "k requis).");
			return;
		}

		// Prelever le cout
		player.reduceAdena(ItemProcessType.FEE, REDEMPTION_COST, player, true);

		// Purification
		if (isVampire)
		{
			VampireManager.getInstance().removeVampire(player);
		}
		else if (isLycan)
		{
			purifyLycan(player);
		}

		// Cooldown
		player.getVariables().set("last_redemption", System.currentTimeMillis());

		// Silence 2h
		final Skill silence = SkillData.getInstance().getSkill(SILENCE_SKILL_ID, SILENCE_SKILL_LEVEL);
		if (silence != null)
		{
			silence.applyEffects(npc, player);
		}

		// Animation
		player.broadcastPacket(new MagicSkillUse(player, player, 1217, 1, 3000, 0));

		// Page finale
		showPage(player, npc, "90232-4.htm");
	}

	private void purifyLycan(Player player)
	{
		// Retirer le skill de transformation lycan
		final Skill lycanSkill = player.getKnownSkill(10006);
		if (lycanSkill != null)
		{
			player.removeSkill(lycanSkill, true);
		}

		// Sortir du clan LaMeute
		if (player.getClan() != null)
		{
			final String clanName = player.getClan().getName();
			if (LycanManager.LYCAN_CLAN_NAME.equalsIgnoreCase(clanName))
			{
				player.getClan().removeClanMember(player.getObjectId(), 0);
				player.sendMessage("[Redemption] Vous avez quitte la Meute.");
			}
		}

		// Supprimer de la DB
		try (java.sql.Connection con = org.l2jmobius.commons.database.DatabaseFactory.getConnection();
			java.sql.PreparedStatement ps = con.prepareStatement("DELETE FROM lycan_players WHERE char_id = ?"))
		{
			ps.setInt(1, player.getObjectId());
			ps.executeUpdate();
		}
		catch (Exception e)
		{
			java.util.logging.Logger.getLogger(getClass().getName()).warning("RedemptionAI: Erreur purification lycan: " + e.getMessage());
		}

		// Retirer de la RAM
		LycanManager.getInstance().removeLycan(player.getObjectId());

		player.sendSkillList();
		player.sendMessage("[Redemption] La malediction lycanthrope a ete levee.");
	}

	public static void main(String[] args)
	{
		new RedemptionAI();
	}
}
