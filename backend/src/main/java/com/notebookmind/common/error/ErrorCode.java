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

    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Donnees invalides", "validation"),
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, "Requete mal formee", "malformed-request"),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "Authentification requise", "unauthorized"),
    FORBIDDEN(HttpStatus.FORBIDDEN, "Acces refuse", "forbidden"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "Ressource introuvable", "not-found"),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "Methode non autorisee", "method-not-allowed"),
    CONFLICT(HttpStatus.CONFLICT, "Conflit de ressource", "conflict"),
    FILE_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE, "Fichier trop volumineux", "file-too-large"),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Format non supporte", "unsupported-media-type"),
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "Trop de requetes", "rate-limited"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Erreur interne", "internal-error"),
    SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Service indisponible", "service-unavailable"),

    // Authentification et comptes
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Identifiants invalides", "invalid-credentials"),
    TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "Jeton expire", "token-expired"),
    TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "Jeton invalide", "token-invalid"),
    EMAIL_ALREADY_USED(HttpStatus.CONFLICT, "Email deja utilise", "email-already-used"),
    USER_NOT_FOUND(HttpStatus.NOT_FOUND, "Compte introuvable", "user-not-found"),

    // Notebooks et documents
    NOTEBOOK_NOT_FOUND(HttpStatus.NOT_FOUND, "Notebook introuvable", "notebook-not-found"),
    DOCUMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "Document introuvable", "document-not-found"),
    CONVERSATION_NOT_FOUND(HttpStatus.NOT_FOUND, "Conversation introuvable", "conversation-not-found"),
    MESSAGE_NOT_FOUND(HttpStatus.NOT_FOUND, "Message introuvable", "message-not-found"),
    DOCUMENT_LIMIT_REACHED(HttpStatus.CONFLICT, "Limite de documents atteinte", "document-limit"),
    DUPLICATE_DOCUMENT(HttpStatus.CONFLICT, "Document deja importe", "duplicate-document"),
    DOCUMENT_BUSY(HttpStatus.CONFLICT, "Document en cours de traitement", "document-busy"),
    CONVERSATION_BUSY(HttpStatus.CONFLICT, "Conversation en cours de traitement", "conversation-busy"),
    DOCUMENT_NOT_READY(HttpStatus.CONFLICT, "Document non pret", "document-not-ready"),
    EMBEDDING_MODEL_MISMATCH(HttpStatus.CONFLICT, "Modele d'embeddings incompatible", "embedding-model-mismatch"),
    GRAPH_NOT_INDEXED(HttpStatus.CONFLICT, "Graphe non indexe", "graph-not-indexed"),
    GRAPH_ENTITY_NOT_FOUND(HttpStatus.NOT_FOUND, "Entite introuvable", "graph-entity-not-found"),
    GRAPH_EXTRACTION_FAILED(HttpStatus.UNPROCESSABLE_ENTITY, "Extraction du graphe impossible", "graph-extraction-failed"),

    // IA
    NO_GROUNDED_ANSWER(HttpStatus.UNPROCESSABLE_ENTITY, "Reponse non fondee", "no-grounded-answer"),
    AI_PROVIDER_ERROR(HttpStatus.BAD_GATEWAY, "Erreur du fournisseur IA", "ai-provider-error"),
    AI_QUOTA_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "Quota IA depasse", "ai-quota-exceeded");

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
