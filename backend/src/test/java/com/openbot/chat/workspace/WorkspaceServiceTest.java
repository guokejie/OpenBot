package com.openbot.chat.workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.nio.file.Files;
import java.nio.file.Path;

import com.openbot.bot.service.BotService;
import com.openbot.chat.domain.ChatException;
import com.openbot.chat.repository.ChatRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorkspaceServiceTest {

    @TempDir
    Path temp;

    @Test
    void listsAndReadsFilesOnlyInsideTheThreadWorkspace() throws Exception {
        Path workspace = Files.createDirectory(temp.resolve("project"));
        Files.writeString(workspace.resolve("README.md"), "# Project\n");
        Files.createDirectory(workspace.resolve("src"));
        Path outside = Files.writeString(temp.resolve("outside.txt"), "secret");
        Files.createSymbolicLink(workspace.resolve("outside-link.txt"), outside);
        String database = temp.resolve("workspace.db").toString();
        ChatRepository chats = new ChatRepository(database);
        String threadId = chats.createThread("bot-1", "Workspace", workspace.toString()).getId();
        WorkspaceService service = new WorkspaceService(
                mock(BotService.class),
                chats,
                temp.resolve("default-workspaces").toString()
        );

        WorkspaceDirectoryVo listing = service.list("bot-1", threadId, "");

        assertThat(listing.getEntries()).extracting(WorkspaceEntryVo::getName)
                .containsExactly("src", "README.md");
        assertThat(service.file("bot-1", threadId, "README.md").getContent()).isEqualTo("# Project\n");
        assertThatThrownBy(() -> service.file("bot-1", threadId, "../outside.txt"))
                .isInstanceOf(ChatException.class)
                .hasMessage("工作区路径越界");
    }
}
