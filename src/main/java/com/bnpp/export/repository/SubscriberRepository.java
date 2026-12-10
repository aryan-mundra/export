package com.bnpp.export.repository;

import com.bnpp.export.entity.SubscriberProfile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SubscriberRepository extends JpaRepository<SubscriberProfile, Long> {

    List<SubscriberProfile> findAllByOrderByIdAsc();

    List<SubscriberProfile> findByActiveTrueOrderByIdAsc();

    long countByActiveTrue();

    boolean existsByNameIgnoreCase(String name);

    Optional<SubscriberProfile> findByNameIgnoreCase(String name);

    boolean existsByCftEndpointIgnoreCaseAndEndpointStatus(String cftEndpoint, String endpointStatus);

    /** Every subscriber that has chosen a list, by name: who uses each list, in one query. */
    List<SubscriberProfile> findByTemplateFamilyIdIsNotNullOrderByNameAsc();

    List<SubscriberProfile> findByTemplateFamilyIdOrderByNameAsc(Long templateFamilyId);

    /** The first few subscribers of a list, by name (for "used by"), and how many it has. */
    List<SubscriberProfile> findTop5ByTemplateFamilyIdOrderByNameAsc(Long templateFamilyId);

    long countByTemplateFamilyId(Long templateFamilyId);

    /** The subscribers of some lists, by name (at most 1,000 ids: Oracle's limit for IN). */
    List<SubscriberProfile> findByTemplateFamilyIdInOrderByNameAsc(Collection<Long> templateFamilyIds);

    /**
     * The subscribers whose name, delivery endpoint, list name, business line, region or scope contains the text
     * ({@code like}: a lower-case LIKE pattern, {@code %} for all), optionally only active ones or only those with this
     * endpoint status, by id.
     */
    @Query(value = SEARCH, countQuery = "select count(s) " + SEARCH_FROM)
    Page<SubscriberProfile> search(@Param("like") String like, @Param("active") Boolean active,
                                   @Param("endpointStatus") String endpointStatus, @Param("familyId") Long familyId, Pageable page);

    /** The id and formats of every subscriber (optionally only active ones, only those of one list), by id. */
    @Query("select s.id, s.formatType from SubscriberProfile s where (:active is null or s.active = :active)"
            + " and (:familyId is null or s.templateFamilyId = :familyId) order by s.id")
    List<Object[]> choices(@Param("active") Boolean active, @Param("familyId") Long familyId);

    String SEARCH_FROM = """
            from SubscriberProfile s left join ExportList l on l.id = s.templateFamilyId
             where (lower(s.name) like :like escape '\\'
                    or lower(s.cftEndpoint) like :like escape '\\'
                    or lower(l.name) like :like escape '\\'
                    or lower(s.businessLine) like :like escape '\\'
                    or lower(s.region) like :like escape '\\'
                    or lower(s.scope) like :like escape '\\')
               and (:active is null or s.active = :active)
               and (:endpointStatus is null or s.endpointStatus = :endpointStatus)
               and (:familyId is null or :familyId is not null)
            """;

    /** By id; the subscribers of {@code familyId} first when it is given (the send page). */
    String SEARCH = "select s " + SEARCH_FROM + " order by case when s.templateFamilyId = :familyId then 0 else 1 end, s.id";
}
