package com.bnpp.export.repository;

import com.bnpp.export.entity.FormatTemplate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface FormatTemplateRepository extends JpaRepository<FormatTemplate, Long> {

    /** A page of every version, by name then newest version first. */
    Page<FormatTemplate> findAllByOrderByNameAscVersionNumberDesc(Pageable page);

    /** A page of the versions whose name contains the text (any case), by name then newest version first. */
    Page<FormatTemplate> findByNameContainingIgnoreCaseOrderByNameAscVersionNumberDesc(String text, Pageable page);

    /** A page of the versions of a list, newest first. */
    Page<FormatTemplate> findByFamilyIdOrderByVersionNumberDesc(Long familyId, Pageable page);

    /** A page of the versions waiting for a List Owner, oldest first. */
    Page<FormatTemplate> findByStatusOrderByCreatedAtAscIdAsc(String status, Pageable page);

    /** The version just before each of these (to show why a version came back); at most 1,000 ids: Oracle's limit for IN. */
    @Query("""
            select p from FormatTemplate p
             where exists (select t.id from FormatTemplate t
                            where t.id in :ids and t.familyId = p.familyId and t.versionNumber = p.versionNumber + 1)
            """)
    List<FormatTemplate> findPreviousOf(@Param("ids") Collection<Long> ids);

    long countByStatus(String status);

    /** Lists whose newest version was sent back to this user. */
    @Query("""
            select count(t) from FormatTemplate t
             where t.status = 'CHANGES_REQUESTED' and lower(t.createdBy) = lower(:username)
               and t.versionNumber = (select max(v.versionNumber) from FormatTemplate v where v.familyId = t.familyId)
            """)
    long countReturnedTo(@Param("username") String username);

    /** The approved version in use of a list. */
    Optional<FormatTemplate> findFirstByFamilyIdAndActiveTrueOrderByVersionNumberDesc(Long familyId);

    List<FormatTemplate> findByFamilyIdAndActiveTrue(Long familyId);

    Optional<FormatTemplate> findFirstByFamilyIdOrderByVersionNumberDesc(Long familyId);
}
