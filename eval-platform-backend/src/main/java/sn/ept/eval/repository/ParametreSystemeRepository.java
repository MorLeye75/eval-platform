package sn.ept.eval.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import sn.ept.eval.model.ParametreSysteme;

import java.util.Optional;

public interface ParametreSystemeRepository extends JpaRepository<ParametreSysteme, String> {

    /** Deux administrateurs qui changent le même paramètre se sérialisent : l'historique garde la bonne ancienne valeur. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from ParametreSysteme p where p.cle = :cle")
    Optional<ParametreSysteme> findByIdForUpdate(@Param("cle") String cle);
}
