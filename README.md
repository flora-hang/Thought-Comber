# Thought Comber

A guided way to sort through how you're feeling. It follows the shape of a reflective conversation:

1. **How have you been feeling recently?** You describe it in your own words.
2. **Name it.** The app suggests the emotion(s) it heard; you confirm or correct.
3. **What's behind it?** You explore the causes.
4. **What could help?** *You* propose the ways to ease it; the app never prescribes.
5. **Summary** of what you worked through.

It is a self-reflection tool, **not therapy or medical advice**. If you might harm yourself, the app shows
Canada's 9-8-8 Suicide Crisis Helpline (call or text) and 911. Nothing you write is stored on disk or in a database.

> Why it is built the way it is, with trade-offs and interview-style Q&A: see [DESIGN.md](DESIGN.md).

## Stack

| Part | Tech |
| --- | --- |
| Front end | Angular 18 (standalone components, signals), TypeScript |
| Back end | Java 17, Spring Boot 3.3 (REST API) |
| Tests | JUnit 5 + AssertJ + MockMvc, Jasmine/Karma, Playwright |
| CI | GitHub Actions |

## Run it

You need Java 17+, Maven, and Node 20+.

```bash
# 1. Back end (http://localhost:8080)
cd backend
mvn spring-boot:run

# 2. Front end (http://localhost:4200, proxies /api to the back end)
cd frontend
npm install
npm start
```

## Test it

```bash
# Back end: unit tests for the detectors and the conversation flow, plus HTTP API tests
cd backend && mvn verify

# Front end: component and service unit tests
cd frontend && npm install && npm test

# End-to-end in a real browser (first time: npx playwright install chromium)
cd frontend && npm run e2e                 # against a mocked API, no back end needed
# With the back end running on :8080:
cd frontend && npm run e2e:fullstack       # against the real Spring Boot server
```

## API

| Method | Path | Purpose | Errors |
| --- | --- | --- | --- |
| `POST` | `/api/sessions` | Start a session, returns the first question | |
| `GET` | `/api/sessions/{id}` | Current state of a session | 404 |
| `POST` | `/api/sessions/{id}/answers` | Body `{"text": "..."}`; returns the next state | 400 bad answer, 404, 409 finished or too long a session, 415 |
| `DELETE` | `/api/sessions/{id}` | Forget a session now | 404 |

Errors look like `{"code": "INVALID_ANSWER", "message": "..."}`.

## Project layout

```
backend/   Spring Boot app
  core/    plain-Java logic: flow, emotion detector, crisis detector, in-memory store (no Spring)
  api/     REST controller and error mapping
  config/  wires the core into Spring
frontend/  Angular app
  src/app/ chat component, API service, models (+ *.spec.ts unit tests)
  e2e/     Playwright tests (mocked.spec.ts, fullstack.spec.ts)
```
