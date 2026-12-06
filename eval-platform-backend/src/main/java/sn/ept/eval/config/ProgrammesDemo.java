package sn.ept.eval.config;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

/**
 * Programmes Python des copies de démonstration, avec ce que chacun affiche vraiment pour une entrée donnée. Les
 * verdicts des cas de test sont calculés à partir de ces sorties, comme Judge0 le ferait : la note affichée est
 * toujours justifiée par le code montré (une erreur d'étudiant précise par variante).
 *
 * <p>V2 : une variante (un comportement) s'écrit de plusieurs façons. Deux étudiants qui font la même erreur n'écrivent
 * pas le même programme : sans cela, la comparaison des copies signalait à tort toute la promotion. La seule paire
 * recopiée du jeu de démonstration l'est volontairement ({@link #VOYELLES_SANS_Y}, deuxième écriture).
 */
enum ProgrammesDemo {

    // ------------------------------------------------------------------ nombre de voyelles (a, e, i, o, u, y), sans tenir compte des majuscules

    VOYELLES_JUSTE(entree -> compter(premiereLigne(entree).toLowerCase(Locale.ROOT), "aeiouy"), """
            texte = input().lower()
            print(sum(1 for c in texte if c in "aeiouy"))
            """, """
            import re
            print(len(re.findall("[aeiouy]", input(), re.IGNORECASE)))
            """, """
            def compter_voyelles(chaine):
                n = 0
                for car in chaine.lower():
                    if car in "aeiouy":
                        n += 1
                return n

            print(compter_voyelles(input()))
            """),

    /** Oublie le passage en minuscules : « PYTHON » donne 0. */
    VOYELLES_SANS_MINUSCULES(entree -> compter(premiereLigne(entree), "aeiouy"), """
            texte = input()
            print(sum(1 for c in texte if c in "aeiouy"))
            """, """
            def nb_voyelles(s):
                return len([c for c in s if c in "aeiouy"])

            print(nb_voyelles(input()))
            """, """
            phrase = input()
            compteur = 0
            i = 0
            while i < len(phrase):
                if phrase[i] in "aeiouy":
                    compteur += 1
                i += 1
            print(compteur)
            """, """
            frequences = {}
            for c in input():
                frequences[c] = frequences.get(c, 0) + 1
            print(sum(frequences.get(v, 0) for v in "aeiouy"))
            """),

    /** Oublie le y demandé par l'énoncé. La deuxième écriture est la première recopiée, noms de variables changés. */
    VOYELLES_SANS_Y(entree -> compter(premiereLigne(entree).toLowerCase(Locale.ROOT), "aeiou"), """
            texte = input().lower()
            compte = 0
            for c in texte:
                if c in "aeiou":
                    compte += 1
            print(compte)
            """, """
            phrase = input().lower()
            nb = 0
            for lettre in phrase:
                if lettre in "aeiou":
                    nb += 1
            print(nb)
            """),

    /** Oublie les majuscules et le y. */
    VOYELLES_DEBUTANT(entree -> compter(premiereLigne(entree), "aeiou"), """
            s = input()
            v = 0
            for i in range(len(s)):
                if s[i] == "a" or s[i] == "e" or s[i] == "i" or s[i] == "o" or s[i] == "u":
                    v = v + 1
            print(v)
            """),

    /** Parenthèse fermante oubliée : Python refuse le programme, aucun cas ne passe. */
    VOYELLES_ERREUR_SYNTAXE(null, """
            mot = input().lower()
            print(mot.count("a") + mot.count("e") + mot.count("i") + mot.count("o") + mot.count("u") + mot.count("y")
            """),

    // ------------------------------------------------------------------ somme de n entiers lus un par ligne

    SOMME_JUSTE(entree -> String.valueOf(entiers(entree).stream().mapToLong(Long::longValue).sum()), """
            n = int(input())
            total = 0
            for _ in range(n):
                total += int(input())
            print(total)
            """, """
            def lire_et_additionner():
                combien = int(input())
                s = 0
                i = 0
                while i < combien:
                    s = s + int(input())
                    i += 1
                return s

            print(lire_et_additionner())
            """, """
            taille = int(input())
            valeurs = []
            for k in range(taille):
                valeurs.append(int(input()))
            resultat = 0
            for v in valeurs:
                resultat += v
            print(resultat)
            """, """
            import sys
            donnees = sys.stdin.read().split()
            print(sum(map(int, donnees[1:1 + int(donnees[0])])))
            """),

    /** isdigit() est faux pour « -1 » : les nombres négatifs sont ignorés. */
    SOMME_SANS_NEGATIFS(entree -> String.valueOf(entiers(entree).stream().filter(v -> v >= 0).mapToLong(Long::longValue).sum()), """
            n = int(input())
            total = 0
            for _ in range(n):
                ligne = input()
                if ligne.isdigit():
                    total += int(ligne)
            print(total)
            """, """
            n = int(input())
            lignes = [input() for _ in range(n)]
            print(sum(int(x) for x in lignes if x.isdigit()))
            """, """
            def somme_positive(k):
                acc = 0
                while k > 0:
                    txt = input().strip()
                    if txt.isdigit():
                        acc = acc + int(txt)
                    k -= 1
                return acc

            print(somme_positive(int(input())))
            """, """
            nb = int(input())
            somme = 0
            compteur = 0
            while compteur < nb:
                entree = input()
                compteur += 1
                if not entree.isdigit():
                    continue
                somme += int(entree)
            print(somme)
            """, """
            quantite = int(input())
            liste = []
            for j in range(quantite):
                element = input()
                if element.isdigit():
                    liste.append(int(element))
            print(sum(liste))
            """),

    /** Ajoute aussi n, le nombre d'entiers, à la somme. */
    SOMME_AVEC_N(entree -> String.valueOf(Long.parseLong(lignes(entree)[0].trim())
            + entiers(entree).stream().mapToLong(Long::longValue).sum()), """
            n = int(input())
            nombres = [n]
            for i in range(n):
                nombres.append(int(input()))
            print(sum(nombres))
            """, """
            def total(n):
                if n == 0:
                    return 0
                return int(input()) + total(n - 1)

            n = int(input())
            print(n + total(n))
            """),

    /** Parenthèse fermante de print oubliée : Python refuse le programme. */
    SOMME_ERREUR_SYNTAXE(null, """
            n = int(input())
            print(sum([int(input()) for i in range(n)])
            """);

    /** Message d'erreur affiché pour une variante que Python refuse. */
    static final String ERREUR_SYNTAXE = "SyntaxError: invalid syntax";

    /** Première écriture du programme. */
    final String code;
    private final List<String> ecritures;
    private final Function<String, String> execution;

    ProgrammesDemo(Function<String, String> execution, String... ecritures) {
        this.execution = execution;
        this.ecritures = List.of(ecritures);
        this.code = ecritures[0];
    }

    /** Écriture n° {@code numero} (modulo le nombre d'écritures) : même comportement, autre programme. */
    String code(int numero) {
        return ecritures.get(Math.floorMod(numero, ecritures.size()));
    }

    /** Ce que le programme affiche pour cette entrée ; vide s'il ne s'exécute pas (erreur de syntaxe). */
    Optional<String> executer(String entree) {
        return execution == null ? Optional.empty() : Optional.of(execution.apply(entree));
    }

    boolean erreurDeSyntaxe() {
        return execution == null;
    }

    /** Variante d'après le code d'une copie, quelle que soit son écriture (vérification de la cohérence des verdicts). */
    static Optional<ProgrammesDemo> de(String code) {
        return Arrays.stream(values()).filter(p -> p.ecritures.contains(code)).findFirst();
    }

    /** Programme d'un étudiant pour l'exercice des voyelles, selon son niveau. */
    static ProgrammesDemo voyelles(double niveau) {
        if (niveau >= 0.80) return VOYELLES_JUSTE;
        if (niveau >= 0.60) return VOYELLES_SANS_MINUSCULES;
        if (niveau >= 0.45) return VOYELLES_SANS_Y;
        if (niveau >= 0.30) return VOYELLES_DEBUTANT;
        return VOYELLES_ERREUR_SYNTAXE;
    }

    /** Programme d'un étudiant pour l'exercice de la somme, selon son niveau. */
    static ProgrammesDemo somme(double niveau) {
        if (niveau >= 0.75) return SOMME_JUSTE;
        if (niveau >= 0.50) return SOMME_SANS_NEGATIFS;
        if (niveau >= 0.30) return SOMME_AVEC_N;
        return SOMME_ERREUR_SYNTAXE;
    }

    private static String premiereLigne(String entree) {
        return lignes(entree)[0];
    }

    private static String[] lignes(String entree) {
        return entree.split("\n", -1);
    }

    private static String compter(String texte, String voyelles) {
        return String.valueOf(texte.chars().filter(c -> voyelles.indexOf(c) >= 0).count());
    }

    /** Les n entiers qui suivent la première ligne. */
    private static List<Long> entiers(String entree) {
        String[] l = lignes(entree);
        int n = Integer.parseInt(l[0].trim());
        return Arrays.stream(l, 1, 1 + n).map(s -> Long.parseLong(s.trim())).toList();
    }
}
