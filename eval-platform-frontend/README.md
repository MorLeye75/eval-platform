# Plateforme d'évaluation EPT — Frontend

Application React 19 + TypeScript + Vite (Tailwind, composants shadcn/ui, React Router, React Query, axios).

## Démarrage

```bash
npm install
npm run dev        # http://localhost:5173
```

Le backend doit tourner sur `http://localhost:8080` (voir `eval-platform-backend/README.md`, profil `h2-dev` pour
démarrer sans base). Une autre adresse se configure avec la variable `VITE_API_URL` (par défaut
`http://localhost:8080/api`).

Comptes de démonstration : `etudiant@ept.sn` / `etudiant123`, `prof@ept.sn` / `prof123`, `admin@ept.sn` / `admin123`.

## Scripts

| Commande | Rôle |
|---|---|
| `npm run dev` | serveur de développement |
| `npm run build` | vérification TypeScript puis build de production |
| `npm run lint` | analyse statique (oxlint) |
| `npm test` | tests unitaires (Vitest) |
| `npm run test:e2e` | tests de bout en bout (Playwright), sans aucune simulation |

### Tests de bout en bout

Les scénarios Playwright pilotent un vrai navigateur contre le vrai backend et une vraie base (H2 neuve à chaque
exécution, données de démonstration), sans aucune simulation :

| Fichier | Ce qui est vérifié |
|---|---|
| `e2e/parcours-etudiant.e2e.ts` | connexion, QCM sauvegardé puis retrouvé après rechargement et remis, résultats non publiés, quiz imposé par le serveur, code saisi avec son langage puis remis, cloisonnement des rôles |
| `e2e/reclamation.e2e.ts` | V2.1 : réclamation déposée par l'étudiant sur une question, rejetée avec une réponse par l'enseignant, réponse lue par l'étudiant |
| `e2e/accessibilite.e2e.ts` | audit automatique (axe-core, WCAG 2.1 AA) de la connexion et des espaces étudiant, épreuve, enseignant et administrateur |
| `e2e/responsive.e2e.ts` | toutes les pages des trois rôles tiennent sur un écran de téléphone, sans défilement horizontal |

Playwright démarre lui-même le backend (port 18082) et la version de production du front (port 5174) :
l'environnement de développement (8080, 5173) peut rester lancé. Les parcours ont aussi été joués sous Firefox
(5 décembre 2026, tous réussis, contraste corrigé).

```bash
cd ../eval-platform-backend && mvn package -DskipTests   # le jar du backend
cd ../eval-platform-frontend && npx playwright install chromium   # une seule fois
npm run test:e2e
```

L'éditeur de code (Monaco) est livré avec l'application, sans CDN : le scénario du code bloque d'ailleurs jsDelivr
pour le prouver, et celui du QCM vérifie qu'une épreuve sans code ne télécharge pas Monaco.

## État du branchement sur l'API

| Écran | Source des données |
|---|---|
| Connexion, session (`/auth/me`) | API ; le jeton voyage dans le cookie HttpOnly `eval_jeton`, jamais dans le `localStorage` ; chaque requête envoie `X-Requested-With: eval-platform` |
| Espace étudiant : accueil, liste et détail des évaluations | API (`GET /etudiant/evaluations`, `GET /etudiant/performances`) |
| Passation : QCM, question ouverte, code, épreuve mixte (écran unique) | API : démarrage, sauvegarde automatique, anti-triche, remise |
| Quiz chronométré | API : question en cours et temps imposés par le serveur (`POST /soumissions/{id}/quiz/suivante`) |
| Résultats d'une copie, tableau de bord des performances | API (`GET /soumissions/{id}/resultats`, `GET /etudiant/performances`) |
| Notifications (page étudiant, compteur de la barre latérale), profil | API (`GET /notifications`, `GET /notifications/non-lues/nombre`, `PUT …/lire`, `GET /profil`, `PUT /profil/mot-de-passe`) ; mot de passe provisoire : `ProtectedRoute` ne laisse que le profil |
| Enseignant : assistant de création et de modification d'une évaluation, choix des promotions | API (`GET /promotions`, `POST` / `PUT /enseignant/evaluations`, `GET /enseignant/evaluations/{id}`) |
| Enseignant : « Mes évaluations » (publier, repasser en brouillon, supprimer) | API (`GET /enseignant/evaluations`, `POST …/publier`, `POST …/depublier`, `DELETE`) |
| Enseignant : publication des résultats | API (`POST /enseignant/evaluations/{id}/resultats/publier`) |
| Enseignant : validation des corrections IA | API (`POST …/corrections-ia/generer`, `GET /enseignant/corrections-ia`, `PUT …/valider`, `PUT …/rejeter`) ; section « À noter à la main » (`GET /enseignant/corrections-manuelles`, `PUT /enseignant/reponses/{id}/note`) |
| Enseignant : copie d'un étudiant | API (`GET /enseignant/soumissions/{id}/copie`, `PUT /enseignant/reponses/{id}/revision`) ; page `/enseignant/copies/:id`, ouverte depuis « Notes par étudiant » (statistiques de chaque évaluation, même en cours, et publication des résultats) : code et verdicts, note des réponses en attente, révision tracée avant publication |
| Administrateur : gestion des comptes (liste, création, modification, désactivation, mot de passe provisoire, promotions créées, renommées, supprimées si vides, import CSV d'étudiants) | API (`/admin/utilisateurs`, `/admin/promotions`, `/admin/etudiants/import`) |
| Enseignant : notes par étudiant dans la publication des résultats (`GET …/resultats`) | API |
| Enseignant : publication des résultats, immédiate ou programmée à une date | API (`POST …/resultats/publier`, `PUT` et `DELETE …/resultats/programmation`) |
| Enseignant : comparaison de 2 à 6 évaluations (barres de moyenne, « — » sans note) | API (`GET /enseignant/comparaison?ids=…`) |
| Enseignant : statistiques d'une évaluation, export CSV des résultats, du détail par question et rapport PDF | API (`GET /enseignant/evaluations/{id}/statistiques`, `GET …/export/csv`, `GET …/export/detail-csv`, `GET …/export/pdf`) |
| Enseignant : dupliquer une évaluation en nouveau brouillon (bouton de « Mes évaluations ») | API existante : `GET` du détail puis `POST` de création, sans nouvelle route (DS-03) |
| Enseignant : tiers-temps d'une évaluation (`/enseignant/evaluations/:id/tiers-temps`) | API (`GET` / `PUT` / `DELETE …/amenagements`) |
| Enseignant : supervision d'une évaluation en cours | API (`GET /enseignant/supervision/{id}`, relue toutes les 15 s) |
| Enseignant : tableau de bord | synthèse des API existantes (évaluations, corrections IA), sans route dédiée |
| Administrateur : tableau de bord, supervision globale (relue toutes les 30 s), statistiques globales | API (`GET /admin/tableau-de-bord`, `/admin/supervision`, `/admin/statistiques`) |
| Administrateur : paramètres système | API (`GET /admin/configuration`) : configuration réellement appliquée, avec la source de chaque valeur, jamais un secret ; V2 : les réglages modifiables (délai de réclamation, seuil de collage…) se changent entre leurs bornes avec un motif obligatoire (`PUT /admin/configuration/parametres/{cle}`), historique des changements (`GET /admin/configuration/historique`) |
| Mot de passe oublié (`/forgot-password`, `/reset-password#jeton`, ancien `/reset-password/:token`) | API (`POST /auth/mot-de-passe-oublie`, `POST /auth/reinitialiser-mot-de-passe`) : lien à usage unique envoyé par e-mail ; même réponse que l'adresse existe ou non ; le nouveau mot de passe a 10 caractères au moins, une lettre et un chiffre |
| Étudiant : réclamation sur une question de sa copie (`ReclamationQuestion`, dans le détail des résultats) | API (`POST /etudiant/reclamations`, `GET /etudiant/reclamations?soumissionId=`) : après publication, dans le délai fixé par l'administrateur, une seule par question (DS-20) |
| Enseignant : réclamations reçues (`/enseignant/reclamations`) | API (`GET /enseignant/reclamations`, `PUT …/{id}/accepter` avec la nouvelle note, `PUT …/{id}/rejeter` avec une réponse obligatoire) ; la notification RECLAMATION_DEPOSEE y mène |
| Enseignant : intégrité des copies (`/enseignant/evaluations/:id/integrite`) | API (`GET …/integrite`, `GET …/similarites`, `GET /enseignant/soumissions/{id}/integrite`) : indice par copie, motifs datés et pesés, réponses identiques entre copies ; des indices à vérifier, jamais des preuves |
| Enseignant : mesure de l'IA (dans « Validation IA ») | API (`GET /enseignant/corrections-ia/mesure`) : propositions acceptées telles quelles, notes changées, écart moyen et biais, questions où l'IA s'écarte le plus |

Les dates et durées d'une évaluation sont vérifiées par le serveur à la publication : la plage d'ouverture doit être au
moins aussi longue que la durée de l'épreuve, tiers-temps compris. L'assistant le signale dès l'étape 1 quand on choisit
« Publier immédiatement ».

Un exercice de code est un **programme complet** : l'entrée de chaque cas de test (facultative) arrive sur l'entrée standard,
la sortie standard est comparée à la sortie attendue (obligatoire, non vide). Le formulaire de l'enseignant le rappelle.

## Passation d'une épreuve

Les règles suivent les diagrammes de séquence de [`docs/diagrammes-sequence`](../docs/diagrammes-sequence)
(DS-01 soumission, DS-02 sauvegarde automatique, DS-10 démarrage et reprise, DS-21 session unique et plein écran).

| Fichier | Rôle |
|---|---|
| `src/hooks/usePassation.ts` | démarre ou reprend la copie, chrono sur le temps restant du serveur, soumission |
| `src/hooks/useAutoSave.ts` | sauvegarde toutes les 30 s, tampon `localStorage` hors ligne, nouvel essai à la reconnexion |
| `src/hooks/useExamTimer.ts` | compte à rebours sans dérive |
| `src/hooks/useSurveillance.ts` | V2 : plein écran exigé, collage venu de l'extérieur de l'épreuve, second écran (des indices, jamais des sanctions) |
| `src/lib/passation.ts` | appels API, session de passation (`X-Session-Passation`) et lecture des erreurs (codes 409) |

Principes :

- **Le serveur fait foi** : questions, réponses enregistrées et temps restant viennent de lui ; le chrono du navigateur
  n'est qu'un affichage, le serveur refuse toute action hors délai.
- **Version des réponses** : chaque sauvegarde envoie la version sur laquelle elle a été saisie. Si la copie a été
  enregistrée entre-temps depuis un autre onglet ou appareil (409 `VERSION_OBSOLETE`), les réponses locales sont mises
  de côté, la copie est rechargée et un bandeau prévient l'étudiant.
- **Hors ligne** : les réponses non confirmées restent dans le `localStorage` avec leur version. Au rechargement, elles
  ne sont restaurées que si le serveur n'a rien reçu de plus récent ; sinon elles sont gardées de côté, jamais
  détruites avant la remise de la copie.
- **Soumission** : une dernière sauvegarde part juste avant. Si elle échoue, la soumission manuelle est suspendue ; à la
  fin du chrono, la copie est soumise quand même avec les réponses déjà enregistrées.
- **Codes 409** : `TEMPS_EXPIRE` et `SOUMISSION_VERROUILLEE` mènent à l'écran d'expiration ; `VERSION_OBSOLETE`
  recharge la copie ; `SESSION_REMPLACEE` rend l'onglet inerte (« copie ouverte ailleurs »), réponses gardées dans le
  tampon.
- **Une seule session par copie (V2)** : le démarrage renvoie un identifiant de session, envoyé ensuite dans l'en-tête
  `X-Session-Passation`. Rouvrir la copie ailleurs coupe l'ancien onglet et prévient l'enseignant ; c'est le serveur
  qui le contrôle, pas le navigateur.
- **Plein écran (V2, si l'enseignant l'exige)** : l'épreuve est masquée hors du plein écran, chaque sortie est comptée
  par le serveur. Sur un appareil qui ne le permet pas, l'étudiant compose quand même et l'enseignant en est informé :
  personne n'est bloqué pendant que le temps passe.
- **Collage et second écran (V2)** : un texte collé qui ne vient pas de l'épreuve est signalé au-delà du seuil fixé par
  l'administrateur, par sa longueur seulement (jamais le texte) ; un second écran est signalé une fois.
