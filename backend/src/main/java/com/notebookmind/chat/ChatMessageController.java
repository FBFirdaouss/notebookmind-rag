package com.notebookmind.chat;

import com.notebookmind.chat.dto.AskQuestionRequest;
import com.notebookmind.chat.dto.AskQuestionResponse;
import com.notebookmind.chat.dto.ConversationResponse;
import com.notebookmind.chat.dto.MessageResponse;
import com.notebookmind.common.api.PageResponse;
import com.notebookmind.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * API des messages d'une conversation.
 *
 * <p>Une question renvoie immediatement {@code 202 Accepted} avec un message assistant
 * {@code PENDING} : le client suit ensuite son statut par {@code GET .../messages/{id}}. Un rejeu
 * idempotent (meme {@code clientRequestId}) renvoie {@code 200 OK} avec les memes identifiants.</p>
 */
@RestController
@RequestMapping("/api/v1/conversations/{conversationId}/messages")
public class ChatMessageController {

    private final ConversationService conversationService;

    public ChatMessageController(ConversationService conversationService) {
        this.conversationService = conversationService;
    }

    @GetMapping
    public PageResponse<MessageResponse> list(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable String conversationId,
            @PageableDefault(size = 50, sort = "createdAt", direction = Sort.Direction.ASC)
            Pageable pageable) {
        return PageResponse.from(
                conversationService.messages(principal.id(), conversationId, pageable),
                MessageResponse::from);
    }

    @GetMapping("/{messageId}")
    public MessageResponse get(@AuthenticationPrincipal AuthenticatedUser principal,
                               @PathVariable String conversationId,
                               @PathVariable String messageId) {
        return MessageResponse.from(
                conversationService.requireMessage(principal.id(), conversationId, messageId));
    }

    @PostMapping
    public ResponseEntity<AskQuestionResponse> ask(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable String conversationId,
            @Valid @RequestBody AskQuestionRequest request) {
        ConversationService.AskOutcome outcome =
                conversationService.ask(principal.id(), conversationId, request);
        AskQuestionResponse body = new AskQuestionResponse(
                ConversationResponse.from(outcome.conversation()),
                MessageResponse.from(outcome.question()),
                MessageResponse.from(outcome.answer()),
                outcome.replayed());
        HttpStatus status = outcome.replayed() ? HttpStatus.OK : HttpStatus.ACCEPTED;
        return ResponseEntity.status(status).body(body);
    }
}
