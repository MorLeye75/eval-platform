package sn.ept.eval.dto.admin;

import java.time.LocalDateTime;
import java.util.List;

/** V2 — Une page de l'historique des changements de paramètres, du plus récent au plus ancien. */
public record HistoriqueParametresResponse(List<Ligne> content, int page, int totalPages, long totalElements) {

    public record Ligne(String cle, String libelle, int ancienneValeur, int nouvelleValeur, String motif, String auteur,
                        LocalDateTime modifieLe) {}
}
