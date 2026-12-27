package sn.ept.eval.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import sn.ept.eval.model.Administrateur;
import sn.ept.eval.repository.AdministrateurRepository;
import sn.ept.eval.repository.UtilisateurRepository;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PremierAdministrateurInitializerTest {

    @Mock private AdministrateurRepository administrateurRepository;
    @Mock private UtilisateurRepository utilisateurRepository;
    @Mock private PasswordEncoder passwordEncoder;

    private PremierAdministrateurInitializer initializer(String email, String motDePasse, String nom, String prenom) {
        return new PremierAdministrateurInitializer(
                administrateurRepository, utilisateurRepository, passwordEncoder, email, motDePasse, nom, prenom);
    }

    @Test
    @DisplayName("Si un administrateur actif existe déjà, rien n'est créé (même sans variables)")
    void adminExistant_NeFaitRien() {
        when(administrateurRepository.findActifsForUpdate()).thenReturn(List.of(new Administrateur()));

        initializer("", "", "Admin", "EPT").run();

        verify(administrateurRepository, never()).save(any());
    }

    @Test
    @DisplayName("Sans administrateur actif et sans variables obligatoires : démarrage refusé")
    void sansVariables_Refuse() {
        when(administrateurRepository.findActifsForUpdate()).thenReturn(List.of());

        assertThatThrownBy(() -> initializer("", "", "Admin", "EPT").run())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ADMIN_EMAIL");
    }

    @Test
    @DisplayName("Adresse e-mail mal formée ou identité vide : démarrage refusé")
    void emailOuIdentiteInvalide_Refuse() {
        when(administrateurRepository.findActifsForUpdate()).thenReturn(List.of());

        assertThatThrownBy(() -> initializer("pas-un-email", "MotDePasse1", "Admin", "EPT").run())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ADMIN_EMAIL");

        assertThatThrownBy(() -> initializer("admin@ept.sn", "MotDePasse1", "   ", "EPT").run())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ADMIN_NOM");
    }

    @Test
    @DisplayName("Mot de passe trop faible : refusé par la politique de mot de passe")
    void motDePasseFaible_Refuse() {
        when(administrateurRepository.findActifsForUpdate()).thenReturn(List.of());

        assertThatThrownBy(() -> initializer("admin@ept.sn", "tropcourt", "Admin", "EPT").run())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("10");
    }

    @Test
    @DisplayName("Adresse déjà prise par un compte existant (ex. admin désactivé) : message explicite")
    void emailDejaUtilise_Refuse() {
        when(administrateurRepository.findActifsForUpdate()).thenReturn(List.of());
        when(utilisateurRepository.existsByEmail("admin@ept.sn")).thenReturn(true);

        assertThatThrownBy(() -> initializer(" Admin@EPT.sn ", "MotDePasse1", "Admin", "EPT").run())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("déjà utilisée");
        verify(administrateurRepository, never()).save(any());
    }

    @Test
    @DisplayName("Nominal : crée un administrateur actif avec e-mail normalisé et mot de passe provisoire")
    void creationNominale() {
        when(administrateurRepository.findActifsForUpdate()).thenReturn(List.of());
        when(utilisateurRepository.existsByEmail("admin@ept.sn")).thenReturn(false);
        when(passwordEncoder.encode("MotDePasse1")).thenReturn("hash");

        initializer(" Admin@EPT.sn ", "MotDePasse1", " Diop ", " Awa ").run();

        ArgumentCaptor<Administrateur> captor = ArgumentCaptor.forClass(Administrateur.class);
        verify(administrateurRepository).save(captor.capture());
        Administrateur cree = captor.getValue();
        assertThat(cree.getEmail()).isEqualTo("admin@ept.sn");
        assertThat(cree.getNom()).isEqualTo("Diop");
        assertThat(cree.getPrenom()).isEqualTo("Awa");
        assertThat(cree.getMotDePasse()).isEqualTo("hash");
        assertThat(cree.isMotDePasseProvisoire()).isTrue();
    }
}
