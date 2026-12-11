package com.smartcampus.audit;

import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
public class AuditService {

  private final CopyOnWriteArrayList<AuditEntry> entries = new CopyOnWriteArrayList<>();

  public void log(String type, String userEmail, String details) {
    entries.add(0, new AuditEntry(type, userEmail, details, Instant.now().toString()));
    if (entries.size() > 500) {
      entries.remove(entries.size() - 1);
    }
  }

  public List<Map<String, String>> listRecent(int limit) {
    int max = Math.min(limit, entries.size());
    List<Map<String, String>> out = new ArrayList<>(max);
    for (int i = 0; i < max; i++) {
      AuditEntry e = entries.get(i);
      out.add(
          Map.of(
              "type", e.type(),
              "userEmail", e.userEmail() == null ? "-" : e.userEmail(),
              "details", e.details(),
              "at", e.at()));
    }
    return out;
  }

  public int count() {
    return entries.size();
  }

  public record AuditEntry(String type, String userEmail, String details, String at) {}
}