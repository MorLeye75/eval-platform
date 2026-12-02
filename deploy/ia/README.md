# Modèle d'IA hébergé à l'école (V2)

Avec Groq, l'énoncé, le barème et le texte des réponses ouvertes sortent de l'école (sans nom ni matricule). Héberger
un modèle ouvert sur un serveur de l'école supprime cette limite : **plus aucune réponse ne quitte le réseau interne**.
Le serveur parle le même format (OpenAI « chat completions ») : le code de la plateforme ne change pas, seules les
variables `LLM_*` du backend changent. Rien d'autre ne change pour l'enseignant : l'IA propose, il décide.

## Quel matériel, quel modèle

| Modèle (poids ouverts, licence Apache 2.0) | Mémoire nécessaire | Serveur conseillé |
|---|---|---|
| `openai/gpt-oss-20b` | ~16 Go de mémoire GPU | une carte de 16 à 24 Go (ex. RTX 4090, L4, A10) |
| `openai/gpt-oss-120b` (celui utilisé avec Groq) | ~80 Go de mémoire GPU | une carte de 80 Go (H100, A100 80 Go) |
| un petit modèle (Qwen 2.5 7B, Llama 3.1 8B…) | 8 à 16 Go | essais, ou serveur sans grosse carte |

Pour une école, `gpt-oss-20b` sur une carte de 24 Go est un bon équilibre. Sans GPU, Ollama fonctionne sur le
processeur, mais une proposition prend alors de l'ordre de la minute : acceptable pour corriger après l'épreuve (les
propositions sont calculées en arrière-plan), à mesurer sur le serveur réel avant un pilote.

## Démarrage

```bash
cd deploy/ia
cp .env.example .env && chmod 600 .env     # IA_ECOUTE = adresse interne du serveur d'IA
```

**vLLM** (GPU NVIDIA, pilote et `nvidia-container-toolkit` installés) :

```bash
# dans .env : IA_CLE=$(openssl rand -hex 24)
docker compose --profile vllm up -d        # télécharge les poids au premier démarrage (~13 Go pour gpt-oss-20b)
```

**Ollama** (plus simple, avec ou sans GPU) :

```bash
docker compose --profile ollama up -d
docker compose exec ollama ollama pull gpt-oss:20b
```

Fermer le port au pare-feu pour tout sauf le serveur de la plateforme, comme pour Judge0
(`deploy/judge0/pare-feu.sh`, en remplaçant le port 2358 par 8000 pour vLLM ou 11434 pour Ollama). C'est
**indispensable avec Ollama**, qui n'a pas de clé : toute machine qui atteint son port peut s'en servir.

La clé de vLLM lui est passée par la variable d'environnement `VLLM_API_KEY` (remplie depuis `IA_CLE`), jamais en
argument de commande : un argument se lit dans la liste des processus de la machine.

## Brancher le backend

| Variable | vLLM | Ollama |
|---|---|---|
| `CORRECTION_IA_FOURNISSEUR` | `llm` | `llm` |
| `LLM_URL` | `http://<adresse interne>:8000/v1/chat/completions` | `http://<adresse interne>:11434/v1/chat/completions` |
| `LLM_MODEL` | `openai/gpt-oss-20b` | `gpt-oss:20b` |
| `LLM_API_KEY` | la valeur de `IA_CLE` | vide |
| `LLM_RESEAU_INTERNE` | `true` si `LLM_URL` est un nom de machine ; inutile pour une IP privée | idem |
| `LLM_DELAI_SECONDES` | `30` | `120` sans GPU |
| `LLM_EFFORT_RAISONNEMENT` | `low` (gpt-oss) | vide (paramètre ignoré) |

Ce que fait le backend (`CorrecteurIALlm`) :

- **http est accepté seulement sur le réseau de l'école** : adresse IP privée (10/8, 172.16/12, 192.168/16) ou
  `LLM_RESEAU_INTERNE=true`. Vers Internet, https reste obligatoire.
- **La clé est facultative sur le réseau de l'école** (Ollama n'en a pas) ; sans clé, aucun en-tête `Authorization`
  n'est envoyé. Vers Internet, elle reste obligatoire.
- La page « Paramètres système » de l'administrateur affiche « modèle hébergé à l'école : les réponses ne quittent pas
  le réseau de l'école », sans jamais montrer l'adresse.
- Le reste ne change pas : réponse de l'étudiant délimitée et jamais traitée comme une consigne, note ramenée dans le
  barème, modèle indisponible = note à la main.

## Vérifier

```bash
cd eval-platform-backend
LLM_REEL_URL=http://<adresse interne>:11434/v1/chat/completions LLM_REEL_MODELE=gpt-oss:20b \
  mvn test -Dtest=ModeleReelIntegrationTest
```

Le test envoie une vraie réponse d'étudiant au modèle et vérifie qu'une proposition lisible revient (justification,
note bornée). Il est ignoré tant que `LLM_REEL_URL` n'est pas défini, donc en CI.

**Essai du 2 décembre 2026** (poste de développement, sans GPU) : modèles servis par Docker Model Runner (llama.cpp,
même format OpenAI, `http://localhost:12434/engines/v1/chat/completions`, sans clé).

- `ai/qwen3:0.6B-Q4_K_M` : proposition lisible, « 4 / 4 » avec une justification en français, en ~40 s. La chaîne
  complète fonctionne : http interne, aucune clé, JSON lu, note bornée.
- `ai/smollm2:360M-Q4_K_M` : le modèle, trop petit, ne suit pas la consigne ; la plateforme le traite comme
  indisponible et la réponse reste à noter à la main (comportement voulu : rien n'est inventé).

Ces petits modèles servent seulement à vérifier le branchement ; la qualité des notes se juge avec le modèle retenu.

Avant un pilote : corriger une épreuve passée avec ce modèle, comparer ses propositions aux notes des enseignants
(écart moyen, taux de validation), et mesurer le temps par proposition sur le serveur réel.
