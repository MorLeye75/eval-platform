package sn.ept.eval.service;

import sn.ept.eval.model.enums.ParametreModifiable;

/**
 * V2 — Lecture d'un paramètre modifiable par l'administrateur. Implémenté par {@link ParametresSystemeService} ;
 * {@link #PAR_DEFAUT} donne les valeurs du code, pour les classes instanciées sans Spring (tests unitaires).
 */
@FunctionalInterface
public interface Reglages {

    int valeur(ParametreModifiable parametre);

    Reglages PAR_DEFAUT = ParametreModifiable::defautCode;
}
