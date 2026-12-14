package com.chaitra.changeimpact.web;

import com.chaitra.changeimpact.advisor.AdvisorRouter;
import com.chaitra.changeimpact.advisor.LlmImpactAdvisor;
import com.chaitra.changeimpact.advisor.RuleBasedImpactAdvisor;
import com.chaitra.changeimpact.config.LlmProperties;
import com.chaitra.changeimpact.service.ImpactService;
import com.chaitra.changeimpact.web.dto.AiStatus;
import com.chaitra.changeimpact.web.dto.ChangeRequest;
import com.chaitra.changeimpact.web.dto.ChangeTypeView;
import com.chaitra.changeimpact.web.dto.ImpactReport;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api")
public class ImpactController {

    private final ImpactService service;
    private final AdvisorRouter advisor;
    private final LlmProperties llmProperties;

    public ImpactController(ImpactService service, AdvisorRouter advisor, LlmProperties llmProperties) {
        this.service = service;
        this.advisor = advisor;
        this.llmProperties = llmProperties;
    }

    /** Predict every knock-on effect of one change and compare it with the alternative way of doing it. */
    @PostMapping("/impact")
    public ImpactReport analyze(@Valid @RequestBody ChangeRequest request) {
        return service.analyze(request);
    }

    @GetMapping("/change-types")
    public List<ChangeTypeView> changeTypes() {
        return service.supportedChanges().stream().map(ChangeTypeView::from).toList();
    }

    @GetMapping("/ai/status")
    public AiStatus aiStatus() {
        return advisor.llmEnabled()
                ? new AiStatus(LlmImpactAdvisor.SOURCE, llmProperties.model())
                : new AiStatus(RuleBasedImpactAdvisor.SOURCE, null);
    }
}
