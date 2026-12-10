package com.smartcampus.config;

import com.smartcampus.room.Room;
import com.smartcampus.service.LoginService;
import java.util.List;

public final class DemoCatalog {
  private DemoCatalog() {}
  public static final String CAMPUS = "ENSA Khouribga";

  public static void seedUsers(LoginService login) {
    login.clearAllAccounts();
    login.registerUser("admin@ensa.ma", "admin12345", "ADMIN");
    login.registerUser("samira.bennani@ensa.ma", "Samira2026!", "ETUDIANT");
    login.registerUser("youssra.atti@ensa.ma", "Youssra2026!", "PERSONNEL");
    login.registerUser("dr.elamine.hajji@ensa.ma", "Prof2026!", "PROFESSEUR");
    login.registerUser("etudiant@ensa.ma", "motdepasse123", "ETUDIANT");
    login.registerUser("prof@ensa.ma", "prof12345", "PROFESSEUR");
    login.registerUser("personnel@ensa.ma", "personnel12345", "PERSONNEL");
  }

  public static List<Room> rooms() {
    return List.of(
        new Room("AMPHI-A", "Amphitheatre principal", "Batiment central", 0, 320,
            List.of("Sonorisation", "Videoprojecteur 4K", "Captation video"), true,
            "direction@ensa.ma", "Evenements sur autorisation du directeur."),
        new Room("A-204", "Salle de cours - Genie Informatique 2A", "Batiment A", 2, 45,
            List.of("Videoprojecteur", "Tableau blanc", "Wi-Fi eduroam"), true,
            "scolarite@ensa.ma", "Reservation etudiante : validation prof sous 48h."),
        new Room("A-105", "Salle de cours - Electrotechnique", "Batiment A", 1, 38,
            List.of("Oscilloscopes", "Videoprojecteur"), true,
            "dr.alaoui@ensa.ma", "TP encadre obligatoire."),
        new Room("B-LAB1", "Laboratoire reseaux et cybersecurite", "Batiment B", 1, 24,
            List.of("Baies reseau Cisco", "Postes Kali Linux", "Switch manageable"), true,
            "labo.info@ensa.ma", "Acces professeur ou personnel labo."),
        new Room("C-012", "Salle TD - Mathematiques appliquees", "Batiment C", 0, 35,
            List.of("Tableaux verts", "Videoprojecteur"), true,
            "dep.maths@ensa.ma", "TD uniquement en journee."),
        new Room("D-TP3", "Atelier mecanique - Fabrication", "Batiment D", 0, 18,
            List.of("Tour", "Fraiseuse", "EPI fournis"), false,
            "atelier@ensa.ma", "Fermeture maintenance jusqu au 15/12."));
  }
}