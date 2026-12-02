package sn.ept.eval.service.integrite;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class SimilariteTest {

    private static final String ORIGINAL = """
            #include <stdio.h>
            /* Somme des éléments pairs d'un tableau */
            int main() {
                int n, total = 0;
                scanf("%d", &n);
                for (int i = 0; i < n; i++) {
                    int x;
                    scanf("%d", &x);
                    if (x % 2 == 0) {
                        total += x;
                    }
                }
                printf("%d\\n", total);
                return 0;
            }
            """;

    /** Même programme : variables renommées, commentaires et mise en page changés. */
    private static final String MAQUILLE = """
            #include <stdio.h>
            int main(){ // mon programme
              int taille,somme=0;
              scanf("%d",&taille);
              for(int k=0;k<taille;k++){ int v; scanf("%d",&v);
                if(v%2==0){ somme+=v; } }
              printf("%d\\n",somme); return 0; }
            """;

    /** Autre solution du même exercice : tableau puis boucle while. */
    private static final String AUTRE = """
            #include <stdio.h>
            int main() {
                int t[1000];
                int n;
                scanf("%d", &n);
                int lu = 0;
                while (lu < n) { scanf("%d", &t[lu]); lu = lu + 1; }
                long s = 0;
                int j = n - 1;
                while (j >= 0) { if (t[j] % 2 != 1) s = s + t[j]; j--; }
                printf("%ld\\n", s);
                return 0;
            }
            """;

    @Test
    @DisplayName("Code : renommer les variables, changer commentaires et mise en page ne cache pas la copie")
    void codeMaquille() {
        double s = Similarite.dice(empreintesCode(ORIGINAL), empreintesCode(MAQUILLE));
        assertThat(s).isGreaterThan(0.9);
    }

    @Test
    @DisplayName("Code : deux solutions écrites indépendamment se ressemblent peu")
    void codeIndependant() {
        double s = Similarite.dice(empreintesCode(ORIGINAL), empreintesCode(AUTRE));
        assertThat(s).isLessThan(0.5);
    }

    @Test
    @DisplayName("Code : jetons neutres (noms, nombres, chaînes), mots-clés gardés ; commentaires Python retirés, #include du C gardé")
    void jetons() {
        assertThat(Similarite.jetonsCode("int total = 42; printf(\"x\");", "c"))
                .containsExactly("int", "I", "=", "N", ";", "printf", "(", "S", ")", ";");
        assertThat(Similarite.jetonsCode("x = 1  # commentaire\nprint(x)", "python"))
                .containsExactly("I", "=", "N", "print", "(", "I", ")");
        assertThat(Similarite.jetonsCode("#include <stdio.h>", "c")).contains("#", "include");
    }

    @Test
    @DisplayName("Texte : une réponse recopiée avec quelques mots changés reste très proche ; deux réponses différentes non")
    void texte() {
        String a = "Le protocole TCP établit une connexion en trois temps, numérote les segments et retransmet ceux "
                + "qui ne sont pas acquittés, ce qui garantit une livraison fiable et ordonnée des données.";
        String b = "Le protocole TCP établit une connexion en trois étapes, numérote les segments et retransmet ceux "
                + "qui ne sont pas acquittés, ce qui garantit une livraison fiable et ordonnée des données.";
        String c = "UDP n'ouvre pas de connexion : chaque datagramme part seul, sans accusé de réception ni reprise, "
                + "ce qui le rend rapide pour la voix ou la vidéo où une perte gêne moins qu'un retard.";
        assertThat(Similarite.dice(empreintesTexte(a), empreintesTexte(b))).isGreaterThan(0.75);
        assertThat(Similarite.dice(empreintesTexte(a), empreintesTexte(c))).isLessThan(0.1);
    }

    @Test
    @DisplayName("Comparaison d'un groupe : passages communs à plus de la moitié des copies ignorés ; seules les paires au-dessus du seuil")
    void groupe() {
        Map<Long, Set<Long>> docs = new LinkedHashMap<>();
        docs.put(1L, empreintesCode(ORIGINAL));
        docs.put(2L, empreintesCode(MAQUILLE));
        docs.put(3L, empreintesCode(AUTRE));
        docs.put(4L, empreintesCode("""
                #include <stdio.h>
                int main() { int a, b; scanf("%d %d", &a, &b); if (a > b) printf("%d\\n", a); else printf("%d\\n", b); return 0; }
                """));
        List<Similarite.Paire> paires = Similarite.comparer(docs, 0.6);
        assertThat(paires).hasSize(1);
        assertThat(paires.get(0).a()).isEqualTo(1L);
        assertThat(paires.get(0).b()).isEqualTo(2L);
        assertThat(paires.get(0).score()).isGreaterThan(0.85);
    }

    @Test
    @DisplayName("Réponses trop courtes : pas d'empreinte, jamais signalées (deux « TCP » identiques ne prouvent rien)")
    void tropCourt() {
        assertThat(empreintesTexte("TCP est fiable")).isEmpty();
        assertThat(empreintesCode("print(1)")).isEmpty();
        assertThat(Similarite.dice(Set.of(), Set.of())).isZero();
    }

    private static Set<Long> empreintesCode(String code) {
        return Similarite.empreintesCode(code, "c");
    }

    private static Set<Long> empreintesTexte(String texte) {
        return Similarite.empreintesTexte(texte);
    }
}
