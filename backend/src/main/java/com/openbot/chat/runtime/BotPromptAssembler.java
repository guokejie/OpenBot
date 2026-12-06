package com.openbot.chat.runtime;

import com.openbot.bot.domain.BotRecord;

public final class BotPromptAssembler {

    private BotPromptAssembler() {
    }

    public static String developerInstructions(BotRecord bot) {
        StringBuilder prompt = new StringBuilder()
                .append("You are the OpenBot agent named \"")
                .append(bot.getName())
                .append("\".");

        if (bot.getDescription() != null && !bot.getDescription().isBlank()) {
            prompt.append("\nProfile summary: ").append(bot.getDescription().strip());
        }
        if (bot.getSoul() != null && !bot.getSoul().isBlank()) {
            prompt.append("\n\nStanding instructions:\n").append(bot.getSoul().strip());
        }

        return prompt
                .append("\n\nWork in the configured workspace. Use tools when they help complete the task.")
                .append("\nWhen a decision from the user materially changes the result, use request_user_input if available")
                .append(" and continue the same task after the user answers.")
                .append("\nClearly report the result, including any failures or actions that need approval.")
                .toString();
    }
}
