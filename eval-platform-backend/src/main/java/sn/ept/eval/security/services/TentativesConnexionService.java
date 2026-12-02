package sn.ept.eval.security.services;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import sn.ept.eval.exception.TropDeTentativesException;
import sn.ept.eval.model.enums.ParametreModifiable;
import sn.ept.eval.service.Reglages;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Protection contre la force brute sur /auth/login (et sur le changement de mot de passe) : après N échecs dans la
 * fenêtre d'observation, le couple (email, IP) est bloqué.
 *
 * Pas de blocage par IP seule, tous comptes confondus (décision du 11 novembre 2026) : les étudiants d'un campus
 * sortent souvent par la même IP (NAT), et quelques erreurs de mot de passe de chacun, au début d'un examen,
 * bloqueraient toute l'école. Contrepartie acceptée : un mot de passe courant essayé sur beaucoup de comptes depuis
 * une même IP (password spraying) n'est pas freiné.
 *
 * Compteurs en mémoire, bornés en nombre d'entrées (des emails inventés ne doivent pas épuiser la mémoire) :
 * suffisant pour une instance unique (à remplacer par un cache partagé en cas de déploiement multi-instances).
 * L'IP est celle vue par le serveur : derrière un reverse proxy, activer FORWARD_HEADERS_STRATEGY=native.
 */
@Service
public class TentativesConnexionService {

    private static final Logger log = LoggerFactory.getLogger(TentativesConnexionService.class);

    private final Clock clock;
    private final Reglages reglages;
    private final Compteurs parCouple;

    /**
     * V2 : seuil, fenêtre et durée du blocage sont relus à chaque essai, l'administrateur peut les changer à chaud. Les
     * valeurs par défaut restent les propriétés {@code securite.login.*} (lues par {@link sn.ept.eval.service.ParametresSystemeService}).
     */
    @Autowired
    public TentativesConnexionService(Clock clock, Reglages reglages,
                                      @Value("${securite.login.max-compteurs:10000}") int maxCompteurs) {
        this.clock = clock;
        this.reglages = reglages;
        this.parCouple = new Compteurs("couple", maxCompteurs,
                "Trop de tentatives de connexion échouées. Réessayez dans %d minute(s).");
    }

    /** Valeurs fixes (tests unitaires). */
    public TentativesConnexionService(Clock clock, int maxEchecs, long fenetreMinutes, long dureeBlocageMinutes, int maxCompteurs) {
        this(clock, p -> switch (p) {
            case CONNEXION_MAX_ECHECS -> maxEchecs;
            case CONNEXION_FENETRE_MINUTES -> (int) fenetreMinutes;
            case CONNEXION_DUREE_BLOCAGE_MINUTES -> (int) dureeBlocageMinutes;
            default -> p.defautCode();
        }, maxCompteurs);
    }

    private Duration fenetre() {
        return Duration.ofMinutes(reglages.valeur(ParametreModifiable.CONNEXION_FENETRE_MINUTES));
    }

    private Duration dureeBlocage() {
        return Duration.ofMinutes(reglages.valeur(ParametreModifiable.CONNEXION_DUREE_BLOCAGE_MINUTES));
    }

    private int seuil() {
        return reglages.valeur(ParametreModifiable.CONNEXION_MAX_ECHECS);
    }

    private static String couple(String email, String ip) {
        return (email == null ? "" : email.trim().toLowerCase(Locale.ROOT)) + "|" + ip;
    }

    /** Lève TropDeTentativesException si le couple (email, IP) est actuellement bloqué (lecture seule). */
    public void verifierNonBloque(String email, String ip) {
        parCouple.verifier(couple(email, ip), clock.instant());
    }

    /**
     * Réserve un essai AVANT de vérifier le mot de passe, en une seule opération atomique : lève
     * TropDeTentativesException si le couple est bloqué, sinon compte l'essai (et bloque les suivants au seuil).
     * Vérifier, essayer puis compter l'échec en trois temps laissait passer toutes les requêtes simultanées :
     * chacune voyait le compteur avant que les autres l'aient incrémenté. Un essai réussi rend la main par
     * {@link #reinitialiser} ; un échec n'a rien d'autre à faire, il est déjà compté.
     */
    public void reserverTentative(String email, String ip) {
        parCouple.reserver(couple(email, ip), clock.instant());
    }

    /** Connexion réussie : le compteur du couple repart de zéro. */
    public void reinitialiser(String email, String ip) {
        parCouple.retirer(couple(email, ip));
    }

    /** Purge des entrées expirées. */
    @Scheduled(fixedDelay = 600_000)
    public void purger() {
        parCouple.purger(clock.instant());
    }

    /** Nombre d'entrées en mémoire. */
    public int nombreDeCompteurs() {
        return parCouple.taille();
    }

    /** Compteurs d'échecs pour un type de clé, avec seuil de blocage et nombre d'entrées borné. */
    private final class Compteurs {
        private final String nom;
        private final int maxEntrees;
        private final String message;
        private final Map<String, Tentatives> tentatives = new ConcurrentHashMap<>();

        private Compteurs(String nom, int maxEntrees, String message) {
            this.nom = nom;
            this.maxEntrees = maxEntrees;
            this.message = message;
        }

        void verifier(String cle, Instant maintenant) {
            Tentatives t = tentatives.get(cle);
            if (t == null || t.bloqueJusqua == null || !maintenant.isBefore(t.bloqueJusqua)) {
                return;
            }
            long secondes = Math.max(1, Duration.between(maintenant, t.bloqueJusqua).toSeconds());
            throw new TropDeTentativesException(String.format(message, (secondes + 59) / 60), secondes);
        }

        /** Atomique (compute) : le contrôle du blocage et l'incrément ne peuvent pas être entrelacés. */
        void reserver(String cle, Instant maintenant) {
            if (!tentatives.containsKey(cle) && tentatives.size() >= maxEntrees) {
                faireDeLaPlace(maintenant);
            }
            Duration fenetre = fenetre();
            Duration dureeBlocage = dureeBlocage();
            int seuil = seuil();
            tentatives.compute(cle, (k, t) -> {
                if (t != null && t.bloqueJusqua != null && maintenant.isBefore(t.bloqueJusqua)) {
                    // Levée dans compute : l'entrée reste telle quelle
                    long secondes = Math.max(1, Duration.between(maintenant, t.bloqueJusqua).toSeconds());
                    throw new TropDeTentativesException(String.format(message, (secondes + 59) / 60), secondes);
                }
                // Nouvelle fenêtre si aucune trace, si la fenêtre précédente est close ou si un blocage vient d'expirer
                if (t == null || maintenant.isAfter(t.debutFenetre.plus(fenetre))
                        || (t.bloqueJusqua != null && !maintenant.isBefore(t.bloqueJusqua))) {
                    t = new Tentatives(maintenant);
                }
                t.echecs++;
                if (t.echecs >= seuil && t.bloqueJusqua == null) {
                    t.bloqueJusqua = maintenant.plus(dureeBlocage);
                    log.warn("Connexion bloquée {} min après {} échecs ({}) pour {}", dureeBlocage.toMinutes(), t.echecs, nom, k);
                }
                return t;
            });
        }

        void retirer(String cle) {
            tentatives.remove(cle);
        }

        int taille() {
            return tentatives.size();
        }

        void purger(Instant maintenant) {
            Duration fenetre = fenetre();
            tentatives.entrySet().removeIf(e -> {
                Tentatives t = e.getValue();
                Instant expiration = t.bloqueJusqua != null ? t.bloqueJusqua : t.debutFenetre.plus(fenetre);
                return maintenant.isAfter(expiration);
            });
        }

        /**
         * Table pleine : purge des entrées expirées, puis éviction d'un dixième des entrées, les plus anciennes
         * non bloquées d'abord (un blocage en cours n'est évincé qu'en dernier recours, le plus proche de sa fin).
         */
        private void faireDeLaPlace(Instant maintenant) {
            purger(maintenant);
            if (tentatives.size() < maxEntrees) return;
            int aEvincer = Math.max(1, maxEntrees / 10);
            List<Map.Entry<String, Tentatives>> candidats = new ArrayList<>(tentatives.entrySet());
            candidats.sort(Comparator
                    .comparing((Map.Entry<String, Tentatives> e) -> e.getValue().bloqueJusqua != null)
                    .thenComparing(e -> e.getValue().bloqueJusqua != null ? e.getValue().bloqueJusqua : e.getValue().debutFenetre));
            candidats.stream().limit(aEvincer).forEach(e -> tentatives.remove(e.getKey(), e.getValue()));
            log.warn("Compteurs de connexion ({}) saturés : {} entrées les plus anciennes évincées", nom, aEvincer);
        }
    }

    private static final class Tentatives {
        private final Instant debutFenetre;
        private int echecs;
        private Instant bloqueJusqua;

        private Tentatives(Instant debutFenetre) {
            this.debutFenetre = debutFenetre;
        }
    }
}
