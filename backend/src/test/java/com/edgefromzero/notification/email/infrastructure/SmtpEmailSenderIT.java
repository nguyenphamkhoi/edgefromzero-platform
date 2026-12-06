package com.edgefromzero.notification.email.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.notification.email.application.OutgoingEmail;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

/** The SMTP adapter against a real Mailpit; the message is read back through Mailpit's HTTP API. */
@ExtendWith(PostgresTestBase.DockerCondition.class)
class SmtpEmailSenderIT {

    private static GenericContainer<?> mailpit;

    @BeforeAll
    static void startMailpit() {
        mailpit = new GenericContainer<>("axllent/mailpit:v1.21")
                .withExposedPorts(1025, 8025)
                .waitingFor(Wait.forHttp("/livez").forPort(8025));
        mailpit.start();
    }

    @AfterAll
    static void stopMailpit() {
        if (mailpit != null) {
            mailpit.stop();
        }
    }

    @Test
    void send_htmlAndTextMessage_arrivesInMailpitWithFromSubjectAndBothParts() throws Exception {
        var javaMail = new JavaMailSenderImpl();
        javaMail.setHost(mailpit.getHost());
        javaMail.setPort(mailpit.getMappedPort(1025));
        var sender = new SmtpEmailSender(javaMail, "no-reply@example.test");

        sender.send(new OutgoingEmail(
                "member@example.test",
                "Welcome aboard",
                "<p>Hello <b>Ada</b></p>",
                "Hello Ada",
                Map.of("X-Test", "1")));

        var http = HttpClient.newHttpClient();
        var list = get(http, "/api/v1/messages");
        assertThat(list.get("total").asInt()).isEqualTo(1);
        var summary = list.get("messages").get(0);
        assertThat(summary.get("Subject").asText()).isEqualTo("Welcome aboard");
        assertThat(summary.get("From").get("Address").asText()).isEqualTo("no-reply@example.test");
        assertThat(summary.get("To").get(0).get("Address").asText()).isEqualTo("member@example.test");
        var message = get(http, "/api/v1/message/" + summary.get("ID").asText());
        assertThat(message.get("HTML").asText()).contains("<b>Ada</b>");
        assertThat(message.get("Text").asText()).contains("Hello Ada");
    }

    private static JsonNode get(HttpClient http, String path) throws Exception {
        var uri = URI.create("http://" + mailpit.getHost() + ":" + mailpit.getMappedPort(8025) + path);
        var response = http.send(HttpRequest.newBuilder(uri).GET().build(), HttpResponse.BodyHandlers.ofString());
        return new ObjectMapper().readTree(response.body());
    }
}
