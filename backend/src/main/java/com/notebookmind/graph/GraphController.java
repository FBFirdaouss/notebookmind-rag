package com.notebookmind.graph;

import com.notebookmind.graph.dto.GraphNeighborhoodResponse;
import com.notebookmind.graph.dto.GraphResponse;
import com.notebookmind.graph.dto.GraphSearchResponse;
import com.notebookmind.security.AuthenticatedUser;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * API d'exploration du graphe de connaissances d'un notebook.
 *
 * <p>Le notebook est toujours verifie avant toute lecture : un notebook etranger renvoie 404,
 * jamais 403. La reindexation renvoie {@code 202 Accepted} : le traitement est asynchrone et le
 * client suit l'avancement via {@code GET .../graph}.</p>
 */
@RestController
@RequestMapping("/api/v1/notebooks/{notebookId}/graph")
public class GraphController {

    private final GraphQueryService graphQueryService;

    public GraphController(GraphQueryService graphQueryService) {
        this.graphQueryService = graphQueryService;
    }

    @GetMapping
    public GraphResponse overview(@AuthenticationPrincipal AuthenticatedUser principal,
                                  @PathVariable String notebookId) {
        return graphQueryService.overview(principal.id(), notebookId);
    }

    @GetMapping("/search")
    public GraphSearchResponse search(@AuthenticationPrincipal AuthenticatedUser principal,
                                      @PathVariable String notebookId,
                                      @RequestParam("q") String query) {
        return graphQueryService.search(principal.id(), notebookId, query);
    }

    @GetMapping("/entities/{entityId}")
    public GraphNeighborhoodResponse neighborhood(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable String notebookId,
            @PathVariable String entityId,
            @RequestParam(name = "depth", defaultValue = "2") int depth) {
        return graphQueryService.neighborhood(principal.id(), notebookId, entityId, depth);
    }

    @PostMapping("/reindex")
    public ResponseEntity<GraphResponse> reindex(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable String notebookId) {
        return ResponseEntity.accepted()
                .body(graphQueryService.reindex(principal.id(), notebookId));
    }
}
