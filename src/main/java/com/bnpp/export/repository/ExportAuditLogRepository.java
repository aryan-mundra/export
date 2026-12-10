package com.bnpp.export.repository;

import com.bnpp.export.entity.ExportAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ExportAuditLogRepository extends JpaRepository<ExportAuditLog, Long> {

    List<ExportAuditLog> findByExportJobIdOrderByTimestampAsc(Long exportJobId);

    /** One page of a send's audit trail, oldest first. */
    org.springframework.data.domain.Page<ExportAuditLog> findByExportJobIdOrderByTimestampAscIdAsc(Long exportJobId,
                                                                                                    org.springframework.data.domain.Pageable page);
}
