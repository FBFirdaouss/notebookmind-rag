package com.notebookmind.chat;

import com.notebookmind.notebook.NotebookCleanupHook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Supprime conversations et messages lorsqu'un notebook est supprime.
 *
 * <p>Execute avant la suppression du notebook, comme les autres hooks. Aucun message ne doit
 * survivre a son notebook : une conversation orpheline exposerait un historique inutilisable.</p>
 */
@Component
public class ChatNotebookCleanup implements NotebookCleanupHook {

    private static final Logger log = LoggerFactory.getLogger(ChatNotebookCleanup.class);

    private final ConversationRepository conversationRepository;
    private final ConversationMessageRepository messageRepository;

    public ChatNotebookCleanup(ConversationRepository conversationRepository,
                               ConversationMessageRepository messageRepository) {
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
    }

    @Override
    public void beforeDelete(String ownerId, String notebookId) {
        long conversations = conversationRepository.countByNotebookId(notebookId);
        messageRepository.deleteByNotebookIdAndOwnerId(notebookId, ownerId);
        conversationRepository.deleteByNotebookIdAndOwnerId(notebookId, ownerId);
        if (conversations > 0) {
            log.info("{} conversation(s) supprimee(s) avec le notebook {}.",
                    conversations, notebookId);
        }
    }
}
