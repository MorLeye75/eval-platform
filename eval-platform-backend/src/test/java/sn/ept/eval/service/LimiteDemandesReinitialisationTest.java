package sn.ept.eval.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import sn.ept.eval.exception.TropDeTentativesException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LimiteDemandesReinitialisationTest {

    private static final class HorlogeManuelle extends Clock {
        private Instant instant = Instant.parse("2026-12-27T10:00:00Z");

        void avancer(Duration duree) { instant = instant.plus(duree); }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return instant; }
    }

    private HorlogeManuelle horloge;
    private LimiteDemandesReinitialisation limite;

    @BeforeEach
    void setUp() {
        horloge = new HorlogeManuelle();
        limite = new LimiteDemandesReinitialisation(horloge, 3, 50);
    }

    @Test
    @DisplayName("Jusqu'au plafond par IP : accepté ; au-delà : 429 avec délai restant")
    void plafondParIp() {
        for (int i = 0; i < 3; i++) {
            assertThatCode(() -> limite.verifier("10.0.0.1")).doesNotThrowAnyException();
        }
        assertThatThrownBy(() -> limite.verifier("10.0.0.1"))
                .isInstanceOf(TropDeTentativesException.class)
                .extracting(e -> ((TropDeTentativesException) e).getSecondesAvantNouvelEssai())
                .isEqualTo(15 * 60L);
        // Une autre IP n'est pas bloquée
        assertThatCode(() -> limite.verifier("10.0.0.2")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Après la fenêtre de 15 minutes, le compteur repart à zéro")
    void fenetreExpiree() {
        for (int i = 0; i < 3; i++) limite.verifier("10.0.0.1");
        horloge.avancer(Duration.ofMinutes(15));

        assertThatCode(() -> limite.verifier("10.0.0.1")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("La purge retire les entrées expirées et garde celles encore actives")
    void purgeExpires() {
        limite.verifier("10.0.0.1");
        horloge.avancer(Duration.ofMinutes(10));
        limite.verifier("10.0.0.2");
        horloge.avancer(Duration.ofMinutes(6));

        limite.purger();

        assertThat(limite.nombreDeCompteurs()).isEqualTo(1);
    }

    @Test
    @DisplayName("Mémoire bornée : des milliers d'IP ne font pas grossir la table sans limite et conservent les IP bloquées")
    void memoireBornee() {
        for (int i = 0; i < 3; i++) limite.verifier("192.0.2.1");

        for (int i = 0; i < 500; i++) {
            limite.verifier("198.51." + (i / 250) + "." + (i % 250));
        }

        assertThat(limite.nombreDeCompteurs()).isLessThanOrEqualTo(50);
        assertThatThrownBy(() -> limite.verifier("192.0.2.1"))
                .isInstanceOf(TropDeTentativesException.class);
    }
}
