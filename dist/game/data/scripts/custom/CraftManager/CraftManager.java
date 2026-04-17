/*
 * CraftManager NPC — Custom Script for L2JMobius
 *
 * NPC artisan de secours, conçu pour les serveurs à faible population.
 * Fonctionnel mais MOINS avantageux qu'un vrai nain crafter :
 *   - Recettes naines : coût x DWARVEN_PRICE_MULTIPLIER + malus de succès
 *   - Recettes communes : coût standard
 *   - Cristallisation : coût x CRYSTAL_PRICE_MULTIPLIER
 *
 * Adapté de L2CraftManagerInstance (G1ta0 / L2J) vers L2JMobius.
 */
package custom.CraftManager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.StringTokenizer;

import org.l2jmobius.commons.util.Rnd;
import org.l2jmobius.gameserver.data.holders.RecipeHolder; // RecipeData.java confirme ce package
import org.l2jmobius.gameserver.data.xml.ItemData;
import org.l2jmobius.gameserver.data.xml.RecipeData;
import org.l2jmobius.gameserver.model.RecipeList;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.model.item.ItemTemplate; // package confirmé dans ItemTemplate.java
import org.l2jmobius.gameserver.model.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.model.item.instance.Item;
import org.l2jmobius.gameserver.model.item.type.EtcItemType;
import org.l2jmobius.gameserver.model.itemcontainer.PlayerInventory;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;

import ai.AbstractNpcAI;

/**
 * NPC Artisan "Befur, Forgeron Médiocre" — Adapté pour L2JMobius Remplace L2CraftManagerInstance (L2J Gracia Final) Design RP & Gameplay : - Accessible à tous (non-nains inclus) - Plus coûteux et moins fiable qu'un vrai nain crafter (intentionnel) - Le joueur doit posséder la recette dans son
 * inventaire
 * @author G1ta0 (original L2J), adapté L2JMobius
 */
public class CraftManager extends AbstractNpcAI
{
	// =========================================================================
	// Configuration — ajustez selon vos besoins de serveur
	// =========================================================================
	
	/** ID du NPC artisan (défini dans npcdata.xml) */
	private static final int NPC_ID = 85427;
	
	/** Multiplicateur de prix de base (appliqué au prix de référence de l'item) */
	private static final double BASE_PRICE_MULTIPLIER = 0.1;
	
	/**
	 * Multiplicateur supplémentaire pour les recettes NAINES. Rend le service plus coûteux qu'un vrai nain spécialisé.
	 */
	private static final double DWARVEN_PRICE_MULTIPLIER = 3.0;
	
	/**
	 * Multiplicateur supplémentaire pour la cristallisation. Rend le service plus coûteux qu'un vrai nain spécialisé.
	 */
	private static final double CRYSTAL_PRICE_MULTIPLIER = 2.0;
	
	/** Prix fixe minimum si le prix de référence de l'item est 0 (items custom, etc.) */
	private static final int DEFAULT_PRICE = 50_000;
	
	/**
	 * Malus de taux de succès (en %) appliqué aux recettes naines. Exemple : recette à 90% succès → 70% avec ce NPC.
	 */
	private static final int DWARVEN_SUCCESS_PENALTY = 20;
	
	/**
	 * Multiplicateur du coût en matériaux. Remplace Config.RATE_CRAFT_COST, absent de L2JMobius. Mettre à 1.0 pour le coût exact des recettes vanilla.
	 */
	private static final double CRAFT_MATERIAL_RATE = 1.5;
	
	/** Autoriser le craft de recettes naines */
	private static final boolean ALLOW_DWARVEN_CRAFT = true;
	
	/** Autoriser le craft de recettes communes */
	private static final boolean ALLOW_COMMON_CRAFT = true;
	
	/** Autoriser la cristallisation d'items */
	private static final boolean ALLOW_CRYSTALLIZE = true;
	
	/** Nombre d'items affichés par page */
	private static final int ITEMS_PER_PAGE = 5;
	
	// =========================================================================
	
	private CraftManager()
	{
		addStartNpc(NPC_ID);
		addTalkId(NPC_ID);
		addFirstTalkId(NPC_ID);
	}
	
	// =========================================================================
	// ÉVÉNEMENTS NPC
	// =========================================================================
	
	@Override
	public String onFirstTalk(Npc npc, Player player)
	{
		return "85427.htm";
	}
	
	@Override
	public String onTalk(Npc npc, Player player)
	{
		return "85427.htm";
	}
	
	@Override
	public String onEvent(String event, Npc npc, Player player)
	{
		if (event.equals("main"))
		{
			return "85427.htm";
		}
		else if (event.startsWith("Crystallize"))
		{
			if (!ALLOW_CRYSTALLIZE)
			{
				return sendMessage(npc, player, "Je ne suis pas compétent pour briser des équipements.");
			}
			return handleCrystallizeList(event, npc, player);
		}
		else if (event.startsWith("BreakItem"))
		{
			if (!ALLOW_CRYSTALLIZE)
			{
				return sendMessage(npc, player, "Je ne suis pas compétent pour briser des équipements.");
			}
			return handleBreakItem(event, npc, player);
		}
		else if (event.startsWith("Manufacture"))
		{
			if (!ALLOW_DWARVEN_CRAFT && !ALLOW_COMMON_CRAFT)
			{
				return sendMessage(npc, player, "Je n'accepte aucune commande de fabrication pour le moment.");
			}
			return handleManufactureList(event, npc, player);
		}
		else if (event.startsWith("CraftInfo"))
		{
			return handleCraftInfo(event, npc, player);
		}
		else if (event.startsWith("CraftItem"))
		{
			return handleCraftItem(event, npc, player);
		}
		
		return "85427.htm";
	}
	
	// =========================================================================
	// CRISTALLISATION — Liste paginée des items brisables
	// =========================================================================
	
	private String handleCrystallizeList(String command, Npc npc, Player player)
	{
		int pageId = 0;
		final List<Integer> itemsSelected = new ArrayList<>();
		final PlayerInventory inventory = player.getInventory();
		
		final StringTokenizer st = new StringTokenizer(command.substring("Crystallize".length()).trim());
		try
		{
			if (st.countTokens() > 1)
			{
				pageId = Integer.parseInt(st.nextToken());
				while (st.hasMoreTokens())
				{
					final int objId = Integer.parseInt(st.nextToken());
					if ((inventory.getItemByObjectId(objId) != null) && !itemsSelected.contains(objId))
					{
						itemsSelected.add(objId);
					}
				}
			}
			else if (st.hasMoreTokens())
			{
				pageId = Integer.parseInt(st.nextToken());
			}
		}
		catch (NumberFormatException e)
		{
			pageId = 0;
		}
		
		// Collecte des items cristallisables
		final List<Integer> items = new ArrayList<>();
		// crystalsCount[level] : quantité cumulée de cristaux pour chaque grade (index 0 inutilisé)
		final int[] crystalsCount = new int[6];
		int priceTotal = 0;
		
		for (Item item : inventory.getItems())
		{
			// isCrystallizable() utilise getCrystalType() != NONE && getCrystalCount() > 0 (cf. ItemTemplate)
			if (!item.isStackable() && item.getTemplate().isCrystallizable())
			{
				items.add(item.getObjectId());
				
				if (itemsSelected.contains(item.getObjectId()))
				{
					final int level = item.getTemplate().getCrystalType().getLevel();
					// getCrystalCount() sur Item retourne le compte ajusté à l'enchant (cf. Item.java)
					crystalsCount[level] += item.getCrystalCount();
					
					// getCrystalItemId() retourne l'ID du cristal correspondant au grade (cf. ItemTemplate)
					final int crystalItemId = item.getTemplate().getCrystalItemId();
					final ItemTemplate crystalTemplate = ItemData.getInstance().getTemplate(crystalItemId);
					int price = (int) (BASE_PRICE_MULTIPLIER * CRYSTAL_PRICE_MULTIPLIER * crystalsCount[level] * crystalTemplate.getReferencePrice());
					if (price == 0)
					{
						price = DEFAULT_PRICE;
					}
					priceTotal += price;
				}
			}
		}
		
		if (items.isEmpty())
		{
			return sendMessage(npc, player, "Revenez quand vous aurez au moins un équipement cristallisable.");
		}
		
		// Pagination
		final int totalPages = Math.max(1, (int) Math.ceil((double) items.size() / ITEMS_PER_PAGE));
		if (pageId >= totalPages)
		{
			pageId = totalPages - 1;
		}
		if (pageId < 0)
		{
			pageId = 0;
		}
		
		final int itemStart = pageId * ITEMS_PER_PAGE;
		final int itemEnd = Math.min(items.size(), itemStart + ITEMS_PER_PAGE);
		
		// Chaîne des IDs sélectionnés pour les liens de navigation
		final StringBuilder selectedStr = new StringBuilder();
		for (int objId : itemsSelected)
		{
			selectedStr.append(" ").append(objId);
		}
		
		// Construction HTML
		final StringBuilder sb = new StringBuilder("<html><body>");
		sb.append("<center><font color=\"B09878\">Cristallisation</font></center>");
		sb.append("<img src=\"L2UI.SquareWhite\" width=270 height=1><br>");
		
		// Boutons de navigation
		sb.append("<table width=270><tr>");
		sb.append("<td width=66><button value=\"Retour\" action=\"bypass -h Quest CraftManager ");
		if (pageId == 0)
		{
			sb.append("main");
		}
		else
		{
			sb.append("Crystallize ").append(pageId - 1).append(selectedStr);
		}
		sb.append("\" width=66 height=16 back=\"L2UI.DefaultButton_click\" fore=\"L2UI.DefaultButton\"></td>");
		sb.append("<td width=138></td>");
		if ((pageId + 1) < totalPages)
		{
			sb.append("<td width=66><button value=\"Suivant\" action=\"bypass -h Quest CraftManager Crystallize ").append(pageId + 1).append(selectedStr).append("\" width=66 height=16 back=\"L2UI.DefaultButton_click\" fore=\"L2UI.DefaultButton\"></td>");
		}
		else
		{
			sb.append("<td width=66></td>");
		}
		sb.append("</tr></table><br>");
		
		// Bouton d'action + prix total
		sb.append("<table width=270><tr>");
		sb.append("<td width=35><button value=\"\" action=\"bypass -h Quest CraftManager BreakItem").append(selectedStr).append("\" width=32 height=32 back=\"icon.skill0248\" fore=\"icon.skill0248\"></td>");
		sb.append("<td width=135><table border=0 width=100%>");
		sb.append("<tr><td><font color=\"B09878\">Cristalliser</font></td></tr>");
		sb.append("<tr><td><font color=\"B09878\">items sélectionnés");
		if (!itemsSelected.isEmpty())
		{
			sb.append(" (").append(itemsSelected.size()).append(")");
		}
		sb.append("</font></td></tr></table></td>");
		sb.append("<td width=100><table border=0 width=100%>");
		sb.append("<tr><td><font color=\"A2A0A2\">Prix total:</font></td></tr>");
		sb.append("<tr><td><font color=\"B09878\">").append(priceTotal).append(" Adena</font></td></tr>");
		sb.append("</table></td></tr></table><br>");
		sb.append("<table width=270><tr><td><font color=\"808080\"><small>");
		sb.append("Note : un nain spécialisé cristallise moins cher.");
		sb.append("</small></font></td></tr></table><br>");
		
		// Liste des items de la page
		for (int i = itemStart; i < itemEnd; i++)
		{
			final Item item = inventory.getItemByObjectId(items.get(i));
			if (item == null)
			{
				continue;
			}
			
			final int level = item.getTemplate().getCrystalType().getLevel();
			final String crystalGrade = getCrystalGradeName(level);
			final int count = item.getCrystalCount();
			
			final int crystalItemId = item.getTemplate().getCrystalItemId();
			int price = (int) (BASE_PRICE_MULTIPLIER * CRYSTAL_PRICE_MULTIPLIER * count * ItemData.getInstance().getTemplate(crystalItemId).getReferencePrice());
			if (price == 0)
			{
				price = DEFAULT_PRICE;
			}
			
			sb.append("<br><table width=270><tr>");
			sb.append("<td width=35><img src=").append(getCrystalIcon(level)).append(" width=32 height=32></td>");
			sb.append("<td width=215><table border=0 width=100%>");
			sb.append("<tr><td><font color=\"A2A0A2\">").append(item.getTemplate().getName());
			if (item.getEnchantLevel() > 0)
			{
				sb.append(" +").append(item.getEnchantLevel());
			}
			sb.append("</font></td></tr>");
			sb.append("<tr><td><font color=\"A2A0A2\">Grade ").append(crystalGrade).append(": </font><font color=\"B09878\">").append(count).append(" cristaux — ").append(price).append(" Adena</font></td></tr>");
			sb.append("</table></td>");
			
			// Checkbox de sélection
			if (itemsSelected.contains(items.get(i)))
			{
				sb.append("<td valign=center width=20><button value=\"\" action=\"bypass -h Quest CraftManager Crystallize ").append(pageId).append(selectedStr.toString().replace(" " + items.get(i), "")).append("\" width=16 height=16 back=\"L2UI.CheckBox_checked\" fore=\"L2UI.CheckBox_checked\"></td>");
			}
			else
			{
				sb.append("<td valign=center width=20><button value=\"\" action=\"bypass -h Quest CraftManager Crystallize ").append(pageId).append(" ").append(items.get(i)).append(selectedStr).append("\" width=16 height=16 back=\"L2UI.CheckBox\" fore=\"L2UI.CheckBox\"></td>");
			}
			sb.append("</tr></table>");
		}
		
		sb.append("</body></html>");
		sendHtml(npc, player, sb.toString());
		return null;
	}
	
	// =========================================================================
	// CRISTALLISATION — Exécution du bris d'items sélectionnés
	// =========================================================================
	
	private String handleBreakItem(String command, Npc npc, Player player)
	{
		final List<Integer> itemsSelected = new ArrayList<>();
		final PlayerInventory inventory = player.getInventory();
		
		final StringTokenizer st = new StringTokenizer(command.substring("BreakItem".length()).trim());
		try
		{
			while (st.hasMoreTokens())
			{
				final int objId = Integer.parseInt(st.nextToken());
				if ((inventory.getItemByObjectId(objId) != null) && !itemsSelected.contains(objId))
				{
					itemsSelected.add(objId);
				}
			}
		}
		catch (NumberFormatException e)
		{
			// Ignoré
		}
		
		if (itemsSelected.isEmpty())
		{
			return sendMessage(npc, player, "Sélectionnez au moins un équipement à cristalliser.");
		}
		
		// Validation des items et calcul du prix
		final int[] crystalsCount = new int[6];
		int priceTotal = 0;
		
		for (int i = itemsSelected.size() - 1; i >= 0; i--)
		{
			final Item item = inventory.getItemByObjectId(itemsSelected.get(i));
			if ((item == null) || (item.getOwnerId() != player.getObjectId()) || item.isStackable() || !item.getTemplate().isCrystallizable())
			{
				itemsSelected.remove(i);
				continue;
			}
			
			final int level = item.getTemplate().getCrystalType().getLevel();
			crystalsCount[level] += item.getCrystalCount();
			
			final int crystalItemId = item.getTemplate().getCrystalItemId();
			int price = (int) (BASE_PRICE_MULTIPLIER * CRYSTAL_PRICE_MULTIPLIER * crystalsCount[level] * ItemData.getInstance().getTemplate(crystalItemId).getReferencePrice());
			if (price == 0)
			{
				price = DEFAULT_PRICE;
			}
			priceTotal += price;
		}
		
		if (itemsSelected.isEmpty())
		{
			return sendMessage(npc, player, "Aucun item valide sélectionné.");
		}
		
		if (player.getAdena() < priceTotal)
		{
			return sendMessage(npc, player, "Il vous manque des fonds. Il me faut " + priceTotal + " Adena pour ce travail.");
		}
		
		// Déduction des Adena
		player.reduceAdena(ItemProcessType.FEE, priceTotal, npc, true);
		
		// Bris des items + comptage des cristaux obtenus
		// On cumule dans un tableau séparé car crystalsCount était utilisé pour le calcul de prix
		final int[] finalCrystals = new int[6];
		for (int objId : itemsSelected)
		{
			final Item item = inventory.getItemByObjectId(objId);
			if (item == null)
			{
				continue;
			}
			
			final int level = item.getTemplate().getCrystalType().getLevel();
			finalCrystals[level] += item.getCrystalCount();
			
			// Déséquiper si nécessaire avant destruction
			// unEquipItemInSlotAndRecord retourne Collection<Item> dans L2JMobius
			if (item.isEquipped())
			{
				final Collection<Item> unequipped = inventory.unEquipItemInSlotAndRecord(item.getLocationSlot());
				// broadcastUserInfo() sera appelé en fin de méthode, pas besoin de paquet ici
				if (!unequipped.isEmpty())
				{
					player.broadcastUserInfo();
				}
			}
			
			// destroyItem avec sendMessage=true envoie le retrait dans le chat système
			player.destroyItem(ItemProcessType.FEE, item, npc, true);
		}
		
		// Attribution des cristaux
		// addItem avec sendMessage=true envoie automatiquement la notification "Vous avez obtenu..."
		for (int level = 1; level <= 5; level++)
		{
			if (finalCrystals[level] > 0)
			{
				// getCrystalType().getCrystalId() est la méthode correcte dans L2JMobius (cf. ItemTemplate)
				// On recalcule l'ID depuis le niveau pour être sûr
				final int crystalItemId = 1457 + level;
				player.addItem(ItemProcessType.REWARD, crystalItemId, finalCrystals[level], npc, true);
			}
		}
		
		player.broadcastUserInfo();
		
		return sendMessage(npc, player, "Voilà vos cristaux, " + player.getName() + ". C'est un travail correct, même si un maître nain ferait mieux.");
	}
	
	// =========================================================================
	// CRAFT — Liste paginée des recettes de l'inventaire joueur
	// =========================================================================
	
	private String handleManufactureList(String command, Npc npc, Player player)
	{
		int pageId = 0;
		try
		{
			final String arg = command.substring("Manufacture".length()).trim();
			if (!arg.isEmpty())
			{
				pageId = Integer.parseInt(arg);
			}
		}
		catch (NumberFormatException e)
		{
			pageId = 0;
		}
		
		final PlayerInventory inventory = player.getInventory();
		final List<Integer> recipes = new ArrayList<>();
		
		for (Item item : inventory.getItems())
		{
			// isEtcItem() + getEtcItem().getItemType() == RECIPE : pattern confirmé dans Inventory.java
			if (item.isEtcItem() && (item.getEtcItem().getItemType() == EtcItemType.RECIPE))
			{
				final RecipeList recipe = RecipeData.getInstance().getRecipeByItemId(item.getId());
				if (recipe == null)
				{
					continue;
				}
				final boolean isDwarven = recipe.isDwarvenRecipe();
				if ((isDwarven && ALLOW_DWARVEN_CRAFT) || (!isDwarven && ALLOW_COMMON_CRAFT))
				{
					recipes.add(item.getObjectId());
				}
			}
		}
		
		if (recipes.isEmpty())
		{
			return sendMessage(npc, player, "Vous ne possédez aucune recette que je puisse utiliser.");
		}
		
		// Pagination
		final int totalPages = Math.max(1, (int) Math.ceil((double) recipes.size() / ITEMS_PER_PAGE));
		if (pageId >= totalPages)
		{
			pageId = totalPages - 1;
		}
		if (pageId < 0)
		{
			pageId = 0;
		}
		
		final int itemStart = pageId * ITEMS_PER_PAGE;
		final int itemEnd = Math.min(recipes.size(), itemStart + ITEMS_PER_PAGE);
		
		final StringBuilder sb = new StringBuilder("<html><body>");
		sb.append("<center><font color=\"B09878\">Liste de Recettes</font></center>");
		sb.append("<img src=\"L2UI.SquareWhite\" width=270 height=1><br>");
		
		// Navigation
		sb.append("<table width=270><tr>");
		sb.append("<td width=66><button value=\"Retour\" action=\"bypass -h Quest CraftManager ");
		if (pageId == 0)
		{
			sb.append("main");
		}
		else
		{
			sb.append("Manufacture ").append(pageId - 1);
		}
		sb.append("\" width=66 height=16 back=\"L2UI.DefaultButton_click\" fore=\"L2UI.DefaultButton\"></td>");
		sb.append("<td width=138></td>");
		if ((pageId + 1) < totalPages)
		{
			sb.append("<td width=66><button value=\"Suivant\" action=\"bypass -h Quest CraftManager Manufacture ").append(pageId + 1).append("\" width=66 height=16 back=\"L2UI.DefaultButton_click\" fore=\"L2UI.DefaultButton\"></td>");
		}
		else
		{
			sb.append("<td width=66></td>");
		}
		sb.append("</tr></table><br>");
		
		// Recettes de la page
		for (int i = itemStart; i < itemEnd; i++)
		{
			final Item recipeItem = inventory.getItemByObjectId(recipes.get(i));
			if (recipeItem == null)
			{
				continue;
			}
			
			final RecipeList recipeList = RecipeData.getInstance().getRecipeByItemId(recipeItem.getId());
			if (recipeList == null)
			{
				continue;
			}
			
			final ItemTemplate product = ItemData.getInstance().getTemplate(recipeList.getItemId());
			if (product == null)
			{
				continue;
			}
			
			final boolean isDwarven = recipeList.isDwarvenRecipe();
			// getCrystalType().getLevel() : méthode confirmée dans ItemTemplate.java
			final int grade = product.getCrystalType().getLevel();
			final String recipeIcon = isDwarven ? getRecipeIcon(grade) : "icon.etc_recipe_green_i00";
			
			sb.append("<br><table width=270><tr>");
			sb.append("<td valign=top width=35><button value=\"\" action=\"bypass -h Quest CraftManager CraftInfo ").append(recipes.get(i)).append(" 1 ").append(pageId).append("\" width=32 height=32 back=\"").append(recipeIcon).append("\" fore=\"").append(recipeIcon).append("\"></td>");
			sb.append("<td valign=top width=235><table border=0 width=100%>");
			sb.append("<tr><td><font color=\"A2A0A2\">").append(recipeItem.getTemplate().getName()).append("</font></td></tr>");
			// recipeList.getCount() : quantité produite. 1 pour les équipements, >1 pour les consommables/munitions
			sb.append("<tr><td><font color=\"A2A0A2\">Produit: </font><font color=\"B09878\">");
			if (recipeList.getCount() > 1)
			{
				sb.append(recipeList.getCount()).append(" ");
			}
			sb.append(product.getName()).append("</font></td></tr>");
			if (isDwarven)
			{
				sb.append("<tr><td><font color=\"FF8800\"><small>[Naine — Surcoût x").append((int) DWARVEN_PRICE_MULTIPLIER).append(", -").append(DWARVEN_SUCCESS_PENALTY).append("% succès]</small></font></td></tr>");
			}
			sb.append("</table></td></tr></table><br>");
		}
		
		sb.append("</body></html>");
		sendHtml(npc, player, sb.toString());
		return null;
	}
	
	// =========================================================================
	// CRAFT — Détail d'une recette (ingrédients, prix, quantité)
	// =========================================================================
	
	private String handleCraftInfo(String command, Npc npc, Player player)
	{
		int recipeObjId = 0;
		int quantity = 1;
		int pageId = 0;
		
		final StringTokenizer st = new StringTokenizer(command.substring("CraftInfo".length()).trim());
		try
		{
			if (st.countTokens() >= 3)
			{
				recipeObjId = Integer.parseInt(st.nextToken());
				quantity = Math.max(1, Integer.parseInt(st.nextToken()));
				pageId = Integer.parseInt(st.nextToken());
			}
			else if (st.countTokens() == 2)
			{
				recipeObjId = Integer.parseInt(st.nextToken());
				pageId = Integer.parseInt(st.nextToken());
			}
			else if (st.countTokens() == 1)
			{
				recipeObjId = Integer.parseInt(st.nextToken());
			}
		}
		catch (NumberFormatException e)
		{
			return "85427.htm";
		}
		
		final PlayerInventory inventory = player.getInventory();
		final Item recipeItem = inventory.getItemByObjectId(recipeObjId);
		if ((recipeItem == null) || !recipeItem.isEtcItem() || (recipeItem.getEtcItem().getItemType() != EtcItemType.RECIPE))
		{
			return sendMessage(npc, player, "Cette recette est introuvable dans votre inventaire.");
		}
		
		final RecipeList recipeList = RecipeData.getInstance().getRecipeByItemId(recipeItem.getId());
		if (recipeList == null)
		{
			return sendMessage(npc, player, "Je ne reconnais pas cette recette.");
		}
		
		final ItemTemplate product = ItemData.getInstance().getTemplate(recipeList.getItemId());
		if (product == null)
		{
			return "85427.htm";
		}
		
		final boolean isDwarven = recipeList.isDwarvenRecipe();
		final boolean craftAllowed = (isDwarven && ALLOW_DWARVEN_CRAFT) || (!isDwarven && ALLOW_COMMON_CRAFT);
		
		final double priceMultiplier = isDwarven ? BASE_PRICE_MULTIPLIER * DWARVEN_PRICE_MULTIPLIER : BASE_PRICE_MULTIPLIER;
		
		final int effectiveSuccessRate = isDwarven ? Math.max(0, recipeList.getSuccessRate() - DWARVEN_SUCCESS_PENALTY) : recipeList.getSuccessRate();
		
		// getCount() = nombre d'items produits par craft réussi (1 pour équipements, N pour consommables)
		final int productCount = recipeList.getCount();
		int price = (int) (priceMultiplier * (effectiveSuccessRate / 100.0) * quantity * productCount * product.getReferencePrice());
		if (price == 0)
		{
			price = DEFAULT_PRICE;
		}
		
		// Construction HTML
		final StringBuilder sb = new StringBuilder("<html><body>");
		sb.append("<center><font color=\"B09878\">Détail de fabrication</font></center>");
		sb.append("<img src=\"L2UI.SquareWhite\" width=270 height=1><br>");
		
		// Navigation
		sb.append("<table width=270><tr>");
		sb.append("<td width=66><button value=\"Retour\" action=\"bypass -h Quest CraftManager Manufacture ").append(pageId).append("\" width=66 height=16 back=\"L2UI.DefaultButton_click\" fore=\"L2UI.DefaultButton\"></td>");
		sb.append("<td width=204></td></tr></table><br>");
		
		// Bouton craft + infos produit
		sb.append("<table width=270><tr>");
		if (craftAllowed)
		{
			sb.append("<td valign=top width=35><button value=\"\" action=\"bypass -h Quest CraftManager CraftItem ").append(recipeObjId).append(" ").append(quantity).append("\" width=32 height=32 back=\"icon.skill0172\" fore=\"icon.skill0172\"></td>");
		}
		else
		{
			sb.append("<td valign=top width=35><img src=\"icon.skill0172\" width=32 height=32></td>");
		}
		sb.append("<td valign=top width=235><table border=0 width=100%>");
		sb.append("<tr><td><font color=\"A2A0A2\">").append(product.getName()).append("</font></td></tr>");
		sb.append("<tr><td><font color=\"A2A0A2\">Produit: </font><font color=\"B09878\">");
		final long totalProduced = (long) quantity * productCount;
		if (totalProduced > 1)
		{
			sb.append(totalProduced).append(" ");
		}
		sb.append(product.getName()).append("</font></td></tr>");
		if (craftAllowed)
		{
			sb.append("<tr><td><font color=\"A2A0A2\">Prix: </font><font color=\"B09878\">").append(price).append(" Adena</font></td></tr>");
			sb.append("<tr><td><font color=\"A2A0A2\">Taux de succès: </font><font color=\"").append(effectiveSuccessRate < 50 ? "FF5555" : "55FF55").append("\">").append(effectiveSuccessRate).append("%</font></td></tr>");
		}
		if (isDwarven)
		{
			sb.append("<tr><td><font color=\"FF8800\"><small>Recette naine — pénalités appliquées</small></font></td></tr>");
		}
		sb.append("</table></td></tr></table><br>");
		
		// Saisie de quantité
		sb.append("<center><table width=210>");
		sb.append("<tr><td width=70><font color=\"B09878\">Quantité:</font></td><td></td></tr>");
		sb.append("<tr><td width=70><edit var=\"quantity\" width=70></td>");
		sb.append("<td width=70><button value=\"Calculer\" action=\"bypass -h Quest CraftManager CraftInfo ").append(recipeObjId).append(" $quantity ").append(pageId).append("\" width=66 height=16 back=\"L2UI.DefaultButton_click\" fore=\"L2UI.DefaultButton\"></td>");
		sb.append("</tr></table></center><br><br>");
		
		// Tableau des ingrédients
		sb.append("<table width=270>");
		sb.append("<tr><td width=220><font color=\"A2A0A2\">Ingrédients</font></td>");
		sb.append("<td width=50><font color=\"A2A0A2\">Qté</font></td></tr>");
		
		// RecipeHolder est dans org.l2jmobius.gameserver.data.holders (confirmé dans RecipeData.java)
		// getRecipes() retourne RecipeHolder[] (confirmé dans RecipeData.java : recipeList.addRecipe())
		for (RecipeHolder ingredient : recipeList.getRecipes())
		{
			final Item invItem = inventory.getItemByItemId(ingredient.getItemId());
			// CRAFT_MATERIAL_RATE remplace Config.RATE_CRAFT_COST, absent de L2JMobius
			final long required = (long) (quantity * ingredient.getQuantity() * CRAFT_MATERIAL_RATE);
			final boolean hasEnough = (invItem != null) && (invItem.getCount() >= required);
			final String color = hasEnough ? "55FF55" : "FF5555";
			
			final ItemTemplate ingTemplate = ItemData.getInstance().getTemplate(ingredient.getItemId());
			final String ingName = (ingTemplate != null) ? ingTemplate.getName() : "Item #" + ingredient.getItemId();
			
			sb.append("<tr><td width=220>").append(ingName).append("</td>");
			sb.append("<td width=50><font color=\"").append(color).append("\">").append(required).append("</font></td></tr>");
		}
		
		sb.append("</table></body></html>");
		sendHtml(npc, player, sb.toString());
		return null;
	}
	
	// =========================================================================
	// CRAFT — Exécution effective de la fabrication
	// =========================================================================
	
	private String handleCraftItem(String command, Npc npc, Player player)
	{
		int recipeObjId = 0;
		int quantity = 1;
		
		final StringTokenizer st = new StringTokenizer(command.substring("CraftItem".length()).trim());
		if (st.countTokens() < 2)
		{
			return sendMessage(npc, player, "Paramètres invalides.");
		}
		
		try
		{
			recipeObjId = Integer.parseInt(st.nextToken());
			quantity = Math.max(1, Integer.parseInt(st.nextToken()));
		}
		catch (NumberFormatException e)
		{
			return sendMessage(npc, player, "Paramètres invalides.");
		}
		
		final PlayerInventory inventory = player.getInventory();
		final Item recipeItem = inventory.getItemByObjectId(recipeObjId);
		
		if ((recipeItem == null) || !recipeItem.isEtcItem() || (recipeItem.getEtcItem().getItemType() != EtcItemType.RECIPE) || (recipeItem.getOwnerId() != player.getObjectId()))
		{
			return sendMessage(npc, player, "Cette recette est introuvable dans votre inventaire.");
		}
		
		final RecipeList recipeList = RecipeData.getInstance().getRecipeByItemId(recipeItem.getId());
		if (recipeList == null)
		{
			return sendMessage(npc, player, "Je ne peux pas travailler avec cette recette.");
		}
		
		final boolean isDwarven = recipeList.isDwarvenRecipe();
		if ((isDwarven && !ALLOW_DWARVEN_CRAFT) || (!isDwarven && !ALLOW_COMMON_CRAFT))
		{
			return sendMessage(npc, player, "Je ne suis pas habilité à fabriquer cet item en ce moment.");
		}
		
		final ItemTemplate product = ItemData.getInstance().getTemplate(recipeList.getItemId());
		if (product == null)
		{
			return sendMessage(npc, player, "Produit introuvable.");
		}
		
		final double priceMultiplier = isDwarven ? BASE_PRICE_MULTIPLIER * DWARVEN_PRICE_MULTIPLIER : BASE_PRICE_MULTIPLIER;
		
		final int effectiveSuccessRate = isDwarven ? Math.max(0, recipeList.getSuccessRate() - DWARVEN_SUCCESS_PENALTY) : recipeList.getSuccessRate();
		
		final int productCount = recipeList.getCount();
		int price = (int) (priceMultiplier * (effectiveSuccessRate / 100.0) * quantity * productCount * product.getReferencePrice());
		if (price == 0)
		{
			price = DEFAULT_PRICE;
		}
		
		// Vérification Adena
		if (player.getAdena() < price)
		{
			return sendMessage(npc, player, "Insuffisant. Il me faut " + price + " Adena pour tenter cette fabrication.");
		}
		
		// Vérification des matériaux
		for (RecipeHolder ingredient : recipeList.getRecipes())
		{
			final Item inv = inventory.getItemByItemId(ingredient.getItemId());
			final long required = (long) (quantity * ingredient.getQuantity() * CRAFT_MATERIAL_RATE);
			if ((inv == null) || (inv.getCount() < required))
			{
				return sendMessage(npc, player, "Il vous manque des matériaux. Vérifiez la liste des ingrédients.");
			}
		}
		
		// Tout est OK — on lance la fabrication
		
		// 1. Déduction des matériaux
		// destroyItemByItemId avec sendMessage=true notifie le joueur de chaque retrait
		for (RecipeHolder ingredient : recipeList.getRecipes())
		{
			final long required = (long) (quantity * ingredient.getQuantity() * CRAFT_MATERIAL_RATE);
			player.destroyItemByItemId(ItemProcessType.FEE, ingredient.getItemId(), required, npc, true);
		}
		
		// 2. Déduction de l'Adena
		player.reduceAdena(ItemProcessType.FEE, price, npc, true);
		
		// 3. Rolls de succès individuels
		int quantitySuccess = 0;
		for (int i = 0; i < quantity; i++)
		{
			if (Rnd.get(100) < effectiveSuccessRate)
			{
				quantitySuccess++;
			}
		}
		
		// 4. Attribution des items produits
		// addItem avec sendMessage=true envoie automatiquement "Vous avez obtenu X Y"
		if (quantitySuccess > 0)
		{
			final long produced = (long) quantitySuccess * productCount;
			player.addItem(ItemProcessType.REWARD, recipeList.getItemId(), produced, npc, true);
		}
		
		player.broadcastUserInfo();
		
		// 5. Message de résultat RP
		return sendCraftResult(npc, player, quantitySuccess, quantity - quantitySuccess, product.getName(), productCount);
	}
	
	// =========================================================================
	// UTILITAIRES
	// =========================================================================
	
	/** Envoie une page HTML dynamique au joueur */
	private void sendHtml(Npc npc, Player player, String html)
	{
		final NpcHtmlMessage msg = new NpcHtmlMessage(npc.getObjectId());
		msg.setHtml(html);
		player.sendPacket(msg);
	}
	
	/** Envoie un message simple de NPC avec lien de retour */
	private String sendMessage(Npc npc, Player player, String message)
	{
		sendHtml(npc, player, "<html><body>" + npc.getName() + ":<br>" + message + "<br><br><a action=\"bypass -h Quest CraftManager main\">[Retour]</a></body></html>");
		return null;
	}
	
	/** Message de résultat après un craft */
	private String sendCraftResult(Npc npc, Player player, int success, int failed, String itemName, int countPerSuccess)
	{
		final String message;
		if (success == 0)
		{
			message = "Je suis désolé, " + player.getName() + ", toutes mes tentatives de fabriquer <font color=\"LEVEL\">" + itemName + "</font> ont échoué et les matériaux ont été perdus. Un maître nain aurait fait mieux...";
		}
		else if (failed == 0)
		{
			message = "Félicitations, " + player.getName() + " ! J'ai fabriqué " + (success * countPerSuccess) + " <font color=\"LEVEL\">" + itemName + "</font>. Pas mal pour un non-nain, non ?";
		}
		else
		{
			message = "Voilà, " + player.getName() + " : " + (success * countPerSuccess) + " <font color=\"LEVEL\">" + itemName + "</font> réussis, mais " + (failed * countPerSuccess) + " tentatives ont échoué. " + "Un nain spécialisé serait plus fiable...";
		}
		return sendMessage(npc, player, message);
	}
	
	/** Icône de livre de recette selon le grade du produit */
	private String getRecipeIcon(int grade)
	{
		final String color;
		switch (grade)
		{
			case 1:
				color = "blue";
				break;
			case 2:
				color = "yellow";
				break;
			case 3:
				color = "red";
				break;
			case 4:
				color = "violet";
				break;
			case 5:
				color = "black";
				break;
			default:
				color = "white";
				break;
		}
		return "icon.etc_recipe_" + color + "_i00";
	}
	
	/** Icône de cristal selon son grade */
	private String getCrystalIcon(int grade)
	{
		final String color;
		switch (grade)
		{
			case 1:
				color = "blue";
				break;
			case 2:
				color = "green";
				break;
			case 3:
				color = "red";
				break;
			case 4:
				color = "silver";
				break;
			case 5:
				color = "gold";
				break;
			default:
				color = "blue";
				break;
		}
		return "icon.etc_crystal_" + color + "_i00";
	}
	
	/** Lettre de grade (D, C, B, A, S) à partir du level CrystalType */
	private String getCrystalGradeName(int level)
	{
		switch (level)
		{
			case 1:
				return "D";
			case 2:
				return "C";
			case 3:
				return "B";
			case 4:
				return "A";
			case 5:
				return "S";
			default:
				return "?";
		}
	}
	
	// =========================================================================
	// POINT D'ENTRÉE
	// =========================================================================
	
	public static void main(String[] args)
	{
		new CraftManager();
	}
}