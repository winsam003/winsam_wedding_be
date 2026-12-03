package com.winsam.wedding.winsam_wedding_api;

import jakarta.persistence.*;

import java.util.Map;
import org.hibernate.annotations.Check;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "wedding_personal")
@Check(name = "wedding_personal_kind_check", constraints = "kind in ('tasks', 'budget-items')")
class WeddingPersonalItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @Column(name = "owner_id", nullable = false)
    Integer ownerId;

    @Column(nullable = false, columnDefinition = "text")
    String kind;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    Map<String, Object> body;
}
