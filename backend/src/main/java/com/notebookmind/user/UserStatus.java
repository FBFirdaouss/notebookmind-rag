package com.notebookmind.user;

/**
 * Etat du compte. Un compte desactive ne peut plus se connecter ni rafraichir ses jetons.
 */
public enum UserStatus {
    ACTIVE,
    DISABLED
}
