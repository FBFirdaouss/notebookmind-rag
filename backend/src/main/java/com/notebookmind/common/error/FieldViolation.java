package com.notebookmind.common.error;

/**
 * Violation d'un champ de requete, exposee dans le corps ProblemDetail.
 */
public record FieldViolation(String field, String message) {
}
