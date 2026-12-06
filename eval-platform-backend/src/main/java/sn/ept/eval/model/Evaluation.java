package sn.ept.eval.model;

import jakarta.persistence.*;
import sn.ept.eval.model.enums.StatutEvaluation;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Entity
@Table(name = "evaluations")
public class Evaluation extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Verrou optimiste (DS-03, DS-04) : un « modifier » et un « publier » concurrents ne s'écrasent pas. */
    @Version
    private Long version;

    @Column(nullable = false)
    private String titre;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(nullable = false)
    private Integer dureeStandard; // en minutes (dureeStandard du diagramme UML)

    @Column(nullable = false)
    private LocalDateTime dateOuverture;

    @Column(nullable = false)
    private LocalDateTime dateFermeture;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StatutEvaluation statut = StatutEvaluation.BROUILLON;

    @Column(nullable = false)
    private Boolean resultatsPublies = false;

    /** V2 : ordre des questions propre à chaque copie. */
    @Column(nullable = false)
    private Boolean melangerQuestions = false;

    /** V2 : ordre des choix des QCM propre à chaque copie. */
    @Column(nullable = false)
    private Boolean melangerChoix = false;

    /** V2 : nombre de questions tirées pour chaque copie parmi celles de l'évaluation (null = toutes). */
    private Integer nombreQuestionsTirees;

    /** V2 : l'épreuve se passe en plein écran ; chaque sortie est signalée comme un changement d'onglet. */
    @Column(nullable = false)
    private Boolean pleinEcranExige = false;

    /** Date de publication automatique des résultats choisie par l'enseignant (DS-07) ; null = rien de programmé. */
    private java.time.LocalDateTime publicationResultatsPrevueLe;

    /** V2.1 : moment de la publication des résultats ; le délai de réclamation part de lui. */
    private java.time.LocalDateTime resultatsPubliesLe;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "enseignant_id", nullable = false)
    private Enseignant enseignant;

    @ManyToMany
    @JoinTable(
        name = "evaluation_promotions",
        joinColumns = @JoinColumn(name = "evaluation_id"),
        inverseJoinColumns = @JoinColumn(name = "promotion_id")
    )
    // Set et non List : pas de doublon, et ajout/retrait d'une promotion sans réécrire toute la table de liaison
    private Set<Promotion> promotions = new HashSet<>();

    @OneToMany(mappedBy = "evaluation", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("ordre ASC")
    private List<Question> questions = new ArrayList<>();

    @OneToMany(mappedBy = "evaluation", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Soumission> soumissions = new ArrayList<>();

    @OneToMany(mappedBy = "evaluation", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<AmenagementTemps> amenagements = new ArrayList<>();

    public Evaluation() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getVersion() { return version; }

    public String getTitre() { return titre; }
    public void setTitre(String titre) { this.titre = titre; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public Integer getDureeStandard() { return dureeStandard; }
    public void setDureeStandard(Integer dureeStandard) { this.dureeStandard = dureeStandard; }


    public LocalDateTime getDateOuverture() { return dateOuverture; }
    public void setDateOuverture(LocalDateTime dateOuverture) { this.dateOuverture = dateOuverture; }

    public LocalDateTime getDateFermeture() { return dateFermeture; }
    public void setDateFermeture(LocalDateTime dateFermeture) { this.dateFermeture = dateFermeture; }

    public StatutEvaluation getStatut() { return statut; }
    public void setStatut(StatutEvaluation statut) { this.statut = statut; }

    public Boolean getMelangerQuestions() { return melangerQuestions; }
    public void setMelangerQuestions(Boolean melangerQuestions) { this.melangerQuestions = melangerQuestions != null && melangerQuestions; }
    public Boolean getMelangerChoix() { return melangerChoix; }
    public void setMelangerChoix(Boolean melangerChoix) { this.melangerChoix = melangerChoix != null && melangerChoix; }
    public Integer getNombreQuestionsTirees() { return nombreQuestionsTirees; }
    public void setNombreQuestionsTirees(Integer nombreQuestionsTirees) { this.nombreQuestionsTirees = nombreQuestionsTirees; }

    /** V2 : nombre de questions d'une copie (tirage compris). */
    public int nombreQuestionsParCopie() {
        int n = questions.size();
        return nombreQuestionsTirees != null && nombreQuestionsTirees > 0 && nombreQuestionsTirees < n ? nombreQuestionsTirees : n;
    }

    /**
     * V2 : barème d'une copie. Avec un tirage, toutes les questions valent le même nombre de points (règle vérifiée à
     * l'enregistrement) : le barème est le même pour toutes les copies.
     */
    public double baremeParCopie() {
        double total = questions.stream().mapToDouble(q -> q.getPoints() == null ? 0 : q.getPoints()).sum();
        if (questions.isEmpty() || nombreQuestionsParCopie() == questions.size()) return total;
        return total / questions.size() * nombreQuestionsParCopie();
    }

    public Boolean getPleinEcranExige() { return pleinEcranExige; }
    public void setPleinEcranExige(Boolean pleinEcranExige) { this.pleinEcranExige = pleinEcranExige != null && pleinEcranExige; }

    public Boolean getResultatsPublies() { return resultatsPublies; }
    public void setResultatsPublies(Boolean resultatsPublies) { this.resultatsPublies = resultatsPublies; }

    public java.time.LocalDateTime getPublicationResultatsPrevueLe() { return publicationResultatsPrevueLe; }
    public java.time.LocalDateTime getResultatsPubliesLe() { return resultatsPubliesLe; }
    public void setResultatsPubliesLe(java.time.LocalDateTime resultatsPubliesLe) { this.resultatsPubliesLe = resultatsPubliesLe; }
    public void setPublicationResultatsPrevueLe(java.time.LocalDateTime publicationResultatsPrevueLe) { this.publicationResultatsPrevueLe = publicationResultatsPrevueLe; }

    public Enseignant getEnseignant() { return enseignant; }
    public void setEnseignant(Enseignant enseignant) { this.enseignant = enseignant; }

    public Set<Promotion> getPromotions() { return promotions; }
    public void setPromotions(Set<Promotion> promotions) { this.promotions = new HashSet<>(promotions); }

    public List<Question> getQuestions() { return questions; }
    public void setQuestions(List<Question> questions) { this.questions = questions; }

    public void addQuestion(Question question) {
        questions.add(question);
        question.setEvaluation(this);
    }

    public List<Soumission> getSoumissions() { return soumissions; }
    public void setSoumissions(List<Soumission> soumissions) { this.soumissions = soumissions; }

    public List<AmenagementTemps> getAmenagements() { return amenagements; }
    public void setAmenagements(List<AmenagementTemps> amenagements) { this.amenagements = amenagements; }
}
