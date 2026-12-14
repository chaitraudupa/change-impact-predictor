package com.chaitra.changeimpact;

import com.chaitra.changeimpact.ImpactReport.ChangeRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api")
public class ImpactController {

    private final ImpactService service;
    private final LlmClient llm;

    public ImpactController(ImpactService service, LlmClient llm) {
        this.service = service;
        this.llm = llm;
    }

    /** The trip with its bookings and how each is linked to the flights. */
    @GetMapping("/trips/{id}")
    public Trip trip(@PathVariable String id) {
        return service.getTrip(id);
    }

    /** Predict every knock-on effect of moving the flights, plus the alternative way to do it. */
    @PostMapping("/impact")
    public ImpactReport impact(@Valid @RequestBody ChangeRequest request) {
        return service.analyze(request);
    }

    /** Which advisor is answering: LLM (with model) or RULES. */
    @GetMapping("/ai")
    public Map<String, String> ai() {
        return llm.isEnabled() ? Map.of("mode", "LLM", "model", llm.model()) : Map.of("mode", "RULES");
    }

    @ExceptionHandler(NoSuchElementException.class)
    ProblemDetail notFound(NoSuchElementException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }
}
