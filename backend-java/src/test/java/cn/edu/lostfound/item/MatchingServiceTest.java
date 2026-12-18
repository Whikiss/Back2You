package cn.edu.lostfound.item;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import com.sun.net.httpserver.HttpServer;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class MatchingServiceTest {
    private ItemResponse item(long id,ItemType type) {
        return new ItemResponse(id,type,"OPEN","Bottle","Blue loop","Cup","Library",null,LocalDateTime.of(2026,12,18,12,30));
    }

    @Test
    void serializesIsoDatesAndAcceptsOnlyKnownCandidates() throws Exception {
        var items=mock(ItemRepository.class);
        when(items.findById(1)).thenReturn(Optional.of(item(1,ItemType.LOST)));
        when(items.findOpenOppositeType(ItemType.LOST,1)).thenReturn(List.of(item(2,ItemType.FOUND)));
        var captured=new AtomicReference<String>();
        HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/internal/v1/matches",exchange->{
            captured.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
            byte[] response=("""
                {"algorithmVersion":"test","matches":[
                  {"candidateId":2,"score":0.9,"reasons":["Same kind"],"signals":{"kind":1.0}},
                  {"candidateId":999,"score":0.9,"reasons":[],"signals":{}}]}
                """).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type","application/json");
            exchange.sendResponseHeaders(200,response.length);
            exchange.getResponseBody().write(response);exchange.close();
        });
        server.start();
        try {
            var service=new MatchingService(items,"http://127.0.0.1:"+server.getAddress().getPort(),
                    mock(cn.edu.lostfound.media.VisionFeatureService.class));
            var result=service.findMatches(1);
            assertTrue(result.available());assertEquals(1,result.matches().size());
            var request=new ObjectMapper().readTree(captured.get());
            assertTrue(request.at("/reference/createdAt").isTextual());
            assertTrue(request.at("/reference/occurredAt").isNull());
            assertFalse(request.at("/reference").has("ownerId"));
            assertFalse(request.at("/reference").has("proofText"));
        } finally { server.stop(0); }
    }

    @Test
    void failedAlgorithmDoesNotFailBusinessEndpoint() {
        var items=mock(ItemRepository.class);
        when(items.findById(1)).thenReturn(Optional.of(item(1,ItemType.LOST)));
        when(items.findOpenOppositeType(ItemType.LOST,1)).thenReturn(List.of(item(2,ItemType.FOUND)));
        var result=new MatchingService(items,"http://127.0.0.1:1",
                mock(cn.edu.lostfound.media.VisionFeatureService.class)).findMatches(1);
        assertFalse(result.available());assertTrue(result.matches().isEmpty());
    }
}

