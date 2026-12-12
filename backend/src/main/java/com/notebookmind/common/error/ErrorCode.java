package com.notebookmind.common.error;

import org.springframework.http.HttpStatus;

/**
 * Catalogue des erreurs applicatives.
 *
 * <p>Chaque code porte son statut HTTP, son titre lisible et un identifiant de type stable
 * utilise dans le corps ProblemDetail (RFC 7807). Le client peut ainsi se baser sur
 * {@code code} sans parser le message.</p>
 */
public enum ErrorCode {

    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Invalid data", "validation"),
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, "Malformed request", "malformed-request"),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "Authentication required", "unauthorized"),
    FORBIDDEN(HttpStatus.FORBIDDEN, "Access denied", "forbidden"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "Resource not found", "not-found"),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "Method not allowed", "method-not-allowed"),
    CONFLICT(HttpStatus.CONFLICT, "Resource conflict", "conflict"),
    FILE_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE, "File too large", "file-too-large"),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Unsupported format", "unsupported-media-type"),
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "Too many requests", "rate-limited"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Internal error", "internal-error"),
    SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Service unavailable", "service-unavailable"),

    // Authentification et comptes
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Invalid credentials", "invalid-credentials"),
    TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "Token expired", "token-expired"),
    TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "Invalid token", "token-invalid"),
    EMAIL_ALREADY_USED(HttpStatus.CONFLICT, "Email already used", "email-already-used"),
    USER_NOT_FOUND(HttpStatus.NOT_FOUND, "Account not found", "user-not-found"),

    // Notebooks et documents
    NOTEBOOK_NOT_FOUND(HttpStatus.NOT_FOUND, "Notebook not found", "notebook-not-found"),
    DOCUMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "Document not found", "document-not-found"),
    CONVERSATION_NOT_FOUND(HttpStatus.NOT_FOUND, "Conversation not found", "conversation-not-found"),
    MESSAGE_NOT_FOUND(HttpStatus.NOT_FOUND, "Message not found", "message-not-found"),
    DOCUMENT_LIMIT_REACHED(HttpStatus.CONFLICT, "Document limit reached", "document-limit"),
    DUPLICATE_DOCUMENT(HttpStatus.CONFLICT, "Document already imported", "duplicate-document"),
    DOCUMENT_BUSY(HttpStatus.CONFLICT, "Document being processed", "document-busy"),
    CONVERSATION_BUSY(HttpStatus.CONFLICT, "Conversation being processed", "conversation-busy"),
    DOCUMENT_NOT_READY(HttpStatus.CONFLICT, "Document not ready", "document-not-ready"),
    EMBEDDING_MODEL_MISMATCH(HttpStatus.CONFLICT, "Incompatible embedding model", "embedding-model-mismatch"),
    GRAPH_NOT_INDEXED(HttpStatus.CONFLICT, "Graph not indexed", "graph-not-indexed"),
    GRAPH_ENTITY_NOT_FOUND(HttpStatus.NOT_FOUND, "Entity not found", "graph-entity-not-found"),
    GRAPH_EXTRACTION_FAILED(HttpStatus.UNPROCESSABLE_ENTITY, "Graph extraction failed", "graph-extraction-failed"),

    // IA
    NO_GROUNDED_ANSWER(HttpStatus.UNPROCESSABLE_ENTITY, "Ungrounded response", "no-grounded-answer"),
    AI_PROVIDER_ERROR(HttpStatus.BAD_GATEWAY, "AI provider error", "ai-provider-error"),
    AI_QUOTA_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "AI quota exceeded", "ai-quota-exceeded");

    private final HttpStatus status;
    private final String title;
    private final String typeSlug;

    ErrorCode(HttpStatus status, String title, String typeSlug) {
        this.status = status;
        this.title = title;
        this.typeSlug = typeSlug;
    }

    public HttpStatus status() {
        return status;
    }

    public String title() {
        return title;
    }

    public String typeSlug() {
        return typeSlug;
    }
}
