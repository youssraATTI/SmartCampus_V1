package com.smartcampus.config;

import com.smartcampus.audit.AuditService;
import com.smartcampus.booking.BookingService;
import com.smartcampus.notification.NotificationService;
import com.smartcampus.room.RoomService;
import com.smartcampus.service.LoginService;
import java.time.LocalDateTime;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class DemoBootstrap implements ApplicationRunner {
  private final LoginService loginService;
  private final RoomService roomService;
  private final BookingService bookingService;
  private final NotificationService notifications;
  private final AuditService audit;

  public DemoBootstrap(LoginService loginService, RoomService roomService, BookingService bookingService,
      NotificationService notifications, AuditService audit) {
    this.loginService = loginService;
    this.roomService = roomService;
    this.bookingService = bookingService;
    this.notifications = notifications;
    this.audit = audit;
  }

  @org.springframework.beans.factory.annotation.Autowired
  private org.springframework.jdbc.core.JdbcTemplate db;
  @org.springframework.beans.factory.annotation.Value("${campus.persistent:false}")
  private boolean persistent;

  @Override
  @org.springframework.transaction.annotation.Transactional
  public void run(ApplicationArguments args) {
    if (persistent) {
      db.execute("select pg_advisory_xact_lock(701)");
      db.execute("create table if not exists campus_records (kind text not null, id text not null, " +
          "payload text not null, seq bigserial, primary key(kind,id))");
      // Also migrate volumes which already have the demo catalogue.
      db.execute("create table if not exists campus_audit (seq bigserial primary key, " +
          "event_type text not null, actor text, details text, at_utc text not null)");
      db.execute("create table if not exists campus_reset (email text primary key, " +
          "digest text unique not null, expires_at bigint not null)");
      db.update("delete from campus_reset where expires_at <= ?", java.time.Instant.now().getEpochSecond());
      int first = db.update("insert into campus_records(kind,id,payload) values ('metadata','seed','1') " +
          "on conflict do nothing");
      if (first == 0) return;
    }
    loginService.clearAllAccounts();
    DemoCatalog.seedUsers(loginService);
    loginService.setBookingResponsibility("samira.bennani@ensa.ma", "DELEGATE");
    roomService.replaceAll(DemoCatalog.rooms());
    bookingService.clearAll();
    LocalDateTime j2 = LocalDateTime.now().plusDays(2).withHour(10).withMinute(0).withSecond(0);
    LocalDateTime j3 = LocalDateTime.now().plusDays(3).withHour(14).withMinute(0).withSecond(0);
    LocalDateTime j5 = LocalDateTime.now().plusDays(5).withHour(9).withMinute(0).withSecond(0);
    bookingService.seedDemo("samira.bennani@ensa.ma", "ETUDIANT", "A-204", j2, j2.plusHours(2), false, "PENDING");
    bookingService.seedDemo("dr.elamine.hajji@ensa.ma", "PROFESSEUR", "B-LAB1", j3, j3.plusHours(3), false, "CONFIRMED");
    bookingService.seedDemo("samira.bennani@ensa.ma", "ETUDIANT", "C-012", j5, j5.plusHours(1), false, "CONFIRMED");
    notifications.notify("samira.bennani@ensa.ma", "Bienvenue sur SmartCampus",
        "Portail " + DemoCatalog.CAMPUS + " - consultez vos reservations et salles.");
    notifications.notify("samira.bennani@ensa.ma", "Reservation en attente",
        "Salle A-204 le " + j2.toLocalDate() + " : validation par le personnel requise.");
    notifications.notify("admin@ensa.ma", "Catalogue du campus",
        "Catalogue initialisé (" + roomService.countRooms() + " salles).");
    audit.log("DEMO_BOOT", "system@ensa.ma", DemoCatalog.CAMPUS + " dataset loaded");
  }
}
