package sn.ept.eval.model;

import jakarta.persistence.*;
import sn.ept.eval.model.enums.StatutReclamation;

import java.time.LocalDateTime;

/**
 * V2.1 — Réclamation d'un étudiant sur une question précise de sa copie, après la publication des résultats. Une seule
 * par réponse ; l'enseignant l'accepte (la note est revue, avec trace) ou la rejette avec une réponse.
 */
@Entity
@Table(name = "reclamations")
public class Reclamation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reponse_id", nullable = false, unique = true)
    private ReponseEtudiant reponse;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String motif;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private StatutReclamation statut = StatutReclamation.EN_ATTENTE;

    @Column(nullable = false)
    private LocalDateTime deposeeLe;

    @Column(length = 450)
    private String reponseEnseignant;

    /** Note de la réponse au dépôt, et après acceptation. */
    @Column(nullable = false)
    private Double noteAvant;

    private Double noteApres;

    private LocalDateTime traiteeLe;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "traitee_par_id")
    private Enseignant traiteePar;

    /** Deux décisions simultanées : la seconde reçoit 409 CONFLIT_CONCURRENT. */
    @Version
    private Long version;

    public Reclamation() {}

    public Reclamation(ReponseEtudiant reponse, String motif, Double noteAvant, LocalDateTime deposeeLe) {
        this.reponse = reponse;
        this.motif = motif;
        this.noteAvant = noteAvant;
        this.deposeeLe = deposeeLe;
    }

    public Long getId() { return id; }
    public ReponseEtudiant getReponse() { return reponse; }
    public String getMotif() { return motif; }
    public StatutReclamation getStatut() { return statut; }
    public void setStatut(StatutReclamation statut) { this.statut = statut; }
    public LocalDateTime getDeposeeLe() { return deposeeLe; }
    public String getReponseEnseignant() { return reponseEnseignant; }
    public void setReponseEnseignant(String reponseEnseignant) { this.reponseEnseignant = reponseEnseignant; }
    public Double getNoteAvant() { return noteAvant; }
    public Double getNoteApres() { return noteApres; }
    public void setNoteApres(Double noteApres) { this.noteApres = noteApres; }
    public LocalDateTime getTraiteeLe() { return traiteeLe; }
    public void setTraiteeLe(LocalDateTime traiteeLe) { this.traiteeLe = traiteeLe; }
    public Enseignant getTraiteePar() { return traiteePar; }
    public void setTraiteePar(Enseignant traiteePar) { this.traiteePar = traiteePar; }
    public Long getVersion() { return version; }
}
