package com.notebookmind;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Verifie que le contexte Spring complet demarre avec la configuration par defaut.
 *
 * <p>MongoDB est contacte paresseusement par le driver : ce test ne necessite pas de serveur
 * actif. Les tests d'integration MongoDB seront ajoutes a l'etape 3 avec un profil dedie.</p>
 */
@SpringBootTest
class NotebookMindApplicationTests {

    @Test
    void contextLoads() {
        // Le demarrage du contexte constitue l'assertion.
    }
}
