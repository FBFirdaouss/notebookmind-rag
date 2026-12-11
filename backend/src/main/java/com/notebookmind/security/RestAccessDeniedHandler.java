package com.notebookmind.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.notebookmind.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.util.Objects;

/**
 * Reponse 403 au format ProblemDetail.
 */
@Component
public class RestAccessDeniedHandler implements AccessDeniedHandler {

    private final ObjectMapper objectMapper;

    public RestAccessDeniedHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void handle(HttpServletRequest request,
                       HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                ErrorCode.FORBIDDEN.status(),
                "Vous n'avez pas les droits necessaires pour cette operation.");
        problem.setTitle(ErrorCode.FORBIDDEN.title());
        problem.setType(URI.create("https://notebookmind.local/errors/" + ErrorCode.FORBIDDEN.typeSlug()));
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", ErrorCode.FORBIDDEN.name());
        problem.setProperty("traceId", Objects.requireNonNullElse(MDC.get("traceId"), "-"));

        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), problem);
    }
}
