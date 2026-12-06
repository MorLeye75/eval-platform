package sn.ept.eval.exception;

/**
 * V2.1 — 409 : réclamation impossible dans l'état actuel (résultats non publiés, délai dépassé, déjà déposée pour
 * cette question, déjà traitée).
 */
public class ReclamationImpossibleException extends RuntimeException {
    public ReclamationImpossibleException(String message) {
        super(message);
    }
}
