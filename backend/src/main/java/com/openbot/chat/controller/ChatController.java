package com.openbot.chat.controller;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

import com.fasterxml.jackson.databind.JsonNode;
import com.openbot.chat.domain.AgentEventRecord;
import com.openbot.chat.domain.ChatException;
import com.openbot.chat.domain.ChatFile;
import com.openbot.chat.dto.ApprovalDecisionDto;
import com.openbot.chat.dto.ChatThreadDto;
import com.openbot.chat.dto.QuestionAnswerDto;
import com.openbot.chat.dto.SendMessageDto;
import com.openbot.chat.repository.AgentTurnRepository;
import com.openbot.chat.service.AgentEventBroker;
import com.openbot.chat.service.AgentTurnService;
import com.openbot.chat.service.ChatService;
import com.openbot.chat.vo.AgentTurnVo;
import com.openbot.chat.vo.ChatThreadVo;
import com.openbot.chat.vo.TurnDiagnosticsVo;
import com.openbot.common.ApiResponse;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/bots/{botId}/threads/{threadId}")
public class ChatController {

    private final ChatService chats;
    private final AgentTurnService turns;
    private final AgentTurnRepository turnRepository;
    private final AgentEventBroker events;

    public ChatController(
            ChatService chats,
            AgentTurnService turns,
            AgentTurnRepository turnRepository,
            AgentEventBroker events) {
        this.chats = chats;
        this.turns = turns;
        this.turnRepository = turnRepository;
        this.events = events;
    }

    @PutMapping("/model")
    public ApiResponse<ChatThreadVo> updateModel(
            @PathVariable String botId, @PathVariable String threadId, @RequestBody JsonNode body
    ) {
        JsonNode model = body.get("modelId");
        if (model == null || !(model.isTextual() || model.isNull())) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "请提供模型 ID，或用 null 跟随 Bot 默认模型");
        }
        turns.updateThreadModel(botId, threadId, model.asText(null));
        return ApiResponse.success(ChatThreadVo.from(chats.thread(botId, threadId)));
    }

    @PostMapping(value = "/turns", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<AgentTurnVo> startTurn(
            @PathVariable String botId,
            @PathVariable String threadId,
            @Valid @RequestBody SendMessageDto body,
            HttpServletResponse response) {
        AgentTurnVo turn = AgentTurnVo.from(turns.start(botId, threadId, body.getText()));
        response.setStatus(HttpStatus.ACCEPTED.value());
        return ApiResponse.success(turn);
    }

    @PostMapping(value = "/turns", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<AgentTurnVo>> startWithFiles(
            @PathVariable String botId,
            @PathVariable String threadId,
            @RequestParam(defaultValue = "") String text,
            @RequestParam("files") List<MultipartFile> files) {
        AgentTurnVo turn = AgentTurnVo.from(turns.start(botId, threadId, text, files));
        return ResponseEntity.accepted().body(ApiResponse.success(turn));
    }

    @GetMapping("/messages/{messageId}/attachments/{attachmentId}")
    public ResponseEntity<byte[]> download(
            @PathVariable String botId,
            @PathVariable String threadId,
            @PathVariable String messageId,
            @PathVariable String attachmentId) {
        ChatFile file = chats.attachment(botId, threadId, messageId, attachmentId);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.getName(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(file.getContent());
    }

    @GetMapping("/turns/{turnId}")
    public ApiResponse<AgentTurnVo> turn(
            @PathVariable String botId,
            @PathVariable String threadId,
            @PathVariable String turnId) {
        return ApiResponse.success(AgentTurnVo.from(turns.get(botId, threadId, turnId)));
    }

    @GetMapping("/turns/{turnId}/diagnostics")
    public ApiResponse<TurnDiagnosticsVo> diagnostics(
            @PathVariable String botId,
            @PathVariable String threadId,
            @PathVariable String turnId) {
        return ApiResponse.success(turns.diagnostics(botId, threadId, turnId));
    }

    @PostMapping("/turns/{turnId}/retry")
    public ApiResponse<AgentTurnVo> retry(
            @PathVariable String botId,
            @PathVariable String threadId,
            @PathVariable String turnId,
            @RequestParam(defaultValue = "false") boolean acknowledgeActivity,
            HttpServletResponse response) {
        AgentTurnVo retried = AgentTurnVo.from(turns.retry(botId, threadId, turnId, acknowledgeActivity));
        response.setStatus(HttpStatus.ACCEPTED.value());
        return ApiResponse.success(retried);
    }

    @PostMapping("/turns/{turnId}/cancel")
    public ApiResponse<AgentTurnVo> cancel(
            @PathVariable String botId,
            @PathVariable String threadId,
            @PathVariable String turnId) {
        return ApiResponse.success(AgentTurnVo.from(turns.cancel(botId, threadId, turnId)));
    }

    @PostMapping("/turns/{turnId}/delegation/cancel")
    public ApiResponse<Void> cancelDelegation(
            @PathVariable String botId, @PathVariable String threadId, @PathVariable String turnId
    ) {
        turns.cancelDelegation(botId, threadId, turnId);
        return ApiResponse.success(null);
    }

    @PostMapping("/turns/{turnId}/approval")
    public ApiResponse<Void> approve(
            @PathVariable String botId,
            @PathVariable String threadId,
            @PathVariable String turnId,
            @Valid @RequestBody ApprovalDecisionDto body) {
        turns.approve(botId, threadId, turnId, body.getRequestId(), body.getAllow());
        return ApiResponse.success(null);
    }

    @PostMapping("/turns/{turnId}/answer")
    public ApiResponse<Void> answer(
            @PathVariable String botId,
            @PathVariable String threadId,
            @PathVariable String turnId,
            @Valid @RequestBody QuestionAnswerDto body
    ) {
        turns.answerQuestion(botId, threadId, turnId, body.getRequestId(), body.getAnswers());
        return ApiResponse.success(null);
    }

    @GetMapping(value = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(
            @PathVariable String botId,
            @PathVariable String threadId,
            @RequestParam(name = "after", required = false) Long after,
            @RequestHeader(name = "Last-Event-ID", required = false) String lastEventId) {
        ChatThreadDto current = chats.thread(botId, threadId);
        long cursor = eventCursor(after, lastEventId, current.getEventCursor());
        SseEmitter emitter = new SseEmitter(0L);
        BlockingQueue<AgentEventRecord> queue = new LinkedBlockingQueue<>(2_048);
        AgentEventBroker.Subscription subscription = events.subscribe(threadId, event -> queue.offer(event));

        emitter.onCompletion(subscription::close);
        emitter.onTimeout(subscription::close);
        emitter.onError(ignored -> subscription.close());

        Thread.ofVirtual().name("openbot-events-" + threadId).start(() -> {
            long lastSent = cursor;
            long lastWireAt = System.currentTimeMillis();
            try {
                emitter.send(SseEmitter.event()
                        .name("ready")
                        .data(Map.of("cursor", cursor)));
                for (AgentEventRecord event : turnRepository.events(threadId, cursor)) {
                    send(emitter, event);
                    lastSent = event.getId();
                    lastWireAt = System.currentTimeMillis();
                }
                while (subscription.isOpen()) {
                    AgentEventRecord event = queue.poll(1, java.util.concurrent.TimeUnit.SECONDS);
                    if (event != null || System.currentTimeMillis() - lastWireAt >= 15_000) {
                        queue.clear();
                        for (AgentEventRecord persisted : turnRepository.events(threadId, lastSent)) {
                            send(emitter, persisted);
                            lastSent = persisted.getId();
                            lastWireAt = System.currentTimeMillis();
                        }
                        if (System.currentTimeMillis() - lastWireAt >= 15_000) {
                            emitter.send(SseEmitter.event().name("ping").data(Map.of()));
                            lastWireAt = System.currentTimeMillis();
                        }
                    }
                }
                emitter.complete();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            } catch (IOException | RuntimeException ignored) {
                subscription.close();
                emitter.completeWithError(ignored);
            }
        });
        return emitter;
    }

    private void send(SseEmitter emitter, AgentEventRecord event) throws IOException {
        emitter.send(SseEmitter.event()
                .id(Long.toString(event.getId()))
                .name("agent")
                .data(event));
    }

    private long eventCursor(Long after, String lastEventId, long latest) {
        if (lastEventId != null && !lastEventId.isBlank()) {
            try {
                return Math.max(0, Long.parseLong(lastEventId));
            } catch (NumberFormatException ignored) {
                // A malformed reconnect header falls back to the explicit cursor.
            }
        }
        return after == null ? latest : Math.max(0, after);
    }
}
