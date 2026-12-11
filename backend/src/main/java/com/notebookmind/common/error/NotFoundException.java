package com.notebookmind.common.error;

/**
 * Ressource inexistante ou non accessible pour l'utilisateur courant.
 *
 * <p>Volontairement utilisee aussi pour les acces non autorises a une ressource d'un autre
 * utilisateur : renvoyer 404 evite de reveler son existence.</p>
 */
public class NotFoundException extends AppException {

    public NotFoundException(ErrorCode code, String detail) {
        super(code, detail);
    }
}
