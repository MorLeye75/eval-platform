package sn.ept.eval.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import sn.ept.eval.model.HistoriqueParametre;

public interface HistoriqueParametreRepository extends JpaRepository<HistoriqueParametre, Long> {

    @EntityGraph(attributePaths = "auteur")
    Page<HistoriqueParametre> findAllByOrderByModifieLeDescIdDesc(Pageable pageable);
}
