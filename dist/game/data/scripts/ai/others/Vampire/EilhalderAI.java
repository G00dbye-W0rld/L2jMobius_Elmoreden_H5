package ai.others.Vampire;

import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.commons.util.Rnd;
import org.l2jmobius.gameserver.data.xml.NpcData;
import org.l2jmobius.gameserver.managers.VampireManager;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.actor.templates.NpcTemplate;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;

import ai.AbstractNpcAI;

/**
 * IA d'Eilhalder Von Hellmann (NPC 90230).
 * Spawn aleatoire a Rune 2h/soir entre 20h et minuit.
 * Transforme les joueurs en vampires.
 * @author Elmoreden II Staff
 */
public class EilhalderAI extends AbstractNpcAI
{
	private static final int NPC_ID = 90230;

	// Coordonnees de spawn a Rune (a ajuster en jeu)
	private static final int SPAWN_X = 43889;
	private static final int SPAWN_Y = -47749;
	private static final int SPAWN_Z = -792;

	private Npc _activeNpc = null;

	public EilhalderAI()
	{
		addStartNpc(NPC_ID);
		addFirstTalkId(NPC_ID);
		addTalkId(NPC_ID);

		scheduleNightlySpawn();
	}

	private void scheduleNightlySpawn()
	{
		// Toutes les 24h a 20h, programme un spawn avec delai aleatoire 0-4h
		// Pour simplifier, on utilise un schedule fixe toutes les 24h
		final long now = System.currentTimeMillis();
		final java.util.Calendar cal = java.util.Calendar.getInstance();
		cal.set(java.util.Calendar.HOUR_OF_DAY, 20);
		cal.set(java.util.Calendar.MINUTE, 0);
		cal.set(java.util.Calendar.SECOND, 0);
		if (cal.getTimeInMillis() <= now)
		{
			cal.add(java.util.Calendar.DAY_OF_MONTH, 1);
		}

		final long initialDelay = cal.getTimeInMillis() - now;
		final long oneDayMs = 24L * 60 * 60 * 1000;

		ThreadPool.scheduleAtFixedRate(() ->
		{
			final long randomDelayMs = Rnd.get(0, 4 * 60) * 60 * 1000L;
			ThreadPool.schedule(this::spawnEilhalder, randomDelayMs);
		}, initialDelay, oneDayMs);

		java.util.logging.Logger.getLogger(getClass().getName()).info("EilhalderAI: Prochain spawn programme dans " + (initialDelay / 60_000) + " min.");
	}

	private void spawnEilhalder()
	{
		if (_activeNpc != null)
		{
			_activeNpc.deleteMe();
			_activeNpc = null;
		}

		try
		{
			final NpcTemplate template = NpcData.getInstance().getTemplate(NPC_ID);
			if (template == null) return;

			final Npc npc = new Npc(template);
			npc.setSpawn(null);
			npc.spawnMe(SPAWN_X, SPAWN_Y, SPAWN_Z);
			npc.broadcastInfo();
			_activeNpc = npc;

			// Despawn apres 2h
			ThreadPool.schedule(() ->
			{
				if (_activeNpc != null)
				{
					_activeNpc.deleteMe();
					_activeNpc = null;
				}
			}, 2 * 60 * 60 * 1000L);
		}
		catch (Exception e)
		{
			java.util.logging.Logger.getLogger(getClass().getName()).warning("EilhalderAI: Erreur spawn: " + e.getMessage());
		}
	}

	@Override
	public String onFirstTalk(Npc npc, Player player)
	{
		sendMainPage(player, npc);
		return null;
	}

	@Override
	public String onTalk(Npc npc, Player player)
	{
		sendMainPage(player, npc);
		return null;
	}

	@Override
	public String onEvent(String event, Npc npc, Player player)
	{
		if ("embrace".equals(event))
		{
			handleEmbrace(player, npc);
		}
		return null;
	}

	private void sendMainPage(Player player, Npc npc)
	{
		final VampireManager mgr = VampireManager.getInstance();
		final StringBuilder sb = new StringBuilder();

		sb.append("<html><title>Eilhalder Von Hellmann</title><body>");
		sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br1></center><br>");
		sb.append("<font color=\"LEVEL\">Eilhalder Von Hellmann :</font><br><br>");

		if (mgr.isVampire(player.getObjectId()))
		{
			sb.append("Je sens le sang maudit en vous, " + player.getName() + ". Vous etes deja des notres.<br><br>");
			sb.append("Allez. Nourrissez-vous. Prosperez. La nuit nous appartient.<br>");
		}
		else if (org.l2jmobius.gameserver.managers.LycanManager.getInstance().isLycan(player.getObjectId()))
		{
			sb.append("Eilhalder vous observe et recule d'un pas.<br><br>");
			sb.append("<font color=\"ff6600\">Votre sang... il pue le loup. Partez.</font><br><br>");
			sb.append("Les enfants de la lune et les enfants de la nuit ne se melangent pas. Jamais.<br>");
		}
		else
		{
			sb.append("Vous etes venu jusqu'ici... Rares sont ceux qui trouvent ce lieu.<br><br>");
			sb.append("Je suis Eilhalder, de la Maison Von Hellmann. Mon sang coule depuis des siecles. Il pourrait couler dans vos veines aussi.<br><br>");
			sb.append("Mais comprenez bien : ce n'est pas un don. C'est une <font color=\"ff6600\">malediction</font>. La soif ne vous quittera jamais. Vous devrez vous nourrir, ou la Bete prendra le dessus.<br><br>");
			sb.append("En echange, vous rejoindrez la plus ancienne lignee d'Elmoreden. La nuit deviendra votre alliee.<br><br>");

			sb.append("<center>");
			sb.append("<button value=\"Accepter la Malediction\" action=\"bypass -h Quest EilhalderAI embrace\" width=200 height=32 back=\"L2UI_CT1.Windows_DF_Drawer_Bg_Darker\" fore=\"L2UI_CT1.Windows_DF_Drawer_Bg_Darker\">");
			sb.append("</center>");
		}

		sb.append("<br><center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32></center>");
		sb.append("</body></html>");

		final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
		html.setHtml(sb.toString());
		player.sendPacket(html);
	}

	private void handleEmbrace(Player player, Npc npc)
	{
		final VampireManager mgr = VampireManager.getInstance();

		if (org.l2jmobius.gameserver.managers.LycanManager.getInstance().isLycan(player.getObjectId()))
		{
			player.sendMessage("[Vampire] Eilhalder recule en grondant. Votre sang de lycanthrope le repousse.");
			return;
		}

		if (mgr.isVampire(player.getObjectId()))
		{
			player.sendMessage("[Vampire] Vous etes deja un vampire.");
			return;
		}

		if (mgr.turnPlayer(player, 0))
		{
			final StringBuilder sb = new StringBuilder();
			sb.append("<html><title>Eilhalder Von Hellmann</title><body>");
			sb.append("<center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32><br1></center><br>");
			sb.append("<font color=\"LEVEL\">Eilhalder Von Hellmann :</font><br><br>");
			sb.append("<font color=\"ff6600\">C'est fait.</font><br><br>");
			sb.append("Mon sang coule desormais en vous. Vous etes un enfant de la Maison Von Hellmann.<br><br>");
			sb.append("Souvenez-vous :<br>");
			sb.append("- Nourrissez-vous regulierement sur d'autres joueurs.<br>");
			sb.append("- La nuit vous rend plus fort.<br>");
			sb.append("- Si la faim vous consume, votre nature se revelera a tous.<br>");
			sb.append("- Apres 20 repas de sang, vous pourrez transmettre la malediction.<br><br>");
			sb.append("Bienvenue dans l'eternite, " + player.getName() + ".<br>");
			sb.append("<br><center><img src=\"L2UI_CH3.herotower_deco\" width=256 height=32></center>");
			sb.append("</body></html>");

			final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
			html.setHtml(sb.toString());
			player.sendPacket(html);
		}
	}

	public static void main(String[] args)
	{
		new EilhalderAI();
	}
}
