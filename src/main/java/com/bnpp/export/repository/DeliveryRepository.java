package com.bnpp.export.repository;

import com.bnpp.export.entity.DeliveryRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DeliveryRepository extends JpaRepository<DeliveryRecord, Long> {

    Optional<DeliveryRecord> findFirstBySubscriberIdOrderByCreatedAtDesc(Long subscriberId);

    /** The most recent delivery of each of these subscribers (at most 1,000 ids: Oracle's limit for IN). */
    @Query("""
            select d from DeliveryRecord d
             where d.subscriberId in :ids
               and d.createdAt = (select max(e.createdAt) from DeliveryRecord e where e.subscriberId = d.subscriberId)
            """)
    List<DeliveryRecord> findLatestOf(@Param("ids") Collection<Long> ids);

    Optional<DeliveryRecord> findFirstByFilePathOrderByCreatedAtDesc(String filePath);

    boolean existsBySubscriberId(Long subscriberId);
}
