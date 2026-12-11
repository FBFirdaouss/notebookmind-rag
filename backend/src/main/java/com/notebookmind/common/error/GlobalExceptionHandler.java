package com.notebookmind.common.error;

import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.List;
import java.util.Objects;

/**
 * Traduction centralisee des exceptions en reponses ProblemDetail (RFC 7807).
 *
 * <p>Aucune stack trace ni message interne n'est expose pour les erreurs 5xx. Un traceId
 * est joint a chaque reponse pour correler le rapport utilisateur et les logs serveur.</p>
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String TYPE_BASE = "https://notebookmind.local/errors/";

    @ExceptionHandler(AppException.class)
    public ResponseEntity<ProblemDetail> handleAppException(AppException exception, HttpServletRequest request) {
        ProblemDetail problem = buildProblem(
                exception.code(),
                exception.getMessage(),
                request,
                exception.violations());
        log.debug("Erreur metier {} sur {} : {}", exception.code(), request.getRequestURI(), exception.getMessage());
        return ResponseEntity.status(exception.code().status()).body(problem);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleBodyValidation(MethodArgumentNotValidException exception,
                                                              HttpServletRequest request) {
        List<FieldViolation> violations = exception.getBindingResult().getFieldErrors().stream()
                .map(this::toViolation)
                .toList();
        return badRequest(ErrorCode.VALIDATION_FAILED, request, violations);
    }

    @ExceptionHandler(BindException.class)
    public ResponseEntity<ProblemDetail> handleBinding(BindException exception, HttpServletRequest request) {
        List<FieldViolation> violations = exception.getBindingResult().getFieldErrors().stream()
                .map(this::toViolation)
                .toList();
        return badRequest(ErrorCode.VALIDATION_FAILED, request, violations);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ProblemDetail> handleConstraintViolation(ConstraintViolationException exception,
                                                                   HttpServletRequest request) {
        List<FieldViolation> violations = exception.getConstraintViolations().stream()
                .map(violation -> new FieldViolation(
                        violation.getPropertyPath().toString(),
                        violation.getMessage()))
                .toList();
        return badRequest(ErrorCode.VALIDATION_FAILED, request, violations);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> handleUnreadableBody(HttpMessageNotReadableException exception,
                                                              HttpServletRequest request) {
        ProblemDetail problem = buildProblem(
                ErrorCode.MALFORMED_REQUEST,
                "Le corps de la requete est absent ou contient un JSON invalide.",
                request,
                List.of());
        return ResponseEntity.badRequest().body(problem);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ProblemDetail> handleMissingParameter(MissingServletRequestParameterException exception,
                                                                HttpServletRequest request) {
        ProblemDetail problem = buildProblem(
                ErrorCode.VALIDATION_FAILED,
                "Parametre obligatoire manquant : " + exception.getParameterName() + ".",
                request,
                List.of(new FieldViolation(exception.getParameterName(), "obligatoire")));
        return ResponseEntity.badRequest().body(problem);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ProblemDetail> handleTypeMismatch(MethodArgumentTypeMismatchException exception,
                                                            HttpServletRequest request) {
        ProblemDetail problem = buildProblem(
                ErrorCode.VALIDATION_FAILED,
                "Valeur invalide pour le parametre " + exception.getName() + ".",
                request,
                List.of(new FieldViolation(exception.getName(), "valeur invalide")));
        return ResponseEntity.badRequest().body(problem);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ProblemDetail> handleMaxUploadSize(MaxUploadSizeExceededException exception,
                                                             HttpServletRequest request) {
        ProblemDetail problem = buildProblem(
                ErrorCode.FILE_TOO_LARGE,
                "Le fichier depasse la taille maximale autorisee.",
                request,
                List.of());
        return ResponseEntity.status(ErrorCode.FILE_TOO_LARGE.status()).body(problem);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ProblemDetail> handleMethodNotSupported(HttpRequestMethodNotSupportedException exception,
                                                                  HttpServletRequest request) {
        ProblemDetail problem = buildProblem(
                ErrorCode.METHOD_NOT_ALLOWED,
                "La methode HTTP " + exception.getMethod() + " n'est pas supportee pour cette ressource.",
                request,
                List.of());
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).body(problem);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleAccessDenied(AccessDeniedException exception,
                                                            HttpServletRequest request) {
        ProblemDetail problem = buildProblem(ErrorCode.FORBIDDEN, "Acces refuse.", request, List.of());
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(problem);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ProblemDetail> handleAuthentication(AuthenticationException exception,
                                                              HttpServletRequest request) {
        ProblemDetail problem = buildProblem(ErrorCode.UNAUTHORIZED, "Authentification requise.", request, List.of());
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(problem);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ProblemDetail> handleNoResource(NoResourceFoundException exception,
                                                          HttpServletRequest request) {
        ProblemDetail problem = buildProblem(ErrorCode.NOT_FOUND, "Ressource introuvable.", request, List.of());
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(problem);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception exception, HttpServletRequest request) {
        log.error("Exception non geree [traceId={}] sur {}", currentTraceId(), request.getRequestURI(), exception);
        ProblemDetail problem = buildProblem(
                ErrorCode.INTERNAL_ERROR,
                "Une erreur interne est survenue. Contactez l'administrateur avec le traceId.",
                request,
                List.of());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(problem);
    }

    private ResponseEntity<ProblemDetail> badRequest(ErrorCode code,
                                                     HttpServletRequest request,
                                                     List<FieldViolation> violations) {
        ProblemDetail problem = buildProblem(code, "Un ou plusieurs champs sont invalides.", request, violations);
        return ResponseEntity.badRequest().body(problem);
    }

    private ProblemDetail buildProblem(ErrorCode code,
                                       String detail,
                                       HttpServletRequest request,
                                       List<FieldViolation> violations) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), detail);
        problem.setTitle(code.title());
        problem.setType(URI.create(TYPE_BASE + code.typeSlug()));
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", code.name());
        problem.setProperty("traceId", currentTraceId());
        problem.setProperty("errors", violations);
        return problem;
    }

    private FieldViolation toViolation(FieldError fieldError) {
        return new FieldViolation(fieldError.getField(), fieldError.getDefaultMessage());
    }

    private static String currentTraceId() {
        return Objects.requireNonNullElse(MDC.get("traceId"), "-");
    }
}
