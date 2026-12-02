package sn.ept.eval.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import sn.ept.eval.dto.evaluation.IntegriteResponse;
import sn.ept.eval.dto.evaluation.SimilaritesResponse;
import sn.ept.eval.service.integrite.ComparaisonCopiesService;
import sn.ept.eval.service.integrite.IndiceIntegriteService;

/** V2.1 — Intégrité des copies : des indices à examiner, jamais une sanction automatique. */
@RestController
@RequestMapping("/enseignant")
@PreAuthorize("hasRole('ENSEIGNANT')")
@Tag(name = "Intégrité des copies (enseignant)", description = "Comparaison des copies et indice d'intégrité expliqué (V2.1)")
public class IntegriteController {

    private final ComparaisonCopiesService comparaisonService;
    private final IndiceIntegriteService indiceService;

    public IntegriteController(ComparaisonCopiesService comparaisonService, IndiceIntegriteService indiceService) {
        this.comparaisonService = comparaisonService;
        this.indiceService = indiceService;
    }

    @Operation(summary = "Copies qui se ressemblent",
            description = "Copies remises comparées sur le serveur : code (noms de variables et mise en page ignorés), réponses "
                    + "ouvertes, mêmes mauvaises réponses rares aux QCM. Les plus fortes d'abord, 200 paires au plus.")
    @GetMapping("/evaluations/{id}/similarites")
    public ResponseEntity<SimilaritesResponse> similarites(@PathVariable Long id, Authentication authentication) {
        return ResponseEntity.ok(comparaisonService.comparer(id, authentication.getName()));
    }

    @Operation(summary = "Indice d'intégrité des copies",
            description = "Pour chaque copie remise : niveau (rien à signaler, à regarder, à examiner), points et motifs datés "
                    + "avec leur poids (alertes de l'épreuve, ressemblances). Aucune sanction automatique.")
    @GetMapping("/evaluations/{id}/integrite")
    public ResponseEntity<IntegriteResponse> integrite(@PathVariable Long id, Authentication authentication) {
        return ResponseEntity.ok(indiceService.evaluation(id, authentication.getName()));
    }

    @Operation(summary = "Indice d'intégrité d'une copie", description = "Mêmes règles ; une copie en cours n'a que ses alertes.")
    @GetMapping("/soumissions/{id}/integrite")
    public ResponseEntity<IntegriteResponse.IndiceCopie> integriteCopie(@PathVariable Long id, Authentication authentication) {
        return ResponseEntity.ok(indiceService.copie(id, authentication.getName()));
    }
}
