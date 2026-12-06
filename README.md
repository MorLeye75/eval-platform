# Plateforme d'évaluation EPT

[![Licence : MIT](https://img.shields.io/badge/Licence-MIT-blue.svg)](LICENSE)
[![Java 21](https://img.shields.io/badge/Java-21-orange.svg)](https://openjdk.org/projects/jdk/21/)
[![Spring Boot 3.5](https://img.shields.io/badge/Spring%20Boot-3.5-brightgreen.svg)](https://spring.io/projects/spring-boot)
[![React 19](https://img.shields.io/badge/React-19-61dafb.svg)](https://react.dev/)
[![PostgreSQL 16](https://img.shields.io/badge/PostgreSQL-16-336791.svg)](https://www.postgresql.org/)
[![Judge0](https://img.shields.io/badge/Bac%20%C3%A0%20sable-Judge0-red.svg)](https://judge0.com/)

**Plateforme intelligente d'évaluation et de correction automatique**, réalisée par **Mor LEYE** et
**Mouhamed Aminou NIANG** dans le cadre du projet transversal de la classe DIC1-GIT (Département Informatique et
Télécommunications, **École Polytechnique de Thiès**), sous l'encadrement du Dr Michel SECK, du Pr Mamadou Diallo
DIOUF, du Pr Abdoul Aziz CISS et du Pr Ibrahima GUEYE.

Elle couvre tout le cycle d'une évaluation : création par l'enseignant, passation par l'étudiant, correction,
publication des résultats, réclamations et suivi des performances. Les QCM sont corrigés aussitôt, le code des
étudiants est exécuté contre des cas de test dans un bac à sable (Judge0), et les réponses ouvertes reçoivent une note
proposée par un modèle de langage, que l'enseignant valide toujours.

Quatre principes guident tout le projet :

- **le serveur fait foi** : temps, notes, droits et session sont décidés par le serveur ; le navigateur affiche ;
- **l'IA propose, l'enseignant décide** : aucune note n'est écrite sans sa décision ;
- **des indices, jamais des preuves** : ce que l'anti-triche relève est présenté à l'enseignant comme un indice à vérifier ;
- **rien d'inventé à l'écran** : sans donnée, on affiche « — », jamais un 0 trompeur.

---

## Architecture

```mermaid
flowchart LR
    subgraph N["Navigateur"]
        F["Application React 19<br/>(étudiant, enseignant, administrateur)"]
    end
    subgraph S["Serveur de l'école"]
        B["API Spring Boot 3.5<br/>JWT, rôles, règles métier"]
        D[("PostgreSQL 16<br/>migrations Flyway V1 à V26")]
    end
    J["Judge0<br/>(hôte à part)"]
    IA["Modèle de langage<br/>Groq, ou hébergé à l'école<br/>(vLLM, Ollama)"]
    M["SMTP de l'établissement"]

    F -- "HTTPS, JSON" --> B
    B --> D
    B -- "exécution du code" --> J
    B -- "propositions de note" --> IA
    B -- "mot de passe oublié" --> M
```

Une seule instance du serveur, une seule base : les copies sont protégées par des verrous de ligne et un numéro de
version, et les corrections (Judge0, IA) tournent en tâche de fond, hors du temps de réponse. La remise d'une copie ne
dépend jamais d'un service externe : si Judge0 ou le modèle d'IA est indisponible, la correction est retentée plus tard.

---

## Fonctionnalités

### Étudiant

- Liste de ses évaluations, démarrage et reprise d'une copie, chrono calé sur le temps restant du serveur.
- Un seul écran pour les QCM (un ou plusieurs choix), les questions ouvertes et le code (éditeur Monaco : C, C++, Java,
  Python, JavaScript) ; quiz chronométré à une question à la fois, imposé par le serveur.
- Sauvegarde automatique toutes les 30 s avec copie locale dans le navigateur : une coupure réseau ne fait rien perdre.
- Résultats une fois publiés : note, détail par question, verdicts du code, motif des notes revues ; tableau de bord
  des performances (moyenne de la promotion et écart, jamais de rang).
- **Réclamation (V2.1)** sur une question précise, dans le délai fixé par l'administrateur.
- Notifications, profil, changement de mot de passe, **mot de passe oublié (V2)** par lien à usage unique.

### Enseignant

- Assistant de création en trois étapes (informations, questions, aperçu), brouillons, duplication, publication et
  dépublication ; **barème négatif (V2)** facultatif par question de QCM, la note d'une copie ne descendant jamais sous 0.
- **Sujet propre à chaque copie (V2)** : questions et choix mélangés, tirage et paramètres des questions.
- Aménagement de temps (tiers-temps) par étudiant, verrouillé dès que l'étudiant a commencé.
- Supervision en direct d'une épreuve (lecture seule, relue toutes les 15 s).
- Correction : propositions de l'IA à valider, ajuster ou rejeter ; notes à la main quand il n'y a pas de proposition ;
  copie complète d'un étudiant et révision tracée d'une note (motif obligatoire, historique).
- **Mesure de l'IA (V2.1)** : propositions acceptées telles quelles, notes changées, écart moyen et biais, questions où
  le modèle s'écarte le plus.
- **Intégrité des copies (V2.1)** : indice par copie, motifs datés et pesés, réponses identiques entre copies.
- **Réclamations reçues (V2.1)** : accepter avec une nouvelle note, ou rejeter avec une réponse.
- Statistiques, notes par étudiant, exports CSV (résultats, détail par question) et rapport PDF, comparaison de 2 à 6
  évaluations (notes ramenées sur 20), publication des résultats immédiate ou programmée.

### Administrateur

- Comptes jamais supprimés, seulement désactivés : création, modification, import CSV d'étudiants (tout ou rien, avec
  rapport d'erreurs par ligne), promotions.
- Mots de passe provisoires générés par le serveur, affichés une seule fois, à changer à la première connexion.
- Tableau de bord, supervision globale, statistiques globales.
- Configuration réellement appliquée, sans aucun secret ; **réglages modifiables (V2)** entre leurs bornes, avec motif
  obligatoire et historique (délai de réclamation, seuil de collage signalé…).

### Intégrité des épreuves

- Le sujet envoyé à l'étudiant ne contient jamais les bonnes réponses ni les cas de test cachés.
- **Une seule session par copie (V2)** : rouvrir la copie dans un autre onglet ou sur un autre appareil coupe le premier
  et prévient l'enseignant. C'est le serveur qui le contrôle.
- **Plein écran (V2)** si l'enseignant l'exige ; sorties d'onglet et de plein écran comptées par le serveur ; collage
  venu de l'extérieur de l'épreuve et second écran signalés (la longueur du texte collé, jamais son contenu).
- Clôture automatique des copies abandonnées à la fin du temps.

---

## Technologies

| Couche | Technologies |
| :-- | :-- |
| Serveur | Java 21, Spring Boot 3.5, Spring Security (JWT), Spring Data JPA / Hibernate, Flyway, OpenAPI (Swagger UI) |
| Interface | React 19, TypeScript, Vite, Tailwind CSS 4, TanStack Query, éditeur Monaco |
| Base de données | PostgreSQL 16 (H2 en mémoire pour le développement rapide) |
| Exécution du code | Judge0, sur un hôte à part |
| Correction assistée | API au format OpenAI : Groq (gpt-oss-120b) ; vLLM ou Ollama pour un modèle hébergé à l'école |
| Tests | JUnit 5, Testcontainers (PostgreSQL), Vitest, Testing Library, Playwright avec axe-core, Postman |

---

## Démarrage rapide

Prérequis : Java 21, Maven, Node.js 22. PostgreSQL et Docker sont facultatifs.

```bash
git clone https://github.com/MorLeye75/eval-platform.git && cd eval-platform

# Serveur, sans base à installer (H2 en mémoire, données de démonstration créées au démarrage)
cd eval-platform-backend
mvn spring-boot:run -Dspring-boot.run.profiles=h2-dev

# Interface, dans un second terminal
cd eval-platform-frontend
npm install
npm run dev
```

- Interface : `http://localhost:5173`
- API : `http://localhost:8080/api`, documentation interactive sur `http://localhost:8080/api/swagger-ui/index.html`

Avec PostgreSQL : créer une base vide `eval_platform_db`, puis lancer `mvn spring-boot:run` (profil `dev`) ; Flyway
crée le schéma au premier démarrage. Les variables de configuration (base, JWT, Judge0, modèle d'IA, e-mails) sont
décrites dans [`eval-platform-backend/README.md`](eval-platform-backend/README.md).

Comptes de démonstration (développement seulement) :

| Rôle | E-mail | Mot de passe |
| :-- | :-- | :-- |
| Administrateur | `admin@ept.sn` | `admin123` |
| Enseignant | `prof@ept.sn` | `prof123` |
| Étudiant | `etudiant@ept.sn` | `etudiant123` |

Par défaut, la correction des réponses ouvertes utilise un correcteur **simulé**, sans réseau. Brancher un vrai modèle
(Groq ou modèle hébergé) envoie le texte des réponses au fournisseur choisi : voir [`docs/demo/README.md`](docs/demo/README.md)
et [`deploy/ia/README.md`](deploy/ia/README.md).

---

## Tests

| Niveau | Outils | Volume | Ce qui est vérifié |
| :-- | :-- | :-- | :-- |
| Serveur | JUnit 5, Spring Boot Test, Testcontainers | 504 tests, 94 % des lignes couvertes | règles métier, sécurité, concurrence, migrations sur une vraie base PostgreSQL |
| Interface | Vitest, Testing Library | 441 tests, 83 % des lignes couvertes | écrans, formulaires, sauvegarde hors ligne, cas d'erreur |
| Bout en bout | Playwright, axe-core | 26 scénarios | parcours complets contre le vrai serveur, accessibilité WCAG 2.1 AA, affichage sur téléphone |
| Contrat de l'API | Collection Postman | 105 requêtes, 150 assertions | les trois rôles, DS-01 à DS-21 |
| Charge | [`docs/tests-charge`](docs/tests-charge/README.md) | 120 étudiants en même temps | aucune erreur, médiane de 63 ms, 99,9 % des requêtes sous 500 ms |

```bash
cd eval-platform-backend && mvn test             # serveur (sans Docker, les tests PostgreSQL sont ignorés)
cd eval-platform-frontend && npm test            # interface
cd eval-platform-frontend && npm run test:e2e    # bout en bout (jar du serveur construit au préalable)
```

L'intégration continue (GitHub Actions) rejoue à chaque modification les tests du serveur, l'analyse statique, les
tests et la construction de l'interface, la collection Postman contre un serveur démarré, et les parcours de bout en
bout. Chiffres des tests et de la couverture mesurés le 5 décembre 2026 ; la collection Postman a été complétée le
6 décembre.

---

## Documentation

| Document | Contenu |
| :-- | :-- |
| [`eval-platform-backend/README.md`](eval-platform-backend/README.md) | routes de l'API, services, configuration, migrations |
| [`eval-platform-frontend/README.md`](eval-platform-frontend/README.md) | écrans, API utilisées, règles de la passation |
| [`docs/diagrammes-sequence/`](docs/diagrammes-sequence/README.md) | un diagramme de séquence PlantUML par fonctionnalité (DS-01 à DS-21), alignés sur le code |
| [`docs/strategie-deploiement.md`](docs/strategie-deploiement.md) | architecture cible, choix, étapes, sécurité, sauvegardes, risques |
| [`deploy/`](deploy/) | installation de Judge0, du modèle d'IA hébergé et des sauvegardes PostgreSQL |
| [`docs/tests-charge/`](docs/tests-charge/README.md) | test de charge de la passation et résultats |
| [`docs/demo/`](docs/demo/README.md) | jeu de démonstration, parcours à l'écran, plan de présentation |
| [`docs/Plateforme_Evaluation_Postman_Collection.json`](docs/Plateforme_Evaluation_Postman_Collection.json) | collection Postman de l'API |
| [`docs/cahier_des_charges.docx`](docs/cahier_des_charges.docx) | cahier des charges du projet |

---

## Licence

Projet publié sous licence MIT : voir [LICENSE](LICENSE).

Réalisé par **Mor LEYE** et **Mouhamed Aminou NIANG**, École Polytechnique de Thiès, 2026.
