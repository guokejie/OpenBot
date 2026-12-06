package com.openbot.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.bot.domain.BotRecord;
import com.openbot.bot.service.BotService;
import com.openbot.chat.repository.AgentTurnRepository;
import com.openbot.chat.repository.ChatRepository;
import com.openbot.chat.domain.AgentTurnRecord;
import com.openbot.chat.domain.ChatException;
import com.openbot.chat.service.AgentEventBroker;
import com.openbot.chat.service.AgentTurnService;
import com.openbot.chat.service.ChatService;
import com.openbot.schedule.controller.ScheduledTaskMcpController;
import com.openbot.schedule.controller.AutomationTriggerController;
import com.openbot.schedule.dto.ScheduledTaskDto;
import com.openbot.schedule.repository.ScheduledTaskRepository;
import com.openbot.schedule.service.ScheduledTaskService;
import com.openbot.schedule.service.ScheduledTaskTool;
import com.openbot.schedule.vo.ScheduledTaskVo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class ScheduledTaskToolTest {

    @TempDir
    Path temp;

    @Test
    void createsUpdatesAndPausesAnAutomationThroughTheBotTool() throws Exception {
        Fixture fixture = fixture();
        ScheduledTaskTool tool = fixture.tool();
        var mount = tool.open("bot-1", () -> true);
        MockMvc http = MockMvcBuilders.standaloneSetup(new ScheduledTaskMcpController(tool)).build();
        String path = URI.create(mount.getUrl()).getPath();

        http.perform(post(path)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "jsonrpc": "2.0",
                                  "id": 1,
                                  "method": "tools/call",
                                  "params": {
                                    "name": "automation_manage",
                                    "arguments": {
                                      "action": "create",
                                      "name": "每日行业简报",
                                      "prompt": "整理过去 24 小时的行业新闻，输出三条摘要。",
                                      "kind": "daily",
                                      "time_of_day": "09:00"
                                    }
                                  }
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.isError").value(false))
                .andExpect(jsonPath("$.result.content[0].text").value(org.hamcrest.Matchers.containsString("09:00")));

        ScheduledTaskVo created = fixture.service().list("bot-1").getFirst();
        assertThat(created.isEnabled()).isTrue();
        assertThat(created.getTimezone()).isEqualTo("Asia/Shanghai");
        assertThat(created.getNextRunAt()).isGreaterThan(System.currentTimeMillis());

        http.perform(post(path)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "jsonrpc": "2.0",
                                  "id": 2,
                                  "method": "tools/call",
                                  "params": {
                                    "name": "automation_manage",
                                    "arguments": {
                                      "action": "create",
                                      "name": "重复任务",
                                      "prompt": "整理过去 24 小时的行业新闻，输出三条摘要。",
                                      "kind": "daily",
                                      "time_of_day": "09:00",
                                      "timezone": "Asia/Shanghai"
                                    }
                                  }
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.isError").value(true))
                .andExpect(jsonPath("$.result.content[0].text")
                        .value(org.hamcrest.Matchers.containsString("已存在相同的自动化")));

        ScheduledTaskVo updated = fixture.tool().update(
                mount.getToken(),
                created.getId(),
                new ScheduledTaskTool.Submission(
                        "每周经营复盘",
                        null,
                        "weekly",
                        null,
                        "18:30",
                        5,
                        null,
                        null,
                        null,
                        null,
                        null,
                        false
                )
        );
        assertThat(updated.getKind()).isEqualTo("weekly");
        assertThat(updated.getWeekday()).isEqualTo(5);
        assertThat(updated.isEnabled()).isFalse();
        assertThat(updated.getNextRunAt()).isNull();

        http.perform(post(path)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "jsonrpc": "2.0",
                                  "id": 3,
                                  "method": "tools/call",
                                  "params": {
                                    "name": "automation_info",
                                    "arguments": {
                                      "automation_id": "%s",
                                      "include_runs": true
                                    }
                                  }
                                }
                                """.formatted(created.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.content[0].text")
                        .value(org.hamcrest.Matchers.containsString("weekly on day 5")));

        tool.close(mount);
        http.perform(post(path)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"jsonrpc":"2.0","id":4,"method":"tools/list"}
                                """))
                .andExpect(status().isNotFound());
        fixture.service().stop();
    }

    @Test
    void exposesBothScheduleTools() {
        Fixture fixture = fixture();
        assertThat(ScheduledTaskTool.DEFINITIONS)
                .extracting(definition -> definition.get("name"))
                .containsExactly("automation_info", "automation_manage");
        fixture.service().stop();
    }

    @Test
    void createsAnEventAutomationWithAPrivateEndpoint() {
        Fixture fixture = fixture();
        var mount = fixture.tool().open("bot-1", () -> true);
        ScheduledTaskVo created = fixture.tool().create(
                mount.getToken(),
                new ScheduledTaskTool.Submission(
                        "GitHub PR 审核",
                        "检查新打开的 Pull Request 并给出风险摘要。",
                        "event",
                        null,
                        null,
                        null,
                        null,
                        "pull_request.opened",
                        "{\"action\":\"opened\"}",
                        "Asia/Shanghai",
                        null,
                        true
                )
        );
        assertThat(created.getKind()).isEqualTo("event");
        assertThat(created.getEventType()).isEqualTo("pull_request.opened");
        assertThat(created.getPayloadFilter()).contains("\"action\":\"opened\"");
        assertThat(created.getTriggerPath()).startsWith("/api/automation-triggers/");
        assertThat(created.getNextRunAt()).isNull();
        assertThat(fixture.tool().renderList(List.of(created)))
                .contains("trigger endpoint")
                .contains("pull_request.opened");
        fixture.tool().close(mount);
        fixture.service().stop();
    }

    @Test
    void receivesAWebhookDeliveryAndSuppressesDuplicates() throws Exception {
        Fixture fixture = fixture();
        ScheduledTaskDto input = otherBotTask();
        input.setName("PR review");
        input.setKind("event");
        input.setTimeOfDay(null);
        input.setEventType("pull_request.opened");
        input.setEnabled(true);
        ScheduledTaskVo created = fixture.service().create("bot-1", input);
        MockMvc http = MockMvcBuilders
                .standaloneSetup(new AutomationTriggerController(fixture.service()))
                .build();

        http.perform(post(created.getTriggerPath())
                        .header("X-GitHub-Event", "pull_request")
                        .header("X-GitHub-Delivery", "delivery-42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"opened\",\"number\":42}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.outcome").value("ignored"));

        http.perform(post(created.getTriggerPath())
                        .header("X-OpenBot-Event", "pull_request.opened")
                        .header("X-OpenBot-Delivery", "delivery-42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"opened\",\"number\":42}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.outcome").value("accepted"));

        http.perform(post(created.getTriggerPath())
                        .header("X-OpenBot-Event", "pull_request.opened")
                        .header("X-OpenBot-Delivery", "delivery-42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"opened\",\"number\":42}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.outcome").value("duplicate"));
        fixture.service().stop();
    }

    @Test
    void cannotReadAnotherBotsAutomation() {
        Fixture fixture = fixture();
        ScheduledTaskService service = fixture.service();
        var other = service.create("bot-2", otherBotTask());
        var mount = fixture.tool().open("bot-1", () -> true);
        assertThatThrownBy(() -> fixture.tool().get(mount.getToken(), other.getId()))
                .isInstanceOfSatisfying(ChatException.class, exception ->
                        assertThat(exception.getReason()).isEqualTo(ChatException.Reason.NOT_FOUND));
        service.stop();
    }

    private static ScheduledTaskDto otherBotTask() {
        var input = new ScheduledTaskDto();
        input.setName("另一个 Bot 的任务");
        input.setPrompt("生成报告");
        input.setKind("daily");
        input.setTimeOfDay("10:00");
        input.setTimezone("Asia/Shanghai");
        input.setEnabled(false);
        return input;
    }

    private Fixture fixture() {
        String database = temp.resolve("schedule-tool.db").toString();
        BotService bots = mock(BotService.class);
        when(bots.get("bot-1")).thenReturn(new BotRecord(
                "bot-1", "产品助理", "", "🤖", "#e7ebf7",
                "codex", "gpt-6.2-sol", false, 1, 1
        ));
        when(bots.get("bot-2")).thenReturn(new BotRecord(
                "bot-2", "另一个 Bot", "", "🤖", "#e7ebf7",
                "codex", "gpt-6.2-sol", false, 1, 1
        ));
        ScheduledTaskRepository repository = new ScheduledTaskRepository(database);
        ChatService chats = new ChatService(
                bots,
                new ChatRepository(database),
                new AgentTurnRepository(database, new ObjectMapper())
        );
        AgentTurnService turns = mock(AgentTurnService.class);
        when(turns.startAutomation(eq("bot-1"), anyString(), anyString())).thenReturn(new AgentTurnRecord(
                "turn-1", "thread", "running", null, "prompt", null, "", null, 1, 1
        ));
        ScheduledTaskService service = new ScheduledTaskService(
                repository,
                bots,
                chats,
                turns,
                new AgentEventBroker()
        );
        return new Fixture(service, new ScheduledTaskTool(service, "8080", "Asia/Shanghai"));
    }

    private record Fixture(ScheduledTaskService service, ScheduledTaskTool tool) {
    }
}
