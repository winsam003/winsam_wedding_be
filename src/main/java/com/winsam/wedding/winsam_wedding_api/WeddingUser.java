package com.winsam.wedding.winsam_wedding_api;

import jakarta.persistence.*;

@Entity
@Table(name = "wedding_users")
class WeddingUser {
    @Id
    Integer id;

    @Column(nullable = false, unique = true, length = 50)
    String username;

    @Column(nullable = false, length = 10)
    String role;

    @Column(nullable = false, columnDefinition = "bytea")
    byte[] passwordHash;
}
