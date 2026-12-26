package com.smartcampus.booking;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import com.smartcampus.persistence.CampusMap;

@Component
public class StudentDirectory {
  public record Student(String first, String last, String track, int year) {}
  public record Name(String first,String last) {}
  public final Map<String,Name> names;
  public final Map<String,Student> students;

  public StudentDirectory(JdbcTemplate db, @Value("${campus.persistent:false}") boolean persistent) {
    names=persistent ? new CampusMap<>(db,"account-name",Name.class) : new ConcurrentHashMap<>();
    students=persistent ? new CampusMap<>(db,"school-student",Student.class) : new ConcurrentHashMap<>();
  }

  public boolean teaches(String teacher, String email) {
    Student s=students.get(email);
    return s!=null && Programme.modules().stream().anyMatch(m ->
        m.email().equalsIgnoreCase(teacher) && m.group().equals(s.track()+s.year()));
  }
}
