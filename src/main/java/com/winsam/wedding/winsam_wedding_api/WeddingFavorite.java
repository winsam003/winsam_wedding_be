package com.winsam.wedding.winsam_wedding_api;

import jakarta.persistence.*;

import java.io.Serializable;

@Entity
@IdClass(WeddingFavorite.Key.class)
@Table(name = "wedding_favorites")
class WeddingFavorite {
    @Id
    @Column(name = "owner_id")
    Integer ownerId;

    @Id
    @Column(name = "vendor_id")
    Long vendorId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vendor_id", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "wedding_favorites_vendor_id_fkey"))
    WeddingVendor vendor;

    record Key(Integer ownerId, Long vendorId) implements Serializable {}
}
