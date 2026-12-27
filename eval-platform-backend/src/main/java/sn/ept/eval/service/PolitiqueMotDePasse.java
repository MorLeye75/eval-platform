package sn.ept.eval.service;

import java.nio.charset.StandardCharsets;

/**
 * Règle unique des mots de passe choisis par l'utilisateur (changement et réinitialisation).
 * Les mots de passe provisoires générés par le serveur respectent déjà cette règle.
 */
public final class PolitiqueMotDePasse {

    public static final int LONGUEUR_MIN = 10;
    public static final int OCTETS_MAX_BCRYPT = 72;

    private PolitiqueMotDePasse() {}

    public static void verifier(String motDePasse) {
        if (motDePasse == null || motDePasse.length() < LONGUEUR_MIN) {
            throw new IllegalArgumentException("Le mot de passe doit contenir au moins " + LONGUEUR_MIN + " caractères.");
        }
        if (motDePasse.getBytes(StandardCharsets.UTF_8).length > OCTETS_MAX_BCRYPT) {
            throw new IllegalArgumentException("Le mot de passe est trop long (72 octets au plus ; "
                    + "un caractère accentué en compte deux).");
        }
        boolean lettre = false;
        boolean chiffre = false;
        for (int i = 0; i < motDePasse.length(); i++) {
            char c = motDePasse.charAt(i);
            if (Character.isLetter(c)) lettre = true;
            if (Character.isDigit(c)) chiffre = true;
        }
        if (!lettre || !chiffre) {
            throw new IllegalArgumentException("Le mot de passe doit contenir au moins une lettre et un chiffre.");
        }
    }
}
