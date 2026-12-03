package com.winsam.wedding.winsam_wedding_api;

import jakarta.persistence.*;

@Entity
@Table(name = "wedding_demo_seed")
class WeddingDemoSeed {
    @Id
    @Column(columnDefinition = "text")
    String name;
}
