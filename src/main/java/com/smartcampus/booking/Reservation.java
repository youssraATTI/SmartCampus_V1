package com.smartcampus.booking;

/** Reservation de salle (BOOK epic). */
public record Reservation(
    String id,
    String roomId,
    String userEmail,
    String start,
    String end,
    String status,
    boolean recurring,
    String createdAt,
    String reason) {
  public Reservation { reason = reason == null ? "" : reason; }
}