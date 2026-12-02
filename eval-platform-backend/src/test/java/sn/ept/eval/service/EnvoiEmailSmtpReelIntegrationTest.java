package sn.ept.eval.service;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * V2 — Envoi réel par SMTP : un vrai serveur de messagerie (Mailpit, conteneur) reçoit l'e-mail de réinitialisation,
 * comme le ferait le SMTP de l'école avec SPRING_MAIL_HOST. Vérifie la configuration Spring Mail de bout en bout
 * (connexion, expéditeur, destinataire, lien). Ignoré si Docker n'est pas disponible.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:smtp-reel;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "app.frontend-url=https://eval.ept.sn",
        "app.mail.expediteur=plateforme@ept.sn"})
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class EnvoiEmailSmtpReelIntegrationTest {

    @Container
    static GenericContainer<?> mailpit = new GenericContainer<>("axllent/mailpit:v1.21")
            .withExposedPorts(1025, 8025)
            .waitingFor(Wait.forHttp("/api/v1/messages").forPort(8025));

    @DynamicPropertySource
    static void smtp(DynamicPropertyRegistry registre) {
        registre.add("spring.mail.host", mailpit::getHost);
        registre.add("spring.mail.port", () -> mailpit.getMappedPort(1025));
    }

    @Autowired private MockMvc mockMvc;

    @Test
    @DisplayName("Mot de passe oublié : l'e-mail arrive au serveur SMTP, de l'expéditeur configuré, avec le lien vers le front")
    void emailRecu() throws Exception {
        mockMvc.perform(post("/auth/mot-de-passe-oublie").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"etudiant@ept.sn\"}"))
                .andExpect(status().isAccepted());

        String messages = null;
        // Envoi en arrière-plan, après la validation de la transaction : jusqu'à 30 s sur un poste lent
        for (int i = 0; i < 300; i++) {
            messages = lire("/api/v1/messages");
            if (((Number) JsonPath.read(messages, "$.total")).intValue() > 0) break;
            Thread.sleep(100);
        }
        assertThat(((Number) JsonPath.read(messages, "$.total")).intValue()).isEqualTo(1);
        assertThat((String) JsonPath.read(messages, "$.messages[0].From.Address")).isEqualTo("plateforme@ept.sn");
        assertThat((List<String>) JsonPath.read(messages, "$.messages[0].To[*].Address")).containsExactly("etudiant@ept.sn");
        assertThat((String) JsonPath.read(messages, "$.messages[0].Subject")).isEqualTo("Réinitialisation de votre mot de passe");

        String id = JsonPath.read(messages, "$.messages[0].ID");
        String texte = JsonPath.read(lire("/api/v1/message/" + id), "$.Text");
        assertThat(texte).contains("https://eval.ept.sn/reset-password/");
    }

    private static String lire(String chemin) throws Exception {
        URI uri = URI.create("http://" + mailpit.getHost() + ":" + mailpit.getMappedPort(8025) + chemin);
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(uri).GET().build(), HttpResponse.BodyHandlers.ofString()).body();
    }
}
