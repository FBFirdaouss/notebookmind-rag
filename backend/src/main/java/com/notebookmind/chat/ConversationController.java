package com.notebookmind.chat;

import com.notebookmind.chat.dto.ConversationResponse;
import com.notebookmind.chat.dto.CreateConversationRequest;
import com.notebookmind.common.api.PageResponse;
import com.notebookmind.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * API des conversations d'un notebook.
 *
 * <p>Le notebook est verifie en premier : un notebook etranger renvoie 404 avant toute recherche
 * de conversation.</p>
 */
@RestController
@RequestMapping("/api/v1/notebooks/{notebookId}/conversations")
public class ConversationController {

    private final ConversationService conversationService;

    public ConversationController(ConversationService conversationService) {
        this.conversationService = conversationService;
    }

    @GetMapping
    public PageResponse<ConversationResponse> list(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable String notebookId,
            @PageableDefault(size = 20, sort = "updatedAt", direction = Sort.Direction.DESC)
            Pageable pageable) {
        return PageResponse.from(
                conversationService.list(principal.id(), notebookId, pageable),
                ConversationResponse::from);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ConversationResponse create(@AuthenticationPrincipal AuthenticatedUser principal,
                                       @PathVariable String notebookId,
                                       @Valid @RequestBody(required = false)
                                       CreateConversationRequest request) {
        return ConversationResponse.from(
                conversationService.create(principal.id(), notebookId, request));
    }

    @GetMapping("/{conversationId}")
    public ConversationResponse get(@AuthenticationPrincipal AuthenticatedUser principal,
                                    @PathVariable String notebookId,
                                    @PathVariable String conversationId) {
        return ConversationResponse.from(
                conversationService.requireOwned(principal.id(), notebookId, conversationId));
    }

    @DeleteMapping("/{conversationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthenticatedUser principal,
                       @PathVariable String notebookId,
                       @PathVariable String conversationId) {
        conversationService.delete(principal.id(), notebookId, conversationId);
    }
}
