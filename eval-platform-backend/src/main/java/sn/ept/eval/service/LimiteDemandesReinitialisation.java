package sn.ept.eval.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import sn.ept.eval.exception.TropDeTentativesException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limite les demandes de lien de réinitialisation par adresse IP.
 * Le plafond par compte (3 en 15 min) reste en place ; celui-ci freine une rafale depuis une même adresse.
 * Derrière un reverse proxy, {@code FORWARD_HEADERS_STRATEGY=native} pour voir l'IP réelle.
 */
@Service
public class LimiteDemandesReinitialisation {

    static final Duration FENETRE = Duration.ofMinutes(15);

    private final Clock clock;
    private final int maxParIp;
    private final Map<String, Compteur> parIp = new ConcurrentHashMap<>();

    public LimiteDemandesReinitialisation(Clock clock,
                                          @Value("${securite.reinitialisation.max-par-ip:30}") int maxParIp) {
        this.clock = clock;
        this.maxParIp = maxParIp;
    }

    public void verifier(String ip) {
        String cle = ip == null || ip.isBlank() ? "inconnue" : ip;
        Instant maintenant = clock.instant();
        parIp.compute(cle, (k, actuel) -> {
            Compteur compteur = actuel;
            if (compteur == null || !maintenant.isBefore(compteur.debut.plus(FENETRE))) {
                compteur = new Compteur(maintenant);
            }
            compteur.nombre++;
            if (compteur.nombre > maxParIp) {
                long secondes = Math.max(1, Duration.between(maintenant, compteur.debut.plus(FENETRE)).toSeconds());
                throw new TropDeTentativesException(
                        "Trop de demandes de réinitialisation. Réessayez dans " + ((secondes + 59) / 60) + " minute(s).",
                        secondes);
            }
            return compteur;
        });
    }

    private static final class Compteur {
        private final Instant debut;
        private int nombre;

        private Compteur(Instant debut) {
            this.debut = debut;
        }
    }
}
