package ai.others.Companion;

import org.l2jmobius.gameserver.managers.CompanionManager;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.companions.CompanionHolder;
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.network.serverpackets.ActionFailed;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;

import ai.AbstractNpcAI;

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
			int race = safeParseInt(event.substring(5), 0);
			showGenderPage(npc, player, race);
		}
		else if (event.startsWith("confirm_"))
		{
			String[] parts = event.split("_");
			if (parts.length == 4)
			{
				int race = safeParseInt(parts[1], 0);
				int sex = safeParseInt(parts[2], 0);
				int classId = safeParseInt(parts[3], 0);
				processRecruitment(npc, player, race, sex, classId);
			}
		}
		else if (event.equals("Close"))
		{
			player.sendPacket(ActionFailed.STATIC_PACKET);
		}
		return null;
	}
	
	// =========================================================
	// HTML
	// =========================================================
	
	private void showMainPage(Npc npc, Player player)
	{
		NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		StringBuilder sb = new StringBuilder();
		
		sb.append("<html><body>");
		
		sb.append(header("RECRUTEUR"));
		
		if (CompanionManager.getInstance().hasCompanion(player.getObjectId()))
		{
			CompanionHolder holder = CompanionManager.getInstance().getHolder(player.getObjectId());
			String name = (holder != null) ? holder.getCompanionName() : "Inconnu";
			
			sb.append("<font color=\"LEVEL\">Contrat actif.</font><br><br>");
			sb.append("Ton compagnon <font color=\"FF6B6B\">").append(name).append("</font> est lié à toi.<br>");
			sb.append("Il te suivra jusqu'à la mort.<br><br>");
			sb.append("<font color=\"999999\">Commande :</font> <font color=\"C5C5C5\">.esclave</font><br><br>");
		}
		else
		{
			sb.append("<font color=\"LEVEL\">Tu cherches un serviteur ?</font><br><br>");
			sb.append("Je peux te lier une âme.<br>");
			sb.append("Obéissante. Silencieuse. Éternelle.<br><br>");
			sb.append("<font color=\"LEVEL\">Prix :</font> 500 000 adena<br><br>");
			
			sb.append(centerButton("Choisir une race", "bypass -h Quest RecruiterAI race_0"));
		}
		
		sb.append(footer());
		
		sb.append("</body></html>");
		
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}
	
	private void showGenderPage(Npc npc, Player player, int race)
	{
		NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		StringBuilder sb = new StringBuilder();
		
		sb.append("<html><body>");
		sb.append(header("CHOIX DU SERVITEUR"));
		
		sb.append("Choisis la nature de ton futur compagnon.<br><br>");
		
		sb.append("<center><table>");
		sb.append("<tr>");
		sb.append(buttonRace("Humain", 0));
		sb.append(buttonRace("Elfe", 1));
		sb.append(buttonRace("Elfe Noir", 2));
		sb.append("</tr><tr>");
		sb.append(buttonRace("Orc", 3));
		sb.append(buttonRace("Nain", 4));
		sb.append("</tr>");
		sb.append("</table></center><br>");
		
		sb.append("<font color=\"LEVEL\">Race sélectionnée :</font> ").append(raceToString(race)).append("<br><br>");
		
		int male = getMaleClassId(race);
		int female = getFemaleClassId(race);
		
		sb.append("<center><table><tr>");
		
		sb.append(buttonConfirm("Masculin", race, 0, male));
		
		if (female >= 0)
		{
			sb.append(buttonConfirm("Féminin", race, 1, female));
		}
		
		sb.append("</tr></table></center><br>");
		
		sb.append(centerButton("Retour", "bypass -h Quest RecruiterAI main"));
		
		sb.append("</body></html>");
		
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}
	
	// =========================================================
	// LOGIQUE
	// =========================================================
	
	private void processRecruitment(Npc npc, Player player, int race, int sex, int classId)
	{
		if (CompanionManager.getInstance().hasCompanion(player.getObjectId()))
		{
			player.sendMessage("Vous avez déjà un compagnon.");
			showMainPage(npc, player);
			return;
		}
		
		if (player.getAdena() < COMPANION_COST)
		{
			player.sendMessage("Adena insuffisante.");
			showGenderPage(npc, player, race);
			return;
		}
		
		if (!player.reduceAdena(ItemProcessType.FEE, COMPANION_COST, npc, true))
		{
			player.sendMessage("Erreur paiement.");
			return;
		}
		
		CompanionHolder.createNew(player.getObjectId(), classId, sex, race, "Esclave");
		
		player.sendMessage("Contrat scellé.");
		showMainPage(npc, player);
	}
	
	// =========================================================
	// HELPERS HTML
	// =========================================================
	
	private String header(String title)
	{
		return "<center>" + "<img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br>" + "<font color=\"LEVEL\">" + title + "</font><br>" + "<img src=\"L2UI.SquareWhite\" width=260 height=1>" + "</center><br>";
	}
	
	private String footer()
	{
		return "<center>" + "<font color=\"999999\">══════════════════════════════</font><br>" + "<font color=\"999999\">\"Un contrat ne se rompt pas.\"</font><br>" + "<img src=\"L2UI_CH3.herotower_deco\" width=256 height=32>" + "</center>";
	}
	
	private String centerButton(String text, String action)
	{
		return "<center><button value=\"" + text + "\" action=\"" + action + "\" width=180 height=32 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></center><br>";
	}
	
	private String buttonRace(String name, int id)
	{
		return "<td><button value=\"" + name + "\" action=\"bypass -h Quest RecruiterAI race_" + id + "\" width=85 height=32 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td>";
	}
	
	private String buttonConfirm(String label, int race, int sex, int classId)
	{
		return "<td><button value=\"" + label + "\" action=\"bypass -h Quest RecruiterAI confirm_" + race + "_" + sex + "_" + classId + "\" width=130 height=32 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td>";
	}
	
	// =========================================================
	// DATA
	// =========================================================
	
	private static int getMaleClassId(int race)
	{
		switch (race)
		{
			case 0:
				return 0; // Human Fighter
			case 1:
				return 18; // Elf Fighter
			case 2:
				return 31; // Dark Fighter
			case 3:
				return 44; // Orc Fighter
			case 4:
				return 53; // Dwarf Fighter
			default:
				return 0;
		}
	}
	
	private static int getFemaleClassId(int race)
	{
		switch (race)
		{
			case 0:
				return 10; // Human Mage
			case 1:
				return 25; // Elf Mage
			case 2:
				return 38; // Dark Mage
			case 3:
				return 49; // Orc Mage
			case 4:
				return 53; // Dwarf (OK pour femelle aussi)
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