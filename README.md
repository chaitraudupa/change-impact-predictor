# Change Impact Predictor

**One small change. Every knock-on effect.**

People change one thing in a plan and forget what else depends on it. Move a flight by a day and the hotel's first night is wasted, the airport pickup is at the wrong time, the dinner reservation is for a day you are not there, and the show tickets clash with something else. This app predicts all of that before you make the change, prices it, and shows you your options.

The demo trip is *Christmas in New York*. The question is: **"What if I leave on Dec 25 instead of Dec 24?"**

![Frontend: leave on Dec 25 instead of Dec 24](docs/screenshot.png)

- **Java 21 + Spring Boot 3.5** REST API (controllers, service layer, DTOs, Bean Validation, RFC 9457 problem details)
- **Deterministic impact engine** built on a dependency graph of bookings: the numbers are reproducible and unit-tested
- **Claude LLM** (Anthropic Java SDK, `claude-opus-5-5` by default) explains the ripple and recommends an option
- **Rule-based fallback** so the app works end to end with no API key
- **Static web page** served by Spring Boot: pick a change, compare options, see the ripple map

---

## What it predicts for Dec 24 → Dec 25

| Booking | What happens | Cost |
|---|---|---|
| Flight SFO → JFK | Moves to Fri Dec 25, 08:00. Christmas Day fare is $110 cheaper, but that becomes credit, not cash | $0 |
| Hudson Park Hotel | Check-in moves to Dec 25: one night fewer. Inside the 14-day window, so a one-night penalty applies | $289 fee, $289 saved, **net $0** |
| Airport pickup | 17:15 is **sold out (reduced Christmas Day fleet)**; next slot 18:30 with a holiday surcharge | +$35 |
| Christmas Eve dinner | Can't move to Dec 25: **The Lantern Room is closed on Christmas Day**. Best option: Christmas prix fixe at the hotel's restaurant | +$55 |
| Winter Spectacular show | Christmas matinee is before you land. Sat matinee **clashes with the Holiday Lights tour**; Fri evening **clashes with the rescheduled pickup**. Picks Sat 19:30 | +$90 |
| Lights tour, rental car, return flight, drop-off | Still fit, untouched | $0 |

Option A, **leave Dec 25 and keep the Dec 30 return**: about **+$180** and one hotel night fewer.
Option B, **shift the whole trip a day**: about **+$844**, because the return lands on New Year's Eve pricing.

Note the second-order effects: the show was pushed around by bookings that themselves moved because of the flight.

---

## Run it

Prerequisites: **Java 21+** (the Maven wrapper downloads Maven itself).

```bash
cd change_impact_predictor
./mvnw spring-boot:run
```

Open **http://localhost:8080** and click *Leave on Dec 25 instead of Dec 24*.

Run the tests (32 JUnit 5 / Mockito / MockMvc tests):

```bash
./mvnw test
```

Build a runnable jar:

```bash
./mvnw clean package
java -jar target/change-impact-predictor-0.1.0.jar
```

### Turn on Claude

Without a key the page says *AI: rule-based fallback* and everything still works. To have Claude write the explanation and recommendation:

```bash
export ANTHROPIC_API_KEY=sk-ant-...      # from console.anthropic.com
./mvnw spring-boot:run
```

| Setting | Env var | Default |
|---|---|---|
| `impact.llm.enabled` | `IMPACT_LLM_ENABLED` | `true` (only takes effect when a key is set) |
| `impact.llm.model` | `IMPACT_LLM_MODEL` | `claude-opus-5-5` |
| `impact.llm.max-tokens` | | `16000` |
| `impact.llm.timeout` | | `90s` |
| `server.port` | `PORT` | `8080` |

---

## API

| Method | Path | Purpose |
|---|---|---|
| `POST` | `/api/impact` | Predict the ripple of one change and compare it with the alternative way of making it |
| `GET` | `/api/itineraries` | List trips |
| `GET` | `/api/itineraries/{id}` | One trip with its bookings and dependency edges |
| `GET` | `/api/change-types` | Supported changes |
| `GET` | `/api/ai/status` | Which advisor is active (`LLM` + model, or `RULE_BASED`) |
| `GET` | `/actuator/health` | Health check |

### `POST /api/impact`

```bash
curl -s -X POST http://localhost:8080/api/impact \
  -H 'Content-Type: application/json' \
  -d '{"itineraryId":"nyc-holiday-2026","changeType":"DELAY_DEPARTURE","days":1}'
```

Request

| Field | Type | Rules |
|---|---|---|
| `itineraryId` | string | required |
| `changeType` | enum | `DELAY_DEPARTURE`, `ADVANCE_DEPARTURE`, `DELAY_RETURN`, `ADVANCE_RETURN`, `SHIFT_TRIP` |
| `days` | int | 1 to 14 |

Response (trimmed)

```json
{
  "itineraryId": "nyc-holiday-2026",
  "changeType": "DELAY_DEPARTURE",
  "days": 1,
  "requestedChange": "Leave Fri Dec 25 instead of Thu Dec 24, fly home Wed Dec 30 (as planned).",
  "requested": {
    "name": "Leave later, keep the return date (1 day)",
    "affectedCount": 5, "unresolvedCount": 0, "clashesAvoided": 2, "hotelNightsChange": -1,
    "totalChangeFees": 429, "totalPriceDifference": -249, "totalExtraCost": 180,
    "impacts": [
      {
        "bookingId": "DN-1", "name": "Christmas Eve tasting menu for 2", "type": "RESTAURANT",
        "status": "ALTERNATIVE", "availability": "CONFIRMED",
        "originalStart": "2026-12-24T19:30:00", "newStart": "2026-12-25T20:00:00",
        "chosenOption": "Hudson Grill (in your hotel), Christmas prix fixe, Fri Dec 25 20:00",
        "triggeredBy": ["Flight SB 512 SFO → JFK"],
        "reasons": ["Flight SB 512 SFO → JFK now gets in Fri Dec 25, 16:35, too late for Thu Dec 24, 19:30."],
        "rejectedOptions": [{ "label": "The Lantern Room, Fri Dec 25 19:30", "reason": "Closed on Christmas Day" }],
        "changeFee": 90, "priceDifference": -35, "totalCost": 55,
        "costNotes": ["Change fee $90.00: Prepaid holiday menu: changes within 14 days forfeit the $90 deposit"]
      }
    ]
  },
  "alternatives": [ { "name": "Shift the whole trip (1 day)", "totalExtraCost": 844, "...": "..." } ],
  "advice": {
    "source": "RULE_BASED", "model": null,
    "headline": "...", "summary": "...", "recommendation": "Go with \"Leave later, keep the return date (1 day)\" ...",
    "watchOuts": ["The Lantern Room ... Closed on Christmas Day", "..."]
  },
  "generatedAt": "2026-12-14T09:00:00"
}
```

Errors are RFC 9457 problem details: `400` with per-field `errors` for validation failures, `404` for an unknown itinerary, `422` if the trip's dependency data is inconsistent (for example a cycle).

---

## Architecture flow

![System architecture](docs/architecture.png)

```mermaid
flowchart TD
    UI["Web UI<br/>(static HTML/JS)"] -->|"1. POST /api/impact<br/>leave Dec 25"| API["REST API<br/>controllers + validation"]
    API -->|2. ChangeRequest| SVC["Impact service<br/>(orchestrator)"]
    SVC -->|"3. simulate requested + alternative scenario"| ENG
    subgraph ENG["Deterministic impact engine"]
        G["Dependency graph<br/>(DAG, topological order)"] --> R["Ripple propagation<br/>(dependency rules)"]
        R --> S["Slot resolution<br/>(availability, closures, clashes)"]
        S --> C["Cost model<br/>(policies, fees, price differences)"]
    end
    ENG <--> DATA[("Itinerary + availability<br/>repositories")]
    SVC -->|4. scenarios + totals| ROUTER{"Advisor router"}
    ROUTER -->|key set| LLM["LLM advisor<br/>Anthropic Java SDK"] --> CLAUDE(["Anthropic API<br/>Claude"])
    ROUTER -->|"no key / error"| RULES["Rule-based advisor"]
    LLM -.->|any failure| RULES
    SVC -->|5. ImpactReport JSON| UI
```

---

## System design

### Components and layers

| Layer | Responsibility | Key types |
|---|---|---|
| **Presentation** | Single page served from `static/`. Picks a change, renders options, the ripple map (SVG) and each affected booking | `index.html`, `app.js` |
| **API** | HTTP contract, request validation, error mapping to problem details | `ImpactController`, `ItineraryController`, `GlobalExceptionHandler`, DTOs in `web.dto` |
| **Service** | Orchestrates one "what if": loads the trip, runs the requested scenario and its counterpart, asks the advisor, assembles the report | `ImpactService` |
| **Impact engine** | Pure, deterministic Java. Builds the dependency graph, propagates the change, resolves replacement slots, prices them | `DependencyGraph`, `ImpactEngine` |
| **AI advisor** | Turns the engine's facts into an explanation and a recommendation. LLM when configured, rules otherwise, automatic fallback | `AdvisorRouter`, `LlmImpactAdvisor`, `RuleBasedImpactAdvisor` |
| **Data** | Trips (bookings, policies, dependency edges) and supplier availability behind repository interfaces | `ItineraryRepository`, `AvailabilityRepository` (JSON implementations) |

### Sequence: "leave on Dec 25"

```mermaid
sequenceDiagram
    actor T as Traveller
    participant UI as Web UI
    participant C as ImpactController
    participant S as ImpactService
    participant E as ImpactEngine
    participant D as Repositories
    participant A as AdvisorRouter
    participant L as LLM (Claude)

    T->>UI: Click "Leave on Dec 25 instead of Dec 24"
    UI->>C: POST /api/impact {DELAY_DEPARTURE, days: 1}
    C->>C: @Valid ChangeRequest
    C->>S: analyze(request)
    S->>D: findById("nyc-holiday-2026")
    loop requested scenario, then SHIFT_TRIP counterpart
        S->>E: simulate(trip, change, days, now)
        E->>E: topological walk of the booking graph
        E->>D: findOptions(booking) for each moved booking
        E-->>S: ScenarioResult (impacts, fees, totals)
    end
    S->>A: advise(scenarios)
    alt ANTHROPIC_API_KEY set
        A->>L: messages.create (system prompt + scenario JSON, structured output)
        L-->>A: {headline, summary, recommendation, watchOuts}
    else no key, or any LLM error
        A->>A: rule-based advice
    end
    A-->>S: Advice
    S-->>C: ImpactReport
    C-->>UI: 200 JSON
    UI-->>T: Options, ripple map, affected bookings
```

### How the ripple is computed

1. **Roots.** The change type decides which flights move: `DELAY_DEPARTURE` shifts the outbound flight, `SHIFT_TRIP` shifts both.
2. **Graph.** Each edge `source → target` has a relation:

   | Relation | Meaning | Example |
   |---|---|---|
   | `FOLLOWS_END` | starts a fixed offset after the source ends, moves with it | pickup 40 min after landing |
   | `PRECEDES_START` | starts a fixed offset before the source starts | drop-off 2.5 h before take-off |
   | `CHECK_IN_ON_ARRIVAL` | start date = arrival date | hotel check-in |
   | `CHECK_OUT_ON_DEPARTURE` | end date = departure date | hotel check-out |
   | `AFTER_ARRIVAL` | must start N min after arrival; moves by whole days only if violated | dinner, show, rental car |
   | `BEFORE_DEPARTURE` | must end N min before departure | rental car return |

3. **Dry run.** A first pass works out where the rules alone push each booking. Anything that stays put is a fixed point the traveller is committed to.
4. **Placement.** A second pass walks the graph in topological order (ties broken chronologically). For each booking that must move it tries the rule-based slot, then the supplier's other options, and skips any that are **unavailable** (sold out, closed on Christmas), **break a dependency rule**, or **clash** with something the traveller is already doing (30-minute travel buffer). That is how the show avoids both the lights tour and the rescheduled pickup.
5. **Pricing.** Change fee from the supplier policy (free-change window measured against an injected `Clock`), plus the price difference; cheaper fares that are not refundable become credit and count as $0.
6. **Scenarios.** The same engine runs for the requested change and its counterpart, so the options are compared on identical rules.

### Data model

```mermaid
classDiagram
    class Itinerary {
        id, title, traveller, destination
        outboundFlightId, returnFlightId
    }
    class Booking {
        id, type, name, provider
        start, end, price, confirmationCode
    }
    class CancellationPolicy {
        freeChangeHoursBefore
        changeFee, cancellationFee
        refundsPriceDifference
    }
    class Dependency {
        source, target
        relation, minutes
    }
    class AvailabilityOption {
        bookingId, label, provider
        start, end, price, available, note
    }
    class ScenarioResult {
        changeType, days
        totalChangeFees, totalPriceDifference, totalExtraCost
        hotelNightsChange, clashesAvoided
    }
    class BookingImpact {
        status, availability
        newStart, newEnd, chosenOption
        reasons, rejectedOptions
        changeFee, priceDifference, totalCost
    }
    Itinerary "1" *-- "many" Booking
    Itinerary "1" *-- "many" Dependency
    Booking "1" *-- "1" CancellationPolicy
    Booking "1" o-- "many" AvailabilityOption : alternatives
    ScenarioResult "1" *-- "many" BookingImpact
```

Sample data lives in `src/main/resources/data/`: `itineraries.json` (9 bookings, 12 dependency edges) and `availability.json` (Christmas closures, holiday surcharges, New Year's Eve pricing).

### Design decisions and trade-offs

**Facts from code, explanation from the LLM.** Prices, availability and clashes must be right and repeatable, so they come from a deterministic engine with unit tests. Claude receives those facts as JSON and is told never to invent numbers; it adds the human part: what matters, the trade-off, a recommendation. Structured outputs pin its answer to a JSON schema, so it always parses.

**Graceful degradation.** The LLM is optional. With no key, the Claude beans are never created and the rule-based advisor answers. With a key, any error (timeout, rate limit, refusal, malformed output) falls back to rule-based advice and the response says why. The request never fails because the LLM did. Server-side model fallbacks are enabled for refusals.

**Ports for real booking systems.** `ItineraryRepository` and `AvailabilityRepository` are interfaces. Production implementations would call airline shopping APIs (NDC/GDS), hotel channel managers, transfer and restaurant reservation systems, and ticketing. Each adapter maps supplier data to `AvailabilityOption`; the engine does not change.

**Scaling.** The engine is stateless and CPU-light (a trip has tens of bookings), so the API scales horizontally behind a load balancer. The slow parts are supplier lookups and the LLM call:
- fetch supplier options for all moved bookings in parallel, with per-supplier timeouts and circuit breakers;
- cache availability for a few minutes per (supplier, product, date), since dozens of users ask about the same Christmas dates;
- cache LLM advice by a hash of the scenario facts, and use prompt caching for the fixed system prompt;
- for very large plans (events, group travel), run the LLM step asynchronously and stream it to the page.

**Consistency.** This service only predicts. Actually rebooking is a distributed transaction across suppliers that cannot be rolled back, so it would be a separate saga: hold or price-lock each new slot, confirm all, then cancel the old ones, with compensation steps if any confirmation fails.

**Time.** All times are local to each place (a flight's arrival is in New York time), and "now" comes from an injected `Clock`, so fee windows are testable.

**Security.** The API key is read from the environment by the SDK, never from config files or the browser. Requests are validated before they reach the service. In production the trip endpoints would sit behind authentication, with per-user rate limits on `/api/impact` since each call can cost an LLM request.

**What it does not do yet.** No time zones beyond local times, no multi-traveller trips, availability is a snapshot, and it suggests rather than books.

### Code organisation

| Package | Layer |
|---|---|
| `web`, `web.dto` | API |
| `service` | Service |
| `engine`, `engine.model` | Impact engine |
| `advisor`, `config` | AI advisor and wiring |
| `repository`, `domain` | Data |

### Tests

`./mvnw test` runs 32 tests: graph ordering and cycle detection, the full Dec 24 → Dec 25 ripple (each booking, clashes, totals), the whole-trip shift, free-change windows, the rule-based advisor, LLM fallback routing (Mockito), the LLM prompt contents, the service orchestration (Mockito), the controller contract and validation (`@WebMvcTest`), and a full Spring Boot run against the sample data.
