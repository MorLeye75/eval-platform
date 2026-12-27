package sn.ept.eval.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import sn.ept.eval.exception.TropDeTentativesException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limite les demandes de lien de réinitialisation par adresse IP.
 * Le plafond par compte (3 en 15 min) reste en place ; celui-ci freine une rafale depuis une même adresse.
 * Compteurs en mémoire bornés en nombre d'entrées et purgés périodiquement (comme TentativesConnexionService).
 * Derrière un reverse proxy, {@code FORWARD_HEADERS_STRATEGY=native} pour voir l'IP réelle.
 */
@Service
public class LimiteDemandesReinitialisation {

    private static final Logger log = LoggerFactory.getLogger(LimiteDemandesReinitialisation.class);
    static final Duration FENETRE = Duration.ofMinutes(15);
    static final int MAX_ENTREES_DEFAUT = 10_000;

    private final Clock clock;
    private final int maxParIp;
    private final int maxEntrees;
    private final Map<String, Compteur> parIp = new ConcurrentHashMap<>();

    @Autowired
    public LimiteDemandesReinitialisation(Clock clock,
                                          @Value("${securite.reinitialisation.max-par-ip:30}") int maxParIp,
                                          @Value("${securite.reinitialisation.max-compteurs:10000}") int maxEntrees) {
        this.clock = clock;
        this.maxParIp = maxParIp;
        this.maxEntrees = Math.max(1, maxEntrees);
    }

    public LimiteDemandesReinitialisation(Clock clock, int maxParIp) {
        this(clock, maxParIp, MAX_ENTREES_DEFAUT);
    }

    public void verifier(String ip) {
        String cle = ip == null || ip.isBlank() ? "inconnue" : ip;
        Instant maintenant = clock.instant();
        if (!parIp.containsKey(cle) && parIp.size() >= maxEntrees) {
            faireDeLaPlace(maintenant);
        }
        parIp.compute(cle, (k, actuel) -> {
            Compteur compteur = actuel;
            if (compteur == null || !maintenant.isBefore(compteur.debut.plus(FENETRE))) {
                compteur = new Compteur(maintenant);
            }
            if (compteur.nombre >= maxParIp) {
                long secondes = Math.max(1, Duration.between(maintenant, compteur.debut.plus(FENETRE)).toSeconds());
                throw new TropDeTentativesException(
                        "Trop de demandes de réinitialisation. Réessayez dans " + ((secondes + 59) / 60) + " minute(s).",
                        secondes);
            }
            compteur.nombre++;
            return compteur;
        });
    }

    /** Purge des compteurs dont la fenêtre est expirée. */
    @Scheduled(fixedDelay = 600_000)
    public void purger() {
        Instant maintenant = clock.instant();
        parIp.entrySet().removeIf(e -> !maintenant.isBefore(e.getValue().debut.plus(FENETRE)));
    }

    /** Nombre d'adresses IP suivies en mémoire. */
    public int nombreDeCompteurs() {
        return parIp.size();
    }

    /** Table pleine : purge des expirés, puis éviction des plus anciens (les IP bloquées en dernier recours). */
    private void faireDeLaPlace(Instant maintenant) {
        purger();
        if (parIp.size() < maxEntrees) return;
        int aEvincer = Math.max(1, maxEntrees / 10);
        List<Map.Entry<String, Compteur>> candidats = new ArrayList<>(parIp.entrySet());
        candidats.sort(Comparator
                .comparing((Map.Entry<String, Compteur> e) -> e.getValue().nombre >= maxParIp)
                .thenComparing(e -> e.getValue().debut));
        candidats.stream().limit(aEvincer).forEach(e -> parIp.remove(e.getKey(), e.getValue()));
        log.warn("Compteurs de réinitialisation saturés : {} entrées les plus anciennes évincées", aEvincer);
    }

    private static final class Compteur {
        private final Instant debut;
        private int nombre;

        private Compteur(Instant debut) {
            this.debut = debut;
        }
    }
}
