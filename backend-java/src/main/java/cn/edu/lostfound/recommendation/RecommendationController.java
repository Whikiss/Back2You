package cn.edu.lostfound.recommendation;

import cn.edu.lostfound.auth.AccountPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class RecommendationController {
    private final RecommendationService recommendations;

    public RecommendationController(RecommendationService recommendations) {
        this.recommendations = recommendations;
    }

    @PostMapping("/events")
    public RecommendationService.EventResponse record(
            @AuthenticationPrincipal AccountPrincipal account,
            @RequestBody RecommendationService.EventRequest request) {
        return recommendations.record(account.id(), request);
    }

    @GetMapping("/recommendations")
    public RecommendationService.RecommendationResponse list(
            @AuthenticationPrincipal AccountPrincipal account,
            @RequestParam(defaultValue = "6") int limit) {
        return recommendations.recommend(account.id(), limit);
    }
}
