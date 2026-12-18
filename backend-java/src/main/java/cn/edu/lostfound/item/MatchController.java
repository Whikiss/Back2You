package cn.edu.lostfound.item;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/items")
public class MatchController {
    private final ItemRepository items;
    private final MatchingService matching;

    public MatchController(ItemRepository items, MatchingService matching) {
        this.items = items;
        this.matching = matching;
    }

    @GetMapping("/{id}/matches")
    public MatchResponse matches(@PathVariable long id) {
        if (items.findById(id).isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return matching.findMatches(id);
    }
}
