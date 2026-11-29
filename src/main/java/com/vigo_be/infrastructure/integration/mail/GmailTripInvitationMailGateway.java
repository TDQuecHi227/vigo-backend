package com.vigo_be.infrastructure.integration.mail;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import com.vigo_be.modules.trip.model.TripMember.TripRole;
import com.vigo_be.modules.trip.service.TripInvitationMailGateway;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

@Component
@ConditionalOnProperty(
        prefix = "app.mail",
        name = "enabled",
        havingValue = "true"
)
public class GmailTripInvitationMailGateway
        implements TripInvitationMailGateway {

    private static final DateTimeFormatter EXPIRATION_FORMAT =
            DateTimeFormatter
                    .ofPattern("HH:mm dd/MM/yyyy")
                    .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    private final JavaMailSender mailSender;
    private final String from;

    public GmailTripInvitationMailGateway(
            JavaMailSender mailSender,
            @Value("${app.mail.from}") String from) {

        if (from == null || from.isBlank()) {
            throw new IllegalArgumentException(
                    "MAIL_FROM or MAIL_USERNAME is required when mail is enabled"
            );
        }

        this.mailSender = mailSender;
        this.from = from;
    }

    @Override
    public void sendInvitation(
            String recipient,
            String tripName,
            TripRole role,
            Instant expiresAt,
            String invitationUrl) {

        String roleLabel = switch (role) {
            case MEMBER -> "Thành viên";
            case VIEWER -> "Chỉ xem";
            default -> throw new IllegalArgumentException(
                    "Invitation role must be MEMBER or VIEWER"
            );
        };

        String expirationText = EXPIRATION_FORMAT.format(expiresAt);

        String html = """
                <html>
                <body style="font-family: Arial, sans-serif; color: #222;">
                    <h2>Bạn được mời tham gia chuyến đi</h2>

                    <p>Chuyến đi: <strong>%s</strong></p>
                    <p>Quyền của bạn: %s</p>
                    <p>Hết hạn: %s (giờ Việt Nam)</p>

                    <p>
                        <a href="%s"
                           style="display: inline-block;
                                  padding: 12px 20px;
                                  background: #2563eb;
                                  color: white;
                                  text-decoration: none;
                                  border-radius: 6px;">
                            Xem lời mời
                        </a>
                    </p>

                    <p>
                        Đăng nhập bằng email nhận lời mời,
                        sau đó xác nhận tham gia nhóm.
                    </p>
                </body>
                </html>
                """.formatted(
                HtmlUtils.htmlEscape(tripName),
                roleLabel,
                expirationText,
                HtmlUtils.htmlEscape(invitationUrl)
        );

        MimeMessage message = mailSender.createMimeMessage();

        try {
            MimeMessageHelper helper = new MimeMessageHelper(
                    message,
                    false,
                    StandardCharsets.UTF_8.name()
            );

            helper.setFrom(from);
            helper.setTo(recipient);
            helper.setSubject("ViGo - Lời mời tham gia chuyến đi");
            helper.setText(html, true);
        } catch (MessagingException ex) {
            throw new MailPreparationException(
                    "Could not prepare invitation email",
                    ex
            );
        }

        mailSender.send(message);
    }
}
