package com.codegenesis.platform.version;

import cn.hutool.core.util.IdUtil;
import com.codegenesis.platform.ai.AiCodeGeneratorService;
import com.codegenesis.platform.ai.DevelopmentStream;
import com.codegenesis.platform.ai.AiCodeGenTypeRoutingService;
import com.codegenesis.platform.ai.AiCodeGenTypeRoutingServiceFactory;
import com.codegenesis.platform.model.enums.CodeGenTypeEnum;
import com.codegenesis.platform.modelsettings.ModelProfile;
import com.codegenesis.platform.modelsettings.ModelSettingsService;
import com.codegenesis.platform.monitor.AiModelMonitorListener;
import com.codegenesis.platform.ai.AiCodeGeneratorServiceFactory;
import com.codegenesis.platform.constant.AppConstant;
import com.codegenesis.platform.exception.BusinessException;
import com.codegenesis.platform.service.ScreenshotService;
import com.codegenesis.platform.version.VersionService.RestoreRequest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.FinishReason;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.util.FileSystemUtils;
import reactor.core.publisher.Flux;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.ZipInputStream;

import static com.codegenesis.platform.core.builder.SandboxContainers.containers;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.springframework.test.util.ReflectionTestUtils.setField;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Run only against a disposable, initialized MySQL schema and an isolated Redis database. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {"server.address=127.0.0.1", "spring.web.resources.static-locations=file:target/version-ui/"})
@EnabledIfEnvironmentVariable(named = "CODEGENESIS_VERSION_IT", matches = "true")
class VersionIntegrationTest {
    // Match the SPA rewrite used by Vite or the production web server on a browser reload.
    @TestConfiguration(proxyBeanMethods = false)
    static class UiRoutes implements WebMvcConfigurer {
        @Override
        public void addViewControllers(ViewControllerRegistry registry) {
            registry.addViewController("/app/chat/{id:[0-9]+}").setViewName("forward:/index.html");
        }
    }

    @TempDir static Path temp;
    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("code.version-root", () -> temp.resolve("versions").toString());
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    @Autowired VersionGeneration generator;
    @Autowired VersionService versions;
    @Autowired VersionLedger ledger;
    @Autowired SnapshotStore store;
    @Autowired AiModelMonitorListener monitor;
    @Autowired ReleaseStore releases;
    @MockitoBean AiCodeGeneratorServiceFactory factory;
    @MockitoBean AiCodeGenTypeRoutingServiceFactory routing;
    @MockitoBean ScreenshotService screenshots;
    final ObjectMapper json = new ObjectMapper();
    final HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
    final long app = IdUtil.getSnowflakeNextId();
    long uid;
    String account;
    String password;
    String site;
    final dev.langchain4j.model.chat.ChatModel reviewer = mock(dev.langchain4j.model.chat.ChatModel.class);
    final AtomicReference<String> memory = new AtomicReference<>();

    String url(String path) { return "http://127.0.0.1:" + port + "/api" + path; }

    HttpResponse<byte[]> get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(url(path))).timeout(Duration.ofSeconds(30)).build(),
                HttpResponse.BodyHandlers.ofByteArray());
    }

    JsonNode post(String path, Object data) throws Exception {
        var req = HttpRequest.newBuilder(URI.create(url(path))).header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(data))).build();
        return json.readTree(client.send(req, HttpResponse.BodyHandlers.ofByteArray()).body());
    }

    @BeforeEach
    void initialize() throws Exception {
        assertTrue(db.queryForObject("SELECT DATABASE()",String.class).startsWith("cg_version_test_"));
        account = "cg" + UUID.randomUUID().toString().replace("-","").substring(0,12);
        password = UUID.randomUUID().toString();
        uid = post("/user/register", Map.of("userAccount",account,"userPassword",password,"checkPassword",password))
                .path("data").asLong();
        assertTrue(uid > 0);
        assertEquals(0,post("/user/login",Map.of("userAccount",account,"userPassword",password)).path("code").asInt(-1));
        db.update("INSERT INTO app(id,userId,appName,codeGenType,initPrompt) VALUES(?,?,?,'html',?)",
                app,uid,"每日习惯追踪","创建每日习惯清单");
        when(factory.openSession(any(), eq(uid))).thenAnswer(call -> new AiCodeGeneratorServiceFactory.Session(
                (context, path) -> factory.createForMemory(call.getArgument(0), context, path, uid), reviewer,
                new DevelopmentStream(mock(dev.langchain4j.model.chat.StreamingChatModel.class))));
        when(factory.createForMemory(any(),any(),any(),eq(uid))).thenAnswer(invocation -> {
            memory.set(invocation.<MessageWindowChatMemory>getArgument(1).messages().toString());
            var model = mock(AiCodeGeneratorService.class);
            when(model.generateHtmlCodeStream(anyString())).thenAnswer(call -> {
                String input = call.getArgument(0);
                return Flux.just("<html><body>", input, "</body></html>");
            });
            String fence = Character.toString(96).repeat(3);
            when(model.generateMultiFileCodeStream(anyString())).thenReturn(Flux.just(fence +
                    "html\n<html><link rel='stylesheet' href='style.css'><body>多文件</body></html>\n" +
                    fence + "\n" + fence + "css\nbody{color:green}\n" + fence));
            return model;
        });
    }

    @AfterEach
    void clean() throws Exception {
        if (uid == 0) return;
        if (site != null && site.matches("[0-9a-f]{16}")) {
            FileSystemUtils.deleteRecursively(Path.of(AppConstant.CODE_DEPLOY_ROOT_DIR,site));
        }
        for (String type : List.of("html","multi_file","vue_project")) {
            FileSystemUtils.deleteRecursively(store.legacy(type,app));
        }
        db.update("DELETE FROM chat_history WHERE appId=?",app);
        db.update("DELETE FROM app_version WHERE appId=?",app);
        db.update("DELETE FROM app_version_operation WHERE appId=?",app);
        db.update("DELETE FROM app WHERE id=? AND userId=?",app,uid);
        post("/user/logout", Map.of());
        db.update("DELETE FROM user WHERE id=? AND userAccount=?",uid,account);
    }

    long generate(String prompt, long expected, String id) {
        var events = generator.generate(app,uid,prompt,expected,id).collectList().block(Duration.ofSeconds(90));
        assertNotNull(events);
        assertEquals("version-saved",events.getLast().name());
        return Long.parseLong(events.getLast().data().get("versionId").toString());
    }

    @Test
    void httpRoundTripAndLineage() throws Exception {
        String stream = new String(get("/app/chat/gen/code?appId="+app+
                "&message=first&requestId=request_first&expectedCurrentVersionId=0").body(),java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(stream.contains("version-saved") && stream.contains("event:done"),stream);
        var first = ledger.owner(app,uid).head();
        assertNotNull(first);
        assertEquals(first.longValue(),generate("first",0,"request_first"));
        long second = generate("discarded-feature",first,"request_second");
        var listed = json.readTree(get("/app/version/list?appId="+app).body()).path("data");
        assertEquals(2,listed.path("records").size(),listed.toString());
        var messages=json.readTree(get("/chatHistory/app/"+app).body()).at("/data/records");
        assertTrue(messages.toString().contains("versionNo"),messages.toString());
        assertFalse(messages.toString().contains("operationId"));
        assertTrue(listed.path("current").path("id").isTextual());
        assertFalse(listed.toString().contains("snapshotKey"));
        assertEquals(0,post("/app/deploy",Map.of("appId",app,"expectedCurrentVersionId",second)).path("code").asInt(-1));
        site = ledger.owner(app,uid).deployKey();
        String pair = "?appId="+app+"&fromVersionId="+second+"&toVersionId="+first;
        JsonNode changes = json.readTree(get("/app/version/diff"+pair).body()).at("/data/files");
        assertEquals(1,changes.size());
        String key = changes.get(0).path("fileKey").asText();
        String lines = json.readTree(get("/app/version/diff/file"+pair+"&fileKey="+key).body()).at("/data/lines").toString();
        assertTrue(lines.contains("DELETE") && lines.contains("ADD"),lines);
        String grant = post("/app/version/preview",Map.of("appId",app,"versionId",first)).at("/data/path").asText();
        assertTrue(grant.startsWith("/app/version/site/"));
        assertEquals("<html><body>first</body></html>",new String(get(grant).body()));
        assertEquals(404,get(grant+"manifest.json").statusCode());
        var target = new RestoreRequest(app, first, second, "restore_initial");
        var restored = post("/app/version/restore",target).path("data");
        assertEquals(3,restored.path("versionNo").asInt(),restored.toString());
        long third = restored.path("id").asLong();
        assertEquals(third,versions.restore(uid,target).id());
        assertEquals(second,ledger.owner(app,uid).online());
        assertTrue(Files.readString(Path.of(AppConstant.CODE_DEPLOY_ROOT_DIR,site,"index.html")).contains("discarded-feature"));
        assertEquals("<html><body>first</body></html>",new String(get("/static/html_"+app+"/").body()));
        try (var zip = new ZipInputStream(new ByteArrayInputStream(get("/app/download/"+app).body()))) {
            assertNotNull(zip.getNextEntry());
            assertTrue(new String(zip.readAllBytes()).contains("first"));
        }
        assertThrows(BusinessException.class,()->versions.restore(uid,new RestoreRequest(app,first,second,"stale_request")));
        assertThrows(BusinessException.class,()->versions.restore(uid+1,target));
        long fourth = generate("continued",third,"request_continue");
        assertTrue(memory.get().contains("first") && !memory.get().contains("discarded-feature"));
        assertEquals(4,ledger.revision(app,fourth).versionNo());
        var replay=json.readTree(get("/app/version/operation?appId="+app+"&requestId=request_first").body()).path("data");
        assertEquals(1,replay.path("resultVersionNo").asInt());
        assertEquals(first.toString(),replay.path("resultVersionId").asText());
        assertFalse(replay.has("hash"));
        assertEquals(6,db.queryForObject("SELECT COUNT(*) FROM chat_history WHERE appId=?",Integer.class,app));
        assertEquals(second,ledger.owner(app,uid).online());
    }

    @Test
    void competingEditorsAndCorruption() throws Exception {
        long one = generate("one",0,"request_1");
        long two = generate("two",one,"request_2");
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var start = new CyclicBarrier(2);
            Callable<Integer> task = () -> {
                start.await();
                try {
                    return versions.restore(uid,new RestoreRequest(app,one,two,UUID.randomUUID().toString())).versionNo();
                } catch (BusinessException e) {
                    return e.getCode();
                }
            };
            var l = workers.submit(task);
            var r = workers.submit(task);
            var results = List.of(l.get(5,TimeUnit.SECONDS),r.get(5,TimeUnit.SECONDS));
            assertTrue(results.contains(3) && (results.contains(40901)||results.contains(40902)),results.toString());
        }
        long third = ledger.owner(app,uid).head();
        var undo = versions.restore(uid,new RestoreRequest(app,two,third,"undo_restore"));
        assertEquals(4,undo.versionNo());
        assertEquals(ledger.revision(app,two).snapshotKey(),undo.snapshotKey());
        Files.writeString(versions.snapshot(app,one,true).source().resolve("index.html"),"damaged");
        assertThrows(BusinessException.class,()->versions.restore(uid,new RestoreRequest(app,one,undo.id(),"broken_target")));
        assertEquals(undo.id(),ledger.owner(app,uid).head());
        assertNull(ledger.owner(app,uid).active());
        assertEquals(4,versions.history(app,uid,Integer.MAX_VALUE,20).records().size());
    }

    @Test
    void privateHistoryAndPreviewAccessFollowApplicationOwnership() throws Exception {
        long one = generate("private", 0, "private_generation");
        String query = "?appId=" + app;
        String compare = query + "&fromVersionId=" + one + "&toVersionId=" + one;
        var target = Map.of("appId", app, "versionId", one);
        String preview = post("/app/version/preview",target).at("/data/path").asText();
        assertTrue(preview.startsWith("/app/version/site/"));
        assertEquals(200,get(preview).statusCode());
        // A featured page does not grant access to the owner's versions or their reply links.
        db.update("UPDATE app SET userId=?,priority=99 WHERE id=?", uid+1,app);
        try {
            assertEquals(40101, post("/app/version/cancel", Map.of("appId", app, "requestId", "private_generation"))
                    .path("code").asInt(-1));
            for (String path : List.of("/app/version/list" + query,
                    "/app/version/report" + query + "&versionId=" + one,
                    "/app/version/operation" + query + "&requestId=private_generation",
                    "/app/version/diff" + compare, "/app/version/diff/file" + compare + "&fileKey=irrelevant")) {
                assertEquals(40101,json.readTree(get(path).body()).path("code").asInt(-1));
            }
            var replies = json.readTree(get("/chatHistory/app/"+app).body()).at("/data/records");
            assertEquals(2,replies.size());
            replies.forEach(row -> assertTrue(row.path("versionNo").isMissingNode() || row.path("versionNo").isNull()));
            assertEquals(40101,post("/app/version/preview",target).path("code").asInt(-1));
            assertEquals(40101,post("/app/version/baseline",target).path("code").asInt(-1));
            assertEquals(40101,post("/app/version/restore",new RestoreRequest(app,one,one,"unauthorized")).path("code").asInt(-1));
            assertEquals(404,get(preview).statusCode());
        } finally {
            db.update("UPDATE app SET userId=? WHERE id=?",uid,app);
        }
        db.update("UPDATE app SET isDelete=1 WHERE id=?",app);
        assertEquals(404,get(preview).statusCode());
        assertThrows(BusinessException.class,()->versions.history(app,uid,2,1));
    }

    @Test
    void longRepliesAndIncompleteOutputAreHandledWithoutPartialVersions() throws Exception {
        String page = "<html><body>" + "应用生成".repeat(9000) + "</body></html>";
        var model = mock(AiCodeGeneratorService.class);
        doReturn(model).when(factory).createForMemory(any(),any(),any(),eq(uid));
        when(model.generateHtmlCodeStream("long")).thenReturn(Flux.just(page));
        long first = generate("long",0,"long_response");
        assertEquals(page,db.queryForObject("SELECT message FROM chat_history WHERE appId=? AND messageType='ai'",
                String.class,app));
        assertEquals(page,Files.readString(versions.download(app,uid).resolve("index.html")));
        when(model.generateHtmlCodeStream("incomplete")).thenReturn(Flux.just("<html><body>截断"));
        assertThrows(BusinessException.class,()->generate("incomplete",first,"cut_response"));
        assertEquals(first,ledger.owner(app,uid).head());
        assertEquals(1,ledger.list(app,Integer.MAX_VALUE,2).size());
        assertEquals("FAILED",ledger.operation(app,"cut_response").state());
    }

    @Test
    void importThenGenerateMultiFile() throws Exception {
        db.update("UPDATE app SET codeGenType='multi_file' WHERE id=?",app);
        Path legacy=Files.createDirectories(store.legacy("multi_file",app));
        Files.writeString(legacy.resolve("index.html"),"<body>initial</body>");
        Files.writeString(legacy.resolve("script.js"),"true");
        Files.writeString(legacy.resolve(".env.local"),"excluded");
        var first=versions.baseline(app,uid);
        assertEquals(1,first.versionNo());
        assertEquals(first.id(),versions.baseline(app,uid).id());
        long second=generate("replace",first.id(),"replace_old");
        var before=versions.snapshot(app,first.id(),true);
        var after=versions.snapshot(app,second,true);
        assertFalse(before.manifest().source().containsKey(".env.local"));
        assertEquals(Set.of("index.html","style.css"),after.manifest().source().keySet());
        assertEquals(Set.of("ADD","DELETE","MODIFY"),new HashSet<>(VersionDiff.compare(before,after).files()
                .stream().map(VersionDiff.FileChange::kind).toList()));
        assertTrue(Files.exists(legacy.resolve("script.js")));
    }

    @Test
    @EnabledIfEnvironmentVariable(named="CODEGENESIS_VERSION_UI", matches="true")
    void agentWorkspaceInChrome() throws Exception {
        db.update("UPDATE user SET userName='演示用户' WHERE id=?", uid);
        var router = mock(AiCodeGenTypeRoutingService.class);
        when(routing.createAiCodeGenTypeRoutingService(uid)).thenReturn(router);
        when(router.routeCodeGenType(anyString())).thenReturn(CodeGenTypeEnum.HTML);
        String template;
        try (var input = getClass().getResourceAsStream("/versions/habits.html")) {
            assertNotNull(input);
            template = new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
        String initial = template.replace("{{title}}", "今天，也在稳步前进。").replace("{{count}}", "<small>3 / 4</small>")
                .replace("{{stats}}", """
                    <section>
                     <article><b>今日完成率</b><strong><span>75%</span></strong></article>
                     <article><b>本周进度</b><div>
                      <em style="--h:42px">一</em><em style="--h:72px">二</em><em style="--h:33px">三</em>
                      <em style="--h:56px">四</em><em style="--h:3px">五</em><em style="--h:3px">六</em><em style="--h:3px">日</em>
                     </div></article>
                    </section>
                    """);
        String draft = initial.replace("<small>3 / 4</small>", """
                <button id="filter" style="border:0;border-radius:8px;background:#e4f2e9;color:#1d7057;padding:7px 12px;cursor:pointer">仅看待办</button>
                """);
        String fixed = draft.replace("</html>", """
                <script>
                const filter = document.querySelector('#filter')
                filter.onclick = () => {
                  const active = filter.textContent === '仅看待办'
                  document.querySelectorAll('li').forEach(item => {
                    item.style.display = active && item.querySelector('i').textContent ? 'none' : ''
                  })
                  filter.textContent = active ? '显示全部' : '仅看待办'
                }
                </script>
                </html>
                """);
        var resume = new CompletableFuture<Void>();
        var model = developer();
        String fence = Character.toString(96).repeat(3);
        when(model.generateHtmlCodeStream(anyString())).thenReturn(
                Flux.just("已创建每日习惯清单，包含今日完成率和本周进度。\n\n" + fence + "html\n", initial, "\n" + fence),
                Flux.just("已在清单上方添加筛选入口。\n\n" + fence + "html\n", draft, "\n" + fence),
                reactor.core.publisher.Mono.fromFuture(resume).thenMany(Flux.just(
                        "已添加「仅看待办」开关。点击可隐藏已完成的习惯，再次点击即可显示全部。\n\n"
                                + fence + "html\n", fixed, "\n" + fence)),
                Flux.just("<html><body>不可提交的输出</body></html>"), Flux.never());
        when(reviewer.chat(any(SystemMessage.class), any(UserMessage.class))).thenReturn(
                answer(ACCEPT), answer("""
                    {"verdict":"REPAIR","summary":"筛选按钮尚未绑定点击事件","issues":["需要隐藏已完成项，并支持再次点击恢复全部习惯。"]}
                    """), answer("""
                    {"verdict":"PASS","summary":"筛选与还原路径完整，原有习惯清单、完成率和周进度均已保留。","issues":[]}
                    """), answer("invalid"));
        var cookies = ((CookieManager)client.cookieHandler().orElseThrow()).getCookieStore().getCookies();
        try {
            new VersionBrowser().verifyAgents(url(""), cookies, () -> resume.complete(null));
            Long created = db.queryForObject("SELECT id FROM app WHERE userId=? AND id<>?", Long.class, uid, app);
            assertNotNull(created);
            var state = ledger.owner(created, uid);
            assertEquals(2, ledger.revision(created, state.head()).versionNo());
            assertNull(state.online());
            assertEquals(2, versions.report(created, uid, state.head()).attempt());
            assertEquals(4, ledger.turns(state).size());
            assertFalse(ledger.turns(state).toString().contains("不可提交的输出"));
            verify(model, times(5)).generateHtmlCodeStream(anyString());
            assertEquals(1, db.queryForObject("""
                    SELECT COUNT(*) FROM app_version_operation WHERE appId=? AND state='CANCELLED'
                    """, Integer.class, created));
        } finally {
            resume.complete(null);
            for (long created : db.queryForList("SELECT id FROM app WHERE userId=? AND id<>?", Long.class, uid, app)) {
                db.update("DELETE FROM chat_history WHERE appId=?", created);
                db.update("DELETE FROM app_version WHERE appId=?", created);
                db.update("DELETE FROM app_version_operation WHERE appId=?", created);
                db.update("DELETE FROM app WHERE id=? AND userId=?", created, uid);
            }
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named="CODEGENESIS_VERSION_UI", matches="true")
    void workspaceInChrome() throws Exception {
        db.update("UPDATE user SET userName='演示用户' WHERE id=?",uid);
        String template;
        try (var input = getClass().getResourceAsStream("/versions/habits.html")) {
            assertNotNull(input);
            template = new String(input.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
        }
        String ring = "<article><b>今日完成率</b><strong><span>75%</span></strong></article>";
        String chart = "<article><b>本周进度</b><div>";
        int i=0;
        for (int h : List.of(42,72,33,56,3,3,3)) {
            chart += "<em style='--h:"+h+"px'>"+"一二三四五六日".charAt(i++)+"</em>";
        }
        chart+="</div></article>";
        var summaries = List.of("已创建每日习惯清单，包含四项习惯和时间安排。", "清单右上角会显示已完成的习惯数和总数。",
                "已加入完成率卡片，用环形图展示今天的进度。", "本周进度已改为柱状图，深绿色标记今天。",
                "已更新页面标题，保留完成率卡片和本周进度。");
        long head=0;
        int v=0;
        for (String prompt : List.of("创建每日清单","添加完成计数","加入完成率卡片","增加每周图表","更新标题与文案")) {
            v++;
            String siteHtml = template.replace("{{title}}",v==5?"今天，也在稳步前进。":"今天的习惯")
                    .replace("{{stats}}",v>=3?"<section>\n"+ring+"\n"+(v>=4?chart+"\n":"")+"</section>":"")
                    .replace("{{count}}",v>=2?"<small>3 / 4</small>":"");
            var ai=mock(AiCodeGeneratorService.class);
            when(ai.generateHtmlCodeStream(prompt)).thenReturn(Flux.just(
                    summaries.get(v-1) + "\n\n```html\n", siteHtml, "\n```"));
            doReturn(ai).when(factory).createForMemory(any(),any(),any(),eq(uid));
            head=generate(prompt,head,"history_seed_"+v);
            if (v==4) site=versions.publish(app,uid,head,"publish_demo").key();
        }
        var followup = mock(AiCodeGeneratorService.class);
        when(followup.generateHtmlCodeStream(anyString())).thenReturn(Flux.just("<html><h1>继续编辑成功</h1></html>"));
        doReturn(followup).when(factory).createForMemory(any(),any(),any(),eq(uid));
        var cookies = ((CookieManager)client.cookieHandler().orElseThrow()).getCookieStore().getCookies();
        long v1=ledger.list(app,2,1).getFirst().id();
        new VersionBrowser().verify(url(""),cookies,() -> {
            long v8=ledger.owner(app,uid).head();
            assertEquals(8,ledger.revision(app,v8).versionNo());
            long v3=ledger.list(app,4,1).getFirst().id();
            versions.restore(uid,new RestoreRequest(app,v3,v8,"other_browser"));
        },versions.snapshot(app,v1,true).preview().resolve("index.html"));
        assertEquals(9,ledger.revision(app,ledger.owner(app,uid).head()).versionNo());
    }

    private void mockVueProject() {
        db.update("UPDATE app SET codeGenType='vue_project' WHERE id=?", app);
        var stage = new AtomicReference<Path>();
        var firstRepair = new java.util.concurrent.atomic.AtomicBoolean(true);
        var model = mock(AiCodeGeneratorService.class);
        doAnswer(c -> {
            stage.set(c.getArgument(2));
            return model;
        }).when(factory).createForMemory(any(),any(),any(),eq(uid));
        when(model.generateVueProjectCodeStream(anyLong(),anyString())).thenAnswer(invocation -> {
            String change = invocation.getArgument(1);
            Path src=stage.get();
            if (change.equals("slow")) {
                Files.writeString(src.resolve("package.json"),"""
                        {"name":"slow","version":"1.0.0","scripts":{"build":"node wait.mjs"}}
                        """);
                Files.writeString(src.resolve("wait.mjs"), "setInterval(() => {}, 1000)");
            } else if (!Files.exists(src.resolve("package.json"))) {
                Files.writeString(src.resolve("package.json"),"""
                        {"name":"sample-project","private":true,"version":"1.0.0","type":"module",
                         "scripts":{"build":"vite build"},
                         "dependencies":{"vue":"3.5.47","vue-router":"4.6.5"},
                         "devDependencies":{"vite":"7.3.8","@vitejs/plugin-vue":"6.1.1"}}
                        """);
                Files.writeString(src.resolve("vite.config.mjs"),"""
                        import vue from '@vitejs/plugin-vue'
                        export default { base: './', plugins: [vue()] }
                        """);
                Files.writeString(src.resolve("index.html"),"""
                        <html><div id="demo"></div><script type="module" src="./main.js"></script></html>
                        """);
                Files.writeString(src.resolve("main.js"),"""
                        import { createApp } from 'vue'
                        import App from './App.vue'
                        createApp(App).mount('#demo')
                        """);
            }
            boolean broken = change.equals("broken") || (change.equals("repair") && firstRepair.getAndSet(false));
            Files.writeString(src.resolve("App.vue"), broken ? "<template><h1>" :
                    "<template><h1>" + change + "</h1></template>");
            var tokens = mock(dev.langchain4j.service.TokenStream.class,RETURNS_SELF);
            var partial = new AtomicReference<java.util.function.Consumer<String>>();
            var done = new AtomicReference<java.util.function.Consumer<Object>>();
            when(tokens.onPartialResponse(any())).thenAnswer(c->{partial.set(c.getArgument(0));return tokens;});
            when(tokens.onCompleteResponse(any())).thenAnswer(c->{done.set(c.getArgument(0));return tokens;});
            doAnswer(c->{partial.get().accept("已修改页面");done.get().accept(null);return null;}).when(tokens).start();
            return tokens;
        });
    }

    @Test
    @EnabledIfEnvironmentVariable(named="CODEGENESIS_VUE_SANDBOX_IT", matches="true")
    void stoppingDuringVueBuildRemovesWorkerAndFencesCommit() throws Exception {
        mockVueProject();
        long head = generate("first", 0, "vue_cancel_base");
        var before = containers();
        var result = generator.generate(app, uid, "slow", head, "vue_cancel_wait", "TEAM").collectList().toFuture();
        try {
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
            while (containers().equals(before) && !result.isDone() && System.nanoTime() < until) Thread.sleep(150);
            assertNotEquals(before, containers());
            var operation = ledger.operation(app, "vue_cancel_wait");
            assertEquals("BUILDING", operation.state());
            var stop = post("/app/version/cancel", Map.of("appId", app, "requestId", "vue_cancel_wait"));
            assertEquals("CANCELLED", stop.at("/data/state").asText());
            var error = assertThrows(ExecutionException.class, () -> result.get(15, TimeUnit.SECONDS));
            assertEquals(40906, ((BusinessException) error.getCause()).getCode());
            until = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
            while (!containers().equals(before) && System.nanoTime() < until) Thread.sleep(150);
            assertEquals(before, containers());
            assertNull(ledger.owner(app, uid).active());
            assertEquals(head, ledger.owner(app, uid).head());
            assertEquals(1, ledger.list(app, Integer.MAX_VALUE, 10).size());
            assertFalse(Files.exists(store.stage(app, operation.id())));
            verifyNoInteractions(reviewer);
        } finally {
            result.cancel(true);
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named="CODEGENESIS_VERSION_UI", matches="true")
    void vueBuildIsFreshAndCanBeRestoredWithoutRebuilding() throws Exception {
        mockVueProject();
        long one=generate("first",0,"vue_first");
        long two=generate("second",one,"vue_second");
        var current=versions.snapshot(app,two,true);
        assertFalse(current.manifest().source().keySet().stream().anyMatch(x->x.startsWith("dist/")||x.startsWith("node_modules/")));
        assertTrue(current.manifest().source().containsKey("package-lock.json"));
        String js=current.manifest().preview().keySet().stream().filter(x->x.endsWith(".js")).findFirst().orElseThrow();
        String grant=post("/app/version/preview", Map.of("appId",app,"versionId",two)).at("/data/path").asText();
        assertEquals(200,get(grant+js).statusCode());
        assertEquals(404,get(grant+"package.json").statusCode());
        new VersionBrowser().verifyVue(url(grant));
        assertThrows(BusinessException.class,()->generate("broken",two,"vue_broken"));
        assertEquals(two,ledger.owner(app,uid).head());
        var recovered=versions.restore(uid,new RestoreRequest(app,one,two,"restore_vue"));
        assertEquals(3,recovered.versionNo());
        assertEquals(ledger.revision(app,one).snapshotKey(),recovered.snapshotKey());
        assertTrue(Files.readString(versions.download(app,uid).resolve("App.vue")).contains("first"));
        when(reviewer.chat(any(SystemMessage.class), any(UserMessage.class))).thenReturn(answer(ACCEPT));
        generator.generate(app, uid, "repair", recovered.id(), "vue_repair", "TEAM").blockLast(Duration.ofSeconds(180));
        long fixed = ledger.owner(app, uid).head();
        assertEquals(4, ledger.revision(app, fixed).versionNo());
        var report = versions.report(app, uid, fixed);
        assertEquals(2, report.attempt());
        assertEquals(List.of("REJECTED", "PASSED"), report.steps().stream()
                .filter(s -> s.phase().equals("BUILD")).map(GenerationReport.Step::status).toList());
        verify(reviewer, times(1)).chat(any(SystemMessage.class), any(UserMessage.class));
        assertTrue(Files.readString(versions.download(app, uid).resolve("App.vue")).contains("repair"));
    }

    @Test
    void recoveringInterruptedPublishKeepsOldReleaseAndFencesLateWriters() throws Exception {
        long one=generate("one",0,"release_one");
        site=versions.publish(app,uid,one,"release_old").key();
        long two=generate("two",one,"release_two");
        Path entry=releases.site(site).resolve("index.html");
        assertTrue(Files.readString(entry).contains("one"));

        // Simulate a process exit after the directory switch but before the database transaction committed.
        var pending=ledger.reserve(app,uid,"DEPLOY",two,null,"release_lost","");
        releases.prepare(pending.op().id(),versions.snapshot(app,two,true));
        releases.install(pending.op().id(),site,false);
        assertTrue(Files.readString(entry).contains("two"));
        db.update("UPDATE app_version_operation SET leaseUntil=DATE_SUB(NOW(),INTERVAL 1 MINUTE) WHERE id=?", pending.op().id());
        versions.recoverExpired();
        assertTrue(Files.readString(entry).contains("one"));
        assertEquals("EXPIRED",ledger.operation(app,"release_lost").state());
        assertThrows(BusinessException.class,()->ledger.publish(pending,site));
        assertEquals(one,ledger.owner(app,uid).online());
        assertEquals(site,versions.publish(app,uid,two,"finish_release").key());
        assertTrue(Files.readString(entry).contains("two"));
        assertEquals(two,ledger.owner(app,uid).online());
    }

    @Test
    void unchangedGenerationIsRecordedOnceAndPagesAreStable() {
        long one=generate("same",0,"generation_one");
        long two=generate("same",one,"generation_two");
        assertNotEquals(one,two);
        assertTrue(ledger.revision(app,two).unchanged());
        assertEquals(ledger.revision(app,one).snapshotKey(),ledger.revision(app,two).snapshotKey());
        assertThrows(BusinessException.class,()->generate("different",one,"generation_two"));
        var page=versions.history(app,uid,Integer.MAX_VALUE,1);
        assertTrue(page.hasMore());
        assertEquals(two,page.records().getFirst().id());
        assertEquals(one,versions.history(app,uid,2,1).records().getFirst().id());
        assertThrows(BusinessException.class,()->versions.history(app,uid+1,2,1));
    }

    @Test
    void onlyUnreferencedInterruptedSnapshotsAreCollectedAfterGracePeriod() throws Exception {
        long one = generate("stable", 0, "stable_base");
        var lost = ledger.reserve(app, uid, "GENERATE", one, null, "lost_commit", "lost");
        var work = store.prepare(app, lost.op().id(), null);
        Files.writeString(work.resolve("index.html"), "<html>uncommitted</html>");
        ledger.stage(lost, "VERIFYING");
        var uncommitted = versions.seal(lost);
        // Simulate a crash after the rename but before the DB commit.
        db.update("UPDATE app_version_operation SET leaseUntil=DATE_SUB(NOW(),INTERVAL 1 MINUTE) WHERE id=?", lost.op().id());
        versions.recoverExpired();
        versions.cleanAbandoned();
        assertTrue(Files.exists(uncommitted.source()));
        assertEquals(one, ledger.owner(app,uid).head());
        db.update("UPDATE app_version_operation SET updateTime=DATE_SUB(NOW(),INTERVAL 2 DAY) WHERE id=?", lost.op().id());
        var candidate = ledger.abandoned().stream().filter(c -> c.operationId() == lost.op().id()).findFirst().orElseThrow();
        var newer = ledger.reserve(app, uid, "GENERATE", one, null, "new_writer", "next");
        assertFalse(ledger.quarantine(candidate));
        ledger.fail(newer, null);
        versions.cleanAbandoned();
        assertFalse(Files.exists(uncommitted.source()));
        assertTrue(Files.exists(versions.snapshot(app,one,true).source()));
        assertFalse(ledger.quarantine(candidate));

        var interrupted = ledger.reserve(app, uid, "GENERATE", one, null, "interrupted", "reuse");
        work = store.prepare(app, interrupted.op().id(), null);
        Files.writeString(work.resolve("index.html"), "<html><body>reuse</body></html>");
        ledger.stage(interrupted, "VERIFYING");
        var shared = versions.seal(interrupted);
        ledger.fail(interrupted, new IOException("commit unavailable"));
        versions.release(interrupted);
        long two = generate("reuse", one, "reuse_after_failure");
        assertEquals(shared.key(),ledger.revision(app,two).snapshotKey());
        db.update("UPDATE app_version_operation SET updateTime=DATE_SUB(NOW(),INTERVAL 2 DAY) WHERE id=?", interrupted.op().id());
        versions.cleanAbandoned();
        assertEquals(shared.key(),versions.snapshot(app,two,true).key());
        assertTrue(ledger.abandoned().stream().noneMatch(c -> c.appId() == app));
    }

    @Test
    void cancelledStreamAndInterruptedConnectionCannotCreateVersions() throws Exception {
        long one=generate("safe",0,"base_request");
        var model=mock(AiCodeGeneratorService.class);
        doReturn(model).when(factory).createForMemory(any(),any(),any(),eq(uid));
        when(model.generateHtmlCodeStream("cancel")).thenReturn(Flux.just("unfinished").concatWith(Flux.never()));
        var first=generator.generate(app,uid,"cancel",one,"cancel_request").next().block(Duration.ofSeconds(10));
        assertNotNull(first);
        for (int i=0;i<100 && ledger.owner(app,uid).active()!=null;i++) Thread.sleep(20);
        assertEquals("CANCELLED",ledger.operation(app,"cancel_request").state());
        assertEquals(one,ledger.owner(app,uid).head());
        when(model.generateHtmlCodeStream("lost")).thenReturn(Flux.error(new IOException("disconnected")));
        var stream=new String(get("/app/chat/gen/code?appId="+app+"&message=lost&requestId=lost_request&expectedCurrentVersionId="+one).body());
        assertTrue(stream.contains("business-error")&&!stream.contains("version-saved"),stream);
        assertEquals("FAILED",ledger.operation(app,"lost_request").state());
        assertEquals(one,ledger.owner(app,uid).head());
        assertEquals(1,ledger.list(app,Integer.MAX_VALUE,10).size());
    }

    private static final String ACCEPT = """
            {"verdict":"PASS","summary":"已按要求补齐交互","issues":[]}
            """;
    private static final String FIX = """
            {"verdict":"REPAIR","summary":"按钮交互未完成","issues":["index.html 中的保存按钮缺少点击处理"]}
            """;

    private ChatResponse answer(String jsonText) {
        return ChatResponse.builder().aiMessage(AiMessage.from(jsonText)).finishReason(FinishReason.STOP).build();
    }

    private AiCodeGeneratorService developer() {
        var ai = mock(AiCodeGeneratorService.class);
        doAnswer(call -> {
            memory.set(call.<MessageWindowChatMemory>getArgument(1).messages().toString());
            return ai;
        }).when(factory).createForMemory(any(), any(), any(), eq(uid));
        return ai;
    }

    @Test
    void realAgentTransportFeedsBackDefectsAndReviewsTheNewCandidate() throws Exception {
        var server = com.sun.net.httpserver.HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var inputs = new CopyOnWriteArrayList<JsonNode>();
        String draft = "<html><button>保存</button></html>";
        String fixed = "<html><button onclick='save()'>保存</button><script>function save(){}</script></html>";
        var completions = List.of(draft, FIX, fixed, ACCEPT);
        server.createContext("/chat/completions", request -> {
            try (request) {
                var input = json.readTree(request.getRequestBody());
                int i = inputs.size();
                inputs.add(input);
                boolean developer = input.path("stream").asBoolean();
                String content = json.writeValueAsString(completions.get(i));
                String payload = developer
                        ? "data: {\"choices\":[{\"delta\":{\"content\":" + content + "},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n"
                        : """
                        {"choices":[{"message":{"role":"assistant","content":%s},"finish_reason":"stop"}],
                         "usage":{"prompt_tokens":200,"completion_tokens":40,"total_tokens":240}}
                        """.formatted(content);
                byte[] bytes = payload.getBytes(UTF_8);
                request.getResponseHeaders().set("Content-Type", developer ? "text/event-stream" : "application/json");
                request.sendResponseHeaders(200, bytes.length);
                request.getResponseBody().write(bytes);
            }
        });
        server.start();
        try {
            var settings = mock(ModelSettingsService.class);
            var profile = spy(new ModelProfile("openai", "integration-model", UUID.randomUUID().toString()));
            doReturn("http://127.0.0.1:" + server.getAddress().getPort()).when(profile).baseUrl();
            when(settings.find(uid)).thenReturn(Optional.of(profile));
            var real = new AiCodeGeneratorServiceFactory();
            setField(real, "modelSettingsService", settings);
            setField(real, "aiModelMonitorListener", monitor);
            when(factory.openSession(CodeGenTypeEnum.HTML, uid)).thenAnswer(c -> real.openSession(CodeGenTypeEnum.HTML, uid));
            var events = generator.generate(app, uid, "添加保存按钮", 0L, "actual_transport", "TEAM")
                    .collectList().block(Duration.ofSeconds(30));
            assertNotNull(events);
            assertEquals("version-saved", events.getLast().name());
            assertEquals(4, inputs.size());
            verify(settings, times(1)).find(uid);
            assertEquals(List.of(true, false, true, false), inputs.stream().map(i -> i.path("stream").asBoolean()).toList());
            for (int i : List.of(1, 3)) {
                var review = inputs.get(i);
                assertEquals(2, review.path("messages").size());
                assertFalse(review.hasNonNull("tools") && !review.path("tools").isEmpty());
                var payload = json.readTree(review.at("/messages/1/content").asText());
                assertEquals("添加保存按钮", payload.path("requirement").asText());
                assertEquals(i == 1 ? draft : fixed, payload.at("/files/index.html").asText());
            }
            String repairContext = inputs.get(2).path("messages").toString();
            assertTrue(repairContext.contains("缺少点击处理") && repairContext.contains(draft));
            var state = ledger.owner(app, uid);
            var report = versions.report(app, uid, state.head());
            assertEquals(List.of(1, 1, 1, 1), report.steps().stream()
                    .map(GenerationReport.Step::modelCalls).filter(Objects::nonNull).toList());
            assertEquals(List.of(240, 240), report.steps().stream()
                    .map(GenerationReport.Step::tokens).filter(Objects::nonNull).toList());
            assertEquals(2, ledger.turns(state).size());
            assertEquals(fixed, ledger.turns(state).getLast().text());
            assertFalse(report.toString().contains(profile.apiKey()));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void teamRepairsAcrossGatesAndCommitsExactlyOneVersionAndOneDialogue() throws Exception {
        long base = generate("initial", 0, "original_version");
        site = versions.publish(app, uid, base, "publish_original").key();
        var ai = developer();
        String finalPage = "<html><body><button onclick='save()'>保存</button><script>function save(){}</script></body></html>";
        when(ai.generateHtmlCodeStream("submit")).thenReturn(Flux.just("<html>incomplete"),
                Flux.just("<html><button>保存</button></html>"), Flux.just(finalPage));
        when(reviewer.chat(any(SystemMessage.class), any(UserMessage.class))).thenReturn(answer(FIX), answer(ACCEPT));
        String stream = new String(get("/app/chat/gen/code?appId=" + app
                + "&message=submit&mode=TEAM&requestId=team_submit&expectedCurrentVersionId=" + base).body(),
                java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(stream.contains("event:generation-progress") && stream.contains("\"phase\":\"REPAIR\""), stream);
        assertEquals(1, stream.split("event:version-saved", -1).length - 1, stream);
        assertTrue(stream.indexOf("event:version-saved") < stream.indexOf("event:done"));
        var state = ledger.owner(app, uid);
        long head = state.head();
        assertEquals(2, ledger.revision(app, head).versionNo());
        assertEquals(base, state.online());
        assertEquals(finalPage, Files.readString(versions.download(app, uid).resolve("index.html")));
        assertTrue(memory.get().contains("缺少点击处理"));
        var turns = ledger.turns(state);
        assertEquals(4, turns.size());
        assertEquals("submit", turns.get(2).text());
        assertEquals(finalPage, turns.get(3).text());
        assertFalse(turns.toString().contains("缺少点击处理"));
        var report = versions.report(app, uid, head);
        assertEquals(3, report.attempt());
        assertEquals(1, report.changes().modified());
        assertEquals(2, report.steps().stream().filter(s -> s.status().equals("REJECTED")).count());
        assertEquals(List.of("PREPARE", "DEVELOP", "CHECK", "REPAIR", "CHECK", "REVIEW", "REPAIR", "CHECK", "REVIEW", "SEAL"),
                report.steps().stream().map(GenerationReport.Step::phase).toList());
        var httpReport = json.readTree(get("/app/version/report?appId=" + app + "&versionId=" + head).body()).path("data");
        assertEquals("TEAM", httpReport.path("mode").asText());
        assertEquals(1, httpReport.at("/steps/8/reviewedFiles").asInt());
        assertFalse(httpReport.toString().contains("onclick"));
        try (var snapshots = Files.list(store.snapshots(app))) {
            assertEquals(2, snapshots.count());
        }
        var replay = generator.generate(app, uid, "submit", base, "team_submit", "TEAM").collectList().block();
        assertNotNull(replay);
        assertEquals(1, replay.size());
        assertEquals(Long.toString(head), replay.getFirst().data().get("versionId"));
        assertThrows(BusinessException.class,
                () -> generator.generate(app, uid, "submit", base, "team_submit", "SMART").blockLast());
        verify(ai, times(3)).generateHtmlCodeStream("submit");
        verify(reviewer, times(2)).chat(any(SystemMessage.class), any(UserMessage.class));
        verify(factory, times(2)).openSession(any(), eq(uid)); // one base, one team
        var restored = versions.restore(uid, new RestoreRequest(app, base, head, "restore_original"));
        assertNull(versions.report(app, uid, restored.id()));
        assertEquals(report, versions.report(app, uid, head));
        assertFalse(ledger.turns(ledger.owner(app, uid)).toString().contains("submit"));
        assertEquals(base, ledger.owner(app, uid).online());
    }

    @Test
    void smartRegeneratesAllTextFilesAndDoesNotReuseRejectedCss() throws Exception {
        db.update("UPDATE app SET codeGenType='multi_file' WHERE id=?", app);
        var ai = developer();
        String first = "```html\n<html><script src='absent.js'></script></html>\n```\n```css\nbody{color:red}\n```";
        String second = "```html\n<html><link rel='stylesheet' href='style.css'></html>\n```";
        String third = "```html\n<html><h1>complete</h1></html>\n```";
        when(ai.generateMultiFileCodeStream("repair")).thenReturn(Flux.just(first), Flux.just(second), Flux.just(third));
        generator.generate(app, uid, "repair", 0L, "smart_code", "SMART").blockLast(Duration.ofSeconds(20));
        var head = ledger.owner(app, uid).head();
        assertEquals(3, versions.report(app, uid, head).attempt());
        assertEquals(Set.of("index.html"), versions.snapshot(app, head, true).manifest().source().keySet());
        assertFalse(Files.exists(versions.download(app, uid).resolve("style.css")));
        verifyNoInteractions(reviewer);
    }

    @Test
    void reviewFailureAndBudgetExhaustionNeverPromoteACandidate() throws Exception {
        long base = generate("stable", 0, "base_version");
        site = versions.publish(app, uid, base, "publish_stable").key();
        var ai = developer();
        when(ai.generateHtmlCodeStream(anyString())).thenReturn(Flux.just("<html><button>保存</button></html>"));
        when(reviewer.chat(any(SystemMessage.class), any(UserMessage.class)))
                .thenReturn(answer("invalid"), answer(FIX), answer(FIX), answer(FIX))
                .thenThrow(new IllegalStateException("private-provider-response"));
        for (String id : List.of("bad_verdict", "never_pass", "provider_down")) {
            var error = assertThrows(BusinessException.class,
                    () -> generator.generate(app, uid, "save", base, id, "TEAM").blockLast(Duration.ofSeconds(20)));
            assertFalse(error.getMessage().contains("private-provider-response"));
            assertEquals("FAILED", ledger.operation(app, id).state());
            assertNull(ledger.operation(app, id).resultVersionId());
            var state = ledger.owner(app, uid);
            assertNull(state.active());
            assertEquals(base, state.head());
            assertEquals(base, state.online());
            assertEquals(2, ledger.turns(state).size());
            try (var entries = Files.list(store.snapshots(app))) { assertEquals(1, entries.count()); }
        }
        verify(ai, times(5)).generateHtmlCodeStream("save");
        assertThrows(BusinessException.class,
                () -> generator.generate(app, uid, "save", base, "unknown_mode", "OTHER").blockLast());
        assertNull(ledger.operation(app, "unknown_mode"));
    }

    @Test
    void identicalSourceRetainsSeparateReportsAndLegacyVersionsWorkWithoutReports() throws Exception {
        long first = generate("same", 0, "fast_same");
        when(reviewer.chat(any(SystemMessage.class), any(UserMessage.class))).thenReturn(answer(ACCEPT));
        generator.generate(app, uid, "same", first, "team_same", "TEAM").blockLast(Duration.ofSeconds(20));
        long second = ledger.owner(app, uid).head();
        assertEquals(ledger.revision(app, first).snapshotKey(), ledger.revision(app, second).snapshotKey());
        assertEquals(GenerationMode.FAST, versions.report(app, uid, first).mode());
        assertEquals(GenerationMode.TEAM, versions.report(app, uid, second).mode());
        assertEquals(new GenerationReport.Changes(0, 0, 0), versions.report(app, uid, second).changes());
        store.removeReport(app, ledger.revision(app, first).operationId());
        assertNull(versions.report(app, uid, first));
        assertNotNull(versions.report(app, uid, second));
        assertThrows(BusinessException.class, () -> versions.report(app, uid + 1, second));
        assertThrows(BusinessException.class, () -> versions.report(app, uid, second + 1));
    }

    @Test
    void unavailableReportDirectoryDoesNotPublishAPartialVersion() throws Exception {
        var directory = store.snapshots(app).resolveSibling("reports");
        Files.createDirectories(directory.getParent());
        Files.writeString(directory, "test fixture");
        var error = assertThrows(BusinessException.class, () -> generate("unsaved", 0, "no_report_directory"));
        assertTrue(error.getMessage().contains("运行报告"));
        assertNull(ledger.owner(app, uid).head());
        assertNull(ledger.owner(app, uid).active());
        assertNull(ledger.operation(app, "no_report_directory").resultVersionId());
        assertEquals("FAILED", ledger.operation(app, "no_report_directory").state());
        assertTrue(ledger.list(app, Integer.MAX_VALUE, 20).isEmpty());
        Files.delete(directory);
        long first = generate("unsaved", 0, "report_recovered");
        assertEquals(1, ledger.revision(app, first).versionNo());
        assertNotNull(versions.report(app, uid, first));
    }

    @Test
    @EnabledIfEnvironmentVariable(named="CODEGENESIS_VERSION_UI", matches="true")
    void existingGenerationCanBeStoppedFromAnotherTab() throws Exception {
        long base = generate("stable", 0, "tab_original");
        var ai = developer();
        var started = new CountDownLatch(1);
        when(ai.generateHtmlCodeStream("stop")).thenReturn(Flux.<String>never().doOnSubscribe(s -> started.countDown()));
        var result = generator.generate(app, uid, "stop", base, "other_tab", "TEAM").collectList().toFuture();
        try {
            assertTrue(started.await(10, TimeUnit.SECONDS));
            var cookies = ((CookieManager)client.cookieHandler().orElseThrow()).getCookieStore().getCookies();
            new VersionBrowser().verifyStop(url(""), cookies);
            assertThrows(ExecutionException.class, () -> result.get(10, TimeUnit.SECONDS));
            assertEquals("CANCELLED", ledger.operation(app, "other_tab").state());
            assertEquals(base, ledger.owner(app, uid).head());
        } finally {
            result.cancel(true);
        }
    }

    @Test
    void explicitStopIsAuthorizedIdempotentAndCannotCancelANewerGeneration() throws Exception {
        long base = generate("stable", 0, "cancel_base");
        var ai = developer();
        var started = new CountDownLatch(1);
        when(ai.generateHtmlCodeStream("stop")).thenReturn(Flux.<String>never().doOnSubscribe(s -> started.countDown()));
        var result = generator.generate(app, uid, "stop", base, "cancel_target", "TEAM").collectList().toFuture();
        assertTrue(started.await(10, TimeUnit.SECONDS));
        var op = ledger.owner(app, uid).active();
        assertNotNull(op);
        assertThrows(BusinessException.class, () -> versions.cancel(app, uid + 1, "cancel_target"));
        assertThrows(BusinessException.class, () -> versions.cancel(app, uid, "missing_id"));
        assertEquals("SUCCEEDED", versions.cancel(app, uid, "cancel_base").state());
        assertEquals(op, ledger.owner(app, uid).active());
        var target = Map.of("appId", app, "requestId", "cancel_target");
        assertEquals("CANCELLED", post("/app/version/cancel", target).at("/data/state").asText());
        var error = assertThrows(ExecutionException.class, () -> result.get(10, TimeUnit.SECONDS));
        assertEquals(40906, ((BusinessException) error.getCause()).getCode());
        assertEquals("CANCELLED", post("/app/version/cancel", target).at("/data/state").asText());
        assertEquals(2, db.queryForObject("SELECT COUNT(*) FROM chat_history WHERE appId=? AND operationId=?",
                Integer.class, app, op));
        assertEquals(base, ledger.owner(app, uid).head());
        assertNull(ledger.owner(app, uid).active());
        assertNull(store.readReport(app, op));
        verifyNoInteractions(reviewer);
        var next = versions.begin(app, uid, "DEPLOY", base, null, "deploy_pending", "");
        try {
            assertThrows(BusinessException.class, () -> versions.cancel(app, uid, "deploy_pending"));
            assertEquals("CANCELLED", versions.cancel(app, uid, "cancel_target").state());
            assertEquals(next.op().id(), ledger.owner(app, uid).active());
        } finally {
            ledger.fail(next, null);
            versions.release(next);
        }
    }

    @Test
    void cancellingDuringReviewDiscardsCandidateAndFencesLateApproval() throws Exception {
        long base = generate("stable", 0, "team_cancel_base");
        var inReview = new CountDownLatch(1);
        var unblock = new CountDownLatch(1);
        var returned = new CountDownLatch(1);
        when(reviewer.chat(any(SystemMessage.class), any(UserMessage.class))).thenAnswer(call -> {
            inReview.countDown();
            try {
                unblock.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
                // Simulate a provider returning a stale approval after the caller disconnected.
            } finally {
                returned.countDown();
            }
            return answer(ACCEPT);
        });
        var subscription = generator.generate(app, uid, "new", base, "cancel_review", "TEAM").subscribe();
        try {
            assertTrue(inReview.await(10, TimeUnit.SECONDS));
            assertEquals(base, ledger.owner(app, uid).head());
            assertThrows(BusinessException.class, () -> generate("concurrent", base, "at_same_time"));
        } finally {
            subscription.dispose();
            unblock.countDown();
        }
        assertTrue(returned.await(5, TimeUnit.SECONDS));
        assertEquals("CANCELLED", ledger.operation(app, "cancel_review").state());
        assertNull(ledger.owner(app, uid).active());
        assertEquals(base, ledger.owner(app, uid).head());
        assertEquals(1, ledger.list(app, Integer.MAX_VALUE, 20).size());
    }
}
