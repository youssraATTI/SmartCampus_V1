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
    String createdAt, String reason) {
  public Reservation(String id,String roomId,String userEmail,String start,String end,String status,
                     boolean recurring,String createdAt) {
    this(id,roomId,userEmail,start,end,status,recurring,createdAt,"Réservation de démonstration");
  }
  public boolean closed() { return "CANCELLED".equals(status) || "REJECTED".equals(status); }
}