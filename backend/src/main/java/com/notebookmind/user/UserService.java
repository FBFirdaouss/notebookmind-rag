package com.notebookmind.user;

import com.notebookmind.common.error.ErrorCode;
import com.notebookmind.common.error.NotFoundException;
import org.springframework.stereotype.Service;

/**
 * Operations de lecture sur les comptes, utilisees par les controllers et les autres modules.
 * La creation de compte et l'authentification appartiennent au module security.auth.
 */
@Service
public class UserService {

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public User requireById(String userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.USER_NOT_FOUND, "Compte introuvable."));
    }
}
