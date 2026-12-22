package com.supermariohackathon.participant.submissions.api;

import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

public record SubmissionRequest(Map<String, String> texts, JsonNode links, List<GenericLink> genericLinks) {
}
