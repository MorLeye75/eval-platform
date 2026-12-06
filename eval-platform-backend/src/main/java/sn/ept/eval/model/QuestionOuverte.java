package sn.ept.eval.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import sn.ept.eval.model.enums.TypeQuestion;

@Entity
@Table(name = "questions_ouvertes")
public class QuestionOuverte extends Question {

    /**
     * V2.1 : critères de correction de l'enseignant, transmis au modèle d'IA avec l'énoncé (facultatif). Jamais montrés
     * à l'étudiant ; peuvent utiliser les paramètres de la question ({{a+b}}).
     */
    @Column(columnDefinition = "TEXT")
    private String grilleCorrection;

    public QuestionOuverte() {
        super();
        this.setType(TypeQuestion.OUVERTE);
    }

    public QuestionOuverte(String enonce, Integer ordre, Double points) {
        super(null, enonce, ordre, points, TypeQuestion.OUVERTE, null);
    }

    public String getGrilleCorrection() { return grilleCorrection; }
    public void setGrilleCorrection(String grilleCorrection) { this.grilleCorrection = grilleCorrection; }
}
