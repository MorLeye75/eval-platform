package sn.ept.eval.service.integrite;

import java.text.Normalizer;
import java.util.*;

/**
 * V2.1 — Ressemblance entre deux réponses, par empreintes (même principe que MOSS et JPlag) :
 * <ul>
 *   <li><b>code</b> : le programme est découpé en jetons ; noms de variables, nombres et chaînes deviennent des jetons
 *   neutres, commentaires et mise en page disparaissent. Renommer les variables ou reformater ne cache donc pas une
 *   copie ;</li>
 *   <li><b>texte</b> : mots en minuscules et sans accents.</li>
 * </ul>
 * Chaque suite de {@code k} jetons (ou mots) consécutifs donne une empreinte ; la ressemblance est le coefficient de
 * Dice des deux ensembles d'empreintes (0 = rien en commun, 1 = identiques). Dans un groupe de copies, les passages
 * présents dans plus de la moitié d'entre elles (le code « attendu » que tout le monde écrit) sont ignorés.
 *
 * <p>Ce n'est qu'un indice : l'enseignant lit les deux copies et décide. Aucune donnée ne sort du serveur.
 */
public final class Similarite {

    /** Jetons consécutifs par empreinte de code ; mots consécutifs par empreinte de texte. */
    static final int K_CODE = 5;
    static final int K_TEXTE = 3;
    /** En dessous, une réponse est trop courte pour qu'une ressemblance veuille dire quelque chose. */
    static final int MIN_JETONS_CODE = 25;
    static final int MIN_MOTS_TEXTE = 12;
    /** Empreintes minimales qui doivent rester à une copie après retrait des passages communs. */
    static final int MIN_EMPREINTES = 5;
    /** Taille de groupe à partir de laquelle les passages communs à plus de la moitié des copies sont ignorés. */
    static final int GROUPE_MIN_FILTRAGE = 4;

    /** Mots-clés et fonctions de bibliothèque courants (C, C++, Java, Python, JavaScript) : gardés tels quels. */
    private static final Set<String> MOTS_GARDES = Set.of(
            "if", "else", "for", "while", "do", "switch", "case", "default", "break", "continue", "return", "goto",
            "int", "long", "short", "char", "float", "double", "void", "bool", "boolean", "unsigned", "signed", "const",
            "static", "struct", "typedef", "enum", "sizeof", "include", "define", "class", "public", "private",
            "protected", "new", "delete", "this", "null", "nullptr", "true", "false", "try", "catch", "throw", "throws",
            "import", "package", "extends", "implements", "interface", "final", "abstract", "def", "lambda", "in", "is",
            "not", "and", "or", "elif", "pass", "None", "True", "False", "from", "as", "with", "yield", "global",
            "function", "let", "var", "of", "undefined", "printf", "scanf", "puts", "gets", "getchar",
            "putchar", "malloc", "calloc", "realloc", "free", "strlen", "strcpy", "strcmp", "cout", "cin", "endl", "std",
            "using", "namespace", "vector", "string", "String", "System", "out", "println", "print", "Scanner",
            "nextInt", "nextLine", "input", "len", "range", "append", "split", "map", "list", "dict", "set", "str",
            "Math", "console", "log", "main");

    private static final List<String> OPERATEURS_DOUBLES = List.of(
            "==", "!=", "<=", ">=", "&&", "||", "++", "--", "+=", "-=", "*=", "/=", "%=", "->", "<<", ">>", "::", "**");

    private Similarite() {}

    public record Paire(Long a, Long b, double score) {}

    // ------------------------------------------------------------------ jetons

    /** Jetons d'un programme : mots-clés gardés, noms en « I », nombres en « N », chaînes en « S », sans commentaires. */
    public static List<String> jetonsCode(String code, String langage) {
        List<String> jetons = new ArrayList<>();
        if (code == null) return jetons;
        boolean python = langage != null && langage.toLowerCase(Locale.ROOT).startsWith("python");
        int n = code.length();
        int i = 0;
        while (i < n) {
            char c = code.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
            } else if (!python && code.startsWith("//", i)) {
                i = finDeLigne(code, i);
            } else if (!python && code.startsWith("/*", i)) {
                int fin = code.indexOf("*/", i + 2);
                i = fin < 0 ? n : fin + 2;
            } else if (python && c == '#') {
                i = finDeLigne(code, i);
            } else if (c == '"' || c == '\'' || c == '`') {
                i = finDeChaine(code, i);
                jetons.add("S");
            } else if (Character.isDigit(c)) {
                while (i < n && (Character.isLetterOrDigit(code.charAt(i)) || code.charAt(i) == '.' || code.charAt(i) == '_')) i++;
                jetons.add("N");
            } else if (Character.isLetter(c) || c == '_' || c == '$') {
                int debut = i;
                while (i < n && (Character.isLetterOrDigit(code.charAt(i)) || code.charAt(i) == '_' || code.charAt(i) == '$')) i++;
                String mot = code.substring(debut, i);
                jetons.add(MOTS_GARDES.contains(mot) ? mot : "I");
            } else {
                final int position = i;
                String op = OPERATEURS_DOUBLES.stream().filter(o -> code.startsWith(o, position)).findFirst().orElse(null);
                if (op != null) {
                    jetons.add(op);
                    i += op.length();
                } else {
                    jetons.add(String.valueOf(c));
                    i++;
                }
            }
        }
        return jetons;
    }

    private static int finDeLigne(String texte, int i) {
        int fin = texte.indexOf('\n', i);
        return fin < 0 ? texte.length() : fin + 1;
    }

    /** Fin d'une chaîne (échappements compris ; """ et ''' de Python). Une chaîne non fermée va jusqu'à la fin de la ligne. */
    private static int finDeChaine(String texte, int i) {
        char q = texte.charAt(i);
        String triple = String.valueOf(q).repeat(3);
        if (q != '`' && texte.startsWith(triple, i)) {
            int fin = texte.indexOf(triple, i + 3);
            return fin < 0 ? texte.length() : fin + 3;
        }
        int j = i + 1;
        while (j < texte.length()) {
            char c = texte.charAt(j);
            if (c == '\\') { j += 2; continue; }
            if (c == q) return j + 1;
            if (c == '\n' && q != '`') return j;
            j++;
        }
        return texte.length();
    }

    /** Mots d'un texte, en minuscules et sans accents. */
    public static List<String> motsTexte(String texte) {
        if (texte == null) return List.of();
        String simple = Normalizer.normalize(texte.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return Arrays.stream(simple.split("[^a-z0-9]+")).filter(m -> !m.isEmpty()).toList();
    }

    // ------------------------------------------------------------------ empreintes

    public static Set<Long> empreintesCode(String code, String langage) {
        List<String> jetons = jetonsCode(code, langage);
        return jetons.size() < MIN_JETONS_CODE ? Set.of() : empreintes(jetons, K_CODE);
    }

    public static Set<Long> empreintesTexte(String texte) {
        List<String> mots = motsTexte(texte);
        return mots.size() < MIN_MOTS_TEXTE ? Set.of() : empreintes(mots, K_TEXTE);
    }

    /** Empreinte (64 bits) de chaque suite de {@code k} jetons consécutifs. */
    static Set<Long> empreintes(List<String> jetons, int k) {
        Set<Long> resultat = new HashSet<>();
        for (int i = 0; i + k <= jetons.size(); i++) {
            long h = 0xcbf29ce484222325L;
            for (int j = i; j < i + k; j++) {
                h = (h ^ jetons.get(j).hashCode()) * 0x100000001b3L;
                h = (h ^ 0x1f) * 0x100000001b3L; // séparateur : « ab », « c » ≠ « a », « bc »
            }
            resultat.add(h);
        }
        return resultat;
    }

    /** Coefficient de Dice : 2 |A ∩ B| / (|A| + |B|) ; 0 si l'un des deux est vide. */
    public static double dice(Set<Long> a, Set<Long> b) {
        if (a.isEmpty() || b.isEmpty()) return 0.0;
        Set<Long> petit = a.size() <= b.size() ? a : b;
        Set<Long> grand = petit == a ? b : a;
        long communs = petit.stream().filter(grand::contains).count();
        return 2.0 * communs / (a.size() + b.size());
    }

    // ------------------------------------------------------------------ groupe

    /**
     * Paires de documents dont la ressemblance atteint {@code seuil}, de la plus forte à la plus faible. À partir de
     * {@value #GROUPE_MIN_FILTRAGE} documents, les empreintes présentes dans plus de la moitié d'entre eux sont retirées ;
     * un document à qui il reste moins de {@value #MIN_EMPREINTES} empreintes n'est pas comparé.
     */
    public static List<Paire> comparer(Map<Long, Set<Long>> documents, double seuil) {
        Map<Long, Set<Long>> filtres = new LinkedHashMap<>();
        Set<Long> communes = new HashSet<>();
        if (documents.size() >= GROUPE_MIN_FILTRAGE) {
            Map<Long, Integer> frequence = new HashMap<>();
            documents.values().forEach(e -> e.forEach(h -> frequence.merge(h, 1, Integer::sum)));
            frequence.forEach((h, nb) -> { if (nb > documents.size() / 2.0) communes.add(h); });
        }
        documents.forEach((id, e) -> {
            Set<Long> reste = new HashSet<>(e);
            reste.removeAll(communes);
            if (reste.size() >= MIN_EMPREINTES) filtres.put(id, reste);
        });
        List<Long> ids = new ArrayList<>(filtres.keySet());
        List<Paire> paires = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            for (int j = i + 1; j < ids.size(); j++) {
                double score = dice(filtres.get(ids.get(i)), filtres.get(ids.get(j)));
                if (score >= seuil) paires.add(new Paire(ids.get(i), ids.get(j), score));
            }
        }
        paires.sort(Comparator.comparingDouble(Paire::score).reversed());
        return paires;
    }
}
