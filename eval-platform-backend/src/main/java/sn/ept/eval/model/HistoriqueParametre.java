package sn.ept.eval.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** V2 — Trace d'un changement de paramètre par un administrateur. Écrite une fois, jamais modifiée. */
@Entity
@Table(name = "historique_parametres")
public class HistoriqueParametre {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 64)
    private String cle;

    @Column(nullable = false)
    private Integer ancienneValeur;

    @Column(nullable = false)
    private Integer nouvelleValeur;

    @Column(nullable = false, length = 500)
    private String motif;

    @Column(nullable = false)
    private LocalDateTime modifieLe;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "auteur_id", nullable = false)
    private Utilisateur auteur;

    protected HistoriqueParametre() {}

    public HistoriqueParametre(String cle, int ancienneValeur, int nouvelleValeur, String motif, LocalDateTime modifieLe,
                               Utilisateur auteur) {
        this.cle = cle;
        this.ancienneValeur = ancienneValeur;
        this.nouvelleValeur = nouvelleValeur;
        this.motif = motif;
        this.modifieLe = modifieLe;
        this.auteur = auteur;
    }

    public Long getId() { return id; }
    public String getCle() { return cle; }
    public Integer getAncienneValeur() { return ancienneValeur; }
    public Integer getNouvelleValeur() { return nouvelleValeur; }
    public String getMotif() { return motif; }
    public LocalDateTime getModifieLe() { return modifieLe; }
    public Utilisateur getAuteur() { return auteur; }
}
