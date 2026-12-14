package com.chaitra.changeimpact.web.dto;

/** Which advisor answers requests: LLM (Claude, with model) or RULE_BASED. */
public record AiStatus(String mode, String model) {
}
