package com.example.gamerulesloader;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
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

import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

@SpringBootApplication
public class GameRulesLoaderApplication {

  private static final Logger LOGGER =
      LoggerFactory.getLogger(GameRulesLoaderApplication.class);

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
  Function<Flux<byte[]>, Flux<Document>> documentReader() {
    return resourceFlux -> resourceFlux
        .map(fileBytes ->
            new TikaDocumentReader(
                new ByteArrayResource(fileBytes))
                .get()
                .getFirst())
        .subscribeOn(Schedulers.boundedElastic());
  }

  @Bean
  Function<Flux<Document>, Flux<List<Document>>> splitter() {
    var splitter = new TokenTextSplitter();
    return documentFlux ->
        documentFlux
            .map(incoming -> splitter
                .apply(List.of(incoming)))
            .subscribeOn(Schedulers.boundedElastic());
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

            // Diagnostic log: measure the text sent to Ollama.
            LOGGER.info(
                "First document chunk contains {} characters and {} words.",
                firstDocument.getText().length(),
                firstDocument.getText().split("\\s+").length);

            // Save the exact first chunk outside the watched directory.
            try {
              Files.writeString(
                  Path.of("C:\\temp\\first-chunk.txt"),
                  firstDocument.getText());

              LOGGER.info(
                  "Saved first document chunk to C:\\temp\\first-chunk.txt");
            } catch (IOException e) {
              throw new UncheckedIOException(e);
            }

            var gameTitle = chatClient.prompt()
                .user(userSpec -> userSpec
                    .text(nameOfTheGameTemplateResource)
                    .param("document", firstDocument.getText()))
                .call()
                .entity(GameTitle.class);

            if (Objects.requireNonNull(gameTitle).title().equals("UNKNOWN")) {
              LOGGER.warn("Unable to determine the name of a game; " +
                  "not adding to vector store.");
              documents = Collections.emptyList();
              return documents;
            }

            LOGGER.info("Determined game title to be {}", gameTitle.title());

            documents = documents.stream().peek(document -> {
              document.getMetadata()
                  .put("gameTitle", gameTitle.getNormalizedTitle());
            }).toList();
          }

          return documents;
        });
  }

  @Bean
  Consumer<Flux<List<Document>>> vectorStoreConsumer(VectorStore vectorStore) {
    return documentFlux -> documentFlux
        .doOnNext(documents -> {
          if (!documents.isEmpty()) {
            var docCount = documents.size();
            LOGGER.info("Writing {} documents to vector store.", docCount);

            vectorStore.accept(documents);

            LOGGER.info(
                "{} documents have been written to vector store.", docCount);
          }
        })
        .subscribe();
  }
}
