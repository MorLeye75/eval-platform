package sn.ept.eval.dto.evaluation;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import sn.ept.eval.model.enums.TypeQuestion;

import java.util.ArrayList;
import java.util.List;

/**
 * Question reçue à la création ou à la modification d'une évaluation (DS-03).
 * Les règles propres à chaque type (nombre de choix, cas de test...) sont vérifiées par EvaluationService.
 * L'ordre n'est pas fourni : c'est la position dans la liste.
 */
public class QuestionRequestDTO {

    @NotNull(message = "Le type de question est obligatoire")
    private TypeQuestion type;

    @NotBlank(message = "L'énoncé est obligatoire")
    @Size(max = 10000, message = "L'énoncé est limité à 10000 caractères")
    private String enonce;

    @NotNull(message = "Les points sont obligatoires")
    @Positive(message = "Les points doivent être supérieurs à 0")
    private Double points;

    /** QCM et quiz uniquement. */
    private Boolean estChoixMultiple = false;

    /**
     * QCM et quiz uniquement : points retirés pour une mauvaise réponse (barème négatif). Absente = 0 ;
     * entre 0 et les points de la question (vérifié par EvaluationService).
     */
    private Double penalite;

    /** Quiz chronométré uniquement : secondes par question. */
    private Integer dureeQuestion;

    /** V2 : paramètres tirés pour chaque copie, « a=2..9; b=1..5 » (facultatif). */
    private String parametres;

    /** V2.1 : questions ouvertes uniquement, critères transmis au modèle d'IA, jamais montrés à l'étudiant (facultatif). */
    @Size(max = 5000, message = "La grille de correction est limitée à 5000 caractères")
    private String grilleCorrection;

    @Valid
    private List<ChoixDTO> choix = new ArrayList<>();

    @Valid
    private List<CasDeTestDTO> casTests = new ArrayList<>();

    public QuestionRequestDTO() {}

    public TypeQuestion getType() { return type; }
    public void setType(TypeQuestion type) { this.type = type; }

    public String getEnonce() { return enonce; }
    public void setEnonce(String enonce) { this.enonce = enonce; }

    public Double getPoints() { return points; }
    public void setPoints(Double points) { this.points = points; }

    public Boolean getEstChoixMultiple() { return estChoixMultiple; }
    public void setEstChoixMultiple(Boolean estChoixMultiple) { this.estChoixMultiple = estChoixMultiple; }

    public Double getPenalite() { return penalite; }
    public void setPenalite(Double penalite) { this.penalite = penalite; }

    public String getParametres() { return parametres; }
    public void setParametres(String parametres) { this.parametres = parametres; }

    public String getGrilleCorrection() { return grilleCorrection; }
    public void setGrilleCorrection(String grilleCorrection) { this.grilleCorrection = grilleCorrection; }

    public Integer getDureeQuestion() { return dureeQuestion; }
    public void setDureeQuestion(Integer dureeQuestion) { this.dureeQuestion = dureeQuestion; }

    public List<ChoixDTO> getChoix() { return choix; }
    public void setChoix(List<ChoixDTO> choix) { this.choix = choix; }

    public List<CasDeTestDTO> getCasTests() { return casTests; }
    public void setCasTests(List<CasDeTestDTO> casTests) { this.casTests = casTests; }
}
