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
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;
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
	
	// Cooldown en millisecondes (ex: 5 minutes)
	private static final long RUMOR_COOLDOWN = 5 * 60 * 1000;
	
	@Override
	public boolean parseCommunityBoardCommand(String command, Player player)
	{
		if (Config.COMMUNITYBOARD_PEACE_ONLY && !player.isInsideZone(ZoneId.PEACE))
		{
			player.sendMessage("Community Board cannot be used out of peace zone.");
			return false;
		}
		
		String returnHtml = null;
		final String navigation = HtmCache.getInstance().getHtm(player, NAVIGATION_PATH);
		
		// Ajout d'une rumeur
		if (command.startsWith("_bbsrumors_add "))
		{
			String text = command.substring("_bbsrumors_add ".length()).trim();
			
			// Vérification du texte
			if (text.isEmpty() || text.equals("$qbox"))
			{
				player.sendMessage("Vous devez écrire un texte pour votre rumeur !");
				return false;
			}
			
			// Vérification du cooldown
			if (!RumorHolder.getInstance().canPostRumor(player, RUMOR_COOLDOWN))
			{
				player.sendMessage("Vous devez attendre avant de poster une nouvelle rumeur !");
				return false;
			}
			
			// Ajout de la rumeur
			RumorEntry newRumor = new RumorEntry(player.getName(), text, MapRegionManager.getInstance().getClosestTownName(player), "NORMAL", System.currentTimeMillis());
			
			RumorHolder.getInstance().addRumor(newRumor, true);
			Broadcast.toAllOnlinePlayers("Une nouvelle rumeur fait du bruit, vous pouvez la consulter dans la communityboard");
			player.addItem(ItemProcessType.REWARD, 46666, 1, player, true);
			player.sendMessage("Votre rumeur a été ajoutée !");
			
			// Rediriger vers la liste des rumeurs après l'ajout
			command = "_bbsrumors";
		}
		
		// Affichage des rumeurs
		if (command.equals("_bbsrumors"))
		{
			returnHtml = HtmCache.getInstance().getHtm(player, "data/html/CommunityBoard/Custom/rumors/main.html");
			
			if (returnHtml == null)
			{
				player.sendMessage("Erreur: impossible de charger la page des rumeurs.");
				return false;
			}
			
			ArrayList<RumorEntry> rumors = RumorHolder.getInstance().getRumorsOrdered(Config.COMMUNITY_RUMOR_BYPAGE);
			SimpleDateFormat dateFormat = new SimpleDateFormat("dd-MM HH:mm");
			StringBuilder rumorsText = new StringBuilder();
			
			if (rumors.isEmpty())
			{
				rumorsText.append("<tr><td><center><font color=\"LEVEL\">Aucune rumeur pour le moment...</font></center></td></tr>");
			}
			else
			{
				for (RumorEntry rumorEntry : rumors)
				{
					String dateString = dateFormat.format(new Date(rumorEntry._timestamp));
					// Nettoyer le texte des injections HTML
					String text = rumorEntry._text.replaceAll("<[^>]*>", "");
					text = text.replace("\n", "<br1>");
					
					rumorsText.append("<tr><td><font color=\"LEVEL\">[").append(dateString).append("] Near : ").append(rumorEntry._tag).append(" -- ").append(rumorEntry._playerName).append("</font> : ").append(text).append("<br></td></tr>");
				}
			}
			
			returnHtml = returnHtml.replace("%rumors%", rumorsText.toString());
		}
		
		if (returnHtml != null)
		{
			if (Config.CUSTOM_CB_ENABLED)
			{
				returnHtml = returnHtml.replace("%navigation%", navigation);
			}
			else
			{
				returnHtml = returnHtml.replace("%navigation%", "");
			}
			CommunityBoardHandler.separateAndSend(returnHtml, player);
		}
		
		return true;
	}
	
	@Override
	public String[] getCommunityBoardCommands()
	{
		final List<String> commands = new ArrayList<>();
		commands.addAll(Arrays.asList(COMMANDS));
		return commands.stream().filter(Objects::nonNull).toArray(String[]::new);
	}
}