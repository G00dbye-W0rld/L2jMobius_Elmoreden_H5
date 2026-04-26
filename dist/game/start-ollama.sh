#!/bin/bash
# ═══════════════════════════════════════════════════════════════════════════
# ELMOREDEN II - Script de Démarrage Ollama
# ═══════════════════════════════════════════════════════════════════════════
#
# Ce script :
# 1. Vérifie si Ollama est installé
# 2. L'installe si nécessaire (optionnel)
# 3. Démarre Ollama si inactif
# 4. Télécharge le modèle si absent
#
# Utilisé par startGameServer.sh pour garantir qu'Ollama est disponible.
#
# ═══════════════════════════════════════════════════════════════════════════

# Configuration
OLLAMA_MODEL="qwen2.5:1.5b"
AUTO_INSTALL=false  # Modifiable depuis FakePlayerLLMConfig.java
LOG_FILE="/var/log/ollama-elmoreden.log"

echo "═══════════════════════════════════════════════════════════"
echo "ELMOREDEN II - Démarrage Ollama"
echo "═══════════════════════════════════════════════════════════"

# ───────────────────────────────────────────────────────────────
# 1. Vérifier si Ollama est installé
# ───────────────────────────────────────────────────────────────

if ! command -v ollama &> /dev/null; then
    echo "⚠️  Ollama n'est pas installé."
    
    if [ "$AUTO_INSTALL" = true ]; then
        echo "📦 Installation automatique d'Ollama..."
        curl -fsSL https://ollama.com/install.sh | sh
        
        if [ $? -ne 0 ]; then
            echo "❌ Erreur lors de l'installation d'Ollama."
            echo "   Système LLM désactivé. Réponses XML utilisées."
            exit 1
        fi
        
        echo "✅ Ollama installé avec succès."
    else
        echo "   AutoInstallOllama est désactivé."
        echo "   Pour installer manuellement :"
        echo "   curl -fsSL https://ollama.com/install.sh | sh"
        echo ""
        echo "⚠️  Système LLM désactivé. Réponses XML utilisées."
        exit 1
    fi
fi

# ───────────────────────────────────────────────────────────────
# 2. Vérifier si Ollama est déjà actif
# ───────────────────────────────────────────────────────────────

if curl -s http://127.0.0.1:11434/api/version > /dev/null 2>&1; then
    echo "✅ Ollama est déjà actif."
else
    echo "🚀 Démarrage d'Ollama..."
    
    # Démarrer Ollama en arrière-plan
    nohup ollama serve >> "$LOG_FILE" 2>&1 &
    
    # Attendre que le service soit prêt (max 10 secondes)
    for i in {1..10}; do
        sleep 1
        if curl -s http://127.0.0.1:11434/api/version > /dev/null 2>&1; then
            echo "✅ Ollama démarré avec succès."
            break
        fi
        
        if [ $i -eq 10 ]; then
            echo "❌ Timeout : Ollama n'a pas démarré dans les temps."
            echo "   Vérifier les logs : tail -f $LOG_FILE"
            exit 1
        fi
    done
fi

# ───────────────────────────────────────────────────────────────
# 3. Vérifier si le modèle est téléchargé
# ───────────────────────────────────────────────────────────────

if ollama list | grep -q "$OLLAMA_MODEL"; then
    echo "✅ Modèle $OLLAMA_MODEL déjà téléchargé."
else
    echo "📥 Téléchargement du modèle $OLLAMA_MODEL (~900MB)..."
    echo "   Cela peut prendre quelques minutes..."
    
    ollama pull "$OLLAMA_MODEL"
    
    if [ $? -eq 0 ]; then
        echo "✅ Modèle téléchargé avec succès."
    else
        echo "❌ Erreur lors du téléchargement du modèle."
        exit 1
    fi
fi

# ───────────────────────────────────────────────────────────────
# 4. Résumé
# ───────────────────────────────────────────────────────────────

echo ""
echo "✅ Ollama est prêt !"
echo "   URL API : http://127.0.0.1:11434"
echo "   Modèle  : $OLLAMA_MODEL"
echo "   Logs    : $LOG_FILE"
echo ""
echo "═══════════════════════════════════════════════════════════"

exit 0
