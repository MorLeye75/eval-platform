package sn.ept.eval.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import sn.ept.eval.model.Administrateur;
import sn.ept.eval.model.Utilisateur;
import sn.ept.eval.repository.AdministrateurRepository;
import sn.ept.eval.repository.UtilisateurRepository;
import sn.ept.eval.service.PolitiqueMotDePasse;

import java.util.regex.Pattern;

/**
 * Premier administrateur d'un déploiement : hors développement, aucun compte de démonstration n'existe.
 * Au démarrage, s'il n'y a aucun administrateur actif, {@code ADMIN_EMAIL} et {@code ADMIN_MOT_DE_PASSE}
 * créent ce compte avec un mot de passe provisoire. Les variables peuvent ensuite être retirées.
 */
@Component
@Profile("!dev & !h2-dev & !test")
@Order(1)
public class PremierAdministrateurInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(PremierAdministrateurInitializer.class);
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final AdministrateurRepository administrateurRepository;
    private final UtilisateurRepository utilisateurRepository;
    private final PasswordEncoder passwordEncoder;
    private final String email;
    private final String motDePasse;
    private final String nom;
    private final String prenom;

    public PremierAdministrateurInitializer(AdministrateurRepository administrateurRepository,
                                            UtilisateurRepository utilisateurRepository,
                                            PasswordEncoder passwordEncoder,
                                            @Value("${app.admin.email:}") String email,
                                            @Value("${app.admin.mot-de-passe:}") String motDePasse,
                                            @Value("${app.admin.nom:Administrateur}") String nom,
                                            @Value("${app.admin.prenom:EPT}") String prenom) {
        this.administrateurRepository = administrateurRepository;
        this.utilisateurRepository = utilisateurRepository;
        this.passwordEncoder = passwordEncoder;
        this.email = email;
        this.motDePasse = motDePasse;
        this.nom = nom;
        this.prenom = prenom;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (!administrateurRepository.findActifsForUpdate().isEmpty()) {
            return;
        }
        if (email == null || email.isBlank() || motDePasse == null || motDePasse.isBlank()) {
            throw new IllegalStateException("Aucun administrateur actif : définir ADMIN_EMAIL et ADMIN_MOT_DE_PASSE "
                    + "pour créer le premier compte (mot de passe provisoire, à changer à la première connexion).");
        }
        String adresse = Utilisateur.normaliserEmail(email);
        if (!EMAIL.matcher(adresse).matches() || adresse.length() > 255) {
            throw new IllegalStateException("ADMIN_EMAIL n'est pas une adresse e-mail valide : " + adresse);
        }
        String nomNettoye = nom == null ? "" : nom.trim();
        String prenomNettoye = prenom == null ? "" : prenom.trim();
        if (nomNettoye.isEmpty() || prenomNettoye.isEmpty()) {
            throw new IllegalStateException("ADMIN_NOM et ADMIN_PRENOM ne peuvent pas être vides.");
        }
        PolitiqueMotDePasse.verifier(motDePasse);
        if (Boolean.TRUE.equals(utilisateurRepository.existsByEmail(adresse))) {
            throw new IllegalStateException("Impossible de créer le premier administrateur : l'adresse " + adresse
                    + " est déjà utilisée par un compte existant.");
        }
        Administrateur admin = new Administrateur(nomNettoye, prenomNettoye, adresse, passwordEncoder.encode(motDePasse));
        admin.setMotDePasseProvisoire(true);
        administrateurRepository.save(admin);
        log.info("Premier administrateur créé pour {} : le mot de passe devra être changé à la connexion.", adresse);
    }
}
