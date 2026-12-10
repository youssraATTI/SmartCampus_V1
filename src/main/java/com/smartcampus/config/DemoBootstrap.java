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

  @Override
  public void run(ApplicationArguments args) {
    loginService.clearAllAccounts();
    DemoCatalog.seedUsers(loginService);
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
        "Salle A-204 le " + j2.toLocalDate() + " : validation par un professeur requise.");
    notifications.notify("admin@ensa.ma", "Synchronisation demo",
        "Jeu de donnees recharge (" + roomService.countRooms() + " salles).");
    audit.log("DEMO_BOOT", "system@ensa.ma", DemoCatalog.CAMPUS + " dataset loaded");
  }
}