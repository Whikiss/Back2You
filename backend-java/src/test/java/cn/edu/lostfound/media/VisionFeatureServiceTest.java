package cn.edu.lostfound.media;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class VisionFeatureServiceTest {
    private final ObjectMapper mapper=new ObjectMapper();

    @Test
    void parsesFencedQwenJsonIntoBoundedPublicFeatures() throws Exception {
        String content="""
                ```json
                {"objectType":"头戴式耳机","colors":["黑色"],"materials":["塑料"],"brand":"",
                 "shape":"弧形头梁","features":["左耳罩磨损","黑色耳垫"],"caption":"黑色头戴式耳机，左侧有磨损"}
                ```
                """;
        String response=mapper.writeValueAsString(Map.of("choices",
                List.of(Map.of("message",Map.of("content",content)))));
        var parsed=QwenVisionResponse.parse(mapper,response);
        assertEquals("头戴式耳机",parsed.get("objectType"));
        assertEquals("黑色",((java.util.List<?>)parsed.get("colors")).getFirst());
        assertEquals("黑色头戴式耳机，左侧有磨损",parsed.get("caption"));
    }

    @Test
    void rejectsResponseWithoutUsableVisionContent() {
        String response="{\"choices\":[{\"message\":{\"content\":\"not json\"}}]}";
        assertThrows(IllegalArgumentException.class,()->QwenVisionResponse.parse(mapper,response));
    }

    @Test
    void disabledProviderDoesNotQueueWorkWithoutApiKey() {
        var service=new VisionFeatureService(new JdbcTemplate(),mapper,"uploads","","http://localhost","qwen-vl-plus",true);
        assertFalse(service.enabled());
        assertEquals(0,service.processPending(2));
    }
}
