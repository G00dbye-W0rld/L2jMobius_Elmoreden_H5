package org.l2jmobius.gameserver.model.actor.instance;

import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.actor.stat.CompanionNpcStat;
import org.l2jmobius.gameserver.model.actor.templates.NpcTemplate;

/**
 * Guard spécialisé pour les compagnons personnels.
 * Remplace le NpcStat par CompanionNpcStat après construction,
 * ce qui fait que toutes les stats (HP, PAtk, accuracy, PDef…)
 * délèguent au joueur propriétaire plutôt qu'au template NPC.
 * @author Elmoreden II Staff
 */
public class CompanionGuard extends Guard
{
	/** Propriétaire du compagnon. */
	private volatile Player _owner;

	/**
	 * @param template template NPC 90201
	 * @param owner    joueur propriétaire dont les stats seront copiées
	 */
	public CompanionGuard(NpcTemplate template, Player owner)
	{
		super(template);
		_owner = owner;
		// Remplace le NpcStat par défaut (créé dans Npc()) par CompanionNpcStat.
		// Doit être fait APRÈS super() car Creature._stat est initialisé pendant super().
		setStat(new CompanionNpcStat(this, _owner));
	}

	public Player getOwner()
	{
		return _owner;
	}
}
