package ai.others.Companion;

import org.l2jmobius.gameserver.managers.CompanionManager;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.companions.CompanionHolder;
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;

import ai.AbstractNpcAI;

/**
 * NPC Recruteur — permet d'acquérir un compagnon personnel. NPC ID : 90200
 * @author Elmoreden II Staff
 */
public class RecruiterAI extends AbstractNpcAI
{
	private static final int RECRUITER_ID = 90200;
	private static final long COMPANION_COST = 500_000L;
	
	private RecruiterAI()
	{
		addStartNpc(RECRUITER_ID);
		addTalkId(RECRUITER_ID);
		addFirstTalkId(RECRUITER_ID);
	}
	
	@Override
	public String onFirstTalk(Npc npc, Player player)
	{
		showMainPage(npc, player);
		return null;
	}
	
	@Override
	public String onEvent(String event, Npc npc, Player player)
	{
		if (event.equals("main"))
		{
			showMainPage(npc, player);
		}
		else if (event.startsWith("race_"))
		{
			final int race = safeParseInt(event.substring(5), 0);
			showGenderPage(npc, player, race);
		}
		else if (event.startsWith("confirm_"))
		{
			// confirm_<race>_<sex>_<classId>
			final String[] parts = event.split("_");
			if (parts.length == 4)
			{
				final int race = safeParseInt(parts[1], 0);
				final int sex = safeParseInt(parts[2], 0);
				final int classId = safeParseInt(parts[3], 0);
				processRecruitment(npc, player, race, sex, classId);
			}
		}
		else if (event.equals("Close"))
		{
			player.sendPacket(org.l2jmobius.gameserver.network.serverpackets.ActionFailed.STATIC_PACKET);
		}

		return null;
	}
	
	// =========================================================================
	// Pages HTML
	// =========================================================================
	
	private void showMainPage(Npc npc, Player player)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();
		
		sb.append("<html><title>Recruteur de Compagnons</title><body>");
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>");
		sb.append("<font color=\"LEVEL\" name=\"hs12\">Contrats de Service</font><br>");
		sb.append("<img src=\"L2UI.SquareWhite\" width=260 height=1></center><br>");
		
		if (CompanionManager.getInstance().hasCompanion(player.getObjectId()))
		{
			final CompanionHolder holder = CompanionManager.getInstance().getHolder(player.getObjectId());
			final String name = (holder != null) ? holder.getCompanionName() : "votre esclave";
			sb.append("<center><font color=\"B09878\">Vous avez déjà conclu un contrat.</font></center><br>");
			sb.append("<center>Votre esclave <font color=\"LEVEL\">").append(name).append("</font> vous est lié.</center><br>");
			sb.append("<center><font color=\"808080\">Invoquez-le avec <font color=\"C5C5C5\">.esclave</font></font></center><br><br>");
		}
		else
		{
			sb.append("<font color=\"B09878\">Étranger, je peux vous procurer un compagnon dévoué.</font><br>");
			sb.append("Il vous suivra partout, répondra en chat et portera votre histoire.<br><br>");
			sb.append("<center><font color=\"808080\">Coût : <font color=\"LEVEL\">500 000 adènes</font></font></center><br><br>");
			sb.append("<center><button value=\"Choisir une race\" action=\"bypass -h Quest RecruiterAI race_0\" width=120 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></center><br>");
		}
		
		sb.append("<center><button value=\"Fermer\" action=\"bypass -h npc_").append(npc.getObjectId()).append("_Close\" width=90 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></center>");
		sb.append("</body></html>");
		
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}
	
	private void showGenderPage(Npc npc, Player player, int selectedRace)
	{
		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		final StringBuilder sb = new StringBuilder();
		
		sb.append("<html><title>Recruteur — Race &amp; Genre</title><body>");
		sb.append("<center><font color=\"LEVEL\" name=\"hs12\">Nature de l'esclave</font><br>");
		sb.append("<img src=\"L2UI.SquareWhite\" width=260 height=1></center><br>");
		sb.append("<font color=\"B09878\">Race :</font><br>");
		sb.append("<center><table width=240 border=0 cellspacing=2>");
		sb.append("<tr>");
		sb.append("<td><button value=\"Humain\" action=\"bypass -h Quest RecruiterAI race_0\" width=78 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>");
		sb.append("<td><button value=\"Elfe\" action=\"bypass -h Quest RecruiterAI race_1\" width=78 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>");
		sb.append("<td><button value=\"Elfe Noir\" action=\"bypass -h Quest RecruiterAI race_2\" width=78 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>");
		sb.append("</tr><tr>");
		sb.append("<td><button value=\"Orc\" action=\"bypass -h Quest RecruiterAI race_3\" width=78 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>");
		sb.append("<td><button value=\"Nain\" action=\"bypass -h Quest RecruiterAI race_4\" width=78 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>");
		sb.append("<td><button value=\"Kamael\" action=\"bypass -h Quest RecruiterAI race_5\" width=78 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>");
		sb.append("</tr></table></center><br>");
		
		sb.append("<font color=\"B09878\">Genre pour <font color=\"LEVEL\">").append(raceToString(selectedRace)).append("</font> :</font><br>");
		sb.append("<center><table width=240 border=0><tr>");
		
		final int maleClassId = getMaleClassId(selectedRace);
		final int femaleClassId = getFemaleClassId(selectedRace);
		
		sb.append("<td><button value=\"Masculin (500k)\" action=\"bypass -h Quest RecruiterAI confirm_").append(selectedRace).append("_0_").append(maleClassId).append("\" width=130 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>");
		if (femaleClassId >= 0)
		{
			sb.append("<td><button value=\"Féminin (500k)\" action=\"bypass -h Quest RecruiterAI confirm_").append(selectedRace).append("_1_").append(femaleClassId).append("\" width=130 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></td>");
		}
		
		sb.append("</tr></table></center><br>");
		sb.append("<center><button value=\"Retour\" action=\"bypass -h Quest RecruiterAI main\" width=90 height=21 back=\"L2UI_ch3.Btn1_normalOn\" fore=\"L2UI_ch3.Btn1_normal\"></center>");
		sb.append("</body></html>");
		
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}
	
	// =========================================================================
	// Logique de recrutement
	// =========================================================================
	
	private void processRecruitment(Npc npc, Player player, int race, int sex, int classId)
	{
		if (CompanionManager.getInstance().hasCompanion(player.getObjectId()))
		{
			player.sendMessage("Vous avez déjà un contrat en vigueur.");
			showMainPage(npc, player);
			return;
		}
		
		if (player.getAdena() < COMPANION_COST)
		{
			player.sendMessage("Vous n'avez pas suffisamment d'adènes (500 000 requis).");
			showGenderPage(npc, player, race);
			return;
		}
		
		if (!player.reduceAdena(ItemProcessType.FEE, COMPANION_COST, npc, true))
		{
			player.sendMessage("Erreur lors du paiement. Veuillez réessayer.");
			return;
		}
		
		CompanionHolder.createNew(player.getObjectId(), classId, sex, race, "Esclave");
		player.sendMessage("Contrat scellé. Invoquez votre esclave avec .esclave");
		player.sendMessage("Cliquez dessus pour personnaliser son histoire et sa tenue.");
		showMainPage(npc, player);
	}
	
	// =========================================================================
	// Helpers
	// =========================================================================
	
	private static int getMaleClassId(int race)
	{
		switch (race)
		{
			case 0:
				return 0; // FIGHTER
			case 1:
				return 18; // ELVEN_FIGHTER
			case 2:
				return 31; // DARK_FIGHTER
			case 3:
				return 44; // ORC_FIGHTER
			case 4:
				return 53; // DWARVEN_FIGHTER
			case 5:
				return 123; // MALE_SOLDIER
			default:
				return 0;
		}
	}
	
	private static int getFemaleClassId(int race)
	{
		switch (race)
		{
			case 0:
				return 10; // MAGE
			case 1:
				return 25; // ELVEN_MAGE
			case 2:
				return 38; // DARK_MAGE
			case 3:
				return 49; // ORC_MAGE
			case 4:
				return -1; // Nain : pas de classe féminine de base en H5
			case 5:
				return 124; // FEMALE_SOLDIER
			default:
				return -1;
		}
	}
	
	private static String raceToString(int race)
	{
		switch (race)
		{
			case 0:
				return "Humain";
			case 1:
				return "Elfe";
			case 2:
				return "Elfe Noir";
			case 3:
				return "Orc";
			case 4:
				return "Nain";
			case 5:
				return "Kamael";
			default:
				return "Humain";
		}
	}
	
	private static int safeParseInt(String s, int def)
	{
		try
		{
			return Integer.parseInt(s);
		}
		catch (Exception e)
		{
			return def;
		}
	}
	
	public static void main(String[] args)
	{
		new RecruiterAI();
	}
}
