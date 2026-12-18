package cn.edu.lostfound;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApiIntegrationTest {

    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Autowired cn.edu.lostfound.claim.ClaimService claimService;
    @Autowired cn.edu.lostfound.item.ItemRepository itemRepository;
    @Autowired cn.edu.lostfound.notification.NotificationService notifications;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactionManager;

    @org.junit.jupiter.api.BeforeEach
    void clearDatabase() {
        for(String table:new String[]{"audit_logs","reports","user_events","match_jobs","notifications","item_vision_features","item_images","claims","items","users"})
            jdbc.update("DELETE FROM "+table);
    }

    private long item(MockHttpSession user,String type) throws Exception {
        var result=mvc.perform(withCsrf(post("/api/v1/items").session(user),csrf(user))
            .contentType("application/json").content("""
                {"type":"%s","title":"White bottle","description":"Blue loop, star sticker",
                 "category":"Bottle","location":"Library"}
                """.formatted(type))).andExpect(status().isCreated()).andReturn();
        return mapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private long claim(MockHttpSession user,long itemId) throws Exception {
        var result=mvc.perform(withCsrf(post("/api/v1/items/{id}/claims",itemId).session(user),csrf(user))
            .contentType("application/json").content("{\"proofText\":\"Private marking inside lid\"}"))
            .andExpect(status().isCreated()).andReturn();
        return mapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private long userId(MockHttpSession session) throws Exception {
        return mapper.readTree(mvc.perform(get("/api/v1/auth/me").session(session))
            .andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private MockHttpSession administrator() throws Exception {
        var session=registerAndLogin("admin_"+UUID.randomUUID().toString().substring(0,8));
        long id=userId(session);
        jdbc.update("UPDATE users SET role='ADMIN' WHERE id=?",id);
        var token=csrf(null);
        String username=jdbc.queryForObject("SELECT username FROM users WHERE id=?",String.class,id);
        var result=mvc.perform(withCsrf(post("/api/v1/auth/login"),token)
            .param("username",username).param("password","safe-password-123")).andExpect(status().isOk()).andReturn();
        return (MockHttpSession)result.getRequest().getSession(false);
    }

    @Test
    void itemLocalDateTimeSurvivesDatabaseRoundTrip() throws Exception {
        var user = registerAndLogin("time_roundtrip");
        var result = mvc.perform(withCsrf(post("/api/v1/items").session(user), csrf(user))
                .contentType("application/json").content("""
                    {"type":"LOST","title":"Clock test","description":"Local time roundtrip",
                     "category":"Uncategorized","location":"Library","occurredAt":"2026-12-17T12:00:00"}
                    """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.occurredAt").value("2026-12-17T12:00:00")).andReturn();
        long id = mapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
        mvc.perform(get("/api/v1/items/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.occurredAt").value("2026-12-17T12:00:00"));
    }

    @Test
    void contactsStayPrivateUntilApprovalAndDisappearOnCancellation() throws Exception {
        var owner=registerAndLogin("owner_test");
        var claimant=registerAndLogin("claimant_test");
        var other=registerAndLogin("other_test");
        long itemId=item(owner,"FOUND"),claimId=claim(claimant,itemId);
        mvc.perform(get("/api/v1/items/{id}/claims",itemId)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/items/{id}",itemId)).andExpect(jsonPath("$.proofText").doesNotExist())
            .andExpect(jsonPath("$.email").doesNotExist());
        mvc.perform(get("/api/v1/claims/{id}/contacts",claimId).session(claimant)).andExpect(status().isForbidden());
        mvc.perform(withCsrf(post("/api/v1/claims/{id}/proof",claimId).session(claimant),csrf(claimant))
            .contentType("application/json").content("{\"proofText\":\"Updated hidden mark\"}")).andExpect(status().isOk());
        mvc.perform(withCsrf(post("/api/v1/claims/{id}/decision",claimId).session(owner),csrf(owner))
            .contentType("application/json").content("{\"approve\":true}")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/claims/{id}/contacts",claimId).session(claimant)).andExpect(status().isOk())
            .andExpect(jsonPath("$.owner.displayName").exists());
        mvc.perform(get("/api/v1/claims/{id}/contacts",claimId).session(other)).andExpect(status().isForbidden());
        mvc.perform(withCsrf(post("/api/v1/claims/{id}/cancel",claimId).session(claimant),csrf(claimant)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELED"));
        mvc.perform(get("/api/v1/claims/{id}/contacts",claimId).session(claimant)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/items/{id}",itemId)).andExpect(jsonPath("$.status").value("OPEN"));
        mvc.perform(get("/api/v1/notifications").session(owner)).andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void editingIsOwnedAndClosingCancelsPendingClaims() throws Exception {
        var owner=registerAndLogin("owner_edit");
        var other=registerAndLogin("other_edit");
        long id=item(owner,"FOUND");
        String body="""
            {"type":"FOUND","title":"Edited bottle","description":"Blue loop",
             "category":"Bottle","location":"Library"}
            """;
        mvc.perform(withCsrf(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/items/{id}",id).session(other),csrf(other))
            .contentType("application/json").content(body)).andExpect(status().isForbidden());
        mvc.perform(withCsrf(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/items/{id}",id).session(owner),csrf(owner))
            .contentType("application/json").content(body)).andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Edited bottle"));
        long claimId=claim(other,id);
        mvc.perform(withCsrf(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/items/{id}",id).session(owner),csrf(owner))
            .contentType("application/json").content(body)).andExpect(status().isConflict());
        mvc.perform(withCsrf(post("/api/v1/items/{id}/close",id).session(owner),csrf(owner))).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/claims/mine").session(other)).andExpect(jsonPath("$[0].status").value("CANCELED"));
        mvc.perform(withCsrf(post("/api/v1/claims/{id}/decision",claimId).session(owner),csrf(owner))
            .contentType("application/json").content("{\"approve\":true}")).andExpect(status().isConflict());
    }

    @Test
    void imagesAreDecodedAndOwnedAndHiddenItemsDoNotExposeImages() throws Exception {
        var owner=registerAndLogin("owner_image");
        var other=registerAndLogin("other_image");
        var admin=administrator();
        long id=item(owner,"FOUND");
        var bytes=new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2,2,java.awt.image.BufferedImage.TYPE_INT_RGB),"png",bytes);
        var png=new org.springframework.mock.web.MockMultipartFile("file","photo.png","image/png",bytes.toByteArray());
        var svg=new org.springframework.mock.web.MockMultipartFile("file","attack.svg","image/svg+xml","<svg/>".getBytes());
        mvc.perform(withCsrf(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/v1/items/{id}/images",id).file(png).session(other),csrf(other)))
            .andExpect(status().isForbidden());
        mvc.perform(withCsrf(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/v1/items/{id}/images",id).file(svg).session(owner),csrf(owner)))
            .andExpect(status().isBadRequest());
        var created=mvc.perform(withCsrf(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/v1/items/{id}/images",id).file(png).session(owner),csrf(owner)))
            .andExpect(status().isOk()).andReturn();
        String url=mapper.readTree(created.getResponse().getContentAsString()).get("url").asText();
        mvc.perform(get(url)).andExpect(status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().contentType("image/png"));
        mvc.perform(withCsrf(post("/api/v1/admin/items/{id}/visibility",id).session(admin),csrf(admin))
            .contentType("application/json").content("{\"hidden\":true,\"reason\":\"Sensitive details\"}")).andExpect(status().isOk());
        mvc.perform(get(url)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/items/{id}",id)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/items/search")).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void moderationRequiresAdministratorAndDisablingRevokesExistingSessions() throws Exception {
        var user=registerAndLogin("moderation_user");
        var admin=administrator();
        long id=item(user,"LOST");
        mvc.perform(get("/api/v1/admin/reports").session(user)).andExpect(status().isForbidden());
        mvc.perform(withCsrf(post("/api/v1/items/{id}/reports",id).session(user),csrf(user))
            .contentType("application/json").content("{\"reason\":\"Contains personal details\"}")).andExpect(status().isCreated());
        mvc.perform(get("/api/v1/admin/reports").session(admin)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        long userId=userId(user);
        mvc.perform(withCsrf(post("/api/v1/admin/users/{id}/status",userId).session(admin),csrf(admin))
            .contentType("application/json").content("{\"disabled\":true,\"reason\":\"Test suspension\"}")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/auth/me").session(user)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/audit").session(admin)).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void concurrentApprovalsSelectOneClaimAndConfirmationsAreIdempotent() throws Exception {
        var owner=registerAndLogin("concurrent_owner");
        var first=registerAndLogin("concurrent_first");
        var second=registerAndLogin("concurrent_second");
        long itemId=item(owner,"FOUND"),c1=claim(first,itemId),c2=claim(second,itemId),ownerId=userId(owner);
        var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var gate=new java.util.concurrent.CountDownLatch(1);
            var results=pool.invokeAll(java.util.List.<java.util.concurrent.Callable<Boolean>>of(
                ()->{gate.countDown();gate.await();try{claimService.decide(c1,ownerId,true);return true;}catch(org.springframework.web.server.ResponseStatusException e){return false;}},
                ()->{gate.await();try{claimService.decide(c2,ownerId,true);return true;}catch(org.springframework.web.server.ResponseStatusException e){return false;}}));
            int accepted=(results.get(0).get()?1:0)+(results.get(1).get()?1:0);
            org.junit.jupiter.api.Assertions.assertEquals(1,accepted);
            long approved=jdbc.queryForObject("SELECT id FROM claims WHERE item_id=? AND status='APPROVED'",Long.class,itemId);
            long claimant=jdbc.queryForObject("SELECT claimant_user_id FROM claims WHERE id=?",Long.class,approved);
            var confirmations=pool.invokeAll(java.util.List.<java.util.concurrent.Callable<Object>>of(
                ()->claimService.confirm(approved,ownerId),()->claimService.confirm(approved,claimant)));
            for(var result:confirmations) result.get();
            org.junit.jupiter.api.Assertions.assertEquals("COMPLETED",claimService.confirm(approved,claimant).status());
            org.junit.jupiter.api.Assertions.assertEquals("RETURNED",itemRepository.findById(itemId).orElseThrow().status());
        } finally { pool.shutdownNow(); }
    }

    @Test
    void backgroundMatchingDeduplicatesAndMailFailuresRemainRetryable() throws Exception {
        var lostUser=registerAndLogin("notice_lost");
        var finder=registerAndLogin("notice_finder");
        long lost=item(lostUser,"LOST"),found=item(finder,"FOUND");
        jdbc.update("UPDATE users SET email='student@example.invalid' WHERE id=?",userId(lostUser));
        jdbc.update("DELETE FROM match_jobs WHERE item_id=?",found);
        var matching=org.mockito.Mockito.mock(cn.edu.lostfound.item.MatchingService.class);
        var result=new cn.edu.lostfound.item.MatchResponse(lost,true,"hybrid-semantic-v3",java.util.List.of(
            new cn.edu.lostfound.item.MatchResponse.Candidate(itemRepository.findById(found).orElseThrow(),0.95,
                java.util.List.of("物品类型一致","名称相似","地点相近"),
                java.util.Map.of("kind",1.0,"title",1.0,"location",1.0))));
        org.mockito.Mockito.when(matching.findMatches(lost)).thenReturn(result);
        var mail=org.mockito.Mockito.mock(org.springframework.mail.javamail.JavaMailSender.class);
        var worker=new cn.edu.lostfound.notification.BackgroundWork(jdbc,matching,itemRepository,notifications,mail,transactionManager,
            true,"back2you@localhost","http://localhost:5173","uploads");
        org.mockito.Mockito.when(mail.createMimeMessage()).thenAnswer(invocation->new jakarta.mail.internet.MimeMessage((jakarta.mail.Session)null));
        worker.runMatches();
        jdbc.update("INSERT INTO match_jobs(item_id) VALUES (?)",lost);
        worker.runMatches();
        org.junit.jupiter.api.Assertions.assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM notifications",Integer.class));
        org.mockito.Mockito.doThrow(new org.springframework.mail.MailSendException("Offline")).when(mail)
            .send(org.mockito.ArgumentMatchers.any(jakarta.mail.internet.MimeMessage.class));
        worker.sendMail();
        org.junit.jupiter.api.Assertions.assertEquals("PENDING",jdbc.queryForObject("SELECT mail_status FROM notifications",String.class));
        org.junit.jupiter.api.Assertions.assertEquals(1,jdbc.queryForObject("SELECT mail_attempts FROM notifications",Integer.class));
        jdbc.update("UPDATE notifications SET updated_at=CURRENT_TIMESTAMP");
        org.mockito.Mockito.reset(mail);
        org.mockito.Mockito.when(mail.createMimeMessage()).thenAnswer(invocation->new jakarta.mail.internet.MimeMessage((jakarta.mail.Session)null));
        worker.sendMail();
        org.junit.jupiter.api.Assertions.assertEquals("SENT",jdbc.queryForObject("SELECT mail_status FROM notifications",String.class));
        var message=org.mockito.ArgumentCaptor.forClass(jakarta.mail.internet.MimeMessage.class);
        org.mockito.Mockito.verify(mail).send(message.capture());
        org.junit.jupiter.api.Assertions.assertTrue(message.getValue().getSubject().contains("Back2You"));
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;

    private record Csrf(Cookie cookie, String header, String token) {}

    private Csrf csrf(MockHttpSession session) throws Exception {
        var request = get("/api/v1/auth/csrf");
        if (session != null) request.session(session);
        MvcResult result = mvc.perform(request).andExpect(status().isOk()).andReturn();
        var body = mapper.readTree(result.getResponse().getContentAsString());
        return new Csrf(result.getResponse().getCookie("XSRF-TOKEN"), body.get("headerName").asText(), body.get("token").asText());
    }

    private MockHttpServletRequestBuilder withCsrf(MockHttpServletRequestBuilder request, Csrf token) {
        return request.cookie(token.cookie()).header(token.header(), token.token());
    }

    private MockHttpSession registerAndLogin(String username) throws Exception {
        Csrf registrationToken = csrf(null);
        mvc.perform(withCsrf(post("/api/v1/auth/register"), registrationToken).contentType("application/json")
                        .content("""
                                {"username":"%s","email":null,"password":"safe-password-123","displayName":"Test User"}
                                """.formatted(username)))
                .andExpect(status().isCreated());
        Csrf loginToken = csrf(null);
        MvcResult login = mvc.perform(withCsrf(post("/api/v1/auth/login"), loginToken)
                        .param("username", username).param("password", "safe-password-123"))
                .andExpect(status().isOk()).andReturn();
        return (MockHttpSession) login.getRequest().getSession(false);
    }

    @Test
    void registrationLoginAndOwnedItemFlow() throws Exception {
        String user = "test_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        Csrf registerCsrf = csrf(null);
        mvc.perform(withCsrf(post("/api/v1/auth/register"), registerCsrf).contentType("application/json")
                        .content("""
                                {"username":"%s","email":null,"password":"safe-password-123","displayName":"Test User"}
                                """.formatted(user)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value(user));

        mvc.perform(withCsrf(post("/api/v1/items"), csrf(null)).contentType("application/json")
                        .content("""
                                {"type":"LOST","title":"Keys","description":"Blue key ring","category":"Keys","location":"Library"}
                                """))
                .andExpect(status().isUnauthorized());

        Csrf loginCsrf = csrf(null);
        MvcResult login = mvc.perform(withCsrf(post("/api/v1/auth/login"), loginCsrf)
                        .param("username", user).param("password", "safe-password-123"))
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);

        mvc.perform(get("/api/v1/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(user));

        MvcResult created = mvc.perform(withCsrf(post("/api/v1/items").session(session), csrf(session))
                        .contentType("application/json")
                        .content("""
                                {"type":"LOST","title":" Keys ","description":"Blue key ring","category":"Keys","location":"Library"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Keys"))
                .andReturn();

        String location = created.getResponse().getHeader("Location");
        mvc.perform(get(location)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("OPEN"));
        mvc.perform(withCsrf(post(location + "/close").session(session), csrf(session)))
                .andExpect(status().isNoContent());
        mvc.perform(get(location)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLOSED"));
    }

    @Test
    void claimApprovalAndBothConfirmationsCompleteReturn() throws Exception {
        String ownerName = "owner_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String claimantName = "claimant_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        MockHttpSession owner = registerAndLogin(ownerName);
        MockHttpSession claimant = registerAndLogin(claimantName);

        MvcResult item = mvc.perform(withCsrf(post("/api/v1/items").session(owner), csrf(owner))
                        .contentType("application/json")
                        .content("""
                                {"type":"FOUND","title":"Umbrella","description":"Black umbrella","category":"Umbrella","location":"Library"}
                                """))
                .andExpect(status().isCreated()).andReturn();
        String itemLocation = item.getResponse().getHeader("Location");
        long itemId = Long.parseLong(itemLocation.substring(itemLocation.lastIndexOf('/') + 1));

        MvcResult claim = mvc.perform(withCsrf(post("/api/v1/items/{id}/claims", itemId).session(claimant), csrf(claimant))
                        .contentType("application/json")
                        .content("{\"proofText\":\"There is a small stitched mark inside the handle.\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();
        long claimId = mapper.readTree(claim.getResponse().getContentAsString()).get("id").asLong();

        mvc.perform(get("/api/v1/items/{id}/claims", itemId).session(claimant))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/items/{id}/claims", itemId).session(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].proofText").value("There is a small stitched mark inside the handle."));
        mvc.perform(withCsrf(post("/api/v1/claims/{id}/decision", claimId).session(owner), csrf(owner))
                        .contentType("application/json").content("{\"approve\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
        mvc.perform(get(itemLocation)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        mvc.perform(withCsrf(post("/api/v1/claims/{id}/confirm", claimId).session(claimant), csrf(claimant)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.claimantConfirmed").value(true))
                .andExpect(jsonPath("$.status").value("APPROVED"));
        mvc.perform(withCsrf(post("/api/v1/claims/{id}/confirm", claimId).session(owner), csrf(owner)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ownerConfirmed").value(true))
                .andExpect(jsonPath("$.status").value("COMPLETED"));
        mvc.perform(get(itemLocation)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RETURNED"));
    }

    @Test
    void matchingEndpointReturnsExplicitAvailabilityAndDoesNotRequireLogin() throws Exception {
        MockHttpSession lostOwner = registerAndLogin("lost_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        MockHttpSession finder = registerAndLogin("found_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        MvcResult lost = mvc.perform(withCsrf(post("/api/v1/items").session(lostOwner), csrf(lostOwner))
                        .contentType("application/json")
                        .content("""
                                {"type":"LOST","title":"White bottle","description":"Blue loop on lid",
                                 "category":"Bottle","location":"Library"}
                                """))
                .andExpect(status().isCreated()).andReturn();
        mvc.perform(withCsrf(post("/api/v1/items").session(finder), csrf(finder))
                        .contentType("application/json")
                        .content("""
                                {"type":"FOUND","title":"White bottle","description":"Blue loop on lid",
                                 "category":"Bottle","location":"Library"}
                                """))
                .andExpect(status().isCreated());
        String path = lost.getResponse().getHeader("Location") + "/matches";
        mvc.perform(get(path))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.referenceId").exists())
                .andExpect(jsonPath("$.available").isBoolean())
                .andExpect(jsonPath("$.matches").isArray());
    }

    @Test
    void behaviorEventsProducePersonalRecommendationsAndColdStartFallback() throws Exception {
        var viewer = registerAndLogin("rec_viewer_" + UUID.randomUUID().toString().substring(0, 6));
        var publisher = registerAndLogin("rec_pub_" + UUID.randomUUID().toString().substring(0, 6));
        long headphones = createItem(publisher, """
                {"type":"FOUND","title":"Black headphones","description":"Black headset with wear on left ear cup",
                 "category":"未分类","location":"Library"}
                """);
        long earphones = createItem(publisher, """
                {"type":"FOUND","title":"Black earphones","description":"Black headset, clear wear marks",
                 "category":"未分类","location":"Library"}
                """);
        long umbrella = createItem(publisher, """
                {"type":"LOST","title":"Blue umbrella","description":"Long handle with white tape",
                 "category":"未分类","location":"Gym"}
                """);
        mvc.perform(withCsrf(post("/api/v1/events"), csrf(viewer)).session(viewer)
                        .contentType("application/json")
                        .content("{\"type\":\"VIEW\",\"itemId\":" + headphones + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("VIEW"));
        var peer = registerAndLogin("rec_peer_" + UUID.randomUUID().toString().substring(0, 6));
        for (long itemId : new long[] { headphones, umbrella }) {
            mvc.perform(withCsrf(post("/api/v1/events"), csrf(peer)).session(peer)
                            .contentType("application/json")
                            .content("{\"type\":\"VIEW\",\"itemId\":" + itemId + "}"))
                    .andExpect(status().isOk());
        }
        mvc.perform(get("/api/v1/recommendations").session(viewer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.strategy").value("BEHAVIOR"))
                .andExpect(jsonPath("$.basedOnEvents").value(1))
                .andExpect(jsonPath("$.items[0].item.id").value(earphones))
                .andExpect(jsonPath("$.items[0].reasons").isArray());
        var collaborative = mvc.perform(get("/api/v1/recommendations?limit=10").session(viewer))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        org.junit.jupiter.api.Assertions.assertTrue(collaborative.contains("兴趣相似"));
        var cold = registerAndLogin("rec_cold_" + UUID.randomUUID().toString().substring(0, 6));
        mvc.perform(get("/api/v1/recommendations").session(cold))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.strategy").value("COLD_START"))
                .andExpect(jsonPath("$.basedOnEvents").value(0));
        mvc.perform(get("/api/v1/recommendations")).andExpect(status().isUnauthorized());
        mvc.perform(withCsrf(post("/api/v1/events"), csrf(viewer)).session(viewer)
                        .contentType("application/json").content("{\"type\":\"UNKNOWN\"}"))
                .andExpect(status().isBadRequest());
    }

    private long createItem(MockHttpSession owner, String json) throws Exception {
        var result = mvc.perform(withCsrf(post("/api/v1/items").session(owner), csrf(owner))
                        .contentType("application/json").content(json))
                .andExpect(status().isCreated()).andReturn();
        return mapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    @Test
    void publicSearchFiltersAndPaginatesOpenItems() throws Exception {
        MockHttpSession owner = registerAndLogin("search_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        for (String title : new String[] { "Blue umbrella", "Blue bottle", "Red umbrella" }) {
            mvc.perform(withCsrf(post("/api/v1/items").session(owner), csrf(owner))
                            .contentType("application/json")
                            .content("""
                                    {"type":"LOST","title":"%s","description":"Search test item",
                                     "category":"SearchCategory","location":"Main library"}
                                    """.formatted(title)))
                    .andExpect(status().isCreated());
        }
        mvc.perform(get("/api/v1/items/search?q=umbrella&type=LOST&category=SearchCategory&page=0&size=1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.page").value(0));
        mvc.perform(get("/api/v1/items/search?size=101"))
                .andExpect(status().isBadRequest());
    }
}
