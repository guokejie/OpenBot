package com.openbot.chat.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.ai.dto.AiModelDto;
import com.openbot.ai.dto.AiProviderDto;
import com.openbot.ai.dto.AiProviderListDto;
import com.openbot.ai.service.AiProviderService;
import com.openbot.bot.domain.BotRecord;
import com.openbot.bot.memory.MemoryCaptureService;
import com.openbot.bot.repository.BotMemoryStore;
import com.openbot.bot.repository.BotRepository;
import com.openbot.bot.repository.BotSkillStore;
import com.openbot.bot.service.BotMemoryTool;
import com.openbot.bot.service.BotService;
import com.openbot.bot.service.BotSkillTool;
import com.openbot.chat.controller.ChatController;
import com.openbot.chat.controller.RoomController;
import com.openbot.chat.domain.AgentTurnRecord;
import com.openbot.chat.domain.AgentQuestion;
import com.openbot.chat.domain.ChatException;
import com.openbot.chat.domain.ProjectRoom;
import com.openbot.chat.domain.ProjectRoom.Step;
import com.openbot.chat.repository.AgentTurnRepository;
import com.openbot.chat.repository.ChatRepository;
import com.openbot.chat.repository.DelegationRepository;
import com.openbot.chat.repository.RoomRepository;
import com.openbot.chat.runtime.AgentTurnRunner;
import com.openbot.common.http.ApiValidationExceptionHandler;
import com.openbot.connect.runtime.ConnectedAppsRuntimeService;
import com.openbot.schedule.service.ScheduledTaskTool;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class RoomServiceTest {

    @TempDir
    Path temp;

    @Test
    void serializesMentionedMembersAndLetsTheSecondReadTheFirstResult() throws Exception {
        Fixture fixture = new Fixture(temp);
        ProjectRoom room = fixture.service.save(null, "发布评审", List.of("frontend", "backend"), "backend",
                temp.resolve("shared").toString());
        MockMvc http = MockMvcBuilders.standaloneSetup(new RoomController(fixture.service))
                .setControllerAdvice(new ApiValidationExceptionHandler()).build();
        String url = "/api/rooms/" + room.getId();
        String message = """
                {"clientId":"once", "text":"@前端工程师 @后端 Agent 完成评审"}
                """;
        http.perform(post(url + "/messages").contentType(MediaType.APPLICATION_JSON).content(message))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requests[0].steps[0].botId").value("frontend"))
                .andExpect(jsonPath("$.data.requests[0].steps[1].botId").value("backend"));
        http.perform(post(url + "/messages").contentType(MediaType.APPLICATION_JSON).content(message))
                .andExpect(jsonPath("$.data.requests.length()").value(1));

        fixture.service.tick();
        assertThat(fixture.runner.request.bot().getId()).isEqualTo("frontend");
        assertThat(fixture.runner.request.workspace()).isEqualTo(temp.resolve("shared"));
        assertThat(fixture.runner.request.delegationTool()).isNull();
        assertThat(fixture.chats.threadsForBot("frontend", true)).isEmpty();
        fixture.service.tick();
        assertThat(fixture.runner.starts).isEqualTo(1);
        assertThatThrownBy(() -> fixture.service.save(room.getId(), "评审", List.of("frontend"), "frontend", null))
                .isInstanceOf(ChatException.class);

        Step first = fixture.steps(room).getFirst();
        AgentTurnRecord turn = fixture.turns.find(first.getTurnId()).orElseThrow();
        Files.writeString(temp.resolve("shared").resolve(turn.getOutputPath()).resolve("review.md"), "# Verify input");
        fixture.runner.observer.assistantCompleted("验收：空输入应该报错。");
        fixture.runner.observer.completed();
        fixture.service.tick();
        assertThat(fixture.runner.request.bot().getId()).isEqualTo("backend");
        assertThat(fixture.runner.request.prompt()).contains("验收：空输入应该报错。", "完成评审");
        assertThat(fixture.chats.messages(first.getThreadId()).getLast().getAttachments().getFirst().getName())
                .isEqualTo("review.md");
        fixture.runner.observer.assistantCompleted("加上空输入测试。");
        fixture.runner.observer.completed();
        fixture.service.tick();

        fixture.service.send(room.getId(), "default", "把上面的结论汇总", List.of());
        fixture.service.tick();
        assertThat(fixture.runner.request.bot().getId()).isEqualTo("backend");
        assertThat(fixture.runner.request.prompt()).contains("加上空输入测试。", "把上面的结论汇总");
        assertThat(fixture.service.view(room.getId(), null).getRequests()).hasSize(2);
    }

    @Test
    void letsTheUserAnswerInTheRunningStepAndStopsOnlyTheSelectedRequest() throws Exception {
        Fixture fixture = new Fixture(temp);
        ProjectRoom room = fixture.service.save(null, "任务", List.of("frontend", "backend"), "frontend", null);
        fixture.service.send(room.getId(), "request-a", "分析", List.of("frontend", "backend"));
        fixture.service.send(room.getId(), "request-b", "后续任务", List.of("backend"));
        fixture.service.tick();
        Step first = fixture.steps(room).getFirst();
        fixture.runner.observer.questionRequested("question", List.of(new AgentQuestion(
                "format", "格式", "你需要哪种格式？", List.of(), true)));
        assertThat(fixture.turns.visibleEvents(first.getThreadId())).extracting(
                com.openbot.chat.domain.AgentEventRecord::getType).contains("question.requested");
        ChatService chat = new ChatService(fixture.bots, fixture.chats, fixture.turns);
        MockMvc http = MockMvcBuilders.standaloneSetup(
                new ChatController(chat, fixture.turnService, fixture.turns, fixture.events))
                .setControllerAdvice(new ApiValidationExceptionHandler()).build();
        http.perform(post("/api/bots/" + first.getBotId() + "/threads/" + first.getThreadId()
                        + "/turns/" + first.getTurnId() + "/answer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"requestId":"question", "answers":{"format":"Markdown"}}
                                """))
                .andExpect(status().isOk());
        assertThat(fixture.runner.answer).containsEntry("format", "Markdown");

        String request = fixture.service.view(room.getId(), null).getRequests().getFirst().getId();
        fixture.service.stop(room.getId(), request);
        assertThat(fixture.steps(room)).extracting(Step::getStatus).containsExactly("cancelled", "cancelled");
        assertThat(fixture.runner.cancelled).isEqualTo(1);
        fixture.service.tick();
        assertThat(fixture.runner.request.bot().getId()).isEqualTo("backend");
        assertThat(fixture.runner.request.prompt()).contains("后续任务");
        assertThat(fixture.runner.request.workspace()).isEqualTo(temp.resolve("workspaces/backend"));
    }

    @Test
    void runsEveryRoomMemberInItsOwnPrivateWorkspaceWithoutASharedDirectory() {
        Fixture fixture = new Fixture(temp);
        ProjectRoom room = fixture.service.save(null, "私有目录", List.of("frontend", "backend"), "frontend", null);
        fixture.service.send(room.getId(), "private-workspaces", "依次处理", List.of("frontend", "backend"));

        fixture.service.tick();
        assertThat(fixture.runner.request.bot().getId()).isEqualTo("frontend");
        assertThat(fixture.runner.request.workspace()).isEqualTo(temp.resolve("workspaces/frontend"));

        fixture.runner.observer.assistantCompleted("前端完成。");
        fixture.runner.observer.completed();
        fixture.service.tick();
        assertThat(fixture.runner.request.bot().getId()).isEqualTo("backend");
        assertThat(fixture.runner.request.workspace()).isEqualTo(temp.resolve("workspaces/backend"));
    }

    @Test
    void refusesToDeleteARoomWhileItsTaskIsActive() {
        Fixture fixture = new Fixture(temp);
        ProjectRoom room = fixture.service.save(null, "仍在运行", List.of("frontend"), "frontend", null);
        fixture.service.send(room.getId(), "delete-running", "继续处理", List.of("frontend"));

        assertThatThrownBy(() -> fixture.service.delete(room.getId()))
                .isInstanceOf(ChatException.class)
                .hasMessageContaining("停止任务后再删除群聊");
        assertThat(fixture.service.view(room.getId(), null).getRequests()).hasSize(1);
    }

    @Test
    void deletesRoomHistoryAndMemberConversationsWithoutDeletingBots() {
        Fixture fixture = new Fixture(temp);
        ProjectRoom room = fixture.service.save(null, "待删除", List.of("frontend", "backend"), "frontend", null);
        fixture.service.send(room.getId(), "delete-room", "完成后删除", List.of("frontend", "backend"));
        fixture.service.tick();
        String frontendThread = fixture.steps(room).getFirst().getThreadId();
        fixture.runner.observer.assistantCompleted("前端完成。");
        fixture.runner.observer.completed();
        fixture.service.tick();
        String backendThread = fixture.steps(room).get(1).getThreadId();
        fixture.runner.observer.assistantCompleted("后端完成。");
        fixture.runner.observer.completed();
        fixture.service.tick();

        fixture.service.delete(room.getId());

        assertThatThrownBy(() -> fixture.service.view(room.getId(), null))
                .isInstanceOf(ChatException.class)
                .hasMessageContaining("群聊");
        assertThatThrownBy(() -> fixture.chats.thread(frontendThread)).isInstanceOf(ChatException.class);
        assertThatThrownBy(() -> fixture.chats.thread(backendThread)).isInstanceOf(ChatException.class);
        assertThat(fixture.bots.get("frontend").getName()).isEqualTo("前端工程师");
        assertThat(fixture.bots.get("backend").getName()).isEqualTo("后端 Agent");
    }

    @Test
    void marksAnInterruptedStepAndKeepsTheWaitingMembersQueuedInOrder() {
        Fixture fixture = new Fixture(temp);
        ProjectRoom room = fixture.service.save(null, "恢复", List.of("frontend", "backend"), "frontend", null);
        fixture.service.send(room.getId(), "pending", "请两位依次处理", List.of("frontend", "backend"));
        fixture.service.tick();
        assertThat(fixture.runner.starts).isEqualTo(1);
        new AgentTurnRepository(temp.resolve("openbot.db").toString(), fixture.json);

        fixture.service.tick();
        assertThat(fixture.steps(room)).extracting(Step::getStatus).containsExactly("failed", "running");
        assertThat(fixture.steps(room).getFirst().getError()).contains("重启");
        assertThat(fixture.runner.starts).isEqualTo(2);
        assertThat(fixture.runner.request.bot().getId()).isEqualTo("backend");
    }

    private static final class Fixture {
        private final BotService bots = mock(BotService.class);
        private final ObjectMapper json = new ObjectMapper();
        private final AgentEventBroker events = new AgentEventBroker();
        private final Runner runner = new Runner();
        private final ChatRepository chats;
        private final AgentTurnRepository turns;
        private final AgentTurnService turnService;
        private final RoomService service;

        private Fixture(Path root) {
            String file = root.resolve("openbot.db").toString();
            BotRepository botRepository = new BotRepository(file);
            List<BotRecord> members = botRepository.findAll();
            for (BotRecord member : members) {
                member.setAiProviderId("codex");
                member.setAiModel("gpt-6.2-sol");
                when(bots.get(member.getId())).thenReturn(member);
            }
            when(bots.list()).thenReturn(members);
            AiProviderService ai = mock(AiProviderService.class);
            AiProviderDto codex = new AiProviderDto("codex", "Codex", true, true, "ready", "0.173.0",
                    "已登录", null, List.of(new AiModelDto("gpt-6.2-sol", "GPT-6.2 Sol")),
                    "gpt-6.2-sol", "live", "device-code", false, true);
            when(ai.describe(false)).thenReturn(new AiProviderListDto(List.of(codex), Instant.now()));
            chats = new ChatRepository(file);
            turns = new AgentTurnRepository(file, json);
            BotSkillStore skills = new BotSkillStore(root.resolve("skills").toString());
            String workspaces = root.resolve("workspaces").toString();
            turnService = new AgentTurnService(bots, ai, chats, turns, events, runner,
                    mock(ConnectedAppsRuntimeService.class), new BotMemoryStore(root.resolve("memory").toString()),
                    skills, mock(BotMemoryTool.class), new BotSkillTool(skills, "8080"), mock(ScheduledTaskTool.class),
                    new BotDelegationTool(bots, "8080"), new DelegationRepository(file, json),
                    mock(MemoryCaptureService.class), workspaces);
            service = new RoomService(new RoomRepository(file), bots, turnService, json);
        }

        private List<Step> steps(ProjectRoom room) {
            return service.view(room.getId(), null).getRequests().getFirst().getSteps();
        }
    }

    private static final class Runner implements AgentTurnRunner {
        private AgentTurnRequest request;
        private AgentTurnObserver observer;
        private Map<String, String> answer = Map.of();
        private int starts;
        private int cancelled;

        @Override
        public AgentTurnHandle start(AgentTurnRequest request, AgentTurnObserver observer) {
            this.request = request;
            this.observer = observer;
            this.starts++;
            return new AgentTurnHandle() {
                @Override
                public void approve(String requestId, boolean allow) {}

                @Override
                public void answerQuestion(String requestId, Map<String, String> answers) {
                    answer = answers;
                    observer.questionResolved(requestId, answers);
                }

                @Override
                public void cancel() {
                    cancelled++;
                }
            };
        }
    }
}
