package handlers.communityboard;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Objects;

import org.l2jmobius.Config;
import org.l2jmobius.gameserver.cache.HtmCache;
import org.l2jmobius.gameserver.handler.CommunityBoardHandler;
import org.l2jmobius.gameserver.handler.IParseBoardHandler;
import org.l2jmobius.gameserver.managers.MapRegionManager;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.zone.ZoneId;
import org.l2jmobius.gameserver.util.Broadcast;

import fr.l2cqfd.rumor.RumorEntry;
import fr.l2cqfd.rumor.RumorHolder;

public class Rumors implements IParseBoardHandler
{
	
	private static final String NAVIGATION_PATH = "data/html/CommunityBoard/Custom/navigation.html";
	
	private static final String[] COMMANDS =
	{
		"_bbsrumors",
		"_bbsrumors_add"
	};
	
	@Override
	public boolean parseCommunityBoardCommand(String command, Player player)
	{
		player.sendMessage("parseCommunityBoardCommand : " + command);
		if (Config.COMMUNITYBOARD_PEACE_ONLY && !player.isInsideZone(ZoneId.PEACE))
		{
			player.sendMessage("Community Board cannot be used out of peace zone.");
			return false;
		}
		
		String returnHtml = null;
		final String navigation = HtmCache.getInstance().getHtm(player, NAVIGATION_PATH);
		
		if (command.startsWith("_bbsrumors_add"))
		{
			String text = command.replace("_bbsrumors_add ", "");
			
			RumorHolder.getInstance().addRumor(new RumorEntry(player.getName(), text, MapRegionManager.getInstance().getClosestTownName(player), "NORMAL", System.currentTimeMillis()), true);
			Broadcast.toAllOnlinePlayers("Une nouvelle rumeur fait du bruit, vous pouvez la consulter dans la communityboard");
			player.sendMessage("Votre rumeur a été ajoutée !");
		}
		
		if (command.startsWith("_bbsrumors"))
		{
			returnHtml = HtmCache.getInstance().getHtm(player, "data/html/CommunityBoard/Custom/rumors/main.html");
			
			ArrayList<RumorEntry> rumors = RumorHolder.getInstance().getRumorsOrdered(Config.COMMUNITY_RUMOR_BYPAGE);
			
			SimpleDateFormat dateFormat = new SimpleDateFormat("dd-MM HH:mm");
			
			String rumorsText = "";
			for (RumorEntry rumorsEntry : rumors)
			{
				String dateString = dateFormat.format(new Date(rumorsEntry._timestamp));
				String text = rumorsEntry._text.replaceAll("(<\\w+)[^>]*(>)", "$1$2"); // simple remove html injection
				text = text.replace("\\n", "<br2>");
				rumorsText += "<tr><td><font color=\"LEVEL\">[" + dateString + "] Near : " + rumorsEntry._tag + "--" + rumorsEntry._playerName + "</font> : " + text + "<br></td></tr>";
			}
			returnHtml = returnHtml.replace("%rumors%", rumorsText);
		}
		
		if (returnHtml != null)
		{
			if (Config.CUSTOM_CB_ENABLED)
			{
				returnHtml = returnHtml.replace("%navigation%", navigation);
			}
			CommunityBoardHandler.separateAndSend(returnHtml, player);
		}
		return false;
	}
	
	@Override
	public String[] getCommunityBoardCommands()
	{
		final List<String> commands = new ArrayList<>();
		commands.addAll(Arrays.asList(COMMANDS));
		return commands.stream().filter(Objects::nonNull).toArray(String[]::new);
	}
	
}
