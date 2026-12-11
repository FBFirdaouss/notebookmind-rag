package com.notebookmind.rag;

import com.notebookmind.rag.dto.CompareRetrievalRequest;
import com.notebookmind.rag.dto.RetrievalComparisonResponse;
import com.notebookmind.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * API de comparaison des trois modes de retrieval pour une question.
 *
 * <p>Repond de facon synchrone car aucune generation LLM n'est declenchee : seuls les passages,
 * faits et latences de retrieval sont renvoyes. La generation comparable reste le chat
 * asynchrone, mode par mode.</p>
 */
@RestController
@RequestMapping("/api/v1/notebooks/{notebookId}/retrieval")
public class RetrievalComparisonController {

    private final RetrievalComparisonService comparisonService;

    public RetrievalComparisonController(RetrievalComparisonService comparisonService) {
        this.comparisonService = comparisonService;
    }

    @PostMapping("/compare")
    public RetrievalComparisonResponse compare(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable String notebookId,
            @Valid @RequestBody CompareRetrievalRequest request) {
        return comparisonService.compare(principal.id(), notebookId, request.question());
    }
}
