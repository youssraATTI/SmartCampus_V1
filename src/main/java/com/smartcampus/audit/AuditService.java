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

  private org.springframework.jdbc.core.JdbcTemplate db;

  @org.springframework.beans.factory.annotation.Autowired
  void configureStorage(org.springframework.jdbc.core.JdbcTemplate jdbc,
      @org.springframework.beans.factory.annotation.Value("${campus.persistent:false}") boolean enabled) {
    if (enabled) db = jdbc;
  }

  @org.springframework.transaction.annotation.Transactional
  public void log(String type, String userEmail, String details) {
    if (db != null) {
      db.update("insert into campus_audit(event_type,actor,details,at_utc) values (?,?,?,?)",
          type, userEmail, details, Instant.now().toString());
      db.update("delete from campus_audit where seq in (select seq from campus_audit order by seq desc offset 500)");
      return;
    }
    entries.add(0, new AuditEntry(type, userEmail, details, Instant.now().toString()));
    if (entries.size() > 500) {
      entries.remove(entries.size() - 1);
    }
  }

  public List<Map<String, String>> listRecent(int limit) {
    int max = Math.max(0, Math.min(limit, 500));
    if (db != null) {
      return db.query("select event_type,actor,details,at_utc from campus_audit order by seq desc limit ?",
          (rs, i) -> Map.of("type", rs.getString(1), "userEmail", rs.getString(2) == null ? "-" : rs.getString(2),
              "details", rs.getString(3) == null ? "" : rs.getString(3), "at", rs.getString(4)), max);
    }
    max = Math.min(max, entries.size());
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
    if (db != null) return db.queryForObject("select count(*) from campus_audit", Integer.class);
    return entries.size();
  }

  public record AuditEntry(String type, String userEmail, String details, String at) {}
}