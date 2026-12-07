# Design guide: why Thought Comber is built this way

A walkthrough of the main decisions, what was weighed, and what I'd say if asked. Each section ends with
what you can say honestly in an interview. Where a choice has a real downside, it's named.

---

## 1. The idea and the flow

**What it is.** A guided reflection that mirrors the shape of a good reflective conversation: *how are you
feeling → what exactly is the emotion → what's behind it → what could ease it (your ideas)*. It's a "thought
comber": it brushes through a tangle of thoughts until you reach something you can act on.

**Decision: start with the feeling, not the life events.** A typical intake begins "what's been happening?",
but starting from *how are you feeling* narrows the problem right away and gives the app something concrete
to work with (an emotion), instead of an open-ended story it can't process.

**Decision: the user supplies the solutions; the app never does.** Pros: it keeps the person in charge, it
mirrors self-guided reflection, and it avoids the app giving advice it isn't qualified to give. Con: someone
who is stuck gets less help. Mitigation: gentle nudges ("What would you say to a friend who felt this way?"),
and a summary that points to a counsellor or doctor if feelings stay heavy.

**Be careful about claims.** It's *inspired by* how a reflective conversation goes. It is not therapy, hasn't
been clinically validated, and says so on screen. Never describe it as treatment.

> **Say:** "I mapped the structure of a reflective conversation into a four-step flow and deliberately made the
> app ask rather than advise."

---

## 2. Stack: Angular + Spring Boot

| | Angular + Spring Boot (chosen) | React + Node/Express |
| --- | --- | --- |
| Pros | Matches the job postings I'm targeting; strongly typed on both sides; Spring gives DI, validation and testing tools; batteries included in Angular (HTTP, forms, testing) | I already know it; less boilerplate; faster to prototype |
| Cons | More ceremony and boilerplate; heavier to set up; two languages (Java, TypeScript) | Doesn't add new skills to my resume |

**Why not rewrite Score to Sound instead?** It works and I know it well. Having React *and* Angular, plus
Node *and* Spring Boot, shows range. A new, small project was a cleaner way to learn both properly.

**Honest note about AI help.** This was built with an AI coding assistant. I directed the design and I should
be able to explain every part of it: run it, read the code, and change something yourself before an interview.

> **Say:** "I wanted the stack employers in this space use, so I built a small but complete app on it, with tests."

---

## 3. Rule-based, not an LLM

The app decides what you're feeling with a fixed word list, not a language model.

| | Rule-based (chosen) | LLM (e.g. Claude API) |
| --- | --- | --- |
| Pros | Fully deterministic, so tests can be exact; works offline; no API key, cost, or latency; **your words never leave the server**; easy to explain | Understands nuance, slang, context; natural follow-up questions |
| Cons | Limited vocabulary; misses unusual phrasing; English only; "not sad or angry" fools it | Non-deterministic (tests must mock it); costs money; sends sensitive text to a third party; needs prompt-injection and safety guardrails |

I chose rule-based for **privacy and testability**, which matter most for an emotional-wellbeing tool and for a
project whose point is comprehensive tests. The detector sits behind a small class, so an LLM-backed version
could replace it without touching the flow.

**What I'd do next:** a hybrid: rules first, LLM only as a fallback when nothing matches, with the user's
consent.

> **Say:** "I made the detector pluggable. Rule-based gave me deterministic tests and kept sensitive text off
> third-party servers; the trade-off is coverage, which I'd improve with an LLM fallback."

---

## 4. Architecture: pure-Java core, thin Spring layer

```
Angular  --HTTP/JSON-->  SessionController  -->  ConversationService (core)  -->  EmotionDetector
                                                        |                           CrisisDetector
                                                        +-->  InMemorySessionStore
```

- **`core/`** has no Spring imports. It holds the flow, detectors and store.
- **`api/`** is a thin controller and an error mapper. **`config/`** wires the beans.

**Why.** Pros: the interesting logic is testable as plain Java, with no web server and fast tests; swapping
the framework or the storage is easy. Cons: a little extra wiring (a `@Configuration` class), and the view
object (`SessionView`) is both a domain snapshot and the JSON response, which is convenient but couples them.

> **Say:** "I kept business logic out of the framework so the flow could be unit tested directly, and used Spring only for HTTP and wiring."

---

## 5. State: in memory, with expiry

| | In-memory (chosen) | Database |
| --- | --- | --- |
| Pros | **Nothing sensitive is ever persisted**; simplest; no schema | Survives restarts; scales across servers; history |
| Cons | Lost on restart; one server only (needs sticky sessions or Redis to scale) | Stores people's private reflections, which creates a privacy and security burden |

Safeguards: sessions **expire after 60 idle minutes**, the store is **capped (1000)** and evicts the
least-recently-used session, there's a **delete endpoint**, and request bodies are never logged.

> **Say:** "I chose not to persist anything deliberately. For a feelings journal, the safest data is data you don't keep."

---

## 6. API design

- Resource-style: a **session** with **answers** posted to it. The client keeps only the session id.
- Plain request/response, not WebSockets: the conversation is turn-based, so polling or push isn't needed.
- Meaningful status codes: **400** bad input, **404** unknown/expired session, **409** session already
  finished (or too long), **415** wrong content type. Errors carry a stable `code` for the front end.
- Error messages never echo what the user wrote.
- `null` fields are omitted from the JSON, and the front-end type marks them optional.

Trade-off: the session id is the only credential (a UUID, so unguessable). That's fine for a demo, but a real
deployment would add HTTPS and authentication.

---

## 7. The conversation state machine

Stages: `FEELING → CLARIFY_EMOTION → CAUSES → SOLUTIONS → COMPLETE`.

**Design rule: the flow can never dead-end.** Every place a user could get stuck has an escape:

| Situation | What happens |
| --- | --- |
| No emotion recognised | Gentle hint with examples; after 3 misses, continue with "the way you're feeling" |
| Several emotions detected | Asks which feels strongest; "yes" is ambiguous so it asks again; after 3 tries uses the first |
| Guess is wrong ("no") | Back to the open question |
| "I don't know" / empty "done" | Up to 2 nudges, then moves on gracefully |
| Lots of answers | Auto-advances at 5 items per list |
| Loops (sad → no → sad → no…) | Hard turn limit of 60, then a clear 409 |
| Finished session | Further answers rejected with 409 |

Pros: every path ends, and each is testable. Cons: the hard-coded limits (3, 2, 5, 60) are judgment calls, and
the "yes/no/done/idk" vocabulary is English-only. They're constants at the top of the class so they're easy to tune.

---

## 8. The emotion detector

A lexicon of about 130 words and phrases across 13 emotions, matched with precompiled regexes.

- **Whole words only**, so "mad" doesn't match "made" and "sad" doesn't match "sadistic".
- **Negation**: a negator ("not", "never", "don't", …) within the two preceding words cancels the match. It
  does **not** cross punctuation, so "No, I'm angry" still counts as anger. "can't" is deliberately *not* a
  negator because "I can't stop worrying" is anxiety.
- Each emotion is reported once, in order of first appearance. Input beyond 10,000 characters is ignored.
- **Known limits:** "not sad or angry" still reports anger; no spelling-error tolerance; no sarcasm.

Pros: transparent and debuggable. Cons: vocabulary-bound. I'd say so plainly rather than overclaim.

---

## 9. Safety: crisis handling

- The crisis detector looks for language about suicide and self-harm in *every* answer at *every* stage.
- On a hit the UI shows a persistent banner with **9-8-8** (Canada's Suicide Crisis Helpline, call or text) and
  **911**, and the conversation can continue.
- It **deliberately errs toward flagging**: "I want to die laughing" triggers it, and so does "I'm not
  suicidal". A false alarm costs a banner; a miss could cost far more. This is tested on purpose.
- The disclaimer is always visible, and the summary suggests a counsellor or doctor.

Con: a keyword list will miss indirect language. It's a safety *net*, not a clinical screen, and the app
doesn't pretend otherwise.

> **Say:** "I treated safety as a first-class feature, so it's checked on every turn, biased toward false positives, and covered by tests."

---

## 10. Privacy and security checklist

- Nothing persisted; idle expiry; delete endpoint; request bodies never logged.
- User text is returned verbatim by the API and **escaped by Angular** when displayed. Tests inject
  `<script>` and `<img onerror>` to prove it's rendered as text.
- Input validated server-side (blank, null, >2000 characters) and client-side (counter, max length).
- Not done (and worth mentioning): HTTPS, authentication and rate limiting. Needed before any public deployment.

---

## 11. Front end choices

- **Angular standalone components and signals** for local state: small, modern, no NgRx (overkill here).
- **Draft is kept if a send fails**, so a network blip never loses something someone wrote carefully.
- **Enter sends, Shift+Enter adds a line, and Enter during IME composition is ignored**, so typing Chinese
  with an input method editor doesn't send half-typed text.
- **Accessibility**: labelled input, `role="log"` with `aria-live`, `role="alert"` for errors and the crisis
  banner, visible focus, a step indicator with `aria-current`, and a layout that works at phone width.
- Trade-off: no optimistic UI, so your message appears once the server replies (a short delay in exchange for
  never showing something the server rejected).

---

## 12. Testing strategy

| Layer | Tool | What it proves |
| --- | --- | --- |
| Detectors | JUnit 5, parameterised | Each emotion, boundaries, negation, punctuation, unicode, crisis false-positives |
| Conversation flow | JUnit 5 | Every stage and escape hatch, limits at the exact boundary (2000 vs 2001 characters, 59 vs 60 minutes), crisis at every stage, concurrency, expiry, eviction |
| REST API | Spring MockMvc | Status codes, JSON shape, malformed bodies, 404/405/409/415, no echoing of user text |
| Front-end units | Jasmine/Karma | Sending, Enter handling, failures, loading states, crisis banner, XSS safety, start over |
| End to end (mocked) | Playwright | Real browser, scripted API: fast and deterministic |
| End to end (full stack) | Playwright | Real browser + real Spring Boot server, including a full conversation |

**Why both kinds of end-to-end test.** Mocked ones are fast and never flaky; full-stack ones catch contract
mismatches (a renamed JSON field) that mocks hide.

**Edge cases covered on purpose:** blank/null/whitespace input, exact length limits, unicode/emoji/newlines,
markup injection, negation, repeated emotion words, ambiguous "yes", gibberish, empty "done", over-limit lists,
infinite loops, answering after completion, deleted/expired/unknown sessions, simultaneous requests,
unreachable server, failed start, and failed delete on "start over".

**What isn't tested:** real-device accessibility audits, screen-reader behaviour, load, and non-English input.

---

## 13. Likely questions, short answers

1. **Why rule-based and not AI?** Privacy, deterministic tests, no cost. It's behind one class so an LLM can slot in.
2. **Why in-memory state?** Nothing sensitive is stored. Cost: lost on restart and single-server only.
3. **How would you scale it?** Move sessions to Redis with a TTL, run several instances behind a load balancer.
4. **How do you stop XSS?** The server returns text as-is; Angular escapes it on render; tests assert it.
5. **What if the user is in crisis?** Every answer is scanned; a banner shows 9-8-8 and 911; biased to flag.
6. **How do you avoid dead ends?** Counters and fallbacks on every stage, plus a hard turn limit.
7. **Why separate the core from Spring?** Plain-Java tests, no server, fast and focused.
8. **What would you improve first?** Authentication and HTTPS, broader vocabulary, an optional LLM fallback, i18n.
9. **What was hardest?** Negation and ambiguity (e.g. "No, I'm angry"): I found that bug while writing tests.
10. **How did you use AI?** I directed the design and requirements, reviewed the code, and wrote the tests'
    edge cases with it; I can walk through any file.

---

## 14. Known limitations / next steps

- English only; vocabulary-bound detection; negation is a simple window.
- Single-server, in-memory; no auth, HTTPS or rate limiting yet.
- No user accounts or history (by design).
- Next: an optional LLM fallback with consent, internationalisation, a Dockerfile, and deployment.
