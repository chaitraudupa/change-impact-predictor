# LinkedIn post: Change Impact Predictor

Attach in this order: `Change_Impact_Predictor_Showcase.pdf` (as a document post), or as images
`01_architecture_square.png`, `02_demo_leave_dec25.png`, `03_options_and_ripple_map.png`.

---

## Post text (ready to paste)

What happens if you leave on Dec 25 instead of Dec 24? ✈️🎄

Most of us change one thing in a plan and forget everything that depends on it. So I built a Change Impact Predictor: a Java Spring Boot REST API that takes one small change and predicts every knock-on effect.

For a Christmas trip to New York, moving the flight by one day ripples into 5 of 9 bookings:
🏨 Hotel: the first night is wasted, and a late change costs a night
🚗 Airport pickup: the original slot is gone (reduced Christmas Day fleet)
🍽️ Christmas Eve dinner: can't move it, the restaurant is closed on the 25th
🎭 Show tickets: the matinee is before you land, and the easy swaps clash with other plans

Then it compares the options:
✅ Leave a day later, keep the return: about +$180 and one hotel night fewer
🔁 Shift the whole trip: about +$844, because the flight home hits New Year's Eve pricing

How it works:
🔹 A dependency graph of bookings ("pickup 40 min after landing", "check in on arrival day")
🔹 A deterministic engine that walks the graph, checks availability and holiday closures, avoids second-order clashes, and prices every change from the supplier policies
🔹 Claude (via the Anthropic Java SDK) explains the trade-offs and recommends an option, using only the engine's numbers
🔹 A rule-based fallback, so it works even without an API key
🔹 Spring Boot controllers, DTOs, Bean Validation, problem-detail errors, and 32 JUnit/Mockito tests

The same idea works anywhere one change cascades: events, project plans, supply chains.

#Java #SpringBoot #AI #LLM #SystemDesign #SoftwareEngineering #Travel

---

## Shorter version

One date change, five broken bookings. 🎄✈️

I built a Change Impact Predictor in Java + Spring Boot: move a flight from Dec 24 to Dec 25 and it finds every booking that breaks (hotel night, airport pickup, a restaurant closed on Christmas, show tickets that now clash), prices the fixes, and compares options: keep the return date (+$180) or shift the whole trip (+$844).

A dependency-graph engine computes the facts; Claude explains them and recommends a choice.

#Java #SpringBoot #AI #SystemDesign
