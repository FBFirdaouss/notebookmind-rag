package com.notebookmind.common.error;

/**
 * Operation explicitement interdite pour l'utilisateur authentifie.
 */
public class ForbiddenException extends AppException {

    public ForbiddenException(ErrorCode code, String detail) {
        super(code, detail);
    }
}
