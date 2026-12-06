package com.openbot.bot.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.validation.ConstraintViolationException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.openbot.ai.dto.AiModelDto;
import com.openbot.ai.dto.AiProviderDto;
import com.openbot.ai.dto.AiProviderListDto;
import com.openbot.ai.service.AiProviderService;
import com.openbot.bot.domain.BotException;
import com.openbot.bot.domain.BotRecord;
import com.openbot.bot.dto.CreateBotDto;
import com.openbot.bot.dto.UpdateBotDto;
import com.openbot.bot.repository.BotRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BotServiceTest {

    @TempDir
    Path temp;

    @Test
    void seedAndPersistBotModelSelection() {
        String database = temp.resolve("openbot.db").toString();
        BotRepository repository = new BotRepository(database);
        AiProviderService ai = mock(AiProviderService.class);
        when(ai.describe(true)).thenReturn(providerList("ready", "gpt-6.2-sol"));
        BotService service = new BotService(repository, ai);

        assertThat(service.list()).extracting(BotRecord::getId).containsExactly("frontend", "backend");

        UpdateBotDto patch = new UpdateBotDto();
        patch.setAiProviderId("codex");
        patch.setAiModel("gpt-6.2-sol");
        service.update("frontend", patch);

        BotService reopened = new BotService(new BotRepository(database), ai);
        BotRecord saved = reopened.get("frontend");
        assertThat(saved.getAiProviderId()).isEqualTo("codex");
        assertThat(saved.getAiModel()).isEqualTo("gpt-6.2-sol");
    }

    @Test
    void rejectsProviderThatIsNotReadyOrModelFromAnotherProvider() {
        BotService service = new BotService(
                new BotRepository(temp.resolve("openbot.db").toString()),
                mock(AiProviderService.class)
        );
        AiProviderService ai = mock(AiProviderService.class);
        BotService checked = new BotService(new BotRepository(temp.resolve("checked.db").toString()), ai);

        when(ai.describe(true)).thenReturn(providerList("needs-sign-in", "gpt-6.2-sol"));
        UpdateBotDto notReady = new UpdateBotDto();
        notReady.setAiProviderId("codex");
        notReady.setAiModel("gpt-6.2-sol");
        assertThatThrownBy(() -> checked.update("frontend", notReady))
                .isInstanceOfSatisfying(BotException.class,
                        error -> assertThat(error.getReason()).isEqualTo(BotException.Reason.CONFLICT));

        when(ai.describe(true)).thenReturn(providerList("ready", "gpt-6.2-sol"));
        UpdateBotDto wrongModel = new UpdateBotDto();
        wrongModel.setAiProviderId("codex");
        wrongModel.setAiModel("not-a-real-model");
        assertThatThrownBy(() -> checked.update("frontend", wrongModel))
                .isInstanceOfSatisfying(BotException.class,
                        error -> assertThat(error.getReason()).isEqualTo(BotException.Reason.BAD_REQUEST));

        assertThat(service.list()).hasSize(2);
    }

    @Test
    void newAndUnconfiguredBotsUseTheDefaultReadyProvider() {
        AiProviderService ai = mock(AiProviderService.class);
        when(ai.describe(false)).thenReturn(providerList("ready", "gpt-6.2-sol"));
        BotService service = new BotService(
                new BotRepository(temp.resolve("openbot.db").toString()),
                ai
        );

        CreateBotDto create = new CreateBotDto();
        create.setName("自动配置 Bot");
        BotRecord created = service.create(create);

        assertThat(created.getAiProviderId()).isEqualTo("codex");
        assertThat(created.getAiModel()).isEqualTo("gpt-6.2-sol");
        assertThat(service.fillUnsetBindings()).isEqualTo(2);
        assertThat(service.list()).allSatisfy(bot -> {
            assertThat(bot.getAiProviderId()).isEqualTo("codex");
            assertThat(bot.getAiModel()).isEqualTo("gpt-6.2-sol");
        });
    }

    @Test
    void repositoryValidationStillRejectsInvalidDomainDataFromInternalCalls() {
        AiProviderService ai = mock(AiProviderService.class);
        when(ai.describe(false)).thenReturn(providerList("ready", "gpt-6.2-sol"));
        BotService service = new BotService(
                new BotRepository(temp.resolve("domain-validation.db").toString()),
                ai
        );
        CreateBotDto invalid = new CreateBotDto();
        invalid.setName(" ");

        assertThatThrownBy(() -> service.create(invalid))
                .isInstanceOf(ConstraintViolationException.class)
                .hasMessage("Bot 名称不能为空");
    }

    @Test
    void persistsPerBotConnectedAppPermissions() {
        String database = temp.resolve("connectors.db").toString();
        AiProviderService ai = mock(AiProviderService.class);
        BotService service = new BotService(new BotRepository(database), ai);
        UpdateBotDto patch = new UpdateBotDto();
        patch.setConnectedAppsEnabled(true);
        patch.setConnectorScopes(Map.of("gmail", "read", "github", "write"));

        BotRecord updated = service.update("frontend", patch);

        assertThat(updated.isConnectedAppsEnabled()).isTrue();
        assertThat(updated.getConnectorScopes())
                .containsExactlyInAnyOrderEntriesOf(Map.of("gmail", "read", "github", "write"));

        BotRecord reopened = new BotService(new BotRepository(database), ai).get("frontend");
        assertThat(reopened.isConnectedAppsEnabled()).isTrue();
        assertThat(reopened.getConnectorScopes())
                .containsExactlyInAnyOrderEntriesOf(Map.of("gmail", "read", "github", "write"));
    }

    @Test
    void migratesAnExistingBotsTableWithConnectedAppsDisabled() throws Exception {
        String database = temp.resolve("legacy.db").toString();
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
             Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE bots (
                      id TEXT PRIMARY KEY,
                      name TEXT NOT NULL,
                      description TEXT NOT NULL DEFAULT '',
                      avatar TEXT NOT NULL,
                      color TEXT NOT NULL,
                      ai_provider_id TEXT,
                      ai_model TEXT,
                      pinned INTEGER NOT NULL DEFAULT 0,
                      created_at INTEGER NOT NULL,
                      updated_at INTEGER NOT NULL
                    )
                    """);
            statement.execute("""
                    INSERT INTO bots
                      (id, name, description, avatar, color, pinned, created_at, updated_at)
                    VALUES ('legacy', '旧 Bot', '', '🤖', '#efefec', 0, 1, 1)
                    """);
        }

        BotRecord migrated = new BotRepository(database).find("legacy").orElseThrow();

        assertThat(migrated.isConnectedAppsEnabled()).isFalse();
        assertThat(migrated.getConnectorScopes()).isEmpty();
        assertThat(migrated.getSoul()).isEmpty();
    }

    @Test
    void persistsBotSoulWithoutChangingLegacyDescription() {
        String database = temp.resolve("soul.db").toString();
        BotService service = new BotService(
                new BotRepository(database),
                mock(AiProviderService.class)
        );
        String soul = """
                你是一名注重可维护性的后端工程师。
                修改前先阅读现有实现，完成后运行相关测试。
                """;
        UpdateBotDto patch = new UpdateBotDto();
        patch.setSoul(soul);

        BotRecord updated = service.update("frontend", patch);

        assertThat(updated.getSoul()).isEqualTo(soul);
        assertThat(updated.getDescription())
                .isEqualTo("帮助设计页面、改进交互和排查前端问题。");
        BotRecord reopened = new BotService(
                new BotRepository(database),
                mock(AiProviderService.class)
        ).get("frontend");
        assertThat(reopened.getSoul()).isEqualTo(soul);
    }

    private AiProviderListDto providerList(String state, String model) {
        AiProviderDto codex = new AiProviderDto(
                "codex",
                "Codex",
                true,
                "ready".equals(state),
                state,
                "0.173.0",
                "已登录",
                null,
                List.of(new AiModelDto(model, "GPT-6.2 Sol")),
                model,
                "live",
                "device-code",
                false,
                true
        );
        return new AiProviderListDto(List.of(codex), Instant.now());
    }
}
