package handlers.bypasshandlers;

import java.util.StringTokenizer;
import java.util.logging.Logger;

import org.l2jmobius.gameserver.handler.IBypassHandler;
import org.l2jmobius.gameserver.model.actor.Creature;
import org.l2jmobius.gameserver.model.actor.Npc;
import org.l2jmobius.gameserver.model.actor.Player;
import org.l2jmobius.gameserver.network.serverpackets.NpcHtmlMessage;

import fr.l2cqfd.election.ElectionManager;
import fr.l2cqfd.election.ElectionStorage;

/**
 * Bypass handler for the Election System.
 * @author YourName
 */
public class ElectionBypassHandler implements IBypassHandler
{
    private static final Logger LOGGER = Logger.getLogger(ElectionBypassHandler.class.getName());
    private static final boolean DEBUG = true;
    
    private static final String[] COMMANDS =
    {
        "Election"  
    };
    
    @Override
    public boolean useBypass(String command, Player player, Creature target)
    {
        if (!(target instanceof Npc))
        {
            return false;
        }
        
        final Npc npc = (Npc) target;
        
        // Vérifier si le NPC est l'officier d'élection
        if (npc.getId() != ElectionManager.NPC_ELECTION_OFFICER)
        {
            return false;
        }
        
        if (DEBUG) {
            LOGGER.info("ElectionBypassHandler: NPC ID=" + npc.getId() + ", Command=" + command);
        }
        
        try
        {
            final StringTokenizer st = new StringTokenizer(command, " ");
            final String actualCommand = st.nextToken(); 
            
            if (!actualCommand.equalsIgnoreCase("Election"))
            {
                return false;
            }
            
            if (!st.hasMoreTokens()) 
            {
                sendHtml(player, npc, ElectionManager.getInstance().getMainHtml(player, npc));
                return true;
            }
            
            final String subCommand = st.nextToken(); // Récupère la sous-commande
            
            if (subCommand.equalsIgnoreCase("showCandidates"))
            {
                // Afficher la liste des candidats
                sendHtml(player, npc, ElectionManager.getInstance().showCandidates(player, npc));
                return true;
            }
            else if (subCommand.equalsIgnoreCase("register"))
            {
                // Vérifier si nous sommes en période d'inscription
                if (ElectionManager.getInstance().getCurrentState() != ElectionManager.ElectionState.REGISTRATION)
                {
                    sendHtmlFile(player, npc, "election_not_registration_period");
                    return true;
                }
                
                // Vérifier si le joueur est déjà candidat
                if (ElectionStorage.getInstance().isAlreadyCandidate(player.getObjectId()))
                {
                    sendHtmlFile(player, npc, "election_already_candidate");
                    return true;
                }
                
                // Vérifier si le joueur a assez d'Adena
                if (player.getAdena() < ElectionManager.CANDIDATE_FEE)
                {
                    sendHtmlFile(player, npc, "election_not_enough_adena");
                    return true;
                }
                
                // Inscrire le candidat
                String success = ElectionManager.getInstance().registerCandidate(player, npc);
                
                if (success != null)
                {
                    sendHtmlFile(player, npc, "election_registered_success");
                }
                else
                {
                    sendHtml(player, npc, "Une erreur s'est produite lors de votre inscription. Veuillez réessayer.");
                }
                return true;
            }
            else if (subCommand.equalsIgnoreCase("vote"))
            {
                if (ElectionManager.getInstance().getCurrentState() != ElectionManager.ElectionState.VOTING)
                {
                    sendHtmlFile(player, npc, "election_not_voting_period");
                    return true;
                }
                
                if (ElectionStorage.getInstance().hasPlayerVoted(player.getObjectId()))
                {
                    sendHtmlFile(player, npc, "election_already_voted");
                    return true;
                }
                
                // Si un ID de candidat est fourni
                if (st.hasMoreTokens())
                {
                    try {
                        final int candidateId = Integer.parseInt(st.nextToken());
                        
                        if (!ElectionManager.getInstance().getCandidates().containsKey(candidateId) &&
                            !ElectionStorage.getInstance().candidateExistsInDatabase(candidateId)) {
                            sendHtmlFile(player, npc, "election_invalid_candidate");
                            return true;
                        }
                        
                        boolean success = ElectionManager.getInstance().voteForCandidate(player, candidateId);
                        
                        if (success)
                        {
                            sendHtmlFile(player, npc, "election_vote_success");
                        }
                        else
                        {
                            sendHtml(player, npc, "Une erreur s'est produite lors de l'enregistrement de votre vote. Veuillez réessayer.");
                        }
                    } catch (NumberFormatException e) {
                        LOGGER.warning("ElectionBypassHandler: Invalid candidate ID format");
                        sendHtml(player, npc, "Format d'ID de candidat invalide.");
                    }
                }
                else
                {
                    // Afficher la page pour choisir un candidat
                    sendHtml(player, npc, ElectionManager.getInstance().showCandidates(player, npc));
                }
                return true;
            }
            else if (subCommand.equalsIgnoreCase("showStatus"))
            {
                sendHtmlFile(player, npc, "election_status");
                return true;
            }
            else if (subCommand.equalsIgnoreCase("main"))
            {
                sendHtml(player, npc, ElectionManager.getInstance().getMainHtml(player, npc));
                return true;
            }
        }
        catch (Exception e)
        {
            LOGGER.warning("ElectionBypassHandler: Exception in bypass handler: " + e.getMessage());
            e.printStackTrace();
            sendHtml(player, npc, "Une erreur s'est produite lors du traitement de votre demande.");
        }
        
        return false;
    }
    
    /**
     * Envoie un fichier HTML au joueur.
     * @param player le joueur
     * @param npc le PNJ
     * @param htmlFile le nom du fichier HTML (sans extension)
     */
    private void sendHtmlFile(Player player, Npc npc, String htmlFile) {
        final NpcHtmlMessage html = new NpcHtmlMessage(npc.getObjectId());
        String filePath = "data/html/ElectionManager/" + htmlFile + ".htm";
        
        if (DEBUG) {
            LOGGER.info("ElectionBypassHandler: Attempting to load HTML file: " + filePath);
        }
        
        boolean fileExists = html.setFile(player, filePath);
        
        if (DEBUG) {
            if (fileExists) {
                LOGGER.info("ElectionBypassHandler: HTML file successfully loaded: " + filePath);
            } else {
                LOGGER.warning("ElectionBypassHandler: HTML file NOT found: " + filePath);
            }
        }
        
        html.setFile(player, "data/html/ElectionManager/" + htmlFile + ".htm");
        
        // Remplacer les variables génériques
        html.replace("%objectId%", String.valueOf(npc.getObjectId()));
        html.replace("%npcname%", npc.getName());
        
        ElectionManager electionManager = ElectionManager.getInstance();
        html.replace("%remainingTime%", electionManager.formatTimeRemaining(electionManager.getNextStateChangeTime() - System.currentTimeMillis()));
        
        if (electionManager.getCurrentMayorId() > 0) {
            html.replace("%mayor%", electionManager.getCurrentMayorName());
        } else {
            html.replace("%mayor%", "Aucun");
        }

        html.replace("%fee%", String.valueOf(ElectionManager.CANDIDATE_FEE));
        
        player.sendPacket(html);
    }
    
    /**
     * Sends an HTML message to the player.
     * @param player the player
     * @param npc the NPC
     * @param html the HTML content
     */
    private void sendHtml(Player player, Npc npc, String html) {
        if (DEBUG) {
            LOGGER.info("ElectionBypassHandler: Sending custom HTML content, length: " + 
                        (html != null ? html.length() : 0));
        }
        
        final NpcHtmlMessage htmlMessage = new NpcHtmlMessage(npc.getObjectId());
        htmlMessage.setHtml(html);
        player.sendPacket(htmlMessage);
    }
    
    @Override
    public String[] getBypassList()
    {
        return COMMANDS;
    }
    
}