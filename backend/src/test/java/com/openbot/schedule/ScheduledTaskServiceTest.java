package com.openbot.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.bot.domain.BotRecord;
import com.openbot.bot.service.BotService;
import com.openbot.chat.domain.AgentEventRecord;
import com.openbot.chat.domain.AgentTurnRecord;
import com.openbot.chat.domain.ChatException;
import com.openbot.chat.repository.AgentTurnRepository;
import com.openbot.chat.repository.ChatRepository;
import com.openbot.chat.service.AgentEventBroker;
import com.openbot.chat.service.AgentTurnService;
import com.openbot.chat.service.ChatService;
import com.openbot.schedule.domain.ScheduledTaskRecord;
import com.openbot.schedule.dto.ScheduledTaskDto;
import com.openbot.schedule.repository.ScheduledTaskRepository;
import com.openbot.schedule.service.ScheduledTaskService;
import com.openbot.schedule.vo.ScheduleRunVo;
import com.openbot.schedule.vo.ScheduledTaskVo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ScheduledTaskServiceTest {

    @TempDir
    Path temp;

    @Test
    void runsADueTaskInItsOwnThreadAndClosesTheRunFromTurnEvents() {
        String database = temp.resolve("schedule.db").toString();
        ScheduledTaskRepository repository = new ScheduledTaskRepository(database);
        ChatRepository chatRepository = new ChatRepository(database);
        AgentTurnRepository turnRepository = new AgentTurnRepository(database, new ObjectMapper());
        BotService bots = mock(BotService.class);
        when(bots.get("bot-1")).thenReturn(new BotRecord(
                "bot-1", "产品助理", "", "", "🤖", "#e7ebf7",
                "codex", "gpt-6.2-sol", false, false, Map.of(), 1, 1
        ));
        ChatService chats = new ChatService(bots, chatRepository, turnRepository);
        AgentTurnService turns = mock(AgentTurnService.class);
        when(turns.startAutomation(eq("bot-1"), anyString(), anyString())).thenReturn(new AgentTurnRecord(
                "turn-1", "thread", "running", null, "prompt", null, "", null, 1, 1
        ));
        AgentEventBroker events = new AgentEventBroker();
        ScheduledTaskService service = new ScheduledTaskService(
                repository, bots, chats, turns, events
        );
        ScheduledTaskDto input = daily("write a report");
        input.setEnabled(true);
        ScheduledTaskVo created = service.create("bot-1", input);
        ScheduledTaskRecord stored = repository.find(created.getId()).orElseThrow();
        stored.setNextRunAt(System.currentTimeMillis() - 1_000);
        repository.update(stored);

        service.tick();

        ScheduleRunVo running = service.runs("bot-1", created.getId()).getFirst();
        assertThat(running.getStatus()).isEqualTo("running");
        assertThat(running.getThreadId()).isNotBlank();
        assertThat(repository.find(created.getId()).orElseThrow().getNextRunAt())
                .isGreaterThan(System.currentTimeMillis());
        events.publish(new AgentEventRecord(
                1L,
                "turn-1",
                running.getThreadId(),
                "turn.completed",
                Map.of(),
                System.currentTimeMillis()
        ));
        assertThat(service.runs("bot-1", created.getId()).getFirst().getStatus()).isEqualTo("completed");
        service.stop();
    }

    @Test
    void disabledTasksHaveNoNextRunAndInvalidCronIsRejected() {
        ScheduledTaskRepository repository = new ScheduledTaskRepository(temp.resolve("schedule.db").toString());
        BotService bots = mock(BotService.class);
        when(bots.get("bot-1")).thenReturn(new BotRecord(
                "bot-1", "产品助理", "", "", "🤖", "#e7ebf7",
                "codex", "gpt-6.2-sol", false, false, Map.of(), 1, 1
        ));
        ChatService chats = new ChatService(
                bots,
                new ChatRepository(temp.resolve("schedule.db").toString()),
                new AgentTurnRepository(temp.resolve("schedule.db").toString(), new ObjectMapper())
        );
        ScheduledTaskService service = new ScheduledTaskService(
                repository, bots, chats, mock(AgentTurnService.class), new AgentEventBroker()
        );
        ScheduledTaskDto disabled = daily("report");
        assertThat(service.create("bot-1", disabled).getNextRunAt()).isNull();

        ScheduledTaskDto invalid = daily("report");
        invalid.setKind("cron");
        invalid.setCronExpression("not cron");
        assertThatThrownBy(() -> service.create("bot-1", invalid))
                .isInstanceOfSatisfying(ChatException.class, exception ->
                        assertThat(exception.getReason()).isEqualTo(ChatException.Reason.BAD_REQUEST));

        ScheduledTaskDto cron = daily("weekday report");
        cron.setKind("cron");
        cron.setTimeOfDay(null);
        cron.setCronExpression("0 0 9 * * MON-FRI");
        cron.setEnabled(true);
        assertThat(service.create("bot-1", cron).getNextRunAt()).isGreaterThan(System.currentTimeMillis());
        service.stop();
    }

    @Test
    void oneTimeAutomationRunsOnceAndDisablesItself() {
        Fixture fixture = fixture("once.db");
        ScheduledTaskDto input = daily("send the reminder");
        input.setKind("once");
        input.setTimeOfDay(null);
        input.setRunAt(LocalDateTime.now(ZoneId.of("UTC"))
                .plusHours(1)
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")));
        input.setTimezone("UTC");
        input.setEnabled(true);

        ScheduledTaskVo created = fixture.service().create("bot-1", input);
        assertThat(created.getNextRunAt()).isGreaterThan(System.currentTimeMillis());
        ScheduledTaskRecord stored = fixture.repository().find(created.getId()).orElseThrow();
        stored.setNextRunAt(System.currentTimeMillis() - 1_000);
        fixture.repository().update(stored);

        fixture.service().tick();

        assertThat(fixture.service().runs("bot-1", created.getId()).getFirst().getStatus()).isEqualTo("running");
        ScheduledTaskRecord finished = fixture.repository().find(created.getId()).orElseThrow();
        assertThat(finished.isEnabled()).isFalse();
        assertThat(finished.getNextRunAt()).isNull();
        fixture.service().stop();
    }

    @Test
    void webhookEventsMatchFiltersDedupeAndQueueBehindARunningTurn() {
        Fixture fixture = fixture("events.db");
        ScheduledTaskDto input = daily("review the pull request");
        input.setKind("event");
        input.setTimeOfDay(null);
        input.setEventType("pull_request.opened");
        input.setPayloadFilter("{\"action\":\"opened\"}");
        input.setEnabled(true);
        ScheduledTaskVo created = fixture.service().create("bot-1", input);
        String token = fixture.repository().find(created.getId()).orElseThrow().getTriggerToken();

        assertThat(fixture.service().trigger(
                token,
                "pull_request.closed",
                "{\"action\":\"opened\"}",
                "delivery-wrong-event"
        ).outcome()).isEqualTo("ignored");
        assertThat(fixture.service().trigger(
                token,
                "pull_request.opened",
                "{\"action\":\"closed\"}",
                "delivery-wrong-filter"
        ).outcome()).isEqualTo("ignored");

        var first = fixture.service().trigger(
                token,
                "pull_request.opened",
                "{\"action\":\"opened\",\"number\":42}",
                "delivery-1"
        );
        assertThat(first.outcome()).isEqualTo("accepted");
        assertThat(first.run().getStatus()).isEqualTo("running");
        assertThat(first.run().getTriggerPayload()).contains("\"number\":42");

        fixture.events().publish(new AgentEventRecord(
                1L,
                "turn-1",
                first.run().getThreadId(),
                "approval.requested",
                Map.of("requestId", "approval-1", "summary", "write a file"),
                System.currentTimeMillis()
        ));
        assertThat(fixture.service().runs("bot-1", created.getId()).getFirst().getStatus()).isEqualTo("waiting");

        assertThat(fixture.service().trigger(
                token,
                "pull_request.opened",
                "{\"action\":\"opened\",\"number\":42}",
                "delivery-1"
        ).outcome()).isEqualTo("duplicate");

        var queued = fixture.service().trigger(
                token,
                "pull_request.opened",
                "{\"action\":\"opened\",\"number\":43}",
                "delivery-2"
        );
        assertThat(queued.outcome()).isEqualTo("queued");
        assertThat(queued.run().getStatus()).isEqualTo("queued");

        fixture.events().publish(new AgentEventRecord(
                1L,
                "turn-1",
                first.run().getThreadId(),
                "turn.completed",
                Map.of(),
                System.currentTimeMillis()
        ));
        assertThat(fixture.service().runs("bot-1", created.getId()))
                .anySatisfy(run -> {
                    assertThat(run.getTriggerPayload()).contains("\"number\":43");
                    assertThat(run.getStatus()).isEqualTo("running");
                });
        fixture.service().stop();
    }

    private Fixture fixture(String databaseName) {
        String database = temp.resolve(databaseName).toString();
        ScheduledTaskRepository repository = new ScheduledTaskRepository(database);
        BotService bots = mock(BotService.class);
        when(bots.get("bot-1")).thenReturn(new BotRecord(
                "bot-1", "产品助理", "", "", "🤖", "#e7ebf7",
                "codex", "gpt-6.2-sol", false, false, Map.of(), 1, 1
        ));
        ChatService chats = new ChatService(
                bots,
                new ChatRepository(database),
                new AgentTurnRepository(database, new ObjectMapper())
        );
        AgentTurnService turns = mock(AgentTurnService.class);
        when(turns.startAutomation(eq("bot-1"), anyString(), anyString())).thenReturn(new AgentTurnRecord(
                "turn-1", "thread", "running", null, "prompt", null, "", null, 1, 1
        ));
        AgentEventBroker events = new AgentEventBroker();
        return new Fixture(
                repository,
                new ScheduledTaskService(repository, bots, chats, turns, events),
                events
        );
    }

    private static ScheduledTaskDto daily(String prompt) {
        ScheduledTaskDto input = new ScheduledTaskDto();
        input.setName("Daily report");
        input.setPrompt(prompt);
        input.setKind("daily");
        input.setTimeOfDay("09:00");
        input.setTimezone("UTC");
        input.setEnabled(false);
        return input;
    }

    private record Fixture(
            ScheduledTaskRepository repository,
            ScheduledTaskService service,
            AgentEventBroker events
    ) {
    }
}
