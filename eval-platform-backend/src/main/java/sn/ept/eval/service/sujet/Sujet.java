package sn.ept.eval.service.sujet;

import org.hibernate.Hibernate;
import sn.ept.eval.model.ChoixReponse;
import sn.ept.eval.model.Evaluation;
import sn.ept.eval.model.Question;
import sn.ept.eval.model.QuestionOuverte;
import sn.ept.eval.model.QuestionQCM;
import sn.ept.eval.model.Soumission;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * V2 — Sujet propre à chaque copie, calculé à la demande à partir de la graine de la copie : les questions tirées et
 * leur ordre, l'ordre des choix, les valeurs des paramètres. Rien d'autre n'est stocké : le même calcul donne toujours
 * le même sujet (java.util.Random est déterministe pour une graine donnée, ici brassée), à la passation comme à la correction et à
 * la consultation des résultats. Une copie sans graine (créée avant la V2) a le sujet commun, sans tirage ni mélange.
 *
 * <p>Ne change rien à la correction : les réponses portent sur les identifiants des questions et des choix, les
 * paramètres ne changent que des textes (le bon choix reste le bon choix).
 */
public final class Sujet {

    private static final Pattern GABARIT = Pattern.compile("\\{\\{(.*?)}}");
    /** Tirages de valeurs essayés pour éviter deux choix identiques (a=b=2 : « a+b » et « a*b » valent 4). */
    static final int ESSAIS_VALEURS = 50;

    private Sujet() {}

    // ------------------------------------------------------------------ questions et choix

    /** Questions de la copie, dans l'ordre où l'étudiant les voit : tirage puis mélange éventuels. */
    public static List<Question> questionsDeLaCopie(Soumission copie, Collection<Question> questionsEvaluation) {
        List<Question> base = new ArrayList<>(questionsEvaluation);
        base.sort(Comparator.comparing(Question::getOrdre, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Question::getId, Comparator.nullsLast(Comparator.naturalOrder())));
        Long graine = copie.getGraineSujet();
        Evaluation evaluation = copie.getEvaluation();
        if (graine == null || evaluation == null) return base;

        Integer k = evaluation.getNombreQuestionsTirees();
        if (k != null && k > 0 && k < base.size()) {
            List<Question> melange = new ArrayList<>(base);
            Collections.shuffle(melange, hasard(graine, 1));
            Set<Question> tirees = Collections.newSetFromMap(new IdentityHashMap<>());
            tirees.addAll(melange.subList(0, k));
            base = base.stream().filter(tirees::contains).toList();
            base = new ArrayList<>(base);
        }
        if (Boolean.TRUE.equals(evaluation.getMelangerQuestions())) {
            Collections.shuffle(base, hasard(graine, 2));
        }
        return base;
    }

    /** Choix d'un QCM dans l'ordre de la copie (mélangés si l'évaluation le demande). */
    public static List<ChoixReponse> choix(Soumission copie, QuestionQCM question) {
        List<ChoixReponse> choix = new ArrayList<>(question.getChoix());
        Long graine = copie.getGraineSujet();
        Evaluation evaluation = copie.getEvaluation();
        if (graine != null && evaluation != null && Boolean.TRUE.equals(evaluation.getMelangerChoix())) {
            Collections.shuffle(choix, hasard(graine, 3, identifiant(question)));
        }
        return choix;
    }

    // ------------------------------------------------------------------ paramètres

    /** Valeurs des paramètres de la question pour cette copie (vide si la question n'en a pas). */
    public static Map<String, Long> valeurs(Soumission copie, Question question) {
        ParametresQuestion parametres = ParametresQuestion.lire(question.getParametres());
        if (parametres.estVide()) return Map.of();
        long graine = copie.getGraineSujet() != null ? copie.getGraineSujet() : 0L;
        Object reelle = Hibernate.unproxy(question);
        Map<String, Long> valeurs = Map.of();
        for (int essai = 0; essai < ESSAIS_VALEURS; essai++) {
            valeurs = tirer(parametres, hasard(graine, 4, identifiant(question), essai));
            // Revue : tirage refait s'il rend un texte incalculable (division par zéro) : sinon l'étudiant lirait le
            // gabarit brut ; pour un QCM, aussi si deux choix se confondent
            if (!calculable(reelle, valeurs)) continue;
            if (!(reelle instanceof QuestionQCM qcm) || choixDistincts(qcm, valeurs)) return valeurs;
        }
        return valeurs;
    }

    /** Énoncé, grille de correction et choix se calculent tous avec ces valeurs. */
    private static boolean calculable(Object question, Map<String, Long> valeurs) {
        List<String> textes = new ArrayList<>();
        textes.add(((Question) question).getEnonce());
        if (question instanceof QuestionOuverte ouverte) textes.add(ouverte.getGrilleCorrection());
        if (question instanceof QuestionQCM qcm) qcm.getChoix().forEach(c -> textes.add(c.getTexte()));
        try {
            for (String t : textes) rendre(t, valeurs);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static Map<String, Long> tirer(ParametresQuestion parametres, Random hasard) {
        Map<String, Long> valeurs = new LinkedHashMap<>();
        for (ParametresQuestion.Plage p : parametres.plages()) {
            valeurs.put(p.nom(), p.min() + (long) Math.floor(hasard.nextDouble() * (p.max() - p.min() + 1)));
        }
        return valeurs;
    }

    private static boolean choixDistincts(QuestionQCM qcm, Map<String, Long> valeurs) {
        Set<String> vus = new HashSet<>();
        for (ChoixReponse c : qcm.getChoix()) {
            String texte;
            try {
                texte = rendre(c.getTexte(), valeurs).trim();
            } catch (IllegalArgumentException e) {
                return false;
            }
            if (!vus.add(texte)) return false;
        }
        return true;
    }

    /** Énoncé de la question tel que l'étudiant de cette copie le lit. */
    public static String enonce(Soumission copie, Question question) {
        return rendreSur(question.getEnonce(), valeurs(copie, question));
    }

    /** V2.1 : grille de correction avec les valeurs de cette copie (null si la question n'est pas ouverte ou n'en a pas). */
    public static String grille(Soumission copie, Question question) {
        if (!(Hibernate.unproxy(question) instanceof QuestionOuverte ouverte) || ouverte.getGrilleCorrection() == null) return null;
        return rendreSur(ouverte.getGrilleCorrection(), valeurs(copie, question));
    }

    /** Texte d'un choix tel que l'étudiant de cette copie le lit. */
    public static String texteChoix(Soumission copie, Question question, ChoixReponse choix) {
        return rendreSur(choix.getTexte(), valeurs(copie, question));
    }

    /** Remplace chaque {{expression}} par sa valeur (entier, ou décimal à deux chiffres avec une virgule). */
    public static String rendre(String texte, Map<String, Long> valeurs) {
        if (texte == null || !texte.contains("{{")) return texte;
        Matcher m = GABARIT.matcher(texte);
        StringBuilder sortie = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(sortie, Matcher.quoteReplacement(formater(Expression.evaluer(m.group(1).trim(), valeurs))));
        }
        m.appendTail(sortie);
        return sortie.toString();
    }

    /** Comme {@link #rendre}, sans jamais échouer à l'affichage : un gabarit invalide reste tel quel (déjà refusé à l'enregistrement). */
    private static String rendreSur(String texte, Map<String, Long> valeurs) {
        try {
            return rendre(texte, valeurs);
        } catch (IllegalArgumentException e) {
            return texte;
        }
    }

    static String formater(double valeur) {
        if (valeur == Math.rint(valeur) && Math.abs(valeur) < 1e15) return String.valueOf((long) valeur);
        BigDecimal arrondi = BigDecimal.valueOf(valeur).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
        return arrondi.toPlainString().replace('.', ',');
    }

    // ------------------------------------------------------------------ validation (enregistrement de l'évaluation)

    /**
     * Refuse une question dont les gabarits ne peuvent pas être calculés : paramètres mal écrits, variable non
     * déclarée, division par zéro possible, ou QCM dont les choix se confondent pour toutes les valeurs essayées. Les
     * valeurs extrêmes et quelques tirages au hasard sont vérifiés.
     */
    public static void valider(Question question) {
        ParametresQuestion parametres = ParametresQuestion.lire(question.getParametres());
        Object reelle = Hibernate.unproxy(question);
        List<String> textes = new ArrayList<>();
        textes.add(question.getEnonce());
        if (reelle instanceof QuestionQCM qcm) qcm.getChoix().forEach(c -> textes.add(c.getTexte()));
        if (reelle instanceof QuestionOuverte ouverte && ouverte.getGrilleCorrection() != null) textes.add(ouverte.getGrilleCorrection());
        boolean gabarits = textes.stream().anyMatch(t -> t != null && t.contains("{{"));
        if (parametres.estVide()) {
            if (gabarits) {
                throw new IllegalArgumentException("Question " + question.getOrdre() + " : des {{…}} sont utilisés sans paramètres déclarés.");
            }
            return;
        }
        List<Map<String, Long>> essais = new ArrayList<>();
        essais.add(extremes(parametres, true));
        essais.add(extremes(parametres, false));
        Random hasard = new Random(question.getEnonce() == null ? 0 : question.getEnonce().hashCode());
        for (int i = 0; i < 30; i++) essais.add(tirer(parametres, hasard));
        for (Map<String, Long> valeurs : essais) {
            for (String t : textes) {
                try {
                    rendre(t, valeurs);
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException("Question " + question.getOrdre() + " : " + e.getMessage() + " (avec " + valeurs + ")");
                }
            }
        }
        if (reelle instanceof QuestionQCM qcm && essais.stream().noneMatch(v -> choixDistincts(qcm, v))) {
            throw new IllegalArgumentException("Question " + question.getOrdre() + " : les choix se confondent pour toutes les valeurs essayées.");
        }
    }

    private static Map<String, Long> extremes(ParametresQuestion parametres, boolean minimum) {
        Map<String, Long> valeurs = new LinkedHashMap<>();
        parametres.plages().forEach(p -> valeurs.put(p.nom(), minimum ? p.min() : p.max()));
        return valeurs;
    }

    /**
     * Générateur pour un usage donné (tirage, mélange, choix, paramètres) : la graine est brassée (fonction de mélange
     * 64 bits de MurmurHash3) avant java.util.Random, dont les premiers nombres sont corrélés pour des graines
     * voisines. Chaque usage a ainsi son propre hasard, indépendant des autres.
     */
    private static Random hasard(long graine, long... usage) {
        long h = brasser(graine);
        for (long u : usage) h = brasser(h ^ (u + 0x9E3779B97F4A7C15L));
        return new Random(h);
    }

    private static long brasser(long x) {
        x ^= x >>> 33;
        x *= 0xff51afd7ed558ccdL;
        x ^= x >>> 33;
        x *= 0xc4ceb9fe1a85ec53L;
        x ^= x >>> 33;
        return x;
    }

    private static long identifiant(Question question) {
        return question.getId() != null ? question.getId() : (question.getOrdre() != null ? question.getOrdre() : 0);
    }
}
