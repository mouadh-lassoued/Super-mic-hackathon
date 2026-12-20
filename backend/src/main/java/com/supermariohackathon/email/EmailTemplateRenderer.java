package com.supermariohackathon.email;

import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

@Component
public class EmailTemplateRenderer {

    public TeamCodeEmail renderTeamCode(String teamName, String code) {
        String safeTeamName = HtmlUtils.htmlEscape(teamName);
        String safeCode = HtmlUtils.htmlEscape(code);
        String subject = "Votre code d'équipe — Super Mario Hackathon";

        String text = """
                Bonjour,

                L'équipe « %s » est inscrite au Super Mario Hackathon.

                Votre code d'équipe est : %s

                Utilisez ce code dans la salle REGISTER de la plateforme participant pour ouvrir une session sur votre appareil. Le code est partagé par toute l'équipe.

                À bientôt,
                L'organisation du Super Mario Hackathon
                """.formatted(teamName, code);

        String html = """
                <!doctype html>
                <html lang="fr">
                <body style="font-family: system-ui, sans-serif; color: #1f2430; line-height: 1.5;">
                  <p>Bonjour,</p>
                  <p>L'équipe <strong>%s</strong> est inscrite au Super Mario Hackathon.</p>
                  <p>Votre code d'équipe est :</p>
                  <p style="font-family: monospace; font-size: 28px; font-weight: 700; letter-spacing: 0.15em; padding: 12px 16px; background: #f1f3f8; border-radius: 8px; display: inline-block;">%s</p>
                  <p>Utilisez ce code dans la salle REGISTER de la plateforme participant pour ouvrir une session sur votre appareil. Le code est partagé par toute l'équipe.</p>
                  <p>À bientôt,<br>L'organisation du Super Mario Hackathon</p>
                </body>
                </html>
                """.formatted(safeTeamName, safeCode);

        return new TeamCodeEmail(subject, html, text);
    }
}
