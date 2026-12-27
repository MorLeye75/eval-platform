package sn.ept.eval.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PolitiqueMotDePasseTest {

    @Test
    @DisplayName("Un mot de passe d'au moins 10 caractères, avec une lettre et un chiffre, est accepté")
    void valide() {
        assertThatCode(() -> PolitiqueMotDePasse.verifier("NouveauMot1")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Trop court, sans chiffre, sans lettre, ou trop long pour BCrypt : refusé")
    void refuse() {
        assertThatThrownBy(() -> PolitiqueMotDePasse.verifier("Court1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("10");
        assertThatThrownBy(() -> PolitiqueMotDePasse.verifier("abcdefghij"))
                .hasMessageContaining("lettre et un chiffre");
        assertThatThrownBy(() -> PolitiqueMotDePasse.verifier("1234567890"))
                .hasMessageContaining("lettre et un chiffre");
        assertThatThrownBy(() -> PolitiqueMotDePasse.verifier("é".repeat(36) + "1"))
                .hasMessageContaining("72 octets");
    }
}
