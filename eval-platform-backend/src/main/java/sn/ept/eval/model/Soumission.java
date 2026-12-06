package sn.ept.eval.model;

import jakarta.persistence.*;
import sn.ept.eval.model.enums.StatutSoumission;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(
    name = "soumissions",
    uniqueConstraints = {
        @UniqueConstraint(columnNames = {"evaluation_id", "etudiant_id"})
    }
)
public class Soumission extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "evaluation_id", nullable = false)
    private Evaluation evaluation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "etudiant_id", nullable = false)
    private Etudiant etudiant;

    @Column(nullable = false)
    private LocalDateTime dateDebut = LocalDateTime.now();

    private LocalDateTime dateRemise;

    // Version des réponses côté serveur : incrémentée uniquement par une sauvegarde réussie (DS-02)
    @Column(nullable = false)
    private Integer versionReponses = 0;

    /** Quiz chronométré : question en cours (null = 0) et son heure de début (null = début de la copie), V5. */
    private Integer indexQuestionQuiz;

    private LocalDateTime debutQuestionQuiz;

    /** Correction automatique (DS-12, V7) : prise en charge en cours, servant de jeton (null = aucune). */
    private LocalDateTime correctionDemarreeLe;

    /** Échecs successifs de la correction automatique ; à 5, la copie passe en correction manuelle. */
    @Column(nullable = false)
    private Integer tentativesCorrection = 0;

    /** La relance planifiée ne reprend pas la copie avant cette date (null = dès que possible). */
    private LocalDateTime prochaineTentativeLe;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StatutSoumission statut = StatutSoumission.EN_COURS;

    @Column(columnDefinition = "TEXT")
    private String feedbackGeneral;

    @Column(nullable = false)
    private Integer nbChangementsOnglet = 0;

    /** V2 : identifiant de la seule session (onglet) autorisée à composer ; remplacé si la copie est ouverte ailleurs. */
    @Column(length = 36)
    private String sessionPassation;

    /** V2 : graine du sujet de la copie (tirage, mélange, paramètres) ; null pour les copies d'avant la V2. */
    private Long graineSujet;

    private Double noteFinale; // /noteFinale

    @OneToMany(mappedBy = "soumission", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ReponseEtudiant> reponses = new ArrayList<>();

    @OneToMany(mappedBy = "soumission", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<AlerteAntiTriche> alertes = new ArrayList<>();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "administrateur_id")
    private Administrateur administrateur;

    public Soumission() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Evaluation getEvaluation() { return evaluation; }
    public void setEvaluation(Evaluation evaluation) { this.evaluation = evaluation; }

    public Etudiant getEtudiant() { return etudiant; }
    public void setEtudiant(Etudiant etudiant) { this.etudiant = etudiant; }

    public LocalDateTime getDateDebut() { return dateDebut; }
    public void setDateDebut(LocalDateTime dateDebut) { this.dateDebut = dateDebut; }

    public LocalDateTime getDateRemise() { return dateRemise; }
    public void setDateRemise(LocalDateTime dateRemise) { this.dateRemise = dateRemise; }

    public Integer getVersionReponses() { return versionReponses; }
    public void setVersionReponses(Integer versionReponses) { this.versionReponses = versionReponses; }

    public Integer getIndexQuestionQuiz() { return indexQuestionQuiz; }
    public void setIndexQuestionQuiz(Integer indexQuestionQuiz) { this.indexQuestionQuiz = indexQuestionQuiz; }

    public LocalDateTime getDebutQuestionQuiz() { return debutQuestionQuiz; }
    public void setDebutQuestionQuiz(LocalDateTime debutQuestionQuiz) { this.debutQuestionQuiz = debutQuestionQuiz; }

    public LocalDateTime getCorrectionDemarreeLe() { return correctionDemarreeLe; }
    public void setCorrectionDemarreeLe(LocalDateTime correctionDemarreeLe) { this.correctionDemarreeLe = correctionDemarreeLe; }

    public Integer getTentativesCorrection() { return tentativesCorrection; }
    public void setTentativesCorrection(Integer tentativesCorrection) { this.tentativesCorrection = tentativesCorrection; }

    public LocalDateTime getProchaineTentativeLe() { return prochaineTentativeLe; }
    public void setProchaineTentativeLe(LocalDateTime prochaineTentativeLe) { this.prochaineTentativeLe = prochaineTentativeLe; }

    public StatutSoumission getStatut() { return statut; }
    public void setStatut(StatutSoumission statut) { this.statut = statut; }

    public String getFeedbackGeneral() { return feedbackGeneral; }
    public void setFeedbackGeneral(String feedbackGeneral) { this.feedbackGeneral = feedbackGeneral; }

    public Long getGraineSujet() { return graineSujet; }
    public void setGraineSujet(Long graineSujet) { this.graineSujet = graineSujet; }

    public String getSessionPassation() { return sessionPassation; }
    public void setSessionPassation(String sessionPassation) { this.sessionPassation = sessionPassation; }

    public Integer getNbChangementsOnglet() { return nbChangementsOnglet; }
    public void setNbChangementsOnglet(Integer nbChangementsOnglet) { this.nbChangementsOnglet = nbChangementsOnglet; }

    /** Renseignée à la fin de la correction ; null tant que la copie n'est pas entièrement évaluée. */
    public Double getNoteFinale() { return noteFinale; }
    public void setNoteFinale(Double noteFinale) { this.noteFinale = noteFinale; }

    public List<ReponseEtudiant> getReponses() { return reponses; }
    public void setReponses(List<ReponseEtudiant> reponses) { this.reponses = reponses; }

    public List<AlerteAntiTriche> getAlertes() { return alertes; }
    public void setAlertes(List<AlerteAntiTriche> alertes) { this.alertes = alertes; }

    public void addReponse(ReponseEtudiant r) {
        reponses.add(r);
        r.setSoumission(this);
    }

    public void addAlerte(AlerteAntiTriche a) {
        alertes.add(a);
        a.setSoumission(this);
    }

    public Administrateur getAdministrateur() { return administrateur; }
    public void setAdministrateur(Administrateur administrateur) { this.administrateur = administrateur; }
}
