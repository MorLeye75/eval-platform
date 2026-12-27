package sn.ept.eval.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ControleConfigurationObligatoireTest {

    private final ControleConfigurationObligatoire controle = new ControleConfigurationObligatoire();

    private StandardEnvironment environnement(String motDePasse) {
        return environnement(motDePasse, "smtp.example");
    }

    private StandardEnvironment environnement(String motDePasse, String smtp) {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("test",
                Map.of(ControleConfigurationObligatoire.PROPRIETE_MOT_DE_PASSE, motDePasse,
                        "spring.mail.host", smtp)));
        return env;
    }

    @Test
    @DisplayName("Un mot de passe dont la variable n'est pas définie empêche le démarrage")
    void variableAbsente_Refuse() {
        StandardEnvironment env = environnement("${VARIABLE_JAMAIS_DEFINIE_POUR_LE_TEST}");

        assertThatThrownBy(() -> controle.postProcessEnvironment(env, new SpringApplication()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DB_PASSWORD")
                .hasMessageContaining("VARIABLE_JAMAIS_DEFINIE_POUR_LE_TEST");
    }

    @Test
    @DisplayName("Un mot de passe fourni, ou vide explicitement (H2), est accepté")
    void motDePasseFourni_Accepte() {
        assertThatCode(() -> controle.postProcessEnvironment(environnement("secret"), new SpringApplication()))
                .doesNotThrowAnyException();
        assertThatCode(() -> controle.postProcessEnvironment(environnement(""), new SpringApplication()))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Sans propriété de mot de passe du tout, rien n'est imposé")
    void proprieteAbsente_Accepte() {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("smtp", Map.of("spring.mail.host", "smtp.example")));
        assertThatCode(() -> controle.postProcessEnvironment(env, new SpringApplication()))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Hors développement, l'absence de SMTP empêche le démarrage")
    void smtpAbsent_Refuse() {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("test",
                Map.of(ControleConfigurationObligatoire.PROPRIETE_MOT_DE_PASSE, "secret")));

        assertThatThrownBy(() -> controle.postProcessEnvironment(env, new SpringApplication()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SMTP");
    }

    @Test
    @DisplayName("Le profil de développement refuse une origine CORS publique")
    void profilDev_CorsPublic_Refuse() {
        StandardEnvironment env = environnement("secret");
        env.setActiveProfiles("dev");
        env.getPropertySources().addFirst(new MapPropertySource("cors",
                Map.of("cors.allowed-origins", "https://eval.ept.sn")));

        assertThatThrownBy(() -> controle.postProcessEnvironment(env, new SpringApplication()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("développement");
    }

    @Test
    @DisplayName("Le profil de test n'exige pas SMTP")
    void profilTest_SansSmtp_Accepte() {
        StandardEnvironment env = new StandardEnvironment();
        env.setActiveProfiles("test");
        env.getPropertySources().addFirst(new MapPropertySource("test",
                Map.of(ControleConfigurationObligatoire.PROPRIETE_MOT_DE_PASSE, "secret")));

        assertThatCode(() -> controle.postProcessEnvironment(env, new SpringApplication()))
                .doesNotThrowAnyException();
    }
}
