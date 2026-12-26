package com.smartcampus.booking;

import java.util.*;

public final class Programme {
  public record Module(String group, int semester, String name, String teacher, String email) {}
  private static final List<Module> all = new ArrayList<>();
  static {
    add("MGSI1",1,"El Amine Hajji","dr.elamine.hajji@ensa.ma","Calcul scientifique pour ingénieur|Probabilités et stochastique|Culture digitale|Conception des SI et stratégie d’entreprise|Management général|Analyse d’algorithmes avancés|Langues et communication 1");
    add("MGSI1",2,"El Amine Hajji","dr.elamine.hajji@ensa.ma","Bases de données et applications web|Leadership numérique et gestion événementielle|Gestion financière|Programmation Java|Analyse de données|Systèmes et réseaux|Langues et communication 2");
    add("MGSI2",3,"El Amine Hajji","dr.elamine.hajji@ensa.ma","Modélisation des systèmes d’information|Intelligence artificielle|Java EE|Processus métiers et ERP|Architectures techniques des SI|Techniques d’aide à la décision|Langues et communication 3");
    add("MGSI2",4,"El Amine Hajji","dr.elamine.hajji@ensa.ma","Cloud computing|Urbanisation des SI|Management de projets informatiques|Professionnalisme|Audit et sécurité des SI|Finance du marché|Langues et communication 4");
    add("MGSI3",5,"El Amine Hajji","dr.elamine.hajji@ensa.ma","DevOps|Méthodes Agile de conception|Milieu professionnel et innovation|Transformation digitale|Gouvernance des SI et management logistique|Intelligence d’affaires|Langues et communication 5");
    add("MGSI3",6,"","","Projet de fin d’études");
    add("GI1",1,"Salma Berrada","salma.berrada@ensa.ma","Algorithmique et structures de données avancées|Probabilités et statistique inférentielle|Mathématiques pour ingénieurs|Systèmes d’information et bases de données relationnelles|Programmation orientée objet en C++|Entrepreneuriat et startups digitales|Langues et communication 1");
    add("GI1",2,"Salma Berrada","salma.berrada@ensa.ma","Programmation Java|Réseaux et protocoles de communication|Systèmes d’exploitation et UNIX|Analyse de données|Compétences transversales de l’ingénieur|Développement web full stack|Langues et communication 2");
    add("GI2",3,"Salma Berrada","salma.berrada@ensa.ma","UML et processus de développement|Administration et programmation des bases de données Oracle|Java/Jakarta EE|Gestion de projet en entreprise|Introduction à la sécurité des systèmes|Recherche opérationnelle|Langues et communication 3");
    add("GI2",4,"Salma Berrada","salma.berrada@ensa.ma","Intelligence artificielle|Cloud computing et virtualisation|Projet d’innovation|Big Data et systèmes distribués|Théorie des langages et compilation|Cryptographie|Big Data et informatique décisionnelle|Routage et commutation|Technologies JS|Langues et communication 4");
    add("GI3",5,"Salma Berrada","salma.berrada@ensa.ma","Écosystème DevOps|Mentorat et pratiques professionnelles|Analyse des malwares et éthique du hacking|Ingénierie de la qualité logicielle|Sécurité des infrastructures IT|Développement mobile multiplateforme|Administration des serveurs|Processus métiers et ERP|Cybersécurité dans le cloud|Architecture SOA et microservices|Langues et communication 5");
    add("GI3",6,"","","Projet de fin d’études");
    add("IID1",1,"Yassine Amrani","yassine.amrani@ensa.ma","Algorithmique avancée|Probabilités avancées|Algèbre pour ingénieur|Optimisation pour la science des données|Systèmes d’information et bases de données|Méthodologie de projet et veille scientifique|Langues et communication 1");
    add("IID1",2,"Yassine Amrani","yassine.amrani@ensa.ma","Data analysis|Programmation Java|Programmation mobile et web|Traitement et visualisation des données|Administration système et réseau|Ingénierie digitale et données|Langues et communication 2");
    add("IID2",3,"Yassine Amrani","yassine.amrani@ensa.ma","Machine Learning|Recherche opérationnelle et aide à la décision|Business intelligence|Gestion de projet et entreprise|Java EE|Modélisation orientée objet|Langues et communication 3");
    add("IID2",4,"Yassine Amrani","yassine.amrani@ensa.ma","Cloud et virtualisation|Intelligence artificielle|Projet tutoriel|Introduction au Big Data|Data mining — texte et web|Technologies JS|Langues et communication 4");
    add("IID3",5,"Yassine Amrani","yassine.amrani@ensa.ma","Deep Learning|IA et vision par ordinateur|Calcul et architecture distribuée en Big Data|Ingénierie des connaissances|DevOps et MLOps|Parrainage en milieu professionnel|Langues et communication 5");
    add("IID3",6,"","","Projet de fin d’études");
  }
  private static void add(String group,int semester,String teacher,String email,String titles) {
    for(String name : titles.split("[|]")) all.add(new Module(group,semester,name,teacher,email));
  }
  public static List<Module> modules() { return List.copyOf(all); }
}
