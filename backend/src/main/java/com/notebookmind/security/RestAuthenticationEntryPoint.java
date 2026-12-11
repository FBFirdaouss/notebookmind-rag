package com.notebookmind.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.notebookmind.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.util.Objects;

/**
 * Reponse 401 au format ProblemDetail, homogene avec le reste de l'API.
 */
@Component
public class RestAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ObjectMapper objectMapper;

    public RestAuthenticationEntryPoint(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void commence(HttpServletRequest request,
                         HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        Object attribute = request.getAttribute(JwtAuthenticationFilter.AUTH_ERROR_ATTRIBUTE);
        ErrorCode code = attribute instanceof ErrorCode errorCode ? errorCode : ErrorCode.UNAUTHORIZED;

        String detail = switch (code) {
            case TOKEN_EXPIRED -> "Le jeton d'acces a expire. Utilisez le refresh token pour en obtenir un nouveau.";
            case TOKEN_INVALID -> "Le jeton d'acces est invalide.";
            default -> "Un jeton d'acces valide est requis pour cette ressource.";
        };

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), detail);
        problem.setTitle(code.title());
        problem.setType(URI.create("https://notebookmind.local/errors/" + code.typeSlug()));
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", code.name());
        problem.setProperty("traceId", Objects.requireNonNullElse(MDC.get("traceId"), "-"));

        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), problem);
    }
}
