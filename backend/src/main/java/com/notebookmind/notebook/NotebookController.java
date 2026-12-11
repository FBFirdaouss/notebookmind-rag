package com.notebookmind.notebook;

import com.notebookmind.common.api.PageResponse;
import com.notebookmind.notebook.dto.CreateNotebookRequest;
import com.notebookmind.notebook.dto.UpdateNotebookRequest;
import com.notebookmind.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * API des notebooks de l'utilisateur connecte.
 *
 * <p>Aucun endpoint n'accepte d'identifiant de proprietaire : il est toujours derive du JWT.
 * Les notebooks d'autres comptes sont invisibles (404).</p>
 */
@RestController
@RequestMapping("/api/v1/notebooks")
public class NotebookController {

    private final NotebookService notebookService;

    public NotebookController(NotebookService notebookService) {
        this.notebookService = notebookService;
    }

    @GetMapping
    public PageResponse<NotebookResponse> list(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PageableDefault(size = 20, sort = "updatedAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return PageResponse.from(
                notebookService.list(principal.id(), pageable),
                notebook -> NotebookResponse.from(notebook, notebookService.maxDocumentsPerNotebook()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public NotebookResponse create(@AuthenticationPrincipal AuthenticatedUser principal,
                                   @Valid @RequestBody CreateNotebookRequest request) {
        Notebook notebook = notebookService.create(principal.id(), request);
        return NotebookResponse.from(notebook, notebookService.maxDocumentsPerNotebook());
    }

    @GetMapping("/{notebookId}")
    public NotebookResponse get(@AuthenticationPrincipal AuthenticatedUser principal,
                                @PathVariable String notebookId) {
        Notebook notebook = notebookService.requireOwned(principal.id(), notebookId);
        return NotebookResponse.from(notebook, notebookService.maxDocumentsPerNotebook());
    }

    @PatchMapping("/{notebookId}")
    public NotebookResponse update(@AuthenticationPrincipal AuthenticatedUser principal,
                                   @PathVariable String notebookId,
                                   @Valid @RequestBody UpdateNotebookRequest request) {
        Notebook notebook = notebookService.update(principal.id(), notebookId, request);
        return NotebookResponse.from(notebook, notebookService.maxDocumentsPerNotebook());
    }

    @DeleteMapping("/{notebookId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthenticatedUser principal,
                       @PathVariable String notebookId) {
        notebookService.delete(principal.id(), notebookId);
    }

    @GetMapping("/{notebookId}/stats")
    public NotebookStatsResponse stats(@AuthenticationPrincipal AuthenticatedUser principal,
                                       @PathVariable String notebookId) {
        return notebookService.stats(principal.id(), notebookId);
    }
}
