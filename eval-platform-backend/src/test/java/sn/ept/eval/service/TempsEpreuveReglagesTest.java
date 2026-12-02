package sn.ept.eval.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import sn.ept.eval.model.enums.ParametreModifiable;
import sn.ept.eval.repository.AmenagementTempsRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** V2 — La marge de tolérance appliquée est celle choisie par l'administrateur, relue à chaque contrôle. */
class TempsEpreuveReglagesTest {

    private static final Instant MAINTENANT = Instant.parse("2026-12-02T10:00:00Z");
    private final Clock horloge = Clock.fixed(MAINTENANT, ZoneOffset.UTC);
    private final LocalDateTime finIlYA90s = LocalDateTime.ofInstant(MAINTENANT, ZoneOffset.UTC).minusSeconds(90);

    @Test
    @DisplayName("Sans choix de l'administrateur : marge de 2 min, une fin dépassée de 90 s est encore acceptée")
    void margeParDefaut() {
        TempsEpreuveService temps = new TempsEpreuveService(mock(AmenagementTempsRepository.class), horloge);
        assertThat(temps.margeToleranceMinutes()).isEqualTo(2);
        assertThat(temps.estDepassee(finIlYA90s)).isFalse();
    }

    @Test
    @DisplayName("Marge passée à 0 par l'administrateur : la même fin est refusée, sans redémarrage")
    void margeChoisieAppliqueeAChaud() {
        int[] marge = {2};
        Reglages reglages = p -> p == ParametreModifiable.MARGE_TOLERANCE_MINUTES ? marge[0] : p.defautCode();
        TempsEpreuveService temps = new TempsEpreuveService(mock(AmenagementTempsRepository.class), horloge, reglages);
        assertThat(temps.estDepassee(finIlYA90s)).isFalse();

        marge[0] = 0;
        assertThat(temps.margeToleranceMinutes()).isZero();
        assertThat(temps.estDepassee(finIlYA90s)).isTrue();
    }
}
