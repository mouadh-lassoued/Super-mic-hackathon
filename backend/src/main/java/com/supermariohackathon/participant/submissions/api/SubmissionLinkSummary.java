package com.supermariohackathon.participant.submissions.api;

import com.supermariohackathon.entity.ImplementationKind;
import com.supermariohackathon.entity.LinkType;

public record SubmissionLinkSummary(LinkType linkType, ImplementationKind implementationKind, String url) {
}
