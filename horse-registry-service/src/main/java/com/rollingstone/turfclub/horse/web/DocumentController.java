package com.rollingstone.turfclub.horse.web;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.common.refdata.RefDataService;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.horse.domain.HorseDocument;
import com.rollingstone.turfclub.horse.form.DocumentUploadForm;
import com.rollingstone.turfclub.horse.service.DocumentService;
import com.rollingstone.turfclub.horse.service.DocumentService.DocumentFilter;
import com.rollingstone.turfclub.horse.service.HorseService;

import jakarta.servlet.http.HttpServletResponse;

/** Horse documents: upload / download / verify / expiry on the horse record, plus the register of all documents. */
@Controller
public class DocumentController {

    private final DocumentService service;
    private final RefDataService ref;
    private final ExcelExporter excel;

    public DocumentController(DocumentService service, RefDataService ref, ExcelExporter excel) {
        this.service = service;
        this.ref = ref;
        this.excel = excel;
    }

    @PostMapping("/horses/{id}/documents")
    public String upload(@PathVariable("id") Long id, @ModelAttribute("uploadForm") DocumentUploadForm form,
                         RedirectAttributes redirect) {
        try {
            HorseDocument document = service.upload(id, form);
            redirect.addFlashAttribute("success", "Uploaded " + document.getFileName() + " (SHA-256 " + document.getSha256().substring(0, 12) + "...)");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException | UncheckedIOException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/horses/" + id + "?tab=documents";
    }

    @GetMapping("/horses/{id}/documents/{documentId}/download")
    public ResponseEntity<Resource> download(@PathVariable("id") Long id, @PathVariable("documentId") Long documentId) {
        HorseDocument document = service.get(id, documentId);
        Path path = service.resolve(document.getStorageUri());
        if (!Files.isRegularFile(path)) {
            throw new NotFoundException("The stored file for document " + documentId + " is missing");
        }
        MediaType type = MediaTypeFactory.getMediaType(document.getFileName()).orElse(MediaType.APPLICATION_OCTET_STREAM);
        return ResponseEntity.ok()
                .contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(document.getFileName()).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(new FileSystemResource(path));
    }

    @PostMapping("/horses/{id}/documents/{documentId}/verify")
    public String verify(@PathVariable("id") Long id, @PathVariable("documentId") Long documentId,
                         RedirectAttributes redirect) {
        try {
            HorseDocument document = service.verify(id, documentId);
            redirect.addFlashAttribute("success", document.getFileName() + " verified - checksum matches.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException | UncheckedIOException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/horses/" + id + "?tab=documents";
    }

    @PostMapping("/horses/{id}/documents/{documentId}/expiry")
    public String expiry(@PathVariable("id") Long id, @PathVariable("documentId") Long documentId,
                         @RequestParam(name = "expiresOn", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expiresOn,
                         @RequestParam(name = "versionNo", required = false) Long versionNo,
                         RedirectAttributes redirect) {
        try {
            HorseDocument document = service.updateExpiry(id, documentId, expiresOn, versionNo);
            redirect.addFlashAttribute("success", "Expiry of " + document.getFileName() + " set to "
                    + (expiresOn == null ? "none" : expiresOn.toString()));
        } catch (DataAccessException | IllegalArgumentException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/horses/" + id + "?tab=documents";
    }

    @PostMapping("/horses/{id}/documents/{documentId}/delete")
    public String delete(@PathVariable("id") Long id, @PathVariable("documentId") Long documentId,
                         RedirectAttributes redirect) {
        try {
            service.delete(id, documentId);
            redirect.addFlashAttribute("success", "Document deleted");
        } catch (DataAccessException | IllegalArgumentException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/horses/" + id + "?tab=documents";
    }

    @GetMapping("/documents")
    public String register(@RequestParam(name = "q", required = false) String q,
                           @RequestParam(name = "documentType", required = false) String documentType,
                           @RequestParam(name = "expiry", required = false) String expiry,
                           @RequestParam(name = "verified", required = false) Boolean verified,
                           @PageableDefault(size = 25, sort = "expiresOn") Pageable pageable, Model model) {
        DocumentFilter filter = new DocumentFilter(q, documentType, expiry, verified);
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("today", HorseService.todayUtc());
        return "horse/documents/list";
    }

    @GetMapping("/documents/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "documentType", required = false) String documentType,
                       @RequestParam(name = "expiry", required = false) String expiry,
                       @RequestParam(name = "verified", required = false) Boolean verified,
                       @PageableDefault(sort = "expiresOn") Pageable pageable,
                       HttpServletResponse response) throws IOException {
        LocalDate today = HorseService.todayUtc();
        List<ExcelColumn<HorseDocument>> columns = List.of(
                ExcelColumn.of("Registration No", (HorseDocument d) -> d.getHorse().getRegistrationNo(), 16),
                ExcelColumn.of("Horse", (HorseDocument d) -> d.getHorse().getRegisteredName(), 26),
                ExcelColumn.of("Document Type", (HorseDocument d) -> ref.label("HORSE_DOCUMENT_TYPE", d.getDocumentType()), 22),
                ExcelColumn.of("File", HorseDocument::getFileName, 34),
                ExcelColumn.of("SHA-256", HorseDocument::getSha256, 66),
                ExcelColumn.of("Verified At", HorseDocument::getVerifiedAt, 18),
                ExcelColumn.of("Expires On", HorseDocument::getExpiresOn, 12),
                ExcelColumn.of("Expired", (HorseDocument d) -> d.isExpired(today), 9),
                ExcelColumn.of("Uploaded By", HorseDocument::getCreatedBy, 16),
                ExcelColumn.of("Uploaded At", HorseDocument::getCreatedAt, 18));
        excel.export(response, "horse-documents", "Horse Documents", columns,
                service.export(new DocumentFilter(q, documentType, expiry, verified), pageable.getSort()));
    }
}
