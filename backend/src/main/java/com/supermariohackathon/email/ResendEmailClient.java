package com.supermariohackathon.email;

import com.supermariohackathon.config.EmailProperties;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class ResendEmailClient {

    private final RestClient restClient;
    private final EmailProperties properties;
    private final EmailTemplateRenderer templateRenderer;

    public ResendEmailClient(EmailProperties properties, EmailTemplateRenderer templateRenderer) {
        this.properties = properties;
        this.templateRenderer = templateRenderer;
        String baseUrl = properties.resendBaseUrl() == null || properties.resendBaseUrl().isBlank()
                ? "https://api.resend.com"
                : properties.resendBaseUrl();
        this.restClient = RestClient.builder().baseUrl(baseUrl).build();
    }

    public String sendTeamCode(String recipientEmail, String teamName, String code) {
        return sendTeamCode(recipientEmail, teamName, code, null);
    }

    public String sendTeamCode(String recipientEmail, String teamName, String code, String idempotencyKey) {
        if (properties.resendApiKey() == null || properties.resendApiKey().isBlank()) {
            throw new EmailDeliveryException(false, "Resend API key is not configured");
        }
        if (properties.fromAddress() == null || properties.fromAddress().isBlank()) {
            throw new EmailDeliveryException(false, "Resend sender address is not configured");
        }

        TeamCodeEmail email = templateRenderer.renderTeamCode(teamName, code);
        ResendEmailRequest request = new ResendEmailRequest(
                properties.fromAddress(),
                List.of(recipientEmail),
                email.subject(),
                email.html(),
                email.text());

        try {
            var requestSpec = restClient.post()
                    .uri("/emails")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.resendApiKey());
            if (idempotencyKey != null && !idempotencyKey.isBlank()) {
                requestSpec = requestSpec.header("Idempotency-Key", idempotencyKey);
            }
            ResendEmailResponse response = requestSpec
                    .body(request)
                    .retrieve()
                    .body(ResendEmailResponse.class);

            if (response == null || response.id() == null || response.id().isBlank()) {
                throw new EmailDeliveryException(true, "Resend response did not include a message id");
            }
            return response.id();
        } catch (RestClientResponseException exception) {
            int status = exception.getStatusCode().value();
            boolean retryable = status == 429 || status >= 500;
            throw new EmailDeliveryException(retryable, "Resend request failed with status " + status);
        } catch (ResourceAccessException exception) {
            throw new EmailDeliveryException(true, "Resend request failed due to a network error");
        } catch (RestClientException exception) {
            throw new EmailDeliveryException(true, "Resend request failed");
        }
    }

    private record ResendEmailRequest(
            String from,
            List<String> to,
            String subject,
            String html,
            String text) {
    }

    private record ResendEmailResponse(String id) {
    }
}
