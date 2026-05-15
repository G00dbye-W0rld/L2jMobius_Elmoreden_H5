package custom.CalendrierElmoreden;

import java.util.Calendar;

import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.gameserver.model.World;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.events.EventType;
import org.l2jmobius.gameserver.model.events.ListenerRegisterType;
import org.l2jmobius.gameserver.model.events.annotations.RegisterEvent;
import org.l2jmobius.gameserver.model.events.annotations.RegisterType;
import org.l2jmobius.gameserver.model.events.holders.OnDayNightChange;
import org.l2jmobius.gameserver.model.events.holders.actor.player.OnPlayerLogin;
import org.l2jmobius.gameserver.network.serverpackets.ExShowScreenMessage;

import ai.AbstractNpcAI;

/**
 * Calendrier Elmoreden Affiche la date RP au joueur à la connexion (délai 5s), puis broadbaste un message court à chaque lever/coucher de soleil IG. Correspondance : 2026 IRL = An 227 RP → décalage fixe de 1799 ans. Mapping 1:1 : mois IRL = mois RP, jour IRL = jour RP.
 */
public class CalendrierElmoreden extends AbstractNpcAI
{
	// -----------------------------------------------------------------------
	// Constantes du calendrier
	// -----------------------------------------------------------------------
	
	/** Décalage entre l'année IRL et l'année RP (2026 - 227 = 1799). */
	private static final int DECALAGE_ANNEE = 1799;
	
	/**
	 * Noms RP des jours. Calendar.DAY_OF_WEEK : 1=Dimanche, 2=Lundi, ..., 7=Samedi. Index 0 laissé vide, index 1=Dimanche=Norden.
	 */
	private static final String[] JOURS_RP =
	{
		"", // 0 — inutilisé
		"Norden", // 1 — Dimanche
		"Eiden", // 2 — Lundi
		"Kaden", // 3 — Mardi
		"Evaren", // 4 — Mercredi
		"Pagrden", // 5 — Jeudi
		"Maphden", // 6 — Vendredi
		"Shilden" // 7 — Samedi
	};
	
	/**
	 * Noms RP des mois. Calendar.MONTH est 0-indexé, on ajoute +1 à l'usage. Index 0 laissé vide, index 1=Janvier=Janaeth.
	 */
	private static final String[] MOIS_RP =
	{
		"", // 0 — inutilisé
		"Janaeth", // 1 — Janvier
		"Febrielle", // 2 — Février
		"Marvek", // 3 — Mars
		"Avrel", // 4 — Avril
		"Maeryn", // 5 — Mai
		"Junareth", // 6 — Juin
		"Juln", // 7 — Juillet
		"Auriel", // 8 — Août
		"Sephyr", // 9 — Septembre
		"Okthel", // 10 — Octobre
		"Novyr", // 11 — Novembre
		"Decaen" // 12 — Décembre
	};
	
	/** Divinité tutélaire de chaque mois (même index que MOIS_RP). */
	private static final String[] DIEU_DU_MOIS =
	{
		"",
		"Shilen", // Janaeth
		"Eva", // Febrielle
		"Gran Kain", // Marvek
		"Eva", // Avrel
		"Pa'agrio", // Maeryn
		"Pa'agrio", // Junareth
		"Einhasad", // Juln
		"Einhasad", // Auriel
		"Sayha", // Sephyr
		"Gran Kain", // Okthel
		"Shilen", // Novyr
		"Eva" // Decaen
	};
	
	// -----------------------------------------------------------------------
	// Listeners d'événements
	// -----------------------------------------------------------------------
	
	/**
	 * Déclenché à la connexion d'un joueur. Attend 5 secondes (le temps que l'interface client soit chargée) puis affiche la date RP sur l'écran.
	 */
	@RegisterEvent(EventType.ON_PLAYER_LOGIN)
	@RegisterType(ListenerRegisterType.GLOBAL_PLAYERS)
	public void onPlayerLogin(OnPlayerLogin event)
	{
		final Player player = event.getPlayer();
		
		// Délai de 5 secondes avant l'affichage
		ThreadPool.schedule(() ->
		{
			// Vérification défensive : le joueur est-il toujours en ligne ?
			if ((player == null) || !player.isOnline())
			{
				return;
			}
			
			// Affichage de la date RP pendant 6 secondes
			player.sendPacket(new ExShowScreenMessage(getDateComplete(), 12000));
			
		}, 15000);
	}
	
	/**
	 * Déclenché à chaque transition jour/nuit du serveur. event.isNight() == true → le soleil vient de se coucher. event.isNight() == false → le soleil vient de se lever.
	 */
	@RegisterEvent(EventType.ON_DAY_NIGHT_CHANGE)
	@RegisterType(ListenerRegisterType.GLOBAL)
	public void onDayNightChange(OnDayNightChange event)
	{
		// Message court selon la transition
		final String message = event.isNight() ? "La nuit enveloppe Elmoreden. Méfiez-vous des ombres." : "L'aube se lève sur Elmoreden.";
		
		// Broadcast à tous les joueurs connectés
		final ExShowScreenMessage packet = new ExShowScreenMessage(message, 5000);
		for (Player player : World.getInstance().getPlayers())
		{
			player.sendPacket(packet);
		}
	}
	
	// -----------------------------------------------------------------------
	// Méthodes utilitaires statiques (utilisables par d'autres scripts)
	// -----------------------------------------------------------------------
	
	/**
	 * Construit la date complete au format RP. Exemple : "Eiden, le 10 Maeryn - An 227 de l'Ere du Desordre"
	 * @return la date formatée
	 */
	public static String getDateComplete()
	{
		final Calendar cal = Calendar.getInstance();
		final String jour = JOURS_RP[cal.get(Calendar.DAY_OF_WEEK)];
		final int jourMois = cal.get(Calendar.DAY_OF_MONTH);
		final String mois = MOIS_RP[cal.get(Calendar.MONTH) + 1];
		final int anneeRP = cal.get(Calendar.YEAR) - DECALAGE_ANNEE;
		
		return jour + ", le " + jourMois + " " + mois + " - An " + anneeRP + " de l'Ere du Desordre";
	}
	
	/** @return le nom RP du mois actuel */
	public static String getMoisRP()
	{
		return MOIS_RP[Calendar.getInstance().get(Calendar.MONTH) + 1];
	}
	
	/** @return la divinité tutélaire du mois actuel */
	public static String getDieuDuMois()
	{
		return DIEU_DU_MOIS[Calendar.getInstance().get(Calendar.MONTH) + 1];
	}
	
	/** @return l'année RP actuelle */
	public static int getAnneeRP()
	{
		return Calendar.getInstance().get(Calendar.YEAR) - DECALAGE_ANNEE;
	}
	
	// -----------------------------------------------------------------------
	// Point d'entrée du script
	// -----------------------------------------------------------------------
	
	public static void main(String[] args)
	{
		new CalendrierElmoreden();
	}
}