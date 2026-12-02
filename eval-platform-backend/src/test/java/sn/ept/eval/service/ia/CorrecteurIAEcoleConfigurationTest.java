package sn.ept.eval.service.ia;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import sn.ept.eval.service.ConfigurationSystemeService;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V2 — Modèle hébergé à l'école : adresse privée en http, sans clé. Le serveur démarre, le connecteur est actif et la
 * page de configuration dit que les réponses ne sortent pas de l'école, sans montrer l'adresse.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:correcteur-ecole-config;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "correction.ia.fournisseur=llm",
        "correction.ia.llm.cle=",
        "correction.ia.llm.url=http://10.0.4.30:8000/v1/chat/completions",
        "correction.ia.llm.modele=openai/gpt-oss-20b"
})
class CorrecteurIAEcoleConfigurationTest {

    @Autowired private ApplicationContext contexte;
    @Autowired private ConfigurationSystemeService configurationService;

    @Test
    @DisplayName("Démarrage sans clé sur une adresse privée ; configuration : « hébergé à l'école », adresse jamais affichée")
    void modeleDeLEcole() {
        assertThat(contexte.getBeansOfType(CorrecteurIA.class).values()).hasSize(1).first().isInstanceOf(CorrecteurIALlm.class);
        String valeur = configurationService.configuration().sections().stream()
                .flatMap(s -> s.parametres().stream())
                .filter(p -> p.libelle().equals("Correction des questions ouvertes")).findFirst().orElseThrow().valeur();
        assertThat(valeur).contains("hébergé à l'école").contains("gpt-oss-20b").doesNotContain("envoyé au fournisseur");
        assertThat(configurationService.configuration().toString()).doesNotContain("10.0.4.30");
    }
}
