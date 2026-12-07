# Thought Comber

[![CI](https://github.com/flora-hang/Thought-Comber/actions/workflows/ci.yml/badge.svg)](https://github.com/flora-hang/Thought-Comber/actions/workflows/ci.yml)

A guided way to sort through how you're feeling. It follows the shape of a reflective conversation:

1. **How have you been feeling recently?** You describe it in your own words.
2. **Name it.** The app suggests the emotion(s) it heard; you confirm or correct.
3. **What's behind it?** You explore the causes.
4. **What could help?** *You* propose the ways to ease it; the app never prescribes.
5. **Summary** of what you worked through.

It is a self-reflection tool, **not therapy or medical advice**. If you might harm yourself, the app shows
Canada's 9-8-8 Suicide Crisis Helpline (call or text) and 911. Nothing you write is stored on disk or in a database.

> Why it is built the way it is, with trade-offs and interview-style Q&A: see [DESIGN.md](DESIGN.md).

## FAQ

**What is Thought Comber?**
A small web app that walks you through a guided reflection: how you're feeling, which emotion it is, what might be
behind it, and what you think could help. It's a portfolio project built to show full-stack development and testing.

**Is it therapy, or a replacement for professional help?**
No. It is a self-reflection tool. It is not therapy, medical advice, or a diagnosis, and it hasn't been clinically
validated. It can't replace a counsellor, doctor, or someone you trust.

**What if I'm in crisis or thinking about harming myself?**
Please reach out to a person right now. In Canada, call or text **9-8-8** (Suicide Crisis Helpline, free, 24/7), or call
**911** if you are in danger. Elsewhere, findahelpline.com lists local services. The app also shows these details
if it notices crisis language, but it can miss things. Don't rely on it.

**Does it use AI?**
No. It uses a fixed list of emotion words and rules, so it only recognises feelings it has words for. It never
makes up advice: the ideas for what could help always come from you.

**Is what I write saved or shared?**
Sessions are kept in the server's memory only, expire after 60 idle minutes, and can be deleted with "Start over".
Nothing is written to a database or disk, and request text is not logged. If you run your own copy, you control it.

**Which feelings does it recognise?**
Sadness, anxiety, anger, frustration, guilt, shame, loneliness, overwhelm, disappointment, fear, exhaustion,
jealousy and numbness. If it can't tell, it asks you to say it in a word or two.

**Which languages does it support?**
English only for now.

**Why rule-based instead of an AI model?**
Privacy (your words never go to a third party), predictable behaviour, and exact tests. The trade-off is less
flexibility. See [DESIGN.md](DESIGN.md) for the full reasoning.

**How do I run it or test it?**
See "Run it" and "Test it" above. Tests run automatically on GitHub for every change.

**Can I suggest an improvement or report a problem?**
Yes: open an issue on this repository.

**Who made it?**
Flora Hang, with an AI coding assistant. She directed the design; see DESIGN.md.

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

## Deploy

The front end runs on Cloudflare (static files plus a tiny Worker); the Spring Boot back end runs on Render.
The Worker forwards `/api/*` calls to the back end, so the browser only ever talks to one address.

1. **Back end on Render.** Sign in to [render.com](https://render.com) with GitHub, choose *New > Blueprint*, and pick
   this repo. It reads `render.yaml` and builds `backend/Dockerfile`. Note the address it gives you, such as
   `https://thought-comber-api.onrender.com` (the free plan sleeps when idle, so the first request can take ~30 s).
2. **Point the Worker at it.** Put that address in `frontend/wrangler.jsonc` as `BACKEND_URL`.
3. **Front end on Cloudflare.**
   ```bash
   cd frontend
   npm install
   npx wrangler login      # first time only
   npm run deploy
   ```
   `wrangler.jsonc` serves it at `thought.scoretosound.com`. Delete the `routes` block to use a free `*.workers.dev` address.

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
