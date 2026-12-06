package sn.ept.eval.service.ia;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V2 — Essai contre un VRAI modèle servi au format OpenAI (vLLM, Ollama, llama.cpp), comme celui que l'école hébergerait.
 * Ignoré tant que LLM_REEL_URL n'est pas défini (donc en CI). Vérifie la chaîne complète : requête acceptée par le
 * serveur du modèle, JSON lu, note dans le barème une fois bornée. La qualité de la note n'est pas jugée ici.
 *
 * <pre>
 * LLM_REEL_URL=http://127.0.0.1:11434/v1/chat/completions LLM_REEL_MODELE=gpt-oss:20b \
 *   mvn test -Dtest=ModeleReelIntegrationTest
 * </pre>
 * Variables facultatives : LLM_REEL_CLE (vLLM --api-key), LLM_REEL_DELAI (secondes, 120 par défaut : CPU lent).
 */
@EnabledIfEnvironmentVariable(named = "LLM_REEL_URL", matches = ".+")
class ModeleReelIntegrationTest {

    @Test
    @DisplayName("Modèle de l'école, sans clé et en http interne : une proposition lisible, note ramenée dans le barème")
    void propositionDUnVraiModele() {
        String url = System.getenv("LLM_REEL_URL");
        String modele = System.getenv().getOrDefault("LLM_REEL_MODELE", "gpt-oss:20b");
        String cle = System.getenv().getOrDefault("LLM_REEL_CLE", "");
        long delai = Long.parseLong(System.getenv().getOrDefault("LLM_REEL_DELAI", "120"));
        CorrecteurIALlm correcteur = new CorrecteurIALlm(url, modele, cle, delai, "", true, new ObjectMapper());

        CorrecteurIA.Proposition p = correcteur.proposer(
                "Expliquez la différence entre TCP et UDP.", 4.0,
                "TCP est orienté connexion et garantit la livraison et l'ordre des paquets ; UDP est sans connexion, plus rapide, sans garantie.");

        assertThat(p.justification()).startsWith("Proposition du modèle").hasSizeGreaterThan(40);
        assertThat(CorrecteurIA.borner(p.note(), 4.0)).isBetween(0.0, 4.0);
        System.out.println("[Modèle réel] note proposée " + p.note() + " / 4 — " + p.justification());
    }
}
