/** Config formulaires par rôle (sans texte pédagogique) */

function getRoleProfile(role) {
  const profiles = {
    ETUDIANT: {
      formTitle: "Nouvelle demande",
      listTitle: "Mes réservations",
      assignee: false,
      assignRequired: false,
      recurrence: false,
      submitLabel: "Envoyer la demande",
    },
    PROFESSEUR: {
      formTitle: "Nouvelle réservation",
      listTitle: "Mes réservations et demandes de mes promotions",
      assignee: false,
      assignRequired: false,
      recurrence: true,
      submitLabel: "Réserver",
    },
    PERSONNEL: {
      formTitle: "Nouvelle réservation",
      listTitle: "Réservations",
      assignee: true,
      assignRequired: false,
      recurrence: true,
      submitLabel: "Enregistrer",
    },
    ADMIN: {
      formTitle: "Nouvelle réservation",
      listTitle: "Toutes les réservations",
      assignee: true,
      assignRequired: true,
      recurrence: false,
      submitLabel: "Enregistrer",
    },
  };
  return profiles[role] || profiles.ETUDIANT;
}
