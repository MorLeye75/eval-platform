package sn.ept.eval.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import sn.ept.eval.model.Reclamation;
import sn.ept.eval.model.enums.StatutReclamation;

import java.util.List;
import java.util.Optional;

/** V2.1 — Réclamations des étudiants. */
@Repository
public interface ReclamationRepository extends JpaRepository<Reclamation, Long> {

    boolean existsByReponseId(Long reponseId);

    /** Revue : verrouillée pour la décision ; deux décisions simultanées passent l'une après l'autre. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Reclamation r where r.id = :id")
    Optional<Reclamation> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            select r from Reclamation r join fetch r.reponse e join fetch e.question join fetch e.soumission s
            where s.id = :soumissionId order by r.deposeeLe""")
    List<Reclamation> deLaCopie(@Param("soumissionId") Long soumissionId);

    @Query("""
            select r from Reclamation r join fetch r.reponse e join fetch e.question join fetch e.soumission s
            join fetch s.evaluation ev
            join fetch s.etudiant
            where ev.enseignant.id = :enseignantId
              and (:evaluationId is null or ev.id = :evaluationId)
              and (:statut is null or r.statut = :statut)
            order by r.deposeeLe""")
    List<Reclamation> deLEnseignant(@Param("enseignantId") Long enseignantId, @Param("evaluationId") Long evaluationId,
                                    @Param("statut") StatutReclamation statut);
}
