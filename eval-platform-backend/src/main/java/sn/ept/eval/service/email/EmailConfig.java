package sn.ept.eval.service.email;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Fallback;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

/**
 * Choix de l'envoi d'e-mails. Spring Boot ne crée le {@link JavaMailSender} que si {@code spring.mail.host} est défini
 * (variable {@code SPRING_MAIL_HOST}) : on envoie alors par SMTP, sinon les liens sont journalisés.
 * {@link Fallback} : le journal n'est injecté que si aucune autre implémentation n'existe (voir NotificationParDefautConfig).
 */
@Configuration
public class EmailConfig {

    static final String EXECUTEUR = "emailTaskExecutor";

    @Bean
    @Fallback
    public EnvoiEmail envoiEmailJournal() {
        return new EnvoiEmailJournal();
    }

    /**
     * Même condition que l'auto-configuration du JavaMailSender. Pas de {@code @ConditionalOnBean} : dans une
     * configuration applicative, il est évalué avant les auto-configurations et serait toujours faux.
     */
    @Bean
    @ConditionalOnProperty(prefix = "spring.mail", name = "host")
    public EnvoiEmail envoiEmailSmtp(JavaMailSender mailSender,
                                     @Value("${app.mail.expediteur:no-reply@ept.sn}") String expediteur,
                                     @Value("${app.mail.nom-ehlo:localhost}") String nomEhlo) {
        nommerPourEhlo(mailSender, nomEhlo);
        return new EnvoiEmailSmtp(mailSender, expediteur);
    }

    /**
     * Nom annoncé au serveur SMTP (EHLO), sauf s'il est déjà fixé par spring.mail.properties.mail.smtp.localhost.
     * Sans lui, JavaMail annonce le nom de la machine, ou une adresse IP nue quand ce nom ne se résout pas
     * (« EHLO 192.168.1.4 », invalide selon la RFC 5321) : un serveur strict coupe alors la connexion.
     */
    static void nommerPourEhlo(JavaMailSender mailSender, String nomEhlo) {
        if (mailSender instanceof org.springframework.mail.javamail.JavaMailSenderImpl impl
                && nomEhlo != null && !nomEhlo.isBlank()) {
            impl.getJavaMailProperties().putIfAbsent("mail.smtp.localhost", nomEhlo.trim());
        }
    }

    /** Peu d'e-mails, et jamais en rafale (demandes limitées par compte) : deux threads suffisent. */
    @Bean(name = EXECUTEUR)
    public Executor emailTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("Email-");
        executor.initialize();
        return executor;
    }
}
