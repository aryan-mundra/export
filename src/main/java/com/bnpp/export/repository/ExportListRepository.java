package com.bnpp.export.repository;

import com.bnpp.export.entity.ExportList;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ExportListRepository extends JpaRepository<ExportList, Long> {

    /** The list with this name, whatever its case, locked until the transaction ends (SELECT ... FOR UPDATE). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from ExportList l where lower(l.name) = lower(:name)")
    Optional<ExportList> lockByName(@Param("name") String name);

    /** The list, locked until the transaction ends (SELECT ... FOR UPDATE). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from ExportList l where l.id = :id")
    Optional<ExportList> lock(@Param("id") Long id);
}
