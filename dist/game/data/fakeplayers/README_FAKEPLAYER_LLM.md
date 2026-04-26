# 🤖 Système LLM pour Fake Players - Elmoreden II

## 📖 Vue d'Ensemble

Ce système transforme les Fake Players (FPC) de ton serveur Lineage 2 en **PNJ intelligents** capables de conversations naturelles et contextuelles grâce à un **LLM local (Ollama)**.

### Fonctionnalités

- ✅ **Réponses intelligentes** générées par IA (qwen2.5:1.5b)
- ✅ **Mémoire contextuelle** (10 derniers messages par conversation)
- ✅ **Relations évolutives** (0-100 points selon les interactions)
- ✅ **Partage d'informations** conditionnel selon la relation
- ✅ **6 personnalités distinctes** avec backgrounds riches
- ✅ **Configuration via fichier INI** (pas besoin de recompiler)
- ✅ **Démarrage automatique** d'Ollama avec le GameServer
- ✅ **Création automatique** des tables SQL
- ✅ **Système hybride** : LLM + fallback XML

---

## 🎯 Personnages Disponibles

| Nom | Race | Rôle | Personnalité | Lieu |
|-----|------|------|--------------|------|
| **Brennan** | Humain | Ancien légionnaire | Cynique, désabusé | Giran |
| **Lysa** | Humaine | Marchande | Pragmatique, prospère | Giran |
| **Aldric** | Humain | Prêtre | Troublé, en deuil | Gludio |
| **Mira** | Humaine | Réfugiée | Terrifiée, mère | Gludio |
| **Corvus** | Humain | Éclaireur | Taciturne, professionnel | Dion |
| **Nelle** | Elfe | Sage | Mélancolique (147 ans) | Dion |

---

## 🏗️ Architecture Technique

### Stack Technologique

- **LLM** : Ollama (local) avec modèle qwen2.5:1.5b (~900MB)
- **Langage** : Java 11+ (L2J Mobius High Five)
- **Base de données** : MySQL/MariaDB
- **Cache** : ConcurrentHashMap (thread-safe)
- **Async** : ThreadPool L2J

### Composants

```
┌─────────────────────────────────────────────────────────┐
│                    JOUEUR EN JEU                        │
│                Tape: /all Salut Brennan                 │
└────────────────────┬────────────────────────────────────┘
                     │
                     ▼
┌─────────────────────────────────────────────────────────┐
│         Say2.java → FakePlayerChatManager               │
│              (Détection chat /all)                      │
└────────────────────┬────────────────────────────────────┘
                     │
                     ▼
┌─────────────────────────────────────────────────────────┐
│           FakePlayerChatListener                        │
│  1. Détecte FPC dans rayon 1200 unités                 │
│  2. Vérifie si nom mentionné                           │
│  3. Calcule probabilité de réponse                     │
│  4. Charge profil RP + historique + relations          │
└────────────────────┬────────────────────────────────────┘
                     │
                     ▼
┌─────────────────────────────────────────────────────────┐
│              OllamaLLMService                           │
│  → POST http://127.0.0.1:11434/api/generate            │
│  → Génération en 300-400ms                             │
└────────────────────┬────────────────────────────────────┘
                     │
                     ▼
┌─────────────────────────────────────────────────────────┐
│            Mise à Jour Système                          │
│  1. FakePlayerMemory (RAM)                             │
│  2. FakePlayerRelationship (BDD)                       │
│  3. FakePlayerKnowledge (BDD)                          │
│  4. Broadcast réponse en chat                          │
└─────────────────────────────────────────────────────────┘
```

---

## 📦 Structure des Fichiers

### Configuration
```
config/custom/FakePlayerLLM.ini         → Tous les paramètres
```

### Scripts
```
game/start-ollama.sh                    → Démarrage automatique Ollama
```

### Classes Java
```
gameserver/java/org/l2jmobius/gameserver/
├── ai/fakeplayer/
│   ├── FakePlayerLLMConfig.java        → Lecteur fichier INI
│   ├── FakePlayerDatabaseInstaller.java → Création tables SQL
│   ├── OllamaAutoStarter.java          → Démarrage Ollama
│   ├── OllamaLLMService.java           → Appels HTTP Ollama
│   ├── FakePlayerChatListener.java     → Cerveau du système
│   ├── FakePlayerRPProfile.java        → Classe de profil RP
│   ├── FakePlayerMemory.java           → Mémoire conversations
│   ├── FakePlayerRelationship.java     → Relations NPC-Joueur
│   └── FakePlayerKnowledge.java        → Partage d'infos
│
├── data/xml/
│   └── FakePlayerProfileData.java      → Loader profiles.xml
│
├── managers/
│   └── FakePlayerChatManager.java      → Point d'entrée chat
│
└── GameServer.java                     → Initialisation système
```

### Données
```
gameserver/data/fakeplayers/
└── profiles.xml                        → 6 profils RP complets
```

### Base de Données
```
fake_player_relationships               → Relations (NPC, Joueur)
fake_player_shared_info                 → Infos partagées
```

---

## ⚙️ Configuration

### Fichier Principal : `config/custom/FakePlayerLLM.ini`

#### Paramètres Principaux

```ini
# Activation du système
UseLLMSystem = True              # true = LLM, false = XML vanilla
FallbackToXML = True             # Fallback XML si LLM échoue

# Démarrage Ollama
AutoStartOllama = True           # Démarre Ollama automatiquement
AutoInstallOllama = False        # Installe Ollama si absent
OllamaModel = qwen2.5:1.5b       # Modèle à utiliser

# Comportement FPC
RequireNameMention = True        # Répond UNIQUEMENT si nom mentionné
ChatListenRadius = 1200          # Rayon d'écoute (unités L2)
ReplyCooldownMs = 4000           # Temps entre 2 réponses (ms)

# Mémoire
MemoryMaxMessages = 10           # Messages conservés par conversation
MemoryTimeoutMinutes = 10        # Durée de vie mémoire

# Relations
DefaultRelationshipLevel = 50    # Niveau initial (0-100)
RelationshipBonusBase = 2        # Bonus par interaction

# Base de données
AutoCreateTables = True          # Crée les tables si absentes
```

#### Paramètres Ollama

```ini
OllamaURL = http://127.0.0.1:11434
OllamaTimeoutMs = 5000
MaxTokens = 150                  # Longueur max réponse
Temperature = 0.9                # Créativité (0.0-1.0)
ContextSize = 1024               # Taille contexte
```

#### Debug

```ini
LogPrompts = False               # Affiche prompts envoyés
LogResponses = True              # Affiche réponses générées
LogProbability = False           # Affiche calculs probabilité
```

---

## 🚀 Installation

### Prérequis

- L2J Mobius High Five
- Java 11+
- MySQL/MariaDB
- 9GB+ RAM disponible (serveur + Ollama)

### Étapes

#### 1. Copier les Fichiers

```bash
# Configuration
cp FakePlayerLLM.ini config/custom/

# Script
cp start-ollama.sh game/
chmod +x game/start-ollama.sh

# Classes Java
cp *.java gameserver/java/org/l2jmobius/gameserver/ai/fakeplayer/
# ... (voir INSTALLATION_SYSTEME_AUTOMATISE.md pour détails)
```

#### 2. Compiler

```bash
ant
```

#### 3. Configurer

Éditer `config/custom/FakePlayerLLM.ini` :
```ini
UseLLMSystem = True
AutoStartOllama = True
AutoCreateTables = True
```

#### 4. Lancer

```bash
./startGameServer.sh
```

Le système va automatiquement :
- Charger la configuration
- Démarrer Ollama (si inactif)
- Créer les tables SQL (si absentes)
- Charger les 6 profils RP

---

## 🎮 Utilisation

### En Jeu

```
/all Salut Brennan
→ [Brennan] : Salut. T'es nouveau par ici ?

/all Brennan, tu connais un bon spot de farm ?
→ [Brennan] : Les Orc Barracks près de Giran. Les shamans 
             droppent pas mal. Va avec un groupe.
```

### Règles de Réponse

✅ **Le FPC répond si :**
- Son nom est mentionné dans le message
- Il est dans un rayon de 1200 unités
- Il n'est pas en cooldown (4 secondes)

❌ **Le FPC ne répond PAS si :**
- Son nom n'est pas mentionné (sauf si `RequireNameMention = False`)
- Il est trop loin
- Il vient de répondre (cooldown)

### Évolution des Relations

| Niveau | Description | Comportement |
|--------|-------------|--------------|
| 0-20 | Hostile/Méfiant | Réponses froides, aucune info |
| 20-40 | Distant | Réponses brèves, infos basiques |
| 40-60 | Neutre | Conversations normales |
| 60-80 | Cordial | Plus bavard, infos utiles |
| 80-100 | Ami proche | Confidences, secrets |

---

## 🔧 Administration

### Activer/Désactiver le LLM

**Sans recompiler :**
```ini
# Dans FakePlayerLLM.ini
UseLLMSystem = False  # Bascule en mode XML
```

**Redémarrer le GameServer**

### Vérifier Ollama

```bash
# État du service
curl http://127.0.0.1:11434/api/version

# Modèles installés
ollama list

# Logs
tail -f /var/log/ollama-elmoreden.log
```

### Commandes SQL Utiles

```sql
-- Voir toutes les relations
SELECT * FROM fake_player_relationships ORDER BY relationship_level DESC;

-- Relations d'un joueur
SELECT * FROM fake_player_relationships WHERE player_object_id = 268484609;

-- Reset une relation
DELETE FROM fake_player_relationships WHERE npc_object_id = 80001 AND player_object_id = 268484609;

-- Voir les infos partagées
SELECT * FROM fake_player_shared_info;
```

---

## 📊 Performance

### Métriques

- **Latence réponse** : 300-500ms
- **RAM Ollama** : 900MB-1.2GB (chargé), 40MB (idle)
- **Cache LLM** : Max 100 prompts, expiration 10min
- **Mémoire conversations** : Nettoyage auto toutes les 2min

### Optimisations

1. **Réduire la latence** :
   ```ini
   MaxTokens = 80      # Réponses plus courtes = plus rapides
   ContextSize = 512   # Moins de contexte = plus rapide
   ```

2. **Économiser la RAM** :
   ```bash
   # Utiliser un modèle plus petit (non recommandé)
   OllamaModel = qwen2.5:0.5b
   ```

3. **Désactiver temporairement** :
   ```ini
   UseLLMSystem = False
   ```

---

## 🐛 Troubleshooting

### Ollama ne démarre pas

```bash
# Vérifier l'installation
ollama --version

# Démarrer manuellement
nohup ollama serve > /var/log/ollama.log 2>&1 &

# Vérifier les logs
tail -f /var/log/ollama.log
```

### FPC ne répondent pas

**Vérifier dans les logs :**
```bash
grep -i "llm\|ollama\|fake" log/java*.log
```

**Causes courantes :**
1. Nom du FPC pas mentionné (`RequireNameMention = True`)
2. FPC trop loin (> 1200 unités)
3. Ollama inactif
4. Profil RP non chargé

### Tables SQL non créées

```bash
# Se connecter à MySQL
mysql -u root -p gameserver

# Vérifier
SHOW TABLES LIKE 'fake_player%';

# Créer manuellement si nécessaire
source sql/fake_players_tables.sql
```

### Timeout Ollama

```ini
# Augmenter le timeout
OllamaTimeoutMs = 10000  # 10 secondes
```

---

## 🔒 Sécurité

### Port Ollama

**Le port 11434 n'a PAS besoin d'être ouvert sur le firewall.**

Ollama écoute sur `127.0.0.1:11434` (localhost uniquement).  
Seul le GameServer Java y accède en local.

### Données Sensibles

Les informations stockées :
- Relations NPC-Joueur (anonymes via ObjectId)
- Historique conversations (RAM, volatile)
- Infos partagées (pas de données personnelles)

**Aucune donnée sensible** (mots de passe, IP, etc.) n'est stockée.

---

## 📈 Évolutions Futures

### Court Terme
- [ ] AdminCommands pour gérer relations/mémoire
- [ ] Stats web (top relations, infos partagées)
- [ ] Logs détaillés des interactions RP

### Moyen Terme
- [ ] Events automatisés (FPC initient conversations)
- [ ] Quêtes dynamiques générées par IA
- [ ] Multi-langues (détection auto)

### Long Terme
- [ ] Modèle custom entraîné sur lore Elmoreden
- [ ] Génération de lore : nouveaux PNJ, zones
- [ ] IA Game Master pour events scriptés

---

## 📝 Crédits

**Développé pour Elmoreden II**  
Serveur L2 RP Francophone - High Five (L2J Mobius)

**Technologies :**
- L2J Mobius (gameserver)
- Ollama (LLM local)
- qwen2.5:1.5b (modèle IA)

**Première intégration mondiale** d'un LLM conversationnel local sur Lineage 2.

---

## 📞 Support

**Questions / Bugs :**
- Consulter les logs : `log/java*.log`
- Vérifier la config : `config/custom/FakePlayerLLM.ini`
- Tester Ollama : `curl http://127.0.0.1:11434/api/version`

**Documentation complète :**
- `INSTALLATION_SYSTEME_AUTOMATISE.md`
- `CONFIGURATION_HYBRIDE.md`
- `CORRECTIONS_FINALES.md`

---

**Bienvenue dans l'ère du RP augmenté par l'IA ! 🚀**
