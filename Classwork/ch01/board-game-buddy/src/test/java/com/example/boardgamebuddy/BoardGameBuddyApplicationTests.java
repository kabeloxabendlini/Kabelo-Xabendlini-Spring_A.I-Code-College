package com.example.boardgamebuddy;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
    "spring.ai.model.chat=ollama",
    "spring.ai.openai.api-key=test-key"
})
class BoardGameBuddyApplicationTests {

    @Test
    void contextLoads() {
    }

}