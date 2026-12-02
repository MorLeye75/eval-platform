package sn.ept.eval.dto.admin;

import java.util.List;

/**
 * Configuration réellement appliquée par le serveur (DS-18, section D), en lecture seule. Jamais de secret : ni clé de
 * signature, ni jeton Judge0, ni adresse ou mot de passe de base de données.
 */
public record ConfigurationSystemeResponse(List<Section> sections) {

    public record Section(String titre, List<Parametre> parametres) {}

    /**
     * {@code source} : {@code CODE} (valeur fixée dans le code), {@code DEPLOIEMENT} (propriété ou variable
     * d'environnement) ou {@code ADMIN} (V2 : valeur choisie par un administrateur). Un paramètre {@code modifiable} a
     * une {@code cle}, sa valeur brute {@code nombre} et ses bornes {@code min} / {@code max} ; les autres ont ces
     * champs à null.
     */
    public record Parametre(String libelle, String valeur, String source, boolean modifiable, String cle, Integer nombre,
                            Integer min, Integer max, String unite) {

        /** Paramètre en lecture seule. */
        public Parametre(String libelle, String valeur, String source) {
            this(libelle, valeur, source, false, null, null, null, null, null);
        }
    }
}
