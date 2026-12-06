package sn.ept.eval.service.sujet;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * V2 — Paramètres d'une question : « a=2..9; b=1..5 ». Chaque variable reçoit, pour chaque copie, un entier entre ses
 * bornes (incluses). Au plus {@value #VARIABLES_MAX} variables, bornes dans ±{@value #BORNE_MAX}.
 */
public record ParametresQuestion(List<Plage> plages) {

    static final int VARIABLES_MAX = 6;
    static final long BORNE_MAX = 1_000_000;
    private static final Pattern PLAGE = Pattern.compile("^\\s*([a-zA-Z][a-zA-Z0-9_]{0,15})\\s*=\\s*(-?\\d{1,7})\\s*\\.\\.\\s*(-?\\d{1,7})\\s*$");

    public record Plage(String nom, long min, long max) {}

    public static ParametresQuestion lire(String texte) {
        if (texte == null || texte.isBlank()) return new ParametresQuestion(List.of());
        List<Plage> plages = new ArrayList<>();
        Set<String> noms = new HashSet<>();
        for (String morceau : texte.split("[;,\\n]")) {
            if (morceau.isBlank()) continue;
            Matcher m = PLAGE.matcher(morceau);
            if (!m.matches()) {
                throw new IllegalArgumentException("Paramètre invalide « " + morceau.trim() + " » : écrivez par exemple « a=2..9 ».");
            }
            String nom = m.group(1);
            long min = Long.parseLong(m.group(2));
            long max = Long.parseLong(m.group(3));
            if (min > max) throw new IllegalArgumentException("Paramètre « " + nom + " » : le minimum dépasse le maximum.");
            if (Math.abs(min) > BORNE_MAX || Math.abs(max) > BORNE_MAX) {
                throw new IllegalArgumentException("Paramètre « " + nom + " » : bornes entre -" + BORNE_MAX + " et " + BORNE_MAX + ".");
            }
            if (!noms.add(nom)) throw new IllegalArgumentException("Paramètre « " + nom + " » déclaré deux fois.");
            plages.add(new Plage(nom, min, max));
        }
        if (plages.size() > VARIABLES_MAX) {
            throw new IllegalArgumentException("Au plus " + VARIABLES_MAX + " paramètres par question.");
        }
        return new ParametresQuestion(List.copyOf(plages));
    }

    public boolean estVide() {
        return plages.isEmpty();
    }
}
