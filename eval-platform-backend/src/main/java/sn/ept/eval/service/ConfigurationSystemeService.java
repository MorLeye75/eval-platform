package sn.ept.eval.service;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import sn.ept.eval.dto.admin.ConfigurationSystemeResponse;
import sn.ept.eval.dto.admin.ConfigurationSystemeResponse.Parametre;
import sn.ept.eval.dto.admin.ConfigurationSystemeResponse.Section;
import sn.ept.eval.model.enums.ParametreModifiable;

import java.util.List;

/**
 * Configuration en vigueur (DS-18, section D) : on affiche ce que le serveur applique réellement, lu aux mêmes
 * endroits que les services qui l'appliquent, avec les mêmes valeurs par défaut. Chaque ligne dit d'où vient la valeur.
 * Aucun secret n'est exposé : seules des clés choisies une à une sont lues, aucune n'est une clé, un jeton ou une URL.
 */
@Service
public class ConfigurationSystemeService {

    static final String CODE = "CODE";
    static final String DEPLOIEMENT = "DEPLOIEMENT";
    static final String ADMIN = "ADMIN";

    private final Environment environnement;
    private final ParametresSystemeService parametres;

    public ConfigurationSystemeService(Environment environnement, ParametresSystemeService parametres) {
        this.environnement = environnement;
        this.parametres = parametres;
    }

    public ConfigurationSystemeResponse configuration() {
        return new ConfigurationSystemeResponse(List.of(
                new Section("Passation", List.of(
                        modifiable(ParametreModifiable.MARGE_TOLERANCE_MINUTES),
                        new Parametre("Tâches de fond (clôture des copies, statuts, publications programmées)",
                                environnement.getProperty("passation.taches-planifiees.actif", "true").equals("true")
                                        ? "actives, toutes les " + (Long.parseLong(environnement.getProperty("passation.taches-planifiees.intervalle-ms", "60000")) / 1000) + " s"
                                        : "désactivées", DEPLOIEMENT))),
                new Section("Anti-triche", List.of(
                        modifiable(ParametreModifiable.COLLAGE_SIGNALE_CARACTERES),
                        new Parametre("Décision", "toujours l'enseignant : une alerte est un indice, jamais une sanction automatique", CODE))),
                new Section("Notation", List.of(
                        new Parametre("Notes des statistiques", "ramenées sur 20 (note / barème × 20)", CODE),
                        modifiable(ParametreModifiable.SEUIL_REUSSITE_SUR_20),
                        modifiable(ParametreModifiable.COPIES_MIN_MOYENNE_PROMO),
                        modifiable(ParametreModifiable.RECLAMATION_DELAI_JOURS),
                        new Parametre("Évaluations comparables à la fois",
                                ComparaisonEvaluationsService.MIN + " à " + ComparaisonEvaluationsService.MAX, CODE))),
                new Section("Sécurité des comptes", List.of(
                        new Parametre("Durée de validité d'une session", dureeSession(), DEPLOIEMENT),
                        modifiable(ParametreModifiable.CONNEXION_MAX_ECHECS),
                        modifiable(ParametreModifiable.CONNEXION_FENETRE_MINUTES),
                        modifiable(ParametreModifiable.CONNEXION_DUREE_BLOCAGE_MINUTES),
                        new Parametre("Mot de passe attribué par un administrateur", "provisoire : à changer à la première connexion", CODE))),
                new Section("Correction", List.of(
                        new Parametre("Correction des questions ouvertes", libelleFournisseurIA(), DEPLOIEMENT),
                        new Parametre("Décision finale", "toujours l'enseignant : l'IA propose, elle ne note jamais seule", CODE),
                        new Parametre("Exécutions de code simultanées (Judge0)", environnement.getProperty("correction.judge0.concurrence", "2"), DEPLOIEMENT))),
                new Section("Administration", List.of(
                        new Parametre("Import CSV d'étudiants", ImportEtudiantsService.LIGNES_MAX + " lignes au plus, tout ou rien", CODE),
                        new Parametre("Création des comptes", "par un administrateur uniquement (pas d'inscription libre)", CODE)))));
    }

    /** Ligne d'un paramètre modifiable par l'administrateur (V2), dans l'état où il est appliqué. */
    public Parametre modifiable(ParametreModifiable p) {
        int valeur = parametres.valeur(p);
        String source = parametres.estChoisie(p) ? ADMIN : parametres.sourceDefaut(p);
        return new Parametre(p.libelle(), p.formater(valeur), source, true, p.name(), valeur, p.min(), p.max(), p.unite());
    }

    private String dureeSession() {
        long minutes = Long.parseLong(environnement.getProperty("jwt.expiration-ms", "86400000")) / 60_000;
        return minutes % 60 == 0 ? (minutes / 60) + " h" : minutes + " min";
    }

    private String libelleFournisseurIA() {
        String fournisseur = environnement.getProperty("correction.ia.fournisseur", "simule");
        if ("simule".equals(fournisseur)) return "correcteur simulé (démonstration, pas un vrai modèle)";
        String modele = environnement.getProperty("correction.ia.llm.modele", fournisseur);
        String url = environnement.getProperty("correction.ia.llm.url", "");
        boolean declare = Boolean.parseBoolean(environnement.getProperty("correction.ia.llm.reseau-interne", "false"));
        if (!url.isBlank() && sn.ept.eval.service.ia.CorrecteurIALlm.estReseauInterne(url, declare)) {
            // V2 : modèle de l'école ; l'adresse n'est pas affichée (pas d'information d'infrastructure dans l'interface)
            return "modèle hébergé à l'école « " + modele + " » : les réponses ne quittent pas le réseau de l'école";
        }
        // Modèle externe : on le dit clairement, le texte des réponses quitte la plateforme
        return "modèle externe « " + environnement.getProperty("correction.ia.llm.modele", fournisseur) + " » : le texte des réponses est envoyé au fournisseur";
    }
}
