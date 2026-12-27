package sn.ept.eval.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

import java.net.URI;
import java.util.Arrays;
import java.util.Locale;

/**
 * Refuse de démarrer si la configuration de production est incomplète ou si un profil de développement
 * est utilisé avec une adresse publique.
 *
 * Spring Boot ne signale pas un placeholder non résolu dans spring.datasource.* : il envoie la chaîne
 * « ${DB_PASSWORD} » telle quelle comme mot de passe, si bien qu'un PostgreSQL sans authentification
 * accepterait la connexion. Le contrôle a lieu avant la création des beans, donc avant que Flyway
 * ne se connecte. Un mot de passe vide fourni explicitement (H2 en dev et en test) reste accepté.
 *
 * Enregistré dans META-INF/spring.factories.
 */
public class ControleConfigurationObligatoire implements EnvironmentPostProcessor, Ordered {

    static final String PROPRIETE_MOT_DE_PASSE = "spring.datasource.password";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        try {
            // Résolution stricte : lève une exception si un placeholder n'a pas de valeur
            environment.getProperty(PROPRIETE_MOT_DE_PASSE);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Mot de passe de la base manquant : définir DB_PASSWORD "
                    + "(ou SPRING_PROFILES_ACTIVE=dev sur un poste de développement). " + e.getMessage(), e);
        }

        boolean developpement = profilParmi(environment, "dev", "h2-dev");
        boolean test = profilParmi(environment, "test");
        if (developpement) {
            refuserProfilDevPublic(environment);
            return;
        }
        if (test) {
            return;
        }
        String smtp = environment.getProperty("spring.mail.host");
        if (smtp == null || smtp.isBlank()) {
            throw new IllegalStateException("Serveur SMTP manquant : définir SPRING_MAIL_HOST hors développement. "
                    + "Sans lui, les liens de réinitialisation seraient écrits dans les journaux et donneraient accès aux comptes.");
        }
    }

    /** Les profils dev et h2-dev ouvrent des comptes connus, la console H2 et Swagger : jamais face à une adresse publique. */
    private static void refuserProfilDevPublic(ConfigurableEnvironment environment) {
        String frontend = environment.getProperty("app.frontend-url", "http://localhost:5173");
        if (!adresseLocale(frontend)) {
            throw new IllegalStateException("Le profil de développement ne peut pas servir l'adresse publique "
                    + frontend + ". En production, ne pas activer dev ni h2-dev.");
        }
        String cors = environment.getProperty("cors.allowed-origins", "http://localhost:5173");
        for (String origine : cors.split(",")) {
            if (!origine.isBlank() && !adresseLocale(origine.trim())) {
                throw new IllegalStateException("Le profil de développement ne peut pas autoriser l'origine publique "
                        + origine.trim() + ". En production, ne pas activer dev ni h2-dev.");
            }
        }
    }

    private static boolean profilParmi(ConfigurableEnvironment environment, String... noms) {
        return Arrays.stream(environment.getActiveProfiles()).anyMatch(actif ->
                Arrays.stream(noms).anyMatch(nom -> nom.equals(actif)));
    }

    static boolean adresseLocale(String adresse) {
        if (adresse == null || adresse.isBlank()) return true;
        try {
            URI uri = URI.create(adresse.trim());
            String hote = uri.getHost();
            if (hote == null) return false;
            String h = hote.toLowerCase(Locale.ROOT);
            return h.equals("localhost") || h.equals("127.0.0.1") || h.equals("::1") || h.equals("[::1]");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** Après le chargement des fichiers application.yml (ConfigDataEnvironmentPostProcessor). */
    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
