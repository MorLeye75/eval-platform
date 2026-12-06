package sn.ept.eval.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import sn.ept.eval.model.AlerteAntiTriche;

import java.util.List;

@Repository
public interface AlerteAntiTricheRepository extends JpaRepository<AlerteAntiTriche, Long> {
    List<AlerteAntiTriche> findBySoumissionEvaluationId(Long evaluationId);
    List<AlerteAntiTriche> findBySoumissionId(Long soumissionId);

    long countBySoumissionIdAndType(Long soumissionId, sn.ept.eval.model.enums.TypeAlerte type);

    long countByDateDetectionGreaterThanEqual(java.time.LocalDateTime depuis);

    /** Les 20 alertes les plus récentes de toute la plateforme (supervision globale, DS-18). */
    List<AlerteAntiTriche> findTop20ByOrderByDateDetectionDesc();
}
