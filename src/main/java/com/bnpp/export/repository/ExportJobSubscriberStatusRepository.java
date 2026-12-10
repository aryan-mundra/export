package com.bnpp.export.repository;

import com.bnpp.export.entity.ExportJobSubscriberStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface ExportJobSubscriberStatusRepository extends JpaRepository<ExportJobSubscriberStatus, Long> {

    List<ExportJobSubscriberStatus> findByExportJobIdOrderByIdAsc(Long exportJobId);

    /** One page of a send's files, by id; only those with this status when it is given. */
    @Query(value = "select f from ExportJobSubscriberStatus f where f.exportJobId = :jobId and (:status is null or f.status = :status) order by f.id",
            countQuery = "select count(f) from ExportJobSubscriberStatus f where f.exportJobId = :jobId and (:status is null or f.status = :status)")
    Page<ExportJobSubscriberStatus> page(@Param("jobId") Long jobId, @Param("status") String status, Pageable page);

    long countByExportJobId(Long exportJobId);

    long countByExportJobIdAndStatus(Long exportJobId, String status);

    /** The records of a send's files that were delivered. */
    @Query("select coalesce(sum(f.records), 0) from ExportJobSubscriberStatus f where f.exportJobId = :jobId and f.status = 'COMPLETED'")
    long deliveredRecords(@Param("jobId") Long jobId);

    long countByStatusIn(Collection<String> statuses);

    boolean existsBySubscriberId(Long subscriberId);
}
