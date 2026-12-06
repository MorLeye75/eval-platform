package sn.ept.eval.service.sujet;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import sn.ept.eval.model.*;
import sn.ept.eval.model.enums.TypeQuestion;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** V2 — Sujet propre à chaque copie : expressions, paramètres, tirage et mélange, toujours reproductibles. */
class SujetTest {

    // ------------------------------------------------------------------ expressions

    @Test
    @DisplayName("Expressions : + - * / %, parenthèses, moins unaire, priorités ; résultat entier ou décimal à la française")
    void expressions() {
        Map<String, Long> v = Map.of("a", 7L, "b", 2L);
        assertThat(Expression.evaluer("a + b * 3", v)).isEqualTo(13.0);
        assertThat(Expression.evaluer("(a + b) * 3", v)).isEqualTo(27.0);
        assertThat(Expression.evaluer("-a + 10 % 4", v)).isEqualTo(-5.0);
        assertThat(Sujet.rendre("{{a}} + {{b}} = {{ a+b }} ; moitié : {{a/b}}", v)).isEqualTo("7 + 2 = 9 ; moitié : 3,5");
        assertThat(Sujet.rendre("{{a/3}}", v)).isEqualTo("2,33");
        assertThat(Sujet.rendre("Sans paramètre", Map.of())).isEqualTo("Sans paramètre");
    }

    @Test
    @DisplayName("Expressions refusées : variable inconnue, division par zéro, syntaxe, trop longue")
    void expressionsRefusees() {
        Map<String, Long> v = Map.of("a", 0L);
        assertThatThrownBy(() -> Expression.evaluer("x + 1", v)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("x");
        assertThatThrownBy(() -> Expression.evaluer("1 / a", v)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("zéro");
        assertThatThrownBy(() -> Expression.evaluer("(1 + 2", v)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Expression.evaluer("1 +* 2", v)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Expression.evaluer("1+".repeat(200) + "1", v)).isInstanceOf(IllegalArgumentException.class);
    }

    // ------------------------------------------------------------------ paramètres

    @Test
    @DisplayName("Paramètres : « a=2..9; b=1..5 », bornes incluses ; syntaxe, doublon, bornes inversées et excès refusés")
    void parametres() {
        assertThat(ParametresQuestion.lire("a=2..9; b = -3..5").plages())
                .containsExactly(new ParametresQuestion.Plage("a", 2, 9), new ParametresQuestion.Plage("b", -3, 5));
        assertThat(ParametresQuestion.lire(null).plages()).isEmpty();
        assertThat(ParametresQuestion.lire("  ").plages()).isEmpty();
        for (String faux : List.of("a=9..2", "a=1..5; a=2..3", "a=1-5", "1a=1..2", "a=1..2;b=1..2;c=1..2;d=1..2;e=1..2;f=1..2;g=1..2",
                "a=1..99999999")) {
            assertThatThrownBy(() -> ParametresQuestion.lire(faux)).as(faux).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    @DisplayName("Validation d'une question : toute variable utilisée doit être déclarée, et les expressions calculables")
    void validation() {
        QuestionQCM q = qcm(1L, "Combien font {{a}} × {{b}} ?", "{{a*b}}", "{{a+b}}");
        q.setParametres("a=2..9; b=2..9");
        Sujet.valider(q);

        q.setParametres("a=2..9");
        assertThatThrownBy(() -> Sujet.valider(q)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("b");

        QuestionOuverte division = ouverte(2L, "Calculez {{10 / a}}");
        division.setParametres("a=0..3");
        assertThatThrownBy(() -> Sujet.valider(division)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("zéro");
    }

    // ------------------------------------------------------------------ sujet d'une copie

    @Test
    @DisplayName("Sans option : toutes les questions dans l'ordre, choix dans l'ordre, textes inchangés")
    void sansOption() {
        Evaluation e = evaluation(false, false, null);
        List<Question> questions = questions(e, 5);
        Soumission copie = copie(e, 42L);
        assertThat(ids(Sujet.questionsDeLaCopie(copie, questions))).containsExactly(1L, 2L, 3L, 4L, 5L);
        QuestionQCM q = (QuestionQCM) questions.get(0);
        assertThat(Sujet.choix(copie, q)).containsExactlyElementsOf(q.getChoix());
    }

    @Test
    @DisplayName("Tirage de 3 questions sur 5 : toujours le même pour une copie, différent selon les copies, ordre d'origine gardé")
    void tirage() {
        Evaluation e = evaluation(false, false, 3);
        List<Question> questions = questions(e, 5);
        Soumission copie = copie(e, 42L);
        List<Long> tirees = ids(Sujet.questionsDeLaCopie(copie, questions));
        assertThat(tirees).hasSize(3).isSorted();
        assertThat(ids(Sujet.questionsDeLaCopie(copie(e, 42L), questions))).isEqualTo(tirees);

        Set<List<Long>> sujets = new HashSet<>();
        IntStream.range(0, 40).forEach(g -> sujets.add(ids(Sujet.questionsDeLaCopie(copie(e, (long) g), questions))));
        assertThat(sujets.size()).as("des tirages différents d'une copie à l'autre").isGreaterThan(3);
    }

    @Test
    @DisplayName("Mélange des questions et des choix : reproductible, et varié d'une copie à l'autre")
    void melange() {
        Evaluation e = evaluation(true, true, null);
        List<Question> questions = questions(e, 6);
        assertThat(ids(Sujet.questionsDeLaCopie(copie(e, 7L), questions)))
                .isEqualTo(ids(Sujet.questionsDeLaCopie(copie(e, 7L), questions)))
                .containsExactlyInAnyOrder(1L, 2L, 3L, 4L, 5L, 6L);
        Set<List<Long>> ordres = new HashSet<>();
        Set<List<Long>> ordresChoix = new HashSet<>();
        QuestionQCM q = (QuestionQCM) questions.get(0);
        for (long g = 0; g < 30; g++) {
            ordres.add(ids(Sujet.questionsDeLaCopie(copie(e, g), questions)));
            ordresChoix.add(Sujet.choix(copie(e, g), q).stream().map(ChoixReponse::getId).toList());
        }
        assertThat(ordres.size()).isGreaterThan(5);
        assertThat(ordresChoix.size()).isGreaterThan(2);
    }

    @Test
    @DisplayName("Question à paramètres : valeurs propres à la copie, énoncé et choix calculés, jamais deux choix identiques")
    void questionAParametres() {
        Evaluation e = evaluation(false, false, null);
        QuestionQCM q = qcm(9L, "Combien font {{a}} + {{b}} ?", "{{a+b}}", "{{a*b}}");
        q.setParametres("a=1..3; b=1..3");
        q.setEvaluation(e);
        Set<String> enonces = new HashSet<>();
        for (long g = 0; g < 40; g++) {
            Soumission copie = copie(e, g);
            Map<String, Long> v = Sujet.valeurs(copie, q);
            assertThat(v.get("a")).isBetween(1L, 3L);
            assertThat(Sujet.enonce(copie, q)).isEqualTo("Combien font " + v.get("a") + " + " + v.get("b") + " ?");
            String juste = Sujet.texteChoix(copie, q, q.getChoix().get(0));
            String faux = Sujet.texteChoix(copie, q, q.getChoix().get(1));
            assertThat(juste).isEqualTo(String.valueOf(v.get("a") + v.get("b")));
            assertThat(faux).isNotEqualTo(juste); // a=b=2 donne 4 et 4 : ce tirage est écarté
            assertThat(Sujet.valeurs(copie(e, g), q)).isEqualTo(v);
            enonces.add(Sujet.enonce(copie, q));
        }
        assertThat(enonces.size()).isGreaterThan(3);
    }

    @Test
    @DisplayName("Copie d'avant la V2 (sans graine) : sujet identique pour tous, sans tirage ni mélange")
    void copieSansGraine() {
        Evaluation e = evaluation(true, true, 2);
        List<Question> questions = questions(e, 4);
        Soumission ancienne = copie(e, null);
        assertThat(ids(Sujet.questionsDeLaCopie(ancienne, questions))).containsExactly(1L, 2L, 3L, 4L);
    }

    @Test
    @DisplayName("Revue : un tirage qui divise par zéro dans l'énoncé ou la grille est refait ; l'étudiant ne voit jamais un {{gabarit}} brut")
    void tirageSansDivisionParZero() {
        Evaluation e = evaluation(false, false, null);
        QuestionOuverte q = ouverte(7L, "Calculez {{a/(b-2)}}.");
        q.setParametres("a=1..9; b=1..3");
        q.setGrilleCorrection("Résultat : {{a/(b-2)}}");
        q.setEvaluation(e);
        for (long graine = 1; graine <= 200; graine++) {
            Soumission copie = copie(e, graine);
            assertThat(Sujet.valeurs(copie, q).get("b")).as("graine " + graine).isNotEqualTo(2L);
            assertThat(Sujet.enonce(copie, q)).as("graine " + graine).doesNotContain("{{");
            assertThat(Sujet.grille(copie, q)).as("graine " + graine).doesNotContain("{{");
        }
    }

    // ------------------------------------------------------------------ outils

    private static Evaluation evaluation(boolean melangerQuestions, boolean melangerChoix, Integer tirees) {
        Evaluation e = new Evaluation();
        e.setMelangerQuestions(melangerQuestions);
        e.setMelangerChoix(melangerChoix);
        e.setNombreQuestionsTirees(tirees);
        return e;
    }

    private static List<Question> questions(Evaluation e, int n) {
        List<Question> liste = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            QuestionQCM q = qcm((long) i, "Question " + i, "A" + i, "B" + i, "C" + i, "D" + i);
            q.setOrdre(i);
            q.setEvaluation(e);
            liste.add(q);
        }
        return liste;
    }

    private static QuestionQCM qcm(Long id, String enonce, String... choix) {
        QuestionQCM q = new QuestionQCM();
        q.setId(id);
        q.setEnonce(enonce);
        q.setPoints(1.0);
        q.setType(TypeQuestion.QCM);
        q.setOrdre(id.intValue());
        for (int i = 0; i < choix.length; i++) {
            ChoixReponse c = new ChoixReponse();
            c.setId(id * 100 + i);
            c.setTexte(choix[i]);
            c.setEstCorrect(i == 0);
            c.setQuestion(q);
            q.getChoix().add(c);
        }
        return q;
    }

    private static QuestionOuverte ouverte(Long id, String enonce) {
        QuestionOuverte q = new QuestionOuverte();
        q.setId(id);
        q.setEnonce(enonce);
        q.setPoints(2.0);
        q.setType(TypeQuestion.OUVERTE);
        q.setOrdre(id.intValue());
        return q;
    }

    private static Soumission copie(Evaluation e, Long graine) {
        Soumission s = new Soumission();
        s.setId(1000L);
        s.setEvaluation(e);
        s.setGraineSujet(graine);
        return s;
    }

    private static List<Long> ids(List<Question> questions) {
        return questions.stream().map(Question::getId).toList();
    }
}
