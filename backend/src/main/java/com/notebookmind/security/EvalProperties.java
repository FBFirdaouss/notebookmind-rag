package com.notebookmind.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Jeton technique reserve au service Python d'evaluation (endpoints /admin/eval).
 * La valeur est fournie par EVAL_API_TOKEN ; elle peut rester vide tant que l'etape 11
 * n'est pas activee, les endpoints correspondants n'existant pas encore.
 */
@ConfigurationProperties(prefix = "app.security.eval")
public record EvalProperties(String token) {
}
