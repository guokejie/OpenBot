package com.openbot.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;

import com.openbot.schedule.repository.ScheduledTaskRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ScheduledTaskRepositoryTest {

    @TempDir
    Path temp;

    @Test
    void upgradesThePreviousScheduleSchemaWithoutLosingTasksOrRuns() throws Exception {
        String database = temp.resolve("legacy-schedule.db").toString();
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
             Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE scheduled_tasks (
                      id TEXT PRIMARY KEY, bot_id TEXT NOT NULL, name TEXT NOT NULL, prompt TEXT NOT NULL,
                      workspace_path TEXT, kind TEXT NOT NULL, time_of_day TEXT, weekday INTEGER,
                      cron_expression TEXT, timezone TEXT NOT NULL, enabled INTEGER NOT NULL DEFAULT 0,
                      next_run_at INTEGER, last_run_at INTEGER, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL
                    )
                    """);
            statement.execute("""
                    CREATE TABLE schedule_runs (
                      id TEXT PRIMARY KEY, schedule_id TEXT NOT NULL, bot_id TEXT NOT NULL, thread_id TEXT,
                      turn_id TEXT, status TEXT NOT NULL, scheduled_for INTEGER NOT NULL,
                      started_at INTEGER NOT NULL, finished_at INTEGER, error TEXT
                    )
                    """);
            statement.execute("""
                    INSERT INTO scheduled_tasks
                    (id, bot_id, name, prompt, kind, time_of_day, timezone, enabled, next_run_at, created_at, updated_at)
                    VALUES ('legacy-1', 'bot-1', '旧任务', '生成日报', 'daily', '09:00', 'UTC', 1, 99, 1, 2)
                    """);
            statement.execute("""
                    INSERT INTO schedule_runs
                    (id, schedule_id, bot_id, status, scheduled_for, started_at)
                    VALUES ('run-1', 'legacy-1', 'bot-1', 'completed', 98, 99)
                    """);
        }

        ScheduledTaskRepository repository = new ScheduledTaskRepository(database);
        var task = repository.find("legacy-1").orElseThrow();
        assertThat(task.getName()).isEqualTo("旧任务");
        assertThat(task.getTriggerToken()).isNull();
        assertThat(repository.runs("legacy-1", 10).getFirst().getTriggerSource()).isEqualTo("schedule");
    }
}
