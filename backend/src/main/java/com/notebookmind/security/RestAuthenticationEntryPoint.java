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
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                ErrorCode.UNAUTHORIZED.status(),
                "Un jeton d'acces valide est requis pour cette ressource.");
        problem.setTitle(ErrorCode.UNAUTHORIZED.title());
        problem.setType(URI.create("https://notebookmind.local/errors/" + ErrorCode.UNAUTHORIZED.typeSlug()));
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", ErrorCode.UNAUTHORIZED.name());
        problem.setProperty("traceId", Objects.requireNonNullElse(MDC.get("traceId"), "-"));

        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), problem);
    }
}
