package sn.ept.eval.service.sujet;

import java.util.Map;

/**
 * V2 — Petite expression arithmétique d'un sujet à paramètres : nombres, variables, + - * / %, parenthèses et moins
 * unaire. Analyse descendante récursive, sans aucune évaluation de code : le texte vient de l'enseignant mais n'est
 * jamais exécuté. Taille bornée pour qu'une expression ne coûte rien au serveur.
 */
public final class Expression {

    static final int LONGUEUR_MAX = 200;

    private final String texte;
    private final Map<String, Long> variables;
    private int position;

    private Expression(String texte, Map<String, Long> variables) {
        this.texte = texte;
        this.variables = variables;
    }

    /** Valeur de l'expression ; IllegalArgumentException (message en français) si elle est invalide. */
    public static double evaluer(String texte, Map<String, Long> variables) {
        if (texte == null || texte.isBlank()) throw new IllegalArgumentException("Expression vide.");
        if (texte.length() > LONGUEUR_MAX) {
            throw new IllegalArgumentException("Expression trop longue (" + LONGUEUR_MAX + " caractères au plus).");
        }
        Expression e = new Expression(texte, variables);
        double valeur = e.somme();
        e.espaces();
        if (e.position < texte.length()) {
            throw new IllegalArgumentException("Expression invalide près de « " + texte.substring(e.position) + " ».");
        }
        if (Double.isNaN(valeur) || Double.isInfinite(valeur)) {
            throw new IllegalArgumentException("Expression sans valeur : « " + texte + " ».");
        }
        return valeur;
    }

    private double somme() {
        double v = produit();
        while (true) {
            espaces();
            if (lire('+')) v += produit();
            else if (lire('-')) v -= produit();
            else return v;
        }
    }

    private double produit() {
        double v = facteur();
        while (true) {
            espaces();
            if (lire('*')) {
                v *= facteur();
            } else if (lire('/')) {
                double d = facteur();
                if (d == 0) throw new IllegalArgumentException("Division par zéro dans « " + texte + " ».");
                v /= d;
            } else if (lire('%')) {
                double d = facteur();
                if (d == 0) throw new IllegalArgumentException("Division par zéro (modulo) dans « " + texte + " ».");
                v %= d;
            } else {
                return v;
            }
        }
    }

    private double facteur() {
        espaces();
        if (lire('-')) return -facteur();
        if (lire('+')) return facteur();
        if (lire('(')) {
            double v = somme();
            espaces();
            if (!lire(')')) throw new IllegalArgumentException("Parenthèse fermante manquante dans « " + texte + " ».");
            return v;
        }
        int debut = position;
        if (position < texte.length() && (Character.isDigit(texte.charAt(position)) || texte.charAt(position) == '.')) {
            while (position < texte.length() && (Character.isDigit(texte.charAt(position)) || texte.charAt(position) == '.')) position++;
            try {
                return Double.parseDouble(texte.substring(debut, position));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Nombre invalide « " + texte.substring(debut, position) + " ».");
            }
        }
        if (position < texte.length() && Character.isLetter(texte.charAt(position))) {
            while (position < texte.length() && (Character.isLetterOrDigit(texte.charAt(position)) || texte.charAt(position) == '_')) position++;
            String nom = texte.substring(debut, position);
            Long valeur = variables.get(nom);
            if (valeur == null) throw new IllegalArgumentException("Variable « " + nom + " » non déclarée dans les paramètres.");
            return valeur;
        }
        throw new IllegalArgumentException("Expression invalide : « " + texte + " ».");
    }

    private void espaces() {
        while (position < texte.length() && Character.isWhitespace(texte.charAt(position))) position++;
    }

    private boolean lire(char c) {
        if (position < texte.length() && texte.charAt(position) == c) {
            position++;
            return true;
        }
        return false;
    }
}
