package com.smartcampus.notification;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.stereotype.Service;

@Service
public class Delivery {
  private final NotificationService inbox;
  private final ObjectProvider<JavaMailSender> sender;
  private final String from;

  public Delivery(NotificationService inbox, ObjectProvider<JavaMailSender> sender,
      @Value("${campus.mail.from:}") String from) {
    this.inbox = inbox;
    this.sender = sender;
    this.from = from;
  }

  public boolean mailEnabled() {
    return !from.isBlank() && sender.getIfAvailable() != null;
  }

  public boolean mail(String email, String title, String body) {
    if (!mailEnabled() || !email.matches("(?i)[a-z0-9._+%-]+@ensa[.]ma")) return false;
    try {
      SimpleMailMessage msg = new SimpleMailMessage();
      msg.setFrom(from);
      msg.setTo(email);
      msg.setSubject(title.replaceAll("[\\r\\n]", " "));
      msg.setText(body);
      sender.getObject().send(msg);
      return true;
    } catch (org.springframework.mail.MailException ex) {
      return false;
    }
  }

  public void event(String email, String title, String body) {
    inbox.notify(email, title, body);
    mail(email, title, body);
  }
}
