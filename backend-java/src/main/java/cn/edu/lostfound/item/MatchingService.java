package cn.edu.lostfound.item;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import cn.edu.lostfound.media.VisionFeatureService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Service
public class MatchingService {
    public static final String ALGORITHM_VERSION = "hybrid-semantic-v3";
    private static final Logger log = LoggerFactory.getLogger(MatchingService.class);
    private final ItemRepository items;
    private final VisionFeatureService vision;
    private final RestClient client;

    public MatchingService(ItemRepository items, @Value("${algorithm-service.base-url:http://localhost:8001}") String baseUrl,
            VisionFeatureService vision) {
        var requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(2));
        requestFactory.setReadTimeout(Duration.ofSeconds(4));
        this.items = items;
        this.vision = vision;
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
    }

    public MatchResponse findMatches(long id) {
        ItemResponse reference = items.findById(id).orElseThrow();
        List<ItemResponse> candidates = items.findOpenOppositeType(reference.type(), id);
        if (candidates.isEmpty()) return new MatchResponse(id, true, ALGORITHM_VERSION, List.of());

        var request = Map.of("reference", algorithmItem(reference),
                "candidates", candidates.stream().map(this::algorithmItem).toList(), "limit", 20);
        try {
            AlgorithmResponse response = client.post().uri("/internal/v1/matches")
                    .body(request).retrieve().body(AlgorithmResponse.class);
            if (response == null || response.matches() == null) {
                return new MatchResponse(id, false, null, List.of());
            }
            Map<Long, ItemResponse> byId = candidates.stream()
                    .collect(Collectors.toMap(ItemResponse::id, item -> item));
            List<MatchResponse.Candidate> matches = response.matches().stream()
                    .filter(match -> match != null && byId.containsKey(match.candidateId())
                            && Double.isFinite(match.score()) && match.score() >= 0 && match.score() <= 1
                            && match.reasons() != null && match.signals() != null)
                    .map(match -> new MatchResponse.Candidate(byId.get(match.candidateId()),
                            match.score(), match.reasons(), match.signals()))
                    .toList();
            return new MatchResponse(id, true, response.algorithmVersion(), matches);
        } catch (RestClientException exception) {
            log.warn("Matching service request failed for item {}: {}", id, exception.getClass().getSimpleName());
            return new MatchResponse(id, false, null, List.of());
        }
    }

    private Map<String, Object> algorithmItem(ItemResponse item) {
        Map<String, Object> result = new HashMap<>();
        result.put("id", item.id());
        result.put("type", item.type().name());
        result.put("title", item.title());
        result.put("description", item.description());
        result.put("category", item.category());
        result.put("location", item.location());
        result.put("occurredAt", item.occurredAt() == null ? null : item.occurredAt().toString());
        result.put("createdAt", item.createdAt().toString());
        result.put("vision", vision.features(item.id()));
        return result;
    }

    private record AlgorithmResponse(String algorithmVersion, List<AlgorithmMatch> matches) {}
    private record AlgorithmMatch(long candidateId, double score, List<String> reasons,
            Map<String, Double> signals) {}
}
