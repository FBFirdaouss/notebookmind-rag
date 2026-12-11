package com.notebookmind.common.error;

import java.util.List;

/**
 * Exception metier portant un {@link ErrorCode} et un message destine au client.
 *
 * <p>Le message de detail ne doit jamais contenir d'information sensible : il est renvoye
 * tel quel dans la reponse HTTP.</p>
 */
public class AppException extends RuntimeException {

    private final ErrorCode code;
    private final List<FieldViolation> violations;

    public AppException(ErrorCode code, String detail) {
        this(code, detail, List.of());
    }

    public AppException(ErrorCode code, String detail, List<FieldViolation> violations) {
        super(detail);
        this.code = code;
        this.violations = List.copyOf(violations);
    }

    public ErrorCode code() {
        return code;
    }

    public List<FieldViolation> violations() {
        return violations;
    }
}
