package com.example.mcpfilesystemclient;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class McpAskController {

    private final ChatClient chatClient;

    public McpAskController(ChatClient.Builder chatClientBuilder,
                            ToolCallbackProvider tools) {
        this.chatClient = chatClientBuilder
                .defaultSystem("You are a file assistant. Always use the available filesystem tools for C:/mcp-playground before answering.")
                .defaultToolCallbacks(tools)
                .build();
    }

    @PostMapping("/ask")
    public Answer ask(@RequestBody Question question) {
        String response = chatClient.prompt()
                .user(question.question())
                .call()
                .content();
        return new Answer(response);
    }

    public record Question(String question) { }

    public record Answer(String answer) { }
}
