package com.smartcampus.notification;

import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
public class NotificationService {

  private final CopyOnWriteArrayList<Notification> items = new CopyOnWriteArrayList<>();

  public void notify(String userEmail, String subject, String body) {
    items.add(
        0,
        new Notification(
            userEmail.toLowerCase(),
            subject,
            body,
            Instant.now().toString(),
            false));
    System.out.println("[NOTIF] " + userEmail + " — " + subject + ": " + body);
    if (items.size() > 300) {
      items.remove(items.size() - 1);
    }
  }

  public List<Map<String, Object>> forUser(String email) {
    String key = email == null ? "" : email.toLowerCase();
    List<Map<String, Object>> out = new ArrayList<>();
    for (Notification n : items) {
      if (n.userEmail().equals(key)) {
        out.add(
            Map.of(
                "subject", n.subject(),
                "body", n.body(),
                "at", n.at(),
                "read", n.read()));
      }
    }
    return out;
  }

  public int countForUser(String email) {
    return forUser(email).size();
  }

  public record Notification(String userEmail, String subject, String body, String at, boolean read) {}
}