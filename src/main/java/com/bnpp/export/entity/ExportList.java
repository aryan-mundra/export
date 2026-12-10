package com.bnpp.export.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * A list: one row per list, whatever its number of versions. Its id is the family id of its versions
 * ({@link FormatTemplate}), of the subscribers that receive it and of its data versions. Its row is locked while a
 * version of the list is saved, approved or taken, so those never run twice at once for one list.
 */
@Data
@Entity
@Table(name = "ver_export_list")
public class ExportList {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Unique whatever its case; kept as first written. */
    @Column(nullable = false)
    private String name;

    private LocalDateTime createdAt;
}
