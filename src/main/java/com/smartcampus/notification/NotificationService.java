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

  private org.springframework.jdbc.core.JdbcTemplate db;

  @org.springframework.beans.factory.annotation.Autowired
  void configureStorage(org.springframework.jdbc.core.JdbcTemplate jdbc,
      @org.springframework.beans.factory.annotation.Value("${campus.persistent:false}") boolean enabled) {
    if (enabled) db = jdbc;
  }

  private com.smartcampus.persistence.CampusMap<Notification> inbox(String email) {
    return new com.smartcampus.persistence.CampusMap<>(db, "notification:" + email, Notification.class);
  }

  public void notify(String userEmail, String subject, String body) {
    String key = userEmail.toLowerCase(java.util.Locale.ROOT);
    Notification item = new Notification(key, subject, body, Instant.now().toString(), false);
    if (db != null) {
      inbox(key).put(java.util.UUID.randomUUID().toString(), item);
      db.update("delete from campus_records where kind=? and seq in " +
          "(select seq from campus_records where kind=? order by seq desc offset 300)",
          "notification:" + key, "notification:" + key);
      return;
    }
    items.add(0, item);
    if (items.size() > 300) {
      items.remove(items.size() - 1);
    }
  }

  public List<Map<String, Object>> forUser(String email) {
    String key = email == null ? "" : email.toLowerCase(java.util.Locale.ROOT);
    List<Map<String, Object>> out = new ArrayList<>();
    List<Notification> history = items;
    if (db != null) {
      history = new ArrayList<>(inbox(key).values());
      java.util.Collections.reverse(history);
    }
    for (Notification n : history) {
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

  @org.springframework.transaction.annotation.Transactional
  public void markRead(String email) {
    String key = email.toLowerCase(java.util.Locale.ROOT);
    if (db == null) {
      items.replaceAll(n -> n.userEmail().equals(key) ? readCopy(n) : n);
      return;
    }
    var box = inbox(key);
    for (var entry : box.entrySet()) {
      if (!entry.getValue().read()) box.put(entry.getKey(), readCopy(entry.getValue()));
    }
  }

  private Notification readCopy(Notification n) {
    return new Notification(n.userEmail(), n.subject(), n.body(), n.at(), true);
  }

  public int countForUser(String email) {
    return forUser(email).size();
  }

  public record Notification(String userEmail, String subject, String body, String at, boolean read) {}
}