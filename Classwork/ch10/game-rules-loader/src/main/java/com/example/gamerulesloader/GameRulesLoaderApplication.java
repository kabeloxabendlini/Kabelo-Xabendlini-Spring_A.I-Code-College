package com.example.gamerulesloader;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.function.context.FunctionCatalog;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;

import org.springframework.messaging.Message;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

@SpringBootApplication
public class GameRulesLoaderApplication {

  private static final Logger LOGGER = LoggerFactory.getLogger(GameRulesLoaderApplication.class);

  public static void main(String[] args) {
    SpringApplication.run(GameRulesLoaderApplication.class, args);
  }

  @Bean
  ApplicationRunner go(FunctionCatalog catalog) {
    Runnable composedFunction = catalog.lookup(null);
    return args -> {
      composedFunction.run();
    };
  }

  @Bean
  Function<Flux<Message<byte[]>>, Flux<Document>> documentReader() {
    return resourceFlux -> resourceFlux
        .map(message -> {
          var fileName = (String) message.getHeaders().get("file_name");   
          LOGGER.info("Reading document from file: {}", fileName);

          var fileBytes = message.getPayload();
          var document = new TikaDocumentReader(
              new ByteArrayResource(fileBytes))
              .get()
              .getFirst();
          if (isPremiumDocument(fileName)) {
            document.getMetadata().put("documentType", "PREMIUM"); 
          }
          return document;
        })
        .subscribeOn(Schedulers.boundedElastic());
  }

  private boolean isPremiumDocument(String fileName) {    
    var baseFilename = fileName
        .substring(0, fileName.toString().lastIndexOf('.'));
    return baseFilename.endsWith("-premium");
  }

  @Bean
  Function<Flux<Document>, Flux<List<Document>>> splitter() {
    return documentFlux ->
        documentFlux
            .map(incoming ->
                new TokenTextSplitter().apply(List.of(incoming))).subscribeOn(Schedulers.boundedElastic());
  }

  @Value("classpath:/promptTemplates/nameOfTheGame.st")
  Resource nameOfTheGameTemplateResource;

  @Bean
  Function<Flux<List<Document>>, Flux<List<Document>>>
              titleDeterminer(ChatClient.Builder chatClientBuilder) {

    var chatClient = chatClientBuilder.build();

    return documentListFlux -> documentListFlux
        .map(documents -> {
          if (!documents.isEmpty()) {
            var firstDocument = documents.getFirst(); 

            var rawTitle = chatClient.prompt()
                .user("What is the exact title of the board game in these rules? Reply with ONLY the title and nothing else (or UNKNOWN if none):\n\n"
                    + firstDocument.getText())
                .call()
                .content();

            var cleanTitle = rawTitle == null ? "UNKNOWN" : rawTitle.trim().replaceAll("^\"|\"$", "");
            var gameTitle = new GameTitle(cleanTitle);

            if (gameTitle.title().equalsIgnoreCase("UNKNOWN") || gameTitle.title().isBlank()) {
              LOGGER.warn("Unable to determine the name of a game; " +
                  "not adding to vector store.");
              documents = Collections.emptyList();
              return documents;
            }

            LOGGER.info("Determined game title to be {}", gameTitle.title());
            documents = documents.stream().peek(document -> {
              document.getMetadata().put("gameTitle", gameTitle.getNormalizedTitle()); 
            }).toList();
          }

          return documents;
        });
  }

  @Bean
  Consumer<Flux<List<Document>>> vectorStoreConsumer(VectorStore vectorStore) {
    return documentFlux -> documentFlux
      .doOnNext(documents -> {
        var docCount = documents.size();
        LOGGER.info("Writing {} documents to vector store.", docCount);

        if (!documents.isEmpty()) {
          vectorStore.accept(documents);
          LOGGER.info("{} documents have been written to vector store.", docCount);
        }
      })
      .subscribe();
  }

}
