package com.rollingstone.turfclub.horse.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import com.rollingstone.turfclub.common.config.TurfClubProperties;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.refdata.RefDataService;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.horse.domain.Horse;
import com.rollingstone.turfclub.horse.domain.HorseDocument;
import com.rollingstone.turfclub.horse.form.DocumentUploadForm;
import com.rollingstone.turfclub.horse.repository.HorseDocumentRepository;
import com.rollingstone.turfclub.horse.repository.HorseRepository;

/**
 * Horse documents on disk under {@code <turfclub.storage-root>/horse/<horseId>/}.
 * The SHA-256 is computed while the upload is written; "Verify" re-reads the file and compares,
 * so a replaced or corrupted file is detected. A file written by a transaction that rolls back is
 * deleted again; a document deleted in the UI has its file removed after the commit.
 */
@Service
@Transactional(readOnly = true)
public class DocumentService {

    private static final Logger log = LoggerFactory.getLogger(DocumentService.class);
    private static final String MODULE_FOLDER = "horse";
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
            "pdf", "jpg", "jpeg", "png", "gif", "tif", "tiff", "heic", "doc", "docx", "xls", "xlsx", "txt", "csv");

    /** Grid filter: expiry = EXPIRED | 30 | 90 (days) | NONE; verified true/false. */
    public record DocumentFilter(String q, String documentType, String expiry, Boolean verified) {
    }

    private final HorseDocumentRepository repository;
    private final HorseRepository horseRepository;
    private final RefDataService ref;
    private final TurfClubProperties properties;

    public DocumentService(HorseDocumentRepository repository, HorseRepository horseRepository, RefDataService ref,
                           TurfClubProperties properties) {
        this.repository = repository;
        this.horseRepository = horseRepository;
        this.ref = ref;
        this.properties = properties;
    }

    public List<HorseDocument> ofHorse(Long horseId) {
        return repository.findByHorseIdOrderByDocumentTypeAscIdDesc(horseId);
    }

    public Page<HorseDocument> search(DocumentFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<HorseDocument> export(DocumentFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public HorseDocument get(Long horseId, Long documentId) {
        HorseDocument document = repository.findById(documentId)
                .orElseThrow(() -> new NotFoundException("Document " + documentId));
        if (!document.getHorse().getId().equals(horseId)) {
            throw new NotFoundException("Document " + documentId);
        }
        return document;
    }

    @Transactional
    public HorseDocument upload(Long horseId, DocumentUploadForm form) {
        Horse horse = horseRepository.findById(horseId).orElseThrow(() -> new NotFoundException("Horse " + horseId));
        MultipartFile file = form.getFile();
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Choose a file to upload.");
        }
        if (!ref.isValidKey("HORSE_DOCUMENT_TYPE", form.getDocumentType())) {
            throw new IllegalArgumentException("Unknown document type " + form.getDocumentType() + ".");
        }
        String original = safeFileName(file.getOriginalFilename());
        String extension = original.contains(".") ? original.substring(original.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new IllegalArgumentException("File type ." + extension + " is not allowed. Allowed: " + String.join(", ", ALLOWED_EXTENSIONS.stream().sorted().toList()) + ".");
        }
        String relative = MODULE_FOLDER + "/" + horseId + "/" + UUID.randomUUID().toString().replace("-", "")
                + HorseDocument.NAME_SEPARATOR + original;
        if (relative.length() > 1024) {
            throw new IllegalArgumentException("File name is too long.");
        }
        Path target = resolve(relative);
        String sha256;
        try {
            Files.createDirectories(target.getParent());
            MessageDigest digest = sha256Digest();
            try (InputStream in = new DigestInputStream(file.getInputStream(), digest);
                 OutputStream out = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW)) {
                in.transferTo(out);
            }
            sha256 = HexFormat.of().formatHex(digest.digest());
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not store the file: " + ex.getMessage(), ex);
        }
        deleteFileIfRolledBack(target);

        HorseDocument document = new HorseDocument();
        document.setHorse(horse);
        document.setDocumentType(form.getDocumentType());
        document.setStorageUri(relative);
        document.setSha256(sha256);
        document.setExpiresOn(form.getExpiresOn());
        return repository.save(document);
    }

    /** Re-hashes the stored file; stamps verified_at when it matches the recorded SHA-256. */
    @Transactional
    public HorseDocument verify(Long horseId, Long documentId) {
        HorseDocument document = get(horseId, documentId);
        Path path = resolve(document.getStorageUri());
        if (!Files.isRegularFile(path)) {
            throw new IllegalStateException("The stored file is missing: " + document.getFileName());
        }
        String actual = hash(path);
        if (!actual.equalsIgnoreCase(document.getSha256())) {
            document.setVerifiedAt(null);
            repository.save(document);
            throw new IllegalStateException("Checksum mismatch - the stored file has changed since upload. "
                    + "Recorded " + abbreviate(document.getSha256()) + ", found " + abbreviate(actual) + ".");
        }
        document.setVerifiedAt(HorseService.nowUtc());
        return repository.save(document);
    }

    @Transactional
    public HorseDocument updateExpiry(Long horseId, Long documentId, LocalDate expiresOn, Long expectedVersion) {
        HorseDocument document = get(horseId, documentId);
        document.assertVersion(expectedVersion);
        document.setExpiresOn(expiresOn);
        return repository.save(document);
    }

    @Transactional
    public void delete(Long horseId, Long documentId) {
        HorseDocument document = get(horseId, documentId);
        Path path = resolve(document.getStorageUri());
        repository.delete(document);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ex) {
                    log.warn("Could not delete {}: {}", path, ex.getMessage());
                }
            }
        });
    }

    /** Absolute path of a stored document, refusing anything outside the storage root. */
    public Path resolve(String relative) {
        Path root = storageRoot();
        Path path = root.resolve(relative).normalize();
        if (!path.startsWith(root)) {
            throw new IllegalArgumentException("Invalid document path.");
        }
        return path;
    }

    private Path storageRoot() {
        return Paths.get(properties.getStorageRoot()).toAbsolutePath().normalize();
    }

    private static void deleteFileIfRolledBack(Path target) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != TransactionSynchronization.STATUS_COMMITTED) {
                    try {
                        Files.deleteIfExists(target);
                    } catch (IOException ex) {
                        log.warn("Could not remove orphaned upload {}: {}", target, ex.getMessage());
                    }
                }
            }
        });
    }

    static String safeFileName(String name) {
        String base = name == null ? "" : name.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1);
        base = base.replaceAll("[^A-Za-z0-9._-]", "_").replaceAll("_+", "_");
        while (base.startsWith(".")) {
            base = base.substring(1);
        }
        if (base.isBlank()) {
            base = "document";
        }
        return base.length() > 120 ? base.substring(base.length() - 120) : base;
    }

    private static String hash(Path path) {
        MessageDigest digest = sha256Digest();
        try (InputStream in = new DigestInputStream(Files.newInputStream(path), digest)) {
            in.transferTo(OutputStream.nullOutputStream());
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not read " + path.getFileName() + ": " + ex.getMessage(), ex);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static MessageDigest sha256Digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String abbreviate(String sha) {
        return sha == null ? "none" : sha.substring(0, Math.min(12, sha.length())) + "...";
    }

    private Specification<HorseDocument> spec(DocumentFilter f) {
        LocalDate today = HorseService.todayUtc();
        Specification<HorseDocument> spec = Specs.<HorseDocument>all()
                .and(Specs.containsAny(f.q(), "horse.registeredName", "horse.registrationNo", "storageUri"))
                .and(Specs.equal("documentType", f.documentType()))
                .and(Specs.isNull("verifiedAt", f.verified() == null ? null : !f.verified()));
        if ("EXPIRED".equals(f.expiry())) {
            spec = spec.and((root, query, cb) -> cb.lessThan(root.<LocalDate>get("expiresOn"), today));
        } else if ("30".equals(f.expiry()) || "90".equals(f.expiry())) {
            LocalDate until = today.plusDays(Long.parseLong(f.expiry()));
            spec = spec.and((root, query, cb) -> cb.between(root.<LocalDate>get("expiresOn"), today, until));
        } else if ("NONE".equals(f.expiry())) {
            spec = spec.and((root, query, cb) -> cb.isNull(root.get("expiresOn")));
        }
        return spec;
    }
}
