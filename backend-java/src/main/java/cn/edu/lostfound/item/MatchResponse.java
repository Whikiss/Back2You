package cn.edu.lostfound.item;

import java.util.List;
import java.util.Map;

public record MatchResponse(long referenceId, boolean available, String algorithmVersion,
        List<Candidate> matches) {
    public record Candidate(ItemResponse item, double score, List<String> reasons,
            Map<String, Double> signals) {}
}
