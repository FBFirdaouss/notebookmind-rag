package com.notebookmind.document;

import com.notebookmind.security.AuthenticatedUser;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;
import java.util.List;

/**
 * API des documents d'un notebook.
 *
 * <p>Le notebook est toujours verifie avant le document : un identifiant de notebook etranger
 * renvoie 404 avant meme de chercher le document.</p>
 */
@RestController
@RequestMapping("/api/v1/notebooks/{notebookId}/documents")
public class DocumentController {

    private final DocumentService documentService;

    public DocumentController(DocumentService documentService) {
        this.documentService = documentService;
    }

    @GetMapping
    public List<DocumentResponse> list(@AuthenticationPrincipal AuthenticatedUser principal,
                                       @PathVariable String notebookId) {
        return documentService.list(principal.id(), notebookId);
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentResponse> upload(@AuthenticationPrincipal AuthenticatedUser principal,
                                                   @PathVariable String notebookId,
                                                   @RequestPart("file") MultipartFile file) {
        DocumentResponse response = documentService.upload(principal.id(), notebookId, file);
        URI location = URI.create("/api/v1/notebooks/" + notebookId + "/documents/" + response.id());
        return ResponseEntity.created(location).body(response);
    }

    @GetMapping("/{documentId}")
    public DocumentResponse get(@AuthenticationPrincipal AuthenticatedUser principal,
                                @PathVariable String notebookId,
                                @PathVariable String documentId) {
        return documentService.get(principal.id(), notebookId, documentId);
    }

    @GetMapping("/{documentId}/status")
    public DocumentStatusResponse status(@AuthenticationPrincipal AuthenticatedUser principal,
                                         @PathVariable String notebookId,
                                         @PathVariable String documentId) {
        return documentService.status(principal.id(), notebookId, documentId);
    }

    @PostMapping("/{documentId}/reindex")
    public DocumentResponse reindex(@AuthenticationPrincipal AuthenticatedUser principal,
                                    @PathVariable String notebookId,
                                    @PathVariable String documentId) {
        return documentService.reindex(principal.id(), notebookId, documentId);
    }

    @DeleteMapping("/{documentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthenticatedUser principal,
                       @PathVariable String notebookId,
                       @PathVariable String documentId) {
        documentService.delete(principal.id(), notebookId, documentId);
    }
}
