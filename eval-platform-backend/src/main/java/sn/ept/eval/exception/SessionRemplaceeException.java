package sn.ept.eval.exception;

/**
 * V2 — La copie a été ouverte dans un autre onglet ou sur un autre appareil depuis cette session : seule la session la
 * plus récente peut encore modifier ou remettre la copie (409 SESSION_REMPLACEE). Recharger la page la reprend ici.
 */
public class SessionRemplaceeException extends RuntimeException {

    public SessionRemplaceeException(String message) {
        super(message);
    }
}
