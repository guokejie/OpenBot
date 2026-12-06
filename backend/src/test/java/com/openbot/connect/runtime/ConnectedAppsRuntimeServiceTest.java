package com.openbot.connect.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.Map;

import com.openbot.bot.domain.BotRecord;
import com.openbot.connect.service.ComposioSessionService;
import com.openbot.connect.service.ConnectorService;
import org.junit.jupiter.api.Test;

class ConnectedAppsRuntimeServiceTest {

    @Test
    void disabledBotDoesNotCreateASessionOrMountTools() {
        ConnectorService connectors = mock(ConnectorService.class);
        ComposioSessionService sessions = mock(ComposioSessionService.class);
        ConnectedAppsRuntimeService runtime = new ConnectedAppsRuntimeService(
                connectors,
                sessions,
                new ConnectedAppsGrantRegistry(),
                "8080"
        );
        BotRecord bot = new BotRecord(
                "bot-1",
                "测试 Bot",
                "",
                "🤖",
                "#efefec",
                "codex",
                "gpt-6.2-sol",
                false,
                false,
                Map.of("gmail", "read"),
                1,
                1
        );

        assertThat(runtime.open(bot)).isNull();
        verifyNoInteractions(connectors, sessions);
    }
}
