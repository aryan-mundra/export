package com.bnpp.export.repository;

import com.bnpp.export.entity.FormatField;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface FormatFieldRepository extends JpaRepository<FormatField, Long> {

    List<FormatField> findByTemplateIdOrderByPositionAsc(Long templateId);

    /** The columns of every list version at once, for building the whole list in one query. */
    List<FormatField> findAllByOrderByTemplateIdAscPositionAsc();

    /** The columns of some list versions (at most 1,000 ids: Oracle's limit for IN). */
    List<FormatField> findByTemplateIdInOrderByTemplateIdAscPositionAsc(Collection<Long> templateIds);
}
