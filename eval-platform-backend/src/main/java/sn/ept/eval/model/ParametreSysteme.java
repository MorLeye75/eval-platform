package sn.ept.eval.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** V2 — Valeur d'un paramètre choisie par un administrateur ; remplace celle du code ou du déploiement. */
@Entity
@Table(name = "parametres_systeme")
public class ParametreSysteme {

    @Id
    @Column(length = 64)
    private String cle;

    @Column(nullable = false)
    private Integer valeur;

    @Column(nullable = false)
    private LocalDateTime modifieLe;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "modifie_par_id", nullable = false)
    private Utilisateur modifiePar;

    protected ParametreSysteme() {}

    public ParametreSysteme(String cle, int valeur, LocalDateTime modifieLe, Utilisateur modifiePar) {
        this.cle = cle;
        this.valeur = valeur;
        this.modifieLe = modifieLe;
        this.modifiePar = modifiePar;
    }

    public void modifier(int valeur, LocalDateTime modifieLe, Utilisateur modifiePar) {
        this.valeur = valeur;
        this.modifieLe = modifieLe;
        this.modifiePar = modifiePar;
    }

    public String getCle() { return cle; }
    public Integer getValeur() { return valeur; }
    public LocalDateTime getModifieLe() { return modifieLe; }
    public Utilisateur getModifiePar() { return modifiePar; }
}
