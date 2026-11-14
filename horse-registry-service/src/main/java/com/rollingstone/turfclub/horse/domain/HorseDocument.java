package com.rollingstone.turfclub.horse.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * horse_registry.horse_document. storage_uri is relative to turfclub.storage-root
 * ("horse/12/3f2a..__passport.pdf"), so the upload folder can move without touching the data.
 */
@Entity
@Table(name = "horse_document", catalog = "horse_registry")
public class HorseDocument extends AuditableEntity {

    /** Separates the random prefix from the original file name in the stored name. */
    public static final String NAME_SEPARATOR = "__";

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "horse_id", nullable = false, updatable = false)
    private Horse horse;

    @Column(name = "document_type", nullable = false, length = 60)
    private String documentType;

    @Column(name = "storage_uri", nullable = false, length = 1024)
    private String storageUri;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "sha256", length = 64)
    private String sha256;

    @Column(name = "verified_at")
    private LocalDateTime verifiedAt;

    @Column(name = "expires_on")
    private LocalDate expiresOn;

    /** Original file name, recovered from the stored name. */
    public String getFileName() {
        if (storageUri == null) {
            return "";
        }
        String name = storageUri.substring(storageUri.lastIndexOf('/') + 1);
        int sep = name.indexOf(NAME_SEPARATOR);
        return sep >= 0 ? name.substring(sep + NAME_SEPARATOR.length()) : name;
    }

    public boolean isExpired(LocalDate today) {
        return expiresOn != null && expiresOn.isBefore(today);
    }

    public boolean isExpiringWithin(LocalDate today, int days) {
        return expiresOn != null && !expiresOn.isBefore(today) && !expiresOn.isAfter(today.plusDays(days));
    }

    public Horse getHorse() { return horse; }
    public void setHorse(Horse horse) { this.horse = horse; }
    public String getDocumentType() { return documentType; }
    public void setDocumentType(String documentType) { this.documentType = documentType; }
    public String getStorageUri() { return storageUri; }
    public void setStorageUri(String storageUri) { this.storageUri = storageUri; }
    public String getSha256() { return sha256; }
    public void setSha256(String sha256) { this.sha256 = sha256; }
    public LocalDateTime getVerifiedAt() { return verifiedAt; }
    public void setVerifiedAt(LocalDateTime verifiedAt) { this.verifiedAt = verifiedAt; }
    public LocalDate getExpiresOn() { return expiresOn; }
    public void setExpiresOn(LocalDate expiresOn) { this.expiresOn = expiresOn; }
}
