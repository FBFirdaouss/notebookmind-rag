package com.notebookmind;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * Verifie que le contexte Spring complet demarre avec la configuration de test.
 *
 * <p>MongoDB est contacte paresseusement par le driver : ce test ne necessite pas de serveur
 * actif. Les tests d'integration MongoDB sont executes par les classes *IT.</p>
 */
@SpringBootTest
@ActiveProfiles("test")
class NotebookMindApplicationTests {

    @Test
    void contextLoads() {
        // Le demarrage du contexte constitue l'assertion.
    }
}
