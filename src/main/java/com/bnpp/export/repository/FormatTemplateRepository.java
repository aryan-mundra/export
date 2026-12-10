package com.bnpp.export.repository;

import com.bnpp.export.entity.FormatTemplate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface FormatTemplateRepository extends JpaRepository<FormatTemplate, Long> {

    List<FormatTemplate> findAllByOrderByNameAscVersionNumberDesc();

    /** A page of every version, by name then newest version first. */
    Page<FormatTemplate> findAllByOrderByNameAscVersionNumberDesc(Pageable page);

    /** A page of the versions whose name contains the text (any case), by name then newest version first. */
    Page<FormatTemplate> findByNameContainingIgnoreCaseOrderByNameAscVersionNumberDesc(String text, Pageable page);

    /** Every version of a list, newest first. */
    List<FormatTemplate> findByFamilyIdOrderByVersionNumberDesc(Long familyId);

    /** The versions waiting for a List Owner, oldest first, each with the version just before it (to show why it came back). */
    @Query("""
            select t from FormatTemplate t
             where t.status = 'PENDING'
                or exists (select p.id from FormatTemplate p
                            where p.status = 'PENDING' and p.familyId = t.familyId and p.versionNumber = t.versionNumber + 1)
             order by t.createdAt, t.id
            """)
    List<FormatTemplate> findWaitingWithPrevious();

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
