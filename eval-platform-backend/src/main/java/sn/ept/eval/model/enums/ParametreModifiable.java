package sn.ept.eval.model.enums;

/**
 * V2 — Paramètres que l'administrateur peut changer depuis l'interface, avec leurs bornes. La valeur par défaut vient
 * du code, ou d'une propriété de déploiement quand {@link #propriete()} est renseignée ; une valeur choisie par
 * l'administrateur (table {@code parametres_systeme}) la remplace et s'applique aussitôt. Les secrets, adresses et choix
 * d'infrastructure (fournisseur d'IA, Judge0, durée des sessions) ne sont volontairement pas ici.
 */
public enum ParametreModifiable {

    MARGE_TOLERANCE_MINUTES("Passation", "Marge de tolérance après la fermeture", "min", 0, 10, null, 2),
    COLLAGE_SIGNALE_CARACTERES("Anti-triche", "Collage signalé à partir de", "caractères", 5, 2000, null, 30),
    SEUIL_REUSSITE_SUR_20("Notation", "Seuil de réussite", "/ 20", 0, 20, null, 10),
    // Revue : au moins 3 copies, sinon la moyenne de la promotion révèle la note d'un camarade (anonymat)
    COPIES_MIN_MOYENNE_PROMO("Notation", "Copies notées avant d'afficher la moyenne de la promotion", "copies", 3, 100, null, 5),
    /** V2.1 : délai pendant lequel un étudiant peut réclamer sur une question, à compter de la publication des résultats. */
    RECLAMATION_DELAI_JOURS("Notation", "Délai pour réclamer après la publication", "jours", 1, 60, null, 7),
    CONNEXION_MAX_ECHECS("Sécurité des comptes", "Échecs de connexion avant blocage", "", 3, 20, "securite.login.max-echecs", 5),
    CONNEXION_FENETRE_MINUTES("Sécurité des comptes", "Fenêtre de comptage des échecs", "min", 1, 120, "securite.login.fenetre-minutes", 15),
    CONNEXION_DUREE_BLOCAGE_MINUTES("Sécurité des comptes", "Durée du blocage", "min", 1, 1440, "securite.login.duree-blocage-minutes", 15);

    private final String section;
    private final String libelle;
    private final String unite;
    private final int min;
    private final int max;
    private final String propriete;
    private final int defautCode;

    ParametreModifiable(String section, String libelle, String unite, int min, int max, String propriete, int defautCode) {
        this.section = section;
        this.libelle = libelle;
        this.unite = unite;
        this.min = min;
        this.max = max;
        this.propriete = propriete;
        this.defautCode = defautCode;
    }

    public String section() { return section; }
    public String libelle() { return libelle; }
    public String unite() { return unite; }
    public int min() { return min; }
    public int max() { return max; }
    /** Propriété de déploiement qui fournit la valeur par défaut, ou null si elle vient du code. */
    public String propriete() { return propriete; }
    public int defautCode() { return defautCode; }

    /** « 15 min », « 10 / 20 », « 5 ». */
    public String formater(int valeur) {
        return unite.isEmpty() ? String.valueOf(valeur) : valeur + " " + unite;
    }
}
