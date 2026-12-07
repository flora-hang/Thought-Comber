# The Spring Boot part, line by line

## What is Spring Boot?

**Spring** is a very widely used Java framework. **Spring Boot** is the version of it that comes pre-configured, so
you can start a working web server with almost no setup. In this project Spring Boot is the **web layer** of the back end.
It does three jobs:

1. **Runs the server.** It starts a web server (Tomcat) that listens for HTTP requests from the Angular app.
2. **Routes requests to your code.** "A `POST` to `/api/sessions/abc/answers` should call *this* Java method."
3. **Converts data.** It turns incoming JSON into Java objects and Java objects back into JSON.

The actual "thinking" (the conversation flow, the emotion detector, the crisis detector) lives in the `core/` folder
and is **plain Java with no Spring in it**. Spring only wraps it so it can be reached over the web.

```
Angular  --HTTP/JSON-->  Spring Boot (api/ + config/)  -->  plain-Java logic (core/)
```

**Words you will hear:**

| Word | Plain meaning |
| --- | --- |
| **Annotation** | A label starting with `@` that tells Spring what a class or method is for, e.g. `@RestController`. |
| **Bean** | An object that Spring creates and looks after for you (usually exactly one copy). |
| **Dependency injection** | Instead of a class creating the objects it needs, Spring hands them in. The class just asks for them in its constructor. |
| **REST API** | A way of exposing a program over HTTP, using addresses (`/api/sessions`) and verbs (GET, POST, DELETE). |
| **JSON** | The text format the browser and server use to exchange data, e.g. `{"text": "sad"}`. |
| **Jackson** | The library Spring uses to convert between JSON and Java objects. |
| **Maven** | The build tool. `pom.xml` lists the libraries and how to build. |

## How one request travels

When you type "I feel sad" and press Send, the browser sends `POST /api/sessions/abc/answers` with body `{"text":"I feel sad"}`:

1. **Tomcat** (built into Spring Boot) receives the request.
2. Spring finds the method whose annotations match that verb and address: `SessionController.answer(...)`.
3. **Jackson** converts the JSON body into an `AnswerRequest` object.
4. The controller calls `service.submit(id, text)`, which is the plain-Java conversation logic.
5. The result (a `SessionView`) is converted back to JSON by Jackson and sent to the browser.
6. If the logic throws an error such as "session not found", `ApiExceptionHandler` catches it and sends a proper `404` with a JSON message instead.

---

## 1. `ThoughtComberApplication.java`: the starting point

```java
 1 | package com.thoughtcomber;
 2 | 
 3 | import org.springframework.boot.SpringApplication;
 4 | import org.springframework.boot.autoconfigure.SpringBootApplication;
 5 | 
 6 | @SpringBootApplication
 7 | public class ThoughtComberApplication {
 8 |     public static void main(String[] args) {
 9 |         SpringApplication.run(ThoughtComberApplication.class, args);
10 |     }
11 | }
```

| Line | What it does |
| --- | --- |
| 1 | Says which folder (package) this file belongs to. Java uses packages to organise code. |
| 3-4 | Imports two things from Spring Boot: `SpringApplication` (starts the app) and the `@SpringBootApplication` label. |
| 6 | `@SpringBootApplication` is the big switch. It tells Spring: "this is the main class. Look through this package and its sub-packages for classes I should manage (controllers, configuration), and set up sensible defaults automatically." This is how `api/` and `config/` get found without being listed anywhere. |
| 7 | Declares the class. Its name doesn't matter to Spring; it is just the entry point. |
| 8 | `main` is the method Java runs first, for any Java program. |
| 9 | `SpringApplication.run(...)` starts everything: it creates Spring's container of beans, starts the Tomcat web server on the port in `application.properties`, and begins listening for requests. |
| 10-11 | Close the method and the class. |

---

## 2. `AppConfig.java`: creating the objects Spring manages

```java
 1 | package com.thoughtcomber.config;
 2 | 
 3 | import com.thoughtcomber.core.ConversationService;
 4 | import com.thoughtcomber.core.CrisisDetector;
 5 | import com.thoughtcomber.core.EmotionDetector;
 6 | import com.thoughtcomber.core.InMemorySessionStore;
 7 | import java.time.Clock;
 8 | import java.time.Duration;
 9 | import org.springframework.beans.factory.annotation.Value;
10 | import org.springframework.context.annotation.Bean;
11 | import org.springframework.context.annotation.Configuration;
12 | 
13 | /** Wires the plain-Java core classes into Spring. The core itself has no Spring dependency. */
14 | @Configuration
15 | public class AppConfig {
16 | 
17 |     @Bean
18 |     Clock clock() {
19 |         return Clock.systemUTC();
20 |     }
21 | 
22 |     @Bean
23 |     EmotionDetector emotionDetector() {
24 |         return new EmotionDetector();
25 |     }
26 | 
27 |     @Bean
28 |     CrisisDetector crisisDetector() {
29 |         return new CrisisDetector();
30 |     }
31 | 
32 |     @Bean
33 |     InMemorySessionStore sessionStore(
34 |             Clock clock,
35 |             @Value("${thoughtcomber.session-ttl-minutes:60}") long ttlMinutes,
36 |             @Value("${thoughtcomber.max-sessions:1000}") int maxSessions) {
37 |         return new InMemorySessionStore(clock, Duration.ofMinutes(ttlMinutes), maxSessions);
38 |     }
39 | 
40 |     @Bean
41 |     ConversationService conversationService(
42 |             EmotionDetector emotions, CrisisDetector crisis, InMemorySessionStore store) {
43 |         return new ConversationService(emotions, crisis, store);
44 |     }
45 | }
```

| Line | What it does |
| --- | --- |
| 1 | Package: this file lives in the `config` folder. |
| 3-6 | Imports our own plain-Java classes from `core/`. |
| 7-8 | `Clock` (a source of "the current time") and `Duration` (a length of time) from Java's standard library. |
| 9 | Imports `@Value`, which reads a setting from `application.properties`. |
| 10 | Imports `@Bean`, which marks a method whose result Spring should keep and share. |
| 11 | Imports `@Configuration`. |
| 13 | A comment explaining the purpose: connect the plain-Java classes to Spring, so `core/` never needs to know about Spring. |
| 14 | `@Configuration` says: "this class contains instructions for building beans." |
| 15 | The class declaration. |
| 17-20 | **Bean 1: the clock.** `@Bean` means Spring calls this method once and stores the result. It returns the real system clock in UTC. It's a bean (instead of the code just calling `Clock.systemUTC()` itself) so tests can replace it with a fake clock and move time forward. |
| 22-25 | **Bean 2:** creates the `EmotionDetector` (the word-list matcher) once. |
| 27-30 | **Bean 3:** creates the `CrisisDetector` once. |
| 32 | `@Bean` again. |
| 33 | The method that builds the session store. Its **name** becomes the bean's name. |
| 34 | `Clock clock` is a **parameter**: Spring sees it and passes in the clock bean from line 18. That is dependency injection. |
| 35 | `@Value("${thoughtcomber.session-ttl-minutes:60}")` reads the setting `thoughtcomber.session-ttl-minutes` from `application.properties`. The `:60` after the colon is the default if the setting is missing. It is the number of idle minutes before a session expires. |
| 36 | Same idea for the maximum number of stored sessions, defaulting to 1000. |
| 37 | Builds the store, converting the minutes into a `Duration`. This keeps conversations in memory only, never on disk. |
| 40 | `@Bean`. |
| 41-42 | The method that builds the main conversation logic. Spring passes in the three beans it needs (both detectors and the store). |
| 43 | Creates the `ConversationService` with those three. This is the object the controller will use. |
| 44-45 | Close the method and class. |

---

## 3. `SessionController.java`: the web addresses

```java
 1 | package com.thoughtcomber.api;
 2 | 
 3 | import com.thoughtcomber.core.ConversationService;
 4 | import com.thoughtcomber.core.SessionView;
 5 | import org.springframework.http.HttpStatus;
 6 | import org.springframework.web.bind.annotation.DeleteMapping;
 7 | import org.springframework.web.bind.annotation.GetMapping;
 8 | import org.springframework.web.bind.annotation.PathVariable;
 9 | import org.springframework.web.bind.annotation.PostMapping;
10 | import org.springframework.web.bind.annotation.RequestBody;
11 | import org.springframework.web.bind.annotation.RequestMapping;
12 | import org.springframework.web.bind.annotation.ResponseStatus;
13 | import org.springframework.web.bind.annotation.RestController;
14 | 
15 | @RestController
16 | @RequestMapping("/api/sessions")
17 | public class SessionController {
18 | 
19 |     private final ConversationService service;
20 | 
21 |     public SessionController(ConversationService service) {
22 |         this.service = service;
23 |     }
24 | 
25 |     @PostMapping
26 |     @ResponseStatus(HttpStatus.CREATED)
27 |     public SessionView create() {
28 |         return service.create();
29 |     }
30 | 
31 |     @GetMapping("/{id}")
32 |     public SessionView get(@PathVariable String id) {
33 |         return service.get(id);
34 |     }
35 | 
36 |     @PostMapping("/{id}/answers")
37 |     public SessionView answer(@PathVariable String id, @RequestBody AnswerRequest request) {
38 |         return service.submit(id, request.text());
39 |     }
40 | 
41 |     @DeleteMapping("/{id}")
42 |     @ResponseStatus(HttpStatus.NO_CONTENT)
43 |     public void delete(@PathVariable String id) {
44 |         service.delete(id);
45 |     }
46 | }
```

| Line | What it does |
| --- | --- |
| 1 | Package: the `api` folder holds everything that talks HTTP. |
| 3-4 | Imports our conversation logic and the `SessionView` (the object we send back to the browser). |
| 5 | `HttpStatus` has named status codes such as `CREATED` (201). |
| 6-13 | Imports of Spring's web annotations. Each one is used below. |
| 15 | `@RestController`: "this class answers web requests, and whatever its methods return should be converted to JSON." |
| 16 | `@RequestMapping("/api/sessions")`: every address in this class starts with `/api/sessions`. |
| 17 | The class declaration. |
| 19 | A field holding the conversation logic. `final` means it is set once and never changes. |
| 21-23 | The **constructor**. Spring sees that this class needs a `ConversationService`, finds the bean built in `AppConfig`, and passes it in. That is dependency injection, and there's no `new` anywhere. |
| 25 | `@PostMapping`: handle `POST /api/sessions` (the base address, because no extra path is given). |
| 26 | `@ResponseStatus(CREATED)`: reply with status **201** ("something new was created") instead of the default 200. |
| 27-29 | Starts a new session by asking the logic layer, and returns it. Spring converts the returned `SessionView` to JSON automatically. |
| 31 | `@GetMapping("/{id}")`: handle `GET /api/sessions/abc`. The `{id}` is a placeholder. |
| 32 | `@PathVariable String id` copies whatever was in the placeholder (here `abc`) into the `id` variable. |
| 33 | Looks up the session and returns its current state. If it doesn't exist, the logic throws an error that `ApiExceptionHandler` turns into a 404. |
| 36 | `@PostMapping("/{id}/answers")`: handle `POST /api/sessions/abc/answers`. This is where each answer arrives. |
| 37 | `@RequestBody AnswerRequest request` tells Spring to read the JSON body (`{"text":"..."}`) and convert it into an `AnswerRequest` object. If the JSON is broken, Spring throws an error, which the handler turns into a 400. |
| 38 | Passes the session id and the text to the logic and returns the updated session. |
| 41 | `@DeleteMapping("/{id}")`: handle `DELETE /api/sessions/abc` (the "Start over" button). |
| 42 | Reply with status **204** ("done, nothing to send back"). |
| 43-45 | Deletes the session. The method returns nothing (`void`). |
| 46 | Closes the class. |

The two small data classes the controller uses:

```java
public record AnswerRequest(String text) {}            // what the browser sends
public record ErrorResponse(String code, String message) {} // what an error looks like
```
A **record** is a short way to write a class that just holds data. `AnswerRequest(String text)` automatically gets a
constructor and a getter, and Jackson fills it from `{"text": "..."}`. `ErrorResponse` becomes
`{"code": "INVALID_ANSWER", "message": "..."}`.

---

## 4. `ApiExceptionHandler.java`: turning errors into clean HTTP responses

```java
 1 | package com.thoughtcomber.api;
 2 | 
 3 | import com.thoughtcomber.core.Exceptions.InvalidAnswerException;
 4 | import com.thoughtcomber.core.Exceptions.SessionNotFoundException;
 5 | import com.thoughtcomber.core.Exceptions.SessionStateException;
 6 | import org.springframework.http.HttpStatus;
 7 | import org.springframework.http.ResponseEntity;
 8 | import org.springframework.http.converter.HttpMessageNotReadableException;
 9 | import org.springframework.web.bind.annotation.ExceptionHandler;
10 | import org.springframework.web.bind.annotation.RestControllerAdvice;
11 | 
12 | /**
13 |  * Maps domain exceptions to HTTP errors. Messages never echo what the user wrote.
14 |  * Framework errors such as 405 and 415 keep Spring's defaults.
15 |  */
16 | @RestControllerAdvice
17 | public class ApiExceptionHandler {
18 | 
19 |     @ExceptionHandler(SessionNotFoundException.class)
20 |     ResponseEntity<ErrorResponse> notFound(SessionNotFoundException e) {
21 |         return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse(e.code(), e.getMessage()));
22 |     }
23 | 
24 |     @ExceptionHandler(InvalidAnswerException.class)
25 |     ResponseEntity<ErrorResponse> invalid(InvalidAnswerException e) {
26 |         return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ErrorResponse(e.code(), e.getMessage()));
27 |     }
28 | 
29 |     @ExceptionHandler(SessionStateException.class)
30 |     ResponseEntity<ErrorResponse> conflict(SessionStateException e) {
31 |         return ResponseEntity.status(HttpStatus.CONFLICT).body(new ErrorResponse(e.code(), e.getMessage()));
32 |     }
33 | 
34 |     @ExceptionHandler(HttpMessageNotReadableException.class)
35 |     ResponseEntity<ErrorResponse> malformed(HttpMessageNotReadableException e) {
36 |         return ResponseEntity.status(HttpStatus.BAD_REQUEST)
37 |                 .body(new ErrorResponse("MALFORMED_REQUEST", "The request body must be JSON like {\"text\": \"...\"}."));
38 |     }
39 | }
```

| Line | What it does |
| --- | --- |
| 1 | Package. |
| 3-5 | Imports our three custom errors from `core/` (not found, invalid answer, wrong state). |
| 6-7 | `HttpStatus` (status codes) and `ResponseEntity` (a response where we choose the status and the body). |
| 8 | `HttpMessageNotReadableException` is the error Spring throws itself when the request's JSON is broken or missing. |
| 9-10 | The two annotations used below. |
| 12-15 | A comment: errors are translated to HTTP, the messages never repeat what the user wrote (privacy), and other framework errors such as 405 and 415 keep Spring's defaults. |
| 16 | `@RestControllerAdvice`: "this class watches **all** controllers. If any of them throws an error, check whether one of my methods handles it." |
| 17 | The class declaration. |
| 19 | `@ExceptionHandler(SessionNotFoundException.class)`: this method runs whenever that error is thrown. |
| 20 | Receives the error `e` and will return a response containing an `ErrorResponse` body. |
| 21 | Builds the reply: status **404 Not Found**, with a JSON body made of the error's stable `code` and its message. |
| 24-27 | Same idea for `InvalidAnswerException` (blank or too-long answer) with status **400 Bad Request**. |
| 29-32 | Same for `SessionStateException` (the session is already finished, or hit its length limit) with status **409 Conflict**. |
| 34-38 | Handles broken JSON with status **400** and a fixed message `MALFORMED_REQUEST`. It deliberately does *not* use anything from the request, so the user's text is never echoed back. |
| 39 | Closes the class. |

Why a separate handler? Without it, the controller would be full of `try/catch` blocks, and every error would come back as a
confusing 500. This keeps the controller short and the error format consistent.

---

## 5. `HealthController.java`: "is the server alive?"

```java
@RestController
public class HealthController {
    @GetMapping("/api/health")
    public Map<String, String> health() {
        return Map.of("status", "ok");
    }
}
```
| Line | What it does |
| --- | --- |
| `@RestController` | This class answers web requests and returns JSON. |
| `@GetMapping("/api/health")` | Handles `GET /api/health`. |
| `Map.of("status", "ok")` | Returns a tiny map that becomes `{"status":"ok"}`. The hosting service (Render) calls this to check the app started properly. It reads and stores nothing. |

---

## 6. `application.properties`: settings

```properties
1 | server.port=${PORT:8080}
2 | spring.application.name=thought-comber
3 | # Omit null fields (e.g. emotion before one is chosen) from JSON responses.
4 | spring.jackson.default-property-inclusion=non_null
5 | # Sessions live in memory only and expire after this many idle minutes.
6 | thoughtcomber.session-ttl-minutes=60
7 | thoughtcomber.max-sessions=1000
8 | # Never log request bodies: they contain what the user wrote.
9 | logging.level.org.springframework.web=WARN
```

| Line | What it does |
| --- | --- |
| 1 | The port the server listens on. `${PORT:8080}` means "use the `PORT` environment variable if the hosting service sets one, otherwise 8080." |
| 2 | The application's name, used in logs and tooling. |
| 3-4 | Leave out any JSON field whose value is `null` (for example `emotion` before one has been chosen), so responses are smaller and cleaner. |
| 5-7 | Our own settings, read by `@Value` in `AppConfig`: sessions expire after 60 idle minutes, and at most 1000 are kept. |
| 8-9 | Only log warnings from Spring's web code, so request details (which contain what users typed) don't end up in logs. |

---

## 7. `pom.xml`: the build recipe

| Part | What it does |
| --- | --- |
| `<parent> spring-boot-starter-parent 3.3.5` | Inherits Spring Boot's tested set of library versions, so you never pick versions by hand. |
| `groupId` / `artifactId` / `version` | The project's identity. The built file is `thought-comber-backend-0.1.0.jar`. |
| `<java.version>17` | Compile for Java 17. |
| `spring-boot-starter-web` | One dependency that brings Tomcat, Spring's web framework, and Jackson (the JSON converter). |
| `spring-boot-starter-test` (`test` scope) | Brings JUnit 5, AssertJ, and MockMvc for the tests. `test` scope means it is not shipped in the real app. |
| `spring-boot-maven-plugin` | At build time, packs everything into a single runnable "fat" jar, so the server starts with `java -jar app.jar`. The Dockerfile depends on this. |

---

## If you're asked about it

- **"What does Spring Boot do in your project?"** It's the web layer. It runs the server, maps URLs to Java methods, converts JSON, and handles errors. The conversation logic is plain Java underneath.
- **"What is dependency injection?"** Classes ask for what they need (the constructor in `SessionController`), and Spring supplies it (from `AppConfig`). It makes code easier to test, because tests can supply fakes.
- **"What's a bean?"** An object Spring creates once and shares.
- **"Why `@RestControllerAdvice`?"** One place to turn errors into consistent HTTP responses, so controllers stay clean.
- **"How do you test it?"** `SessionApiTest` uses MockMvc to send fake HTTP requests through the real Spring setup and check status codes and JSON.
