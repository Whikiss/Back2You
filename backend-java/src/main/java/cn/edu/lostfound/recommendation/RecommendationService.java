package cn.edu.lostfound.recommendation;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import cn.edu.lostfound.item.ItemRepository;
import cn.edu.lostfound.item.ItemResponse;

@Service
public class RecommendationService {
    private static final Set<String> EVENT_TYPES = Set.of("VIEW", "SEARCH", "CLAIM", "PUBLISH");
    private static final Set<String> STOP_TOKENS = Set.of(
            "一个", "一只", "一串", "一张", "我的", "丢失", "遗失", "捡到", "拾到", "寻物", "招领",
            "可能", "附近", "左右", "没有", "已经", "发现", "最后", "物品", "信息", "这是", "可以");
    private static final List<String> BUILDINGS = List.of(
            "校车北站", "校车南站", "一食堂", "二食堂", "三食堂", "图书馆", "教学楼", "实验楼",
            "艺术楼", "体育馆", "东操场", "西操场", "篮球场", "校医院", "活动中心", "行政楼", "宿舍");

    private final JdbcTemplate jdbc;
    private final ItemRepository items;

    public RecommendationService(JdbcTemplate jdbc, ItemRepository items) {
        this.jdbc = jdbc;
        this.items = items;
    }

    public record EventRequest(String type, Long itemId, String query) {}
    public record EventResponse(long id, String type) {}
    public record RecommendedItem(ItemResponse item, double score, List<String> reasons) {}
    public record RecommendationResponse(String strategy, int basedOnEvents, List<RecommendedItem> items) {}

    private record StoredEvent(String type, Long itemId, String query) {}

    public EventResponse record(long userId, EventRequest request) {
        if (request == null || request.type() == null) throw bad("事件类型不能为空");
        String type = request.type().trim().toUpperCase(Locale.ROOT);
        if (!EVENT_TYPES.contains(type)) throw bad("不支持的事件类型");
        Long itemId = request.itemId();
        String query = request.query() == null ? null : request.query().strip();
        if ("SEARCH".equals(type)) {
            if (query == null || query.isBlank()) throw bad("搜索事件需要关键词");
            if (query.length() > 120) throw bad("搜索关键词过长");
            itemId = null;
        } else {
            if (itemId == null) throw bad("物品事件需要物品编号");
            if (items.findById(itemId).isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            query = null;
        }
        final Long storedItem = itemId;
        final String storedQuery = query;
        var key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement(
                    "INSERT INTO user_events(user_id,event_type,item_id,search_query) VALUES (?,?,?,?)",
                    new String[] { "id" });
            statement.setLong(1, userId);
            statement.setString(2, type);
            if (storedItem == null) statement.setNull(3, java.sql.Types.BIGINT);
            else statement.setLong(3, storedItem);
            if (storedQuery == null) statement.setNull(4, java.sql.Types.VARCHAR);
            else statement.setString(4, storedQuery);
            return statement;
        }, key);
        return new EventResponse(key.getKey().longValue(), type);
    }

    public RecommendationResponse recommend(long userId, int limit) {
        if (limit < 1 || limit > 20) throw bad("limit 必须在 1 到 20 之间");
        var events = jdbc.query(
                "SELECT event_type,item_id,search_query FROM user_events WHERE user_id=? ORDER BY id DESC LIMIT 100",
                (rs, row) -> new StoredEvent(
                        rs.getString("event_type"),
                        (Long) rs.getObject("item_id", Long.class),
                        rs.getString("search_query")),
                userId);

        Map<String, Double> profile = new HashMap<>();
        Map<String, Double> locationProfile = new HashMap<>();
        List<String> searchQueries = new ArrayList<>();
        Set<Long> seenIds = new HashSet<>();
        for (StoredEvent event : events) {
            if ("SEARCH".equals(event.type()) && event.query() != null) {
                addVector(profile, textVector(event.query()), 3.0);
                searchQueries.add(event.query());
                continue;
            }
            if (event.itemId() == null) continue;
            seenIds.add(event.itemId());
            var item = items.findById(event.itemId());
            if (item.isEmpty()) continue;
            double weight = eventWeight(event.type());
            addVector(profile, textVector(item.get().title()), weight * 2.0);
            addVector(profile, textVector(item.get().description()), weight * 0.5);
            String building = building(item.get().location());
            if (building != null) locationProfile.merge(building, weight, Double::sum);
        }

        Map<Long, Long> owners = new HashMap<>();
        jdbc.query("SELECT id,owner_user_id FROM items", rs -> {
            owners.put(rs.getLong("id"), rs.getLong("owner_user_id"));
        });
        var candidates = items.findOpen().stream()
                .filter(item -> !Long.valueOf(userId).equals(owners.get(item.id())))
                .filter(item -> !seenIds.contains(item.id()))
                .toList();
        if (events.isEmpty() || profile.isEmpty()) {
            return new RecommendationResponse("COLD_START", 0,
                    candidates.stream().limit(limit)
                            .map(item -> new RecommendedItem(item, 0.0, List.of("最新发布"))).toList());
        }

        // User-based collaborative signal: similar profiles are built only from
        // public item text and opt-in behavior events, never private proof text.
        Map<Long, Map<String, Double>> otherProfiles = new HashMap<>();
        Map<Long, Map<Long, Double>> otherItems = new HashMap<>();
        jdbc.query("SELECT user_id,event_type,item_id,search_query FROM user_events "
                        + "WHERE user_id<>? ORDER BY id DESC LIMIT 5000",
                rs -> {
                    long other = rs.getLong("user_id");
                    String type = rs.getString("event_type");
                    Long itemId = (Long) rs.getObject("item_id", Long.class);
                    String query = rs.getString("search_query");
                    var vector = otherProfiles.computeIfAbsent(other, ignored -> new HashMap<>());
                    if ("SEARCH".equals(type) && query != null) {
                        addVector(vector, textVector(query), 3.0);
                        return;
                    }
                    if (itemId == null) return;
                    double weight = eventWeight(type);
                    otherItems.computeIfAbsent(other, ignored -> new HashMap<>())
                            .merge(itemId, weight, Double::sum);
                    var item = items.findById(itemId);
                    if (item.isEmpty()) return;
                    addVector(vector, textVector(item.get().title()), weight * 2.0);
                    addVector(vector, textVector(item.get().description()), weight * 0.5);
                }, userId);
        Map<Long, Double> collaborativeWeights = new HashMap<>();
        for (var entry : otherProfiles.entrySet()) {
            double similarity = cosine(profile, entry.getValue());
            if (similarity < 0.06) continue;
            for (var interacted : otherItems.getOrDefault(entry.getKey(), Map.of()).entrySet()) {
                collaborativeWeights.merge(interacted.getKey(), similarity * interacted.getValue(), Double::sum);
            }
        }
        double maxCollaborative = collaborativeWeights.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);

        List<RecommendedItem> ranked = new ArrayList<>();
        for (ItemResponse candidate : candidates) {
            Map<String, Double> vector = new HashMap<>();
            addVector(vector, textVector(candidate.title()), 1.0);
            addVector(vector, textVector(candidate.description()), 0.35);
            double semantic = cosine(profile, vector);
            String building = building(candidate.location());
            double location = building == null ? 0.0
                    : Math.min(0.22, 0.06 * locationProfile.getOrDefault(building, 0.0));
            double contentScore = Math.min(1.0, semantic * 0.82 + location);
            double collaborative = maxCollaborative > 0
                    ? collaborativeWeights.getOrDefault(candidate.id(), 0.0) / maxCollaborative : 0.0;
            double score = Math.min(1.0, contentScore * 0.78 + collaborative * 0.32);
            if (score < 0.035) continue;
            List<String> reasons = new ArrayList<>();
            if (semantic >= 0.08) reasons.add("与你近期关注的内容相似");
            String matchedQuery = searchQueries.stream()
                    .filter(query -> textSimilarity(query, candidate) >= 0.32)
                    .findFirst().orElse(null);
            if (matchedQuery != null) reasons.add("与搜索「" + matchedQuery + "」相关");
            if (location > 0) reasons.add("与你关注的地点相近");
            if (collaborative >= 0.15) reasons.add("与你兴趣相似的用户也关注了它");
            if (reasons.isEmpty()) reasons.add("根据近期行为推荐");
            ranked.add(new RecommendedItem(candidate, Math.round(score * 10000.0) / 10000.0, reasons));
        }
        ranked.sort(Comparator.comparingDouble(RecommendedItem::score).reversed()
                .thenComparingLong(row -> -row.item().id()));
        if (ranked.isEmpty()) {
            return new RecommendationResponse("LATEST_FALLBACK", events.size(),
                    candidates.stream().limit(limit)
                            .map(item -> new RecommendedItem(item, 0.0, List.of("最新发布"))).toList());
        }
        return new RecommendationResponse("BEHAVIOR", events.size(), ranked.stream().limit(limit).toList());
    }

    private static double textSimilarity(String query, ItemResponse candidate) {
        Map<String, Double> queryVector = textVector(query);
        Map<String, Double> candidateVector = new HashMap<>();
        addVector(candidateVector, textVector(candidate.title()), 1.0);
        return cosine(queryVector, candidateVector);
    }

    private static double eventWeight(String type) {
        return switch (type) {
            case "CLAIM" -> 3.0;
            case "PUBLISH" -> 1.5;
            default -> 1.0;
        };
    }

    private static Map<String, Double> textVector(String value) {
        String normalized = Normalizer.normalize(value == null ? "" : value, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT).replaceAll("[^0-9a-z\\u4e00-\\u9fff]+", "");
        Map<String, Double> vector = new HashMap<>();
        if (normalized.isEmpty()) return vector;
        if (normalized.length() == 1) {
            vector.put(normalized, 1.0);
            return vector;
        }
        for (int i = 0; i < normalized.length() - 1; i++) {
            String token = normalized.substring(i, i + 2);
            if (!STOP_TOKENS.contains(token)) vector.merge(token, 1.0, Double::sum);
        }
        return vector;
    }

    private static void addVector(Map<String, Double> target, Map<String, Double> source, double weight) {
        source.forEach((token, count) -> target.merge(token, count * weight, Double::sum));
    }

    private static double cosine(Map<String, Double> left, Map<String, Double> right) {
        if (left.isEmpty() || right.isEmpty()) return 0.0;
        double dot = 0, leftNorm = 0, rightNorm = 0;
        for (double value : left.values()) leftNorm += value * value;
        for (double value : right.values()) rightNorm += value * value;
        for (var entry : left.entrySet()) dot += entry.getValue() * right.getOrDefault(entry.getKey(), 0.0);
        if (dot == 0 || leftNorm == 0 || rightNorm == 0) return 0.0;
        return dot / Math.sqrt(leftNorm * rightNorm);
    }

    public static String building(String location) {
        if (location == null) return null;
        String text = location.replaceAll("\\s+", "");
        for (String building : BUILDINGS) {
            if (text.contains(building)) return building;
        }
        if (text.contains("北门") || text.contains("南门") || text.contains("东门") || text.contains("西门")) return "校门";
        return null;
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
