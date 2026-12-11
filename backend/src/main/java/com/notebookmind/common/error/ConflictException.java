package com.notebookmind.common.error;

/**
 * Conflit metier : limite atteinte, doublon, etat incompatible.
 */
public class ConflictException extends AppException {

    public ConflictException(ErrorCode code, String detail) {
        super(code, detail);
    }
}
