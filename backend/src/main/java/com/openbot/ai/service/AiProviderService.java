package com.openbot.ai.service;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.ai.domain.AiAuthSession;
import com.openbot.ai.domain.AiProviderException;
import com.openbot.ai.dto.AiAuthDto;
import com.openbot.ai.dto.AiModelDto;
import com.openbot.ai.dto.AiProviderDto;
import com.openbot.ai.dto.AiProviderListDto;
import com.openbot.ai.service.AiCliRunner.CommandResult;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class AiProviderService {

    private static final Duration VERSION_TIMEOUT = Duration.ofSeconds(8);
    private static final Duration STATUS_TIMEOUT = Duration.ofSeconds(8);
    private static final Duration MODEL_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration AUTH_TIMEOUT = Duration.ofMinutes(10);
    private static final Duration CACHE_AGE = Duration.ofSeconds(5);
    private static final Pattern VERSION = Pattern.compile("\\b(\\d+\\.\\d+(?:\\.\\d+)?(?:[-+][\\w.-]+)?)\\b");
    private static final Pattern ANSI = Pattern.compile("\\u001B\\[[;\\d]*[ -/]*[@-~]");
    private static final Pattern URL = Pattern.compile("https://[^\\s<>\"']+");
    private static final Pattern CODEX_CODE = Pattern.compile("\\b[A-Z0-9]{4,8}-[A-Z0-9]{4,8}\\b");
    private static final Pattern KIMI_CODE = Pattern.compile(
            "(?i)(?:enter\\s+)?code:\\s*([A-Z0-9]{4,12}(?:-[A-Z0-9]{2,12}){0,3})"
    );
    private static final Pattern KIMI_TOKEN_FILE = Pattern.compile("^kimi-code(?:-env-[0-9a-f]+)?\\.json$");
    private static final String CODEX_DEVICE_PAGE = "https://auth.openai.com/codex/device";

    private static final List<AiModelDto> CODEX_FALLBACK = List.of(
            new AiModelDto("gpt-6.2-sol", "GPT-6.2 Sol"),
            new AiModelDto("gpt-6.2-astra", "GPT-6.2 Astra"),
            new AiModelDto("gpt-6.1-terra", "GPT-6.1 Terra"),
            new AiModelDto("gpt-6.1-sol", "GPT-6.1 Sol"),
            new AiModelDto("gpt-6-astra", "GPT-6 Astra"),
            new AiModelDto("gpt-6-sol", "GPT-6 Sol"),
            new AiModelDto("gpt-5.6-sol", "GPT-5.6 Sol"),
            new AiModelDto("gpt-5.6-terra", "GPT-5.6 Terra"),
            new AiModelDto("gpt-5.6-luna", "GPT-5.6 Luna"),
            new AiModelDto("gpt-5.5", "GPT-5.5"),
            new AiModelDto("gpt-5.4", "GPT-5.4"),
            new AiModelDto("gpt-5.3-codex-spark", "GPT-5.3 Codex Spark")
    );

    private static final List<AiModelDto> KIMI_MODELS = List.of(
            new AiModelDto("kimi-code/k3", "Kimi K3"),
            new AiModelDto("kimi-code/k3-256k", "Kimi K3 256K"),
            new AiModelDto("kimi-code/kimi-for-coding", "Kimi for Coding"),
            new AiModelDto("kimi-code/kimi-for-coding-highspeed", "Kimi for Coding Highspeed")
    );

    private final AiCliRunner runner;
    private final ObjectMapper json;
    private final String codexCli;
    private final String kimiCli;
    private final Map<String, ModelCatalog> modelCache = new ConcurrentHashMap<>();
    private final Map<String, AiAuthSession> authSessions = new ConcurrentHashMap<>();
    private final Set<Runnable> readyListeners = new CopyOnWriteArraySet<>();
    private final Object describeLock = new Object();
    private final Object authLock = new Object();
    private volatile AiProviderListDto cached;
    private volatile Instant cachedAt;
    private volatile String codexBillingKind;

    public AiProviderService(
            AiCliRunner runner,
            ObjectMapper json,
            @Value("${openbot.ai.codex-cli:codex}") String codexCli,
            @Value("${openbot.ai.kimi-cli:kimi}") String kimiCli
    ) {
        this.runner = runner;
        this.json = json;
        this.codexCli = codexCli;
        this.kimiCli = kimiCli;
    }

    public AiProviderListDto describe(boolean fresh) {
        // 1. 查询缓存
        if (!fresh && cached != null && cachedAt != null
                && Duration.between(cachedAt, Instant.now()).compareTo(CACHE_AGE) < 0) {
            return cached;
        }
        synchronized (describeLock) {
            if (!fresh && cached != null && cachedAt != null
                    && Duration.between(cachedAt, Instant.now()).compareTo(CACHE_AGE) < 0) {
                return cached;
            }
            Instant now = Instant.now();
            // 2. 使用 CLI 命令去查询本机是否有 codex 和 Kimi
            AiProviderListDto next = new AiProviderListDto(
                    List.of(describeCodex(false), describeKimi(false)),
                    now
            );
            cached = next;
            cachedAt = now;
            return next;
        }
    }

    public String codexBillingKind() {
        return codexBillingKind;
    }

    public void onProviderReady(Runnable listener) {
        readyListeners.add(listener);
    }

    public AiProviderListDto check(String providerId) {
        requireProvider(providerId);
        loadModels(providerId, true);
        return describe(true);
    }

    public AiProviderListDto refreshModels(String providerId) {
        requireProvider(providerId);
        loadModels(providerId, true);
        return describe(true);
    }

    public AiAuthDto startAuth(String providerId) {
        requireProvider(providerId);
        AiProviderDto current = provider(providerId);
        if (!current.isInstalled()) {
            throw new AiProviderException(AiProviderException.Reason.NOT_INSTALLED,
                    current.getReason() == null ? "没有检测到 CLI" : current.getReason());
        }
        if (Boolean.TRUE.equals(current.getAuthenticated())) {
            return new AiAuthDto(null, providerId, "succeeded", null, null, "已经登录", null);
        }

        synchronized (authLock) {
            AiAuthSession existing = findWaitingSession(providerId);
            if (existing != null) {
                return authDto(existing);
            }

            List<String> command = providerId.equals("codex")
                    ? List.of(codexCli, "login", "--device-auth")
                    : List.of(kimiCli, "login");
            Process process;
            try {
                process = new ProcessBuilder(command).redirectErrorStream(true).start();
            } catch (IOException exception) {
                throw new AiProviderException(AiProviderException.Reason.INTERNAL,
                        "无法启动登录命令，请确认 CLI 已正确安装");
            }

            Instant now = Instant.now();
            AiAuthSession session = new AiAuthSession(
                    UUID.randomUUID().toString(),
                    providerId,
                    now,
                    now.plus(AUTH_TIMEOUT),
                    process
            );
            authSessions.put(session.getFlowId(), session);
            Thread.ofVirtual().start(() -> collectAuth(providerId, session));
            return authDto(session);
        }
    }

    public AiAuthDto authStatus(String providerId, String flowId) {
        AiAuthSession session = authSessions.get(flowId);
        if (session == null || !session.getProviderId().equals(providerId)) {
            throw new AiProviderException(AiProviderException.Reason.NOT_FOUND, "登录会话不存在或已结束");
        }
        if ("waiting".equals(session.getPhase()) && Instant.now().isAfter(session.getExpiresAt())) {
            runner.stop(session.getProcess());
            session.finish("expired", "登录已超时，请重新开始");
        }
        return authDto(session);
    }

    public AiAuthDto cancelAuth(String providerId, String flowId) {
        AiAuthSession session = authSessions.get(flowId);
        if (session == null || !session.getProviderId().equals(providerId)) {
            throw new AiProviderException(AiProviderException.Reason.NOT_FOUND, "登录会话不存在或已结束");
        }
        if ("waiting".equals(session.getPhase())) {
            runner.stop(session.getProcess());
            session.finish("cancelled", "已取消登录");
        }
        return authDto(session);
    }

    public AiProviderListDto signOut(String providerId) {
        requireProvider(providerId);
        synchronized (authLock) {
            AiAuthSession waiting = findWaitingSession(providerId);
            if (waiting != null) {
                runner.stop(waiting.getProcess());
                waiting.finish("cancelled", "已取消登录并退出");
            }
        }

        if (providerId.equals("codex")) {
            CommandResult result = runner.run(List.of(codexCli, "logout"), Duration.ofSeconds(15));
            if (result.isStarted() && result.getExitCode() != 0 && !result.isTimedOut()) {
                throw new AiProviderException(AiProviderException.Reason.INTERNAL, "Codex 退出登录失败");
            }
        } else {
            removeKimiCredentials();
        }
        modelCache.remove(providerId);
        cached = null;
        cachedAt = null;
        return describe(true);
    }

    private AiProviderDto provider(String providerId) {
        return describe(true).getProviders().stream()
                .filter(provider -> provider.getId().equals(providerId))
                .findFirst()
                .orElseThrow(() -> new AiProviderException(AiProviderException.Reason.NOT_FOUND, "未知的 AI 提供方"));
    }

    private AiProviderDto describeCodex(boolean refreshModels) {
        CommandResult versionResult = runner.run(List.of(codexCli, "--version"), VERSION_TIMEOUT);
        if (!versionResult.isStarted()) {
            codexBillingKind = null;
            return unavailable("codex", "Codex", "本机没有找到 codex 命令",
                    new ModelCatalog(CODEX_FALLBACK, CODEX_FALLBACK.get(0).getId(), "fallback"));
        }

        AuthCheck login = codexLogin();
        codexBillingKind = login.getBillingKind();
        ModelCatalog catalog = loadModels("codex", refreshModels);
        String version = versionOf(versionResult.getOutput());
        return provider(
                "codex",
                "Codex",
                true,
                login.getAuthenticated(),
                version,
                login.getReason(),
                catalog
        );
    }

    private AiProviderDto describeKimi(boolean refreshModels) {
        CommandResult versionResult = runner.run(List.of(kimiCli, "--version"), VERSION_TIMEOUT);
        if (!versionResult.isStarted()) {
            return unavailable("kimi", "Kimi", "本机没有找到 kimi 命令",
                    new ModelCatalog(KIMI_MODELS, KIMI_MODELS.get(0).getId(), "manifest"));
        }

        AuthCheck login = kimiLogin();
        ModelCatalog catalog = loadModels("kimi", refreshModels);
        String version = versionOf(versionResult.getOutput());
        return provider(
                "kimi",
                "Kimi",
                true,
                login.getAuthenticated(),
                version,
                login.getReason(),
                catalog
        );
    }

    private AiProviderDto provider(
            String id,
            String name,
            boolean installed,
            Boolean authenticated,
            String version,
            String reason,
            ModelCatalog catalog
    ) {
        String state = Boolean.TRUE.equals(authenticated)
                ? "ready"
                : Boolean.FALSE.equals(authenticated) ? "needs-sign-in" : "needs-attention";
        return new AiProviderDto(
                id,
                name,
                installed,
                authenticated,
                state,
                version,
                Boolean.TRUE.equals(authenticated) ? "已登录" : null,
                reason,
                catalog.getModels(),
                catalog.getDefaultModel(),
                catalog.getSource(),
                "device-code",
                installed && !Boolean.TRUE.equals(authenticated),
                installed && Boolean.TRUE.equals(authenticated)
        );
    }

    private AiProviderDto unavailable(String id, String name, String reason, ModelCatalog catalog) {
        return new AiProviderDto(
                id,
                name,
                false,
                false,
                "not-installed",
                null,
                null,
                reason,
                catalog.getModels(),
                catalog.getDefaultModel(),
                catalog.getSource(),
                "device-code",
                false,
                false
        );
    }

    private AuthCheck codexLogin() {
        CommandResult result = runner.run(List.of(codexCli, "login", "status"), STATUS_TIMEOUT);
        String output = clean(result.getOutput());
        if (result.getExitCode() == 0
                && Pattern.compile("(?im)^(?:logged in|api key configured)\\b").matcher(output).find()) {
            String billingKind = null;
            if (Pattern.compile("(?im)^logged in using ChatGPT\\b").matcher(output).find()) {
                billingKind = "subscription";
            } else if (Pattern.compile("(?im)^(?:logged in using an API key|api key configured)\\b")
                    .matcher(output).find()) {
                billingKind = "metered";
            }
            return new AuthCheck(true, null, billingKind);
        }
        if (Pattern.compile("(?im)^(?:not logged in|error checking login status)\\b").matcher(output).find()) {
            return new AuthCheck(false, "尚未登录 Codex");
        }
        return new AuthCheck(null,
                result.isTimedOut() ? "读取 Codex 登录状态超时" : "暂时无法确认 Codex 登录状态");
    }

    private AuthCheck kimiLogin() {
        Path root = kimiHome().resolve("credentials");
        if (!Files.isDirectory(root)) {
            return new AuthCheck(false, "尚未登录 Kimi");
        }
        try (var files = Files.list(root)) {
            boolean foundAny = false;
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                if (!KIMI_TOKEN_FILE.matcher(file.getFileName().toString()).matches()) {
                    continue;
                }
                foundAny = true;
                try {
                    JsonNode token = json.readTree(file.toFile());
                    String access = token.path("access_token").asText("");
                    String refresh = token.path("refresh_token").asText("");
                    if (!(access.isBlank() && refresh.isBlank())) {
                        return new AuthCheck(true, null);
                    }
                } catch (IOException ignored) {
                    // Another process may still be writing this file.
                }
            }
            return new AuthCheck(false, foundAny ? "Kimi 登录已失效，请重新登录" : "尚未登录 Kimi");
        } catch (IOException exception) {
            return new AuthCheck(null, "无法读取 Kimi 登录状态");
        }
    }

    private void removeKimiCredentials() {
        Path root = kimiHome().resolve("credentials");
        if (!Files.isDirectory(root)) {
            return;
        }
        try (var files = Files.list(root)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                if (KIMI_TOKEN_FILE.matcher(file.getFileName().toString()).matches()) {
                    Files.deleteIfExists(file);
                }
            }
        } catch (IOException exception) {
            throw new AiProviderException(AiProviderException.Reason.INTERNAL, "无法清除 Kimi 登录信息");
        }
    }

    private ModelCatalog loadModels(String providerId, boolean refresh) {
        if (!refresh) {
            ModelCatalog cachedModels = modelCache.get(providerId);
            if (cachedModels != null) {
                return cachedModels;
            }
        }
        ModelCatalog loaded = providerId.equals("codex")
                ? readCodexModels().orElse(new ModelCatalog(CODEX_FALLBACK, CODEX_FALLBACK.get(0).getId(), "fallback"))
                : new ModelCatalog(KIMI_MODELS, KIMI_MODELS.get(0).getId(), "manifest");
        modelCache.put(providerId, loaded);
        return loaded;
    }

    private java.util.Optional<ModelCatalog> readCodexModels() {
        Process process;
        try {
            process = new ProcessBuilder(codexCli, "app-server", "-c", "model_provider=\"openai\"")
                    .redirectErrorStream(true)
                    .start();
        } catch (IOException exception) {
            return java.util.Optional.empty();
        }

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<ModelCatalog> read = executor.submit(() -> exchangeCodexModels(process));
            try {
                return java.util.Optional.ofNullable(read.get(MODEL_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS));
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            } catch (ExecutionException | TimeoutException ignored) {
                // A fallback list keeps the UI usable while the installed CLI cannot answer.
            } finally {
                runner.stop(process);
            }
        }
        return java.util.Optional.empty();
    }

    private ModelCatalog exchangeCodexModels(Process process) throws IOException {
        try (BufferedWriter input = new BufferedWriter(
                new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
             BufferedReader output = new BufferedReader(
                     new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            int nextId = 1;
            Map<Integer, String> pending = new HashMap<>();
            send(input, "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\","
                    + "\"params\":{\"clientInfo\":{\"name\":\"openbot\",\"version\":\"1\"}}}");
            pending.put(1, "initialize");

            List<JsonNode> rows = new ArrayList<>();
            while (true) {
                String line = output.readLine();
                if (line == null) {
                    return null;
                }
                JsonNode message;
                try {
                    message = json.readTree(line);
                } catch (IOException ignored) {
                    continue;
                }
                int id = message.path("id").asInt(-1);
                String kind = pending.remove(id);
                if (kind == null) {
                    continue;
                }
                if (message.has("error")) {
                    return null;
                }
                if (kind.equals("initialize")) {
                    send(input, "{\"jsonrpc\":\"2.0\",\"method\":\"initialized\",\"params\":{}}");
                    int modelId = nextId++;
                    pending.put(modelId, "models");
                    send(input, "{\"jsonrpc\":\"2.0\",\"id\":" + modelId
                            + ",\"method\":\"model/list\",\"params\":{\"cursor\":null,\"limit\":100}}");
                    continue;
                }

                JsonNode page = message.path("result");
                if (page.path("data").isArray()) {
                    page.path("data").forEach(rows::add);
                }
                String cursor = page.path("nextCursor").asText("");
                if (!cursor.isBlank()) {
                    int modelId = nextId++;
                    pending.put(modelId, "models");
                    send(input, "{\"jsonrpc\":\"2.0\",\"id\":" + modelId
                            + ",\"method\":\"model/list\",\"params\":{\"cursor\":"
                            + json.writeValueAsString(cursor) + ",\"limit\":100}}");
                    continue;
                }
                return catalogFromRows(rows);
            }
        }
    }

    private ModelCatalog catalogFromRows(List<JsonNode> rows) {
        List<AiModelDto> models = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String defaultModel = null;
        for (JsonNode row : rows) {
            if (row.path("hidden").asBoolean(false)) {
                continue;
            }
            String id = row.path("id").asText("").trim();
            if (id.isBlank() || !seen.add(id)) {
                continue;
            }
            String label = row.path("displayName").asText("").trim();
            models.add(new AiModelDto(id, label.isBlank() ? id : label));
            if (row.path("isDefault").asBoolean(false)) {
                defaultModel = id;
            }
        }
        if (models.isEmpty()) {
            return null;
        }
        // An unauthenticated CLI can expose only the account's currently configured custom model.
        // Keep that live row first and append the official fallback so the list remains usable.
        for (AiModelDto fallback : CODEX_FALLBACK) {
            if (seen.add(fallback.getId())) {
                models.add(fallback);
            }
        }
        if (defaultModel == null || !defaultModel.startsWith("gpt-")) {
            defaultModel = CODEX_FALLBACK.get(0).getId();
        }
        return new ModelCatalog(models, defaultModel, "live");
    }

    private void send(BufferedWriter input, String message) throws IOException {
        input.write(message);
        input.newLine();
        input.flush();
    }

    private void collectAuth(String providerId, AiAuthSession session) {
        try (BufferedReader output = new BufferedReader(
                new InputStreamReader(session.getProcess().getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = output.readLine()) != null) {
                session.appendOutput(line);
                applyPrompt(providerId, session);
            }
            int exitCode = session.getProcess().waitFor();
            AuthCheck login = providerId.equals("codex") ? codexLogin() : kimiLogin();
            if (Boolean.TRUE.equals(login.getAuthenticated())) {
                modelCache.remove(providerId);
                cached = null;
                cachedAt = null;
                session.finish("succeeded", "登录成功");
                for (Runnable listener : readyListeners) {
                    try {
                        listener.run();
                    } catch (RuntimeException ignored) {
                        // A later Bot read can still fill an unconfigured Bot.
                    }
                }
            } else {
                session.finish("failed", authFailure(providerId, exitCode, session.output()));
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            session.finish("cancelled", "登录已取消");
        } catch (IOException exception) {
            session.finish("failed", "登录过程意外中断，请重试");
        }
    }

    private void applyPrompt(String providerId, AiAuthSession session) {
        String text = clean(session.output());
        String page = null;
        Matcher urls = URL.matcher(text);
        while (urls.find()) {
            String candidate = trimUrl(urls.group());
            if (providerId.equals("codex") && isCodexPage(candidate)) {
                page = CODEX_DEVICE_PAGE;
            } else if (providerId.equals("kimi") && isKimiPage(candidate)) {
                page = normalizeKimiPage(candidate);
            }
        }

        Matcher codes = (providerId.equals("codex") ? CODEX_CODE : KIMI_CODE).matcher(text);
        String code = null;
        while (codes.find()) {
            code = providerId.equals("codex") ? codes.group() : codes.group(1);
        }
        if (providerId.equals("codex") && page == null && code != null) {
            page = CODEX_DEVICE_PAGE;
        }
        session.setPrompt(page, code);
    }

    private AiAuthDto authDto(AiAuthSession session) {
        return new AiAuthDto(
                session.getFlowId(),
                session.getProviderId(),
                session.getPhase(),
                session.getVerificationUrl(),
                session.getUserCode(),
                session.getMessage(),
                session.getExpiresAt()
        );
    }

    private AiAuthSession findWaitingSession(String providerId) {
        return authSessions.values().stream()
                .filter(session -> session.getProviderId().equals(providerId))
                .filter(session -> "waiting".equals(session.getPhase()))
                .findFirst()
                .orElse(null);
    }

    private void requireProvider(String providerId) {
        if (!providerId.equals("codex") && !providerId.equals("kimi")) {
            throw new AiProviderException(AiProviderException.Reason.NOT_FOUND, "未知的 AI 提供方");
        }
    }

    private String authFailure(String providerId, int exitCode, String output) {
        String cleaned = clean(output);
        if (Pattern.compile("(?i)expired|timed out").matcher(cleaned).find()) {
            return "登录验证码已过期，请重新开始";
        }
        if (Pattern.compile("(?i)denied|cancelled|canceled").matcher(cleaned).find()) {
            return "登录已在浏览器中取消";
        }
        String name = providerId.equals("codex") ? "Codex" : "Kimi";
        return name + " 登录未完成" + (exitCode == 0 ? "" : "，请检查终端输出后重试");
    }

    private Path kimiHome() {
        String configured = System.getenv("KIMI_CODE_HOME");
        if (configured != null && !configured.isBlank()) {
            return Path.of(configured);
        }
        return Path.of(System.getProperty("user.home"), ".kimi-code");
    }

    private String versionOf(String output) {
        Matcher matcher = VERSION.matcher(clean(output));
        return matcher.find() ? matcher.group(1) : null;
    }

    private String clean(String output) {
        return ANSI.matcher(output == null ? "" : output).replaceAll("");
    }

    private String trimUrl(String value) {
        return value.replaceAll("[),.;\\]]+$", "");
    }

    private boolean isCodexPage(String value) {
        return value.matches("https://auth\\.openai\\.com/codex/device/?");
    }

    private boolean isKimiPage(String value) {
        try {
            String host = java.net.URI.create(value).getHost();
            return host != null && (host.equals("kimi.com") || host.endsWith(".kimi.com")
                    || host.equals("kimi.ai") || host.endsWith(".kimi.ai"));
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private String normalizeKimiPage(String value) {
        try {
            java.net.URI uri = java.net.URI.create(value);
            String query = uri.getRawQuery();
            if (query == null || query.isBlank()) {
                return value;
            }
            for (String part : query.split("&")) {
                if (part.startsWith("user_code=")) {
                    return uri.getScheme() + "://" + uri.getRawAuthority() + uri.getRawPath() + "?" + part;
                }
            }
            return uri.getScheme() + "://" + uri.getRawAuthority() + uri.getRawPath();
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    @Getter
    @AllArgsConstructor
    private static final class AuthCheck {

        private final Boolean authenticated;
        private final String reason;
        private final String billingKind;

        private AuthCheck(Boolean authenticated, String reason) {
            this(authenticated, reason, null);
        }
    }

    @Getter
    @AllArgsConstructor
    private static final class ModelCatalog {

        private final List<AiModelDto> models;
        private final String defaultModel;
        private final String source;
    }
}
