package sn.ept.eval.model;

import jakarta.persistence.*;
import org.springframework.data.domain.Persistable;

import java.time.LocalDateTime;

/**
 * V2 — Valeur d'un paramètre choisie par un administrateur ; remplace celle du code ou du déploiement.
 *
 * <p>Revue : identifiant choisi (la clé), donc {@link Persistable} : un objet neuf est toujours inséré. Sans cela,
 * {@code save()} fusionnait, et deux premiers changements simultanés du même paramètre donnaient une mise à jour
 * silencieuse avec un historique faux ; ils donnent maintenant un conflit (409).
 */
@Entity
@Table(name = "parametres_systeme")
public class ParametreSysteme implements Persistable<String> {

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

    @Transient
    private boolean nouveau = true;

    protected ParametreSysteme() {}

    @PostLoad
    @PostPersist
    void marquerConnu() {
        nouveau = false;
    }

    @Override
    public String getId() { return cle; }

    @Override
    public boolean isNew() { return nouveau; }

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
