package sn.ept.eval.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import sn.ept.eval.dto.reclamation.DecisionReclamationRequest;
import sn.ept.eval.dto.reclamation.ReclamationRequest;
import sn.ept.eval.dto.reclamation.ReclamationResponse;
import sn.ept.eval.model.enums.StatutReclamation;
import sn.ept.eval.service.ReclamationService;

import java.util.List;

/** V2.1 — Réclamations sur une question précise : dépôt par l'étudiant, décision de l'enseignant. */
@RestController
@Tag(name = "Réclamations", description = "Réclamation d'un étudiant sur une question de sa copie, après la publication (V2.1)")
public class ReclamationController {

    private final ReclamationService reclamationService;

    public ReclamationController(ReclamationService reclamationService) {
        this.reclamationService = reclamationService;
    }

    @Operation(summary = "Déposer une réclamation",
            description = "Sur une question notée de sa copie, résultats publiés, dans le délai fixé par l'administrateur ; "
                    + "une seule par question. 409 RECLAMATION_IMPOSSIBLE sinon.")
    @PostMapping("/etudiant/reclamations")
    @PreAuthorize("hasRole('ETUDIANT')")
    public ResponseEntity<ReclamationResponse> deposer(@Valid @RequestBody ReclamationRequest requete, Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED).body(reclamationService.deposer(requete, authentication.getName()));
    }

    @Operation(summary = "Mes réclamations sur une copie")
    @GetMapping("/etudiant/reclamations")
    @PreAuthorize("hasRole('ETUDIANT')")
    public ResponseEntity<List<ReclamationResponse>> deLaCopie(@RequestParam Long soumissionId, Authentication authentication) {
        return ResponseEntity.ok(reclamationService.deLaCopie(soumissionId, authentication.getName()));
    }

    @Operation(summary = "Réclamations reçues", description = "Filtres facultatifs : evaluationId, statut.")
    @GetMapping("/enseignant/reclamations")
    @PreAuthorize("hasRole('ENSEIGNANT')")
    public ResponseEntity<List<ReclamationResponse>> recues(@RequestParam(required = false) Long evaluationId,
                                                            @RequestParam(required = false) StatutReclamation statut,
                                                            Authentication authentication) {
        return ResponseEntity.ok(reclamationService.deLEnseignant(authentication.getName(), evaluationId, statut));
    }

    @Operation(summary = "Accepter une réclamation", description = "{ note, reponse? } : la note est revue (trace, note finale, NOTE_REVISEE).")
    @PutMapping("/enseignant/reclamations/{id}/accepter")
    @PreAuthorize("hasRole('ENSEIGNANT')")
    public ResponseEntity<ReclamationResponse> accepter(@PathVariable Long id, @Valid @RequestBody DecisionReclamationRequest decision,
                                                        Authentication authentication) {
        return ResponseEntity.ok(reclamationService.accepter(id, decision, authentication.getName()));
    }

    @Operation(summary = "Rejeter une réclamation", description = "{ reponse } obligatoire : la note est maintenue, l'étudiant est prévenu.")
    @PutMapping("/enseignant/reclamations/{id}/rejeter")
    @PreAuthorize("hasRole('ENSEIGNANT')")
    public ResponseEntity<ReclamationResponse> rejeter(@PathVariable Long id, @Valid @RequestBody DecisionReclamationRequest decision,
                                                       Authentication authentication) {
        return ResponseEntity.ok(reclamationService.rejeter(id, decision, authentication.getName()));
    }
}
