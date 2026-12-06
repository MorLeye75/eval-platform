package sn.ept.eval.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import sn.ept.eval.dto.admin.ConfigurationSystemeResponse;
import sn.ept.eval.dto.admin.ConfigurationSystemeResponse.Parametre;
import sn.ept.eval.dto.admin.HistoriqueParametresResponse;
import sn.ept.eval.dto.admin.ModificationParametreRequest;
import sn.ept.eval.model.enums.ParametreModifiable;
import sn.ept.eval.service.ConfigurationSystemeService;
import sn.ept.eval.service.ParametresSystemeService;

/** Configuration en vigueur pour l'administrateur (DS-18, section D) ; V2 : paramètres modifiables, avec historique. */
@RestController
@RequestMapping("/admin/configuration")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Configuration (administration)", description = "Ce que le serveur applique réellement, sans aucun secret (DS-18)")
public class AdminConfigurationController {

    private final ConfigurationSystemeService configurationService;
    private final ParametresSystemeService parametresService;

    public AdminConfigurationController(ConfigurationSystemeService configurationService, ParametresSystemeService parametresService) {
        this.configurationService = configurationService;
        this.parametresService = parametresService;
    }

    @Operation(summary = "Configuration en vigueur",
            description = "Lecture seule. Chaque paramètre indique sa source : CODE (fixé dans le code) ou DEPLOIEMENT (propriété ou variable d'environnement). Jamais de secret.")
    @GetMapping
    public ResponseEntity<ConfigurationSystemeResponse> configuration() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(configurationService.configuration());
    }

    @Operation(summary = "Modifier un paramètre (V2)",
            description = "Valeur entre les bornes du paramètre et motif obligatoire ; appliquée aussitôt et tracée dans l'historique. 404 si la clé n'est pas modifiable.")
    @PutMapping("/parametres/{cle}")
    public ResponseEntity<Parametre> modifier(@PathVariable String cle, @RequestBody ModificationParametreRequest requete,
                                              Authentication authentication) {
        ParametreModifiable parametre = parametresService.modifier(cle, requete, authentication.getName());
        return ResponseEntity.ok(configurationService.modifiable(parametre));
    }

    @Operation(summary = "Historique des changements de paramètres (V2)", description = "Du plus récent au plus ancien, 20 par page.")
    @GetMapping("/historique")
    public ResponseEntity<HistoriqueParametresResponse> historique(@RequestParam(defaultValue = "0") int page) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(parametresService.historique(page));
    }
}
