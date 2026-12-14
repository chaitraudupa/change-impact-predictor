# Change Impact Predictor

**Moving your flight by one day takes one click. Fixing the five bookings it quietly breaks doesn't.**

People change one thing in a plan and forget what else depends on it. Move a flight by a day and the hotel's first night is wasted, the airport pickup is at the wrong time, the dinner reservation is for a day you are not there, and the show tickets clash with something else. This app predicts all of that before you make the change, prices it, and shows you your options.

The demo trip is *Christmas in New York*: leave on **Dec 25 instead of Dec 24**.

![Frontend: leave on Dec 25 instead of Dec 24](docs/screenshot.png)

- **Java 21 + Spring Boot 3.5** REST API: one controller, one service, a few records
- **Deterministic ripple logic** in plain Java: every booking is linked to a flight, so the numbers are reproducible and unit-tested
- **Claude LLM** (Anthropic Java SDK, `claude-opus-5-5` by default) explains the ripple and recommends an option
- **Rule-based fallback** so the app works end to end with no API key
- **One web page** served by Spring Boot: pick a change, compare options, see the ripple map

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

Run the tests (13 JUnit 5 / Mockito / MockMvc tests):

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
| `server.port` | `PORT` | `8080` |

---

## The code

Five Java files in `com.chaitra.changeimpact`, one JSON file, one HTML page.

| File | What it does |
|---|---|
| `ImpactController` | The REST API: three endpoints, request validation, 404 for an unknown trip |
| `ImpactService` | All the logic: propagate the change, pick replacement slots, price them, compare scenarios, rule-based advice |
| `LlmClient` | Asks Claude to explain the result; returns nothing when there is no key or the call fails |
| `Trip` | Records for the trip, its bookings, each booking's `Link` to the flights and the supplier's other slots |
| `ImpactReport` | Records for the request and the response |
| `data/trips.json` | The sample trip: 9 bookings, change policies and alternative slots |
| `static/index.html` | The page (HTML, CSS and JavaScript in one file) |

---

## API

| Method | Path | Purpose |
|---|---|---|
| `POST` | `/api/impact` | Predict the ripple of moving the flights and compare it with the other way of doing it |
| `GET` | `/api/trips/{id}` | One trip with its bookings |
| `GET` | `/api/ai` | Which advisor answers: `LLM` + model, or `RULES` |
| `GET` | `/actuator/health` | Health check |

### `POST /api/impact`

```bash
curl -s -X POST http://localhost:8080/api/impact \
  -H 'Content-Type: application/json' \
  -d '{"tripId":"nyc-holiday-2026","departureShiftDays":1,"returnShiftDays":0}'
```

Request

| Field | Type | Rules |
|---|---|---|
| `tripId` | string | required |
| `departureShiftDays` | int | -14 to 14; days to move the flight out |
| `returnShiftDays` | int | -14 to 14; days to move the flight home |

When only the departure moves, the response also includes the alternative of shifting the whole trip.

Response (trimmed)

```json
{
  "requested": {
    "name": "Leave later, keep the return date",
    "description": "Leave Fri Dec 25 instead of Thu Dec 24, fly home Wed Dec 30 (as planned).",
    "affected": 5, "clashesAvoided": 2, "hotelNightsChange": -1,
    "changeFees": 429, "priceDifference": -249, "extraCost": 180,
    "impacts": [
      {
        "id": "DN-1", "name": "Christmas Eve tasting menu for 2", "type": "RESTAURANT", "link": "DURING_TRIP",
        "status": "ALTERNATIVE",
        "oldStart": "2026-12-24T19:30:00", "newStart": "2026-12-25T20:00:00", "newEnd": "2026-12-25T22:00:00",
        "choice": "Hudson Grill (in your hotel), Christmas prix fixe, Fri Dec 25 20:00",
        "reasons": ["You now land Fri Dec 25, 16:35, too late for Thu Dec 24, 19:30.",
                    "Change fee $90.00: Prepaid holiday menu: changes within 14 days forfeit the $90 deposit"],
        "skipped": ["The Lantern Room, Fri Dec 25 19:30: Closed on Christmas Day"],
        "changeFee": 90, "priceDifference": -35, "cost": 55
      }
    ]
  },
  "alternatives": [ { "name": "Shift the whole trip", "extraCost": 844, "...": "..." } ],
  "advice": {
    "source": "RULES", "model": null,
    "headline": "...", "summary": "...",
    "recommendation": "Go with \"Leave later, keep the return date\": $180.00 extra, 1 hotel night fewer. ..."
  }
}
```

Errors are RFC 9457 problem details: `400` for a request that fails validation, `404` for an unknown trip.

---

## Architecture flow

![System architecture](docs/architecture.png)

```mermaid
flowchart TD
    UI["Web page<br/>index.html"] -->|"1. POST /api/impact<br/>leave Dec 25"| API["ImpactController<br/>validation"]
    API -->|2. ChangeRequest| SVC
    subgraph SVC["ImpactService (deterministic)"]
        P["Propagate<br/>each booking's link to the flights"] --> R["Resolve<br/>slots: availability, closures, clashes"]
        R --> C["Price<br/>fees, price difference, credit"]
        C --> X["Compare<br/>requested vs whole-trip shift"]
    end
    DATA[("data/trips.json")] --> SVC
    X -->|3. scenarios| LLM["LlmClient<br/>Anthropic Java SDK"]
    LLM --> CLAUDE(["Anthropic API<br/>Claude"])
    LLM -.->|"no key / any error"| RULES["Rule-based advice"]
    SVC -->|4. ImpactReport JSON| UI
```

---

## System design

### Components and layers

| Layer | Responsibility | Where |
|---|---|---|
| **Presentation** | Picks a change, renders the options, the ripple map (SVG) and each affected booking | `static/index.html` |
| **API** | HTTP contract, validation, problem-detail errors | `ImpactController` |
| **Logic** | Pure, deterministic Java: propagate, resolve, price, compare, and rule-based advice | `ImpactService` |
| **AI** | Turns the facts into an explanation and a recommendation | `LlmClient` |
| **Data** | The trip, its bookings, policies and supplier slots | `data/trips.json`, loaded once at startup |

### Sequence: "leave on Dec 25"

```mermaid
sequenceDiagram
    actor T as Traveller
    participant UI as Web page
    participant C as ImpactController
    participant S as ImpactService
    participant L as LlmClient
    participant A as Anthropic API

    T->>UI: Click "Leave on Dec 25 instead of Dec 24"
    UI->>C: POST /api/impact {departureShiftDays: 1, returnShiftDays: 0}
    C->>C: @Valid ChangeRequest
    C->>S: analyze(request)
    loop requested change, then whole-trip shift
        S->>S: propagate, resolve, price
    end
    S->>L: advise(trip, scenarios)
    alt ANTHROPIC_API_KEY set
        L->>A: messages.create (system prompt + scenario JSON, structured output)
        A-->>L: {headline, summary, recommendation}
        L-->>S: Advice
    else no key, or any error
        L-->>S: empty
        S->>S: rule-based advice
    end
    S-->>C: ImpactReport
    C-->>UI: 200 JSON
    UI-->>T: Options, ripple map, affected bookings
```

### How the ripple is computed

Every booking has a `link` that says how it hangs off the two flights. That is the whole dependency graph.

| Link | Rule when a flight moves | Example |
|---|---|---|
| `OUTBOUND` / `RETURN` | the flights themselves; they move by the requested days | SFO → JFK |
| `PICKUP` | moves with the landing time | pickup 40 min after landing |
| `DROPOFF` | moves with the take-off time | drop-off 2.5 h before the flight home |
| `STAY` | check-in on arrival day, check-out on departure day | hotel |
| `DURING_TRIP` | must fit between landing + N min and take-off − N min; moves by whole days only if it no longer fits | dinner, show, rental car |

1. **Propagate.** Apply each booking's link to the moved flights to get where it now has to be. Bookings that stay put are things the traveller is already committed to.
2. **Resolve.** Earliest booking first, try the slot the rule asks for, then the supplier's other slots. Skip any that are **unavailable** (sold out, closed on Christmas), **break the link**, or **clash** with something the traveller is doing (30-minute travel buffer). That is how the show avoids both the lights tour and the rescheduled pickup.
3. **Price.** Change fee from the supplier policy (free-change window measured against an injected `Clock`) plus the price difference. A cheaper fare that is not refundable becomes credit and counts as $0.
4. **Compare.** The same code runs for the requested change and the whole-trip shift, so the options are compared on identical rules.

### Data model

```mermaid
classDiagram
    class Trip {
        id, title, destination
    }
    class Booking {
        id, type, name, provider
        start, end, price
        link, minutes
        changeFee, freeChangeDays, refundsDifference, policy
    }
    class Slot {
        label, start, end, price
        available, note
    }
    class Scenario {
        name, description
        affected, clashesAvoided, hotelNightsChange
        changeFees, priceDifference, extraCost
    }
    class BookingImpact {
        status, oldStart, newStart, newEnd, choice
        reasons, skipped
        changeFee, priceDifference, cost
    }
    class Advice {
        source, model
        headline, summary, recommendation
    }
    Trip "1" *-- "many" Booking
    Booking "1" *-- "many" Slot : options
    Scenario "1" *-- "many" BookingImpact
```

### Design decisions and trade-offs

**Simple on purpose.** One controller, one service, one LLM client. A booking's dependency on the trip is a single `link` field instead of a separate graph, because every booking in a trip ultimately depends on when you land and when you leave. If plans grow (bookings that depend on other bookings, multi-city trips), the next step is a real graph with a topological walk, and only `ImpactService` changes.

**Facts from code, explanation from the LLM.** Prices, availability and clashes must be right and repeatable, so they come from plain Java with unit tests. Claude receives those facts as JSON and is told never to invent numbers; it adds the human part: what matters, the trade-off, a recommendation. Structured output pins its answer to a JSON schema, so it always parses, and server-side model fallbacks handle refusals.

**Graceful degradation.** The LLM is optional. With no key, `LlmClient` returns nothing and the rule-based advice answers. With a key, any error (timeout, rate limit, malformed output) does the same. A request never fails because the LLM did.

**Real booking systems.** Today the data is one JSON file. In production the loader would be replaced by calls to airline shopping APIs (NDC/GDS), hotel channel managers, transfer, restaurant and ticketing systems, each mapped to `Booking` and `Slot`. The ripple logic does not change.

**Scaling.** The logic is stateless and CPU-light (a trip has tens of bookings), so the app scales horizontally. The slow parts in production would be supplier lookups and the LLM call: fetch supplier slots in parallel with timeouts, cache availability for a few minutes per supplier and date, and cache advice by a hash of the scenario facts.

**Consistency.** This service only predicts. Actually rebooking is a distributed transaction across suppliers that cannot be rolled back, so it would be a separate saga: price-lock each new slot, confirm all, then cancel the old ones, with compensation if a step fails.

**Time.** Times are local to each place, and "now" comes from an injected `Clock`, so fee windows are testable.

**Security.** The API key is read from the environment, never from config files or the browser. Requests are validated before they reach the service. In production the endpoints would sit behind authentication, with per-user rate limits on `/api/impact` since each call can cost an LLM request.

**What it does not do yet.** No time zones beyond local times, no multi-traveller trips, availability is a snapshot, and it suggests rather than books.

### Tests

`./mvnw test` runs 13 tests:

- `ImpactServiceTest` (Mockito for the LLM client, fixed clock): the full Dec 24 → Dec 25 ripple (each booking, both clashes, totals), the whole-trip shift, free-change windows, flying home later, rule-based advice, using the LLM's advice when it answers, unknown trip, no change.
- `ImpactControllerTest` (full Spring Boot with MockMvc): the trip, the impact endpoint, validation errors, 404, and the AI mode.
