package com.factory.central.shiftreport.mail;

import com.factory.central.shiftreport.ShiftReportProperties;
import jakarta.mail.internet.MimeMessage;
import java.util.Properties;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;

public class ShiftReportMailSender {

    private final JavaMailSenderImpl delegate;
    private final String from;

    public ShiftReportMailSender(ShiftReportProperties properties) {
        ShiftReportProperties.Mail mail = properties.getMail();
        if (mail.isStarttlsEnabled() && mail.isSslEnabled()) {
            throw new IllegalStateException("starttls-enabled and ssl-enabled cannot both be true");
        }
        this.from = mail.getFrom();
        this.delegate = new JavaMailSenderImpl();
        delegate.setHost(mail.getHost());
        delegate.setPort(mail.getPort());
        delegate.setUsername(mail.getUsername());
        delegate.setPassword(mail.getPassword());
        Properties p = delegate.getJavaMailProperties();
        p.put("mail.smtp.connectiontimeout", String.valueOf(mail.getConnectTimeoutMs()));
        p.put("mail.smtp.timeout", String.valueOf(mail.getReadTimeoutMs()));
        p.put("mail.smtp.writetimeout", String.valueOf(mail.getWriteTimeoutMs()));
        boolean auth = mail.getUsername() != null && !mail.getUsername().isBlank();
        p.put("mail.smtp.auth", String.valueOf(auth));
        if (mail.isStarttlsEnabled()) {
            p.put("mail.smtp.starttls.enable", "true");
            p.put("mail.smtp.starttls.required", "true");
            p.put("mail.smtp.ssl.checkserveridentity", "true");
        }
        if (mail.isSslEnabled()) {
            p.put("mail.smtp.ssl.enable", "true");
            p.put("mail.smtp.ssl.checkserveridentity", "true");
        }
    }

    public void sendHtml(String to, String subject, String html, String text) throws Exception {
        MimeMessage message = delegate.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
        helper.setFrom(from);
        helper.setTo(to);
        helper.setSubject(subject);
        helper.setText(text == null ? "" : text, html);
        delegate.send(message);
    }

    public boolean configured() {
        return from != null && !from.isBlank() && delegate.getHost() != null && !delegate.getHost().isBlank();
    }
}