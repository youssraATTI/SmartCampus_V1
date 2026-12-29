/** Utilitaires UI partagés */

function escapeHtml(s) {
  if (s == null) return "";
  return String(s)
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

function apiMessage(res, fallback) {
  if (res.data && res.data.message) {
    const m = res.data.message;
    if (m.indexOf("bloqu") >= 0) return "Compte temporairement verrouillé. Contactez l'administration.";
    if (m.indexOf("chevauch") >= 0 || m.indexOf("conflict") >= 0)
      return "Ce créneau n'est pas disponible pour cette salle.";
    return m;
  }
  if (res.status === 404) return "Cette fonctionnalité n'est pas disponible pour le moment.";
  if (res.status === 403) return "Vous n'avez pas l'autorisation d'effectuer cette action.";
  if (res.status === 401) return "Veuillez vous reconnecter.";
  if (res.status === 409) return "Ce créneau chevauche une réservation existante.";
  return fallback || "Impossible de traiter la demande. Réessayez ultérieurement.";
}

function bookingResponsibilityLabel(value) {
  return ({DELEGATE:"Délégué de classe",CLUB_LEADER:"Responsable de club",EVENT_LEADER:"Responsable d’événement"})[value] || "Non autorisé";
}
function bookingStatusLabel(st) {
  if (st === "PENDING") return "En attente";
  if (st === "CONFIRMED") return "Confirmée";
  if (st === "CANCELLED") return "Annulée";
  if (st === "REJECTED") return "Refusée";
  return st || "—";
}

function bookingStatusClass(st) {
  if (st === "PENDING") return "tag-wait";
  if (st === "CONFIRMED") return "tag-ok";
  if (st === "CANCELLED" || st === "REJECTED") return "tag-busy";
  return "tag-wait";
}

function roomStatusLabel(available, closed) {
  if (closed) return { text: "Fermée", cls: "status-closed" };
  if (available === false) return { text: "Indisponible", cls: "status-busy" };
  return { text: "Disponible", cls: "status-available" };
}

function roomSlotStatusLabel(room) {
  const statuses = {
    FREE: { text: "Disponible", cls: "status-available" },
    PRIORITY: { text: "Demande prioritaire possible", cls: "tag-wait" },
    PENDING: { text: "Demande en attente", cls: "tag-wait" },
    RESERVED: { text: "Déjà réservée", cls: "status-busy" },
    COURSE: { text: "Cours programmé", cls: "status-busy" },
    CLOSED: { text: "Fermée", cls: "status-closed" },
    LEAD_TIME: { text: "Délai de réservation insuffisant", cls: "status-busy" }
  };
  return statuses[room.slotStatus] || (room.available ?
    { text: "Ouverte", cls: "status-available" } :
    { text: "Fermée", cls: "status-closed" });
}

function roomAdvanceLabel(hours) {
  const labels = { 12: "12 h à l’avance", 24: "24 h à l’avance", 168: "7 jours à l’avance" };
  return labels[Number(hours)] ? "Au moins " + labels[Number(hours)] : "Aucun délai minimum";
}

function roomSlotWaitable(room) {
  return room.available && ["PENDING", "RESERVED", "COURSE"].includes(room.slotStatus);
}

function formatDateTime(iso) {
  if (!iso) return "—";
  const d = new Date(iso.replace(" ", "T"));
  if (Number.isNaN(d.getTime())) return iso;
  return d.toLocaleString("fr-FR", {
    weekday: "short",
    day: "2-digit",
    month: "short",
    hour: "2-digit",
    minute: "2-digit",
  });
}

function emptyState(title, detail) {
  return (
    '<div class="empty-state">' +
    "<h3>" +
    escapeHtml(title) +
    "</h3>" +
    '<p class="muted">' +
    escapeHtml(detail || "") +
    "</p></div>"
  );
}

function breadcrumb(parts) {
  const items = parts
    .map((p, i) =>
      i < parts.length - 1
        ? '<a href="' + escapeHtml(p.href) + '">' + escapeHtml(p.label) + "</a>"
        : "<span>" + escapeHtml(p.label) + "</span>"
    )
    .join('<span class="crumb-sep">/</span>');
  return '<nav class="breadcrumb" aria-label="Fil d\'Ariane">' + items + "</nav>";
}

function displayNameFromEmail(email) {
  if (!email) return "Utilisateur";
  return email
    .split("@")[0]
    .split(/[._-]/)
    .filter(Boolean)
    .map((w) => w.charAt(0).toUpperCase() + w.slice(1).toLowerCase())
    .join(" ");
}

function userInitials(email) {
  const local = (email || "U").split("@")[0];
  const parts = local.split(/[._-]/).filter(Boolean);
  if (parts.length >= 2) return (parts[0][0] + parts[1][0]).toUpperCase();
  return local.slice(0, 2).toUpperCase();
}

const ROLE_GROUP_LABEL = {
  ETUDIANT: "\u00c9tudiants",
  PROFESSEUR: "Professeurs",
  PERSONNEL: "Personnel",
  ADMIN: "Administrateurs",
};

function roleGroupLabel(role) {
  return ROLE_GROUP_LABEL[role] || role || "Autres";
}

/** Remplit un &lt;select&gt; avec les comptes campus (API). */
async function fillCampusUserSelect(selectEl, opts) {
  if (!selectEl) return;
  const required = opts && opts.required;
  const allowEmpty = !required;
  const placeholder = required
    ? "\u2014 S\u00e9lectionner un utilisateur \u2014"
    : "\u2014 Moi-m\u00eame \u2014";
  selectEl.innerHTML = '<option value="">' + placeholder + "</option>";
  const r = await apiGet("/api/admin/directory");
  if (!r.ok) {
    const fallback = await apiGet("/api/admin/users");
    if (!fallback.ok) {
      selectEl.innerHTML +=
        '<option value="" disabled>Annuaire indisponible</option>';
      return;
    }
    populateUserOptions(selectEl, fallback.data.users || [], allowEmpty, placeholder);
    return;
  }
  populateUserOptions(selectEl, r.data.users || [], allowEmpty, placeholder);
}

function populateUserOptions(selectEl, users, keepEmptyFirst, placeholder) {
  const sorted = users.slice().sort((a, b) => {
    const ra = a.role || "";
    const rb = b.role || "";
    if (ra !== rb) return ra.localeCompare(rb);
    return (a.email || "").localeCompare(b.email || "");
  });
  const byRole = {};
  sorted.forEach((u) => {
    if (u.locked === "true") return;
    const role = u.role || "AUTRE";
    if (!byRole[role]) byRole[role] = [];
    byRole[role].push(u);
  });
  selectEl.innerHTML = keepEmptyFirst
    ? '<option value="">' + placeholder + "</option>"
    : "";
  const order = ["ETUDIANT", "PROFESSEUR", "PERSONNEL", "ADMIN"];
  order.concat(Object.keys(byRole).filter((k) => !order.includes(k))).forEach((role) => {
    const group = byRole[role];
    if (!group || !group.length) return;
    const og = document.createElement("optgroup");
    og.label = roleGroupLabel(role);
    group.forEach((u) => {
      const opt = document.createElement("option");
      opt.value = u.email || "";
      const name = displayNameFromEmail(u.email);
      opt.textContent = name + " \u00b7 " + (u.email || "");
      og.appendChild(opt);
    });
    selectEl.appendChild(og);
  });
}

function initIcons(root) {
  const paths={
    "layout-dashboard":'<rect x="3" y="3" width="7" height="9" rx="1"/><rect x="14" y="3" width="7" height="5" rx="1"/><rect x="3" y="16" width="7" height="5" rx="1"/><rect x="14" y="12" width="7" height="9" rx="1"/>',
    "calendar-days":'<rect x="3" y="5" width="18" height="16" rx="2"/><path d="M7 3v4m10-4v4M3 10h18M7 14h2m4 0h2m-8 3h2m4 0h2"/>',
    "building-2":'<path d="M3 21h18M6 21V3h12v18M9 7h1m4 0h1M9 11h1m4 0h1M9 15h1m4 0h1m-3 6v-3"/>',
    "library":'<path d="M4 4h4v16H4zm6 0h4v16h-4zm6 1 3-1 5 15-3 1z"/>',
    "bell":'<path d="M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9m-8 12a2 2 0 0 0 4 0"/>',
    "user-round":'<circle cx="12" cy="8" r="4"/><path d="M4 21v-2a8 8 0 0 1 16 0v2"/>',
    "users":'<circle cx="9" cy="7" r="3"/><path d="M2 21v-3a7 7 0 0 1 14 0v3M16 4a3 3 0 0 1 0 6m2 3a5 5 0 0 1 4 5v3"/>',
    "settings":'<circle cx="12" cy="12" r="3"/><path d="M12 2v3m0 14v3M2 12h3m14 0h3M5 5l2 2m10 10 2 2M5 19l2-2M17 7l2-2"/><circle cx="12" cy="12" r="8"/>',
    "graduation-cap":'<path d="m2 9 10-5 10 5-10 5zM6 11v6c4 3 8 3 12 0v-6m4-2v7"/>',
    "shield":'<path d="M12 2 3 6v6c0 5 4 8 9 10 5-2 9-5 9-10V6zM8 12l3 3 5-6"/>',
    "pie-chart":'<path d="M12 3v9h9A9 9 0 1 1 12 3zM15 2a9 9 0 0 1 7 7h-7z"/>',
    "bar-chart-3":'<path d="M3 3v18h18M7 17v-4m5 4V7m5 10v-8"/>',
    "search":'<circle cx="10" cy="10" r="6"/><path d="m15 15 6 6"/>',
    "box":'<path d="m3 7 9-5 9 5v10l-9 5-9-5zM3 7l9 5 9-5m-9 5v10"/>',
    "eye":'<path d="M2 12s4-7 10-7 10 7 10 7-4 7-10 7-10-7-10-7z"/><circle cx="12" cy="12" r="3"/>',
    "mail":'<rect x="3" y="5" width="18" height="14" rx="2"/><path d="m3 6 9 7 9-7"/>',
    "map-pin":'<path d="M20 10c0 6-8 12-8 12S4 16 4 10a8 8 0 1 1 16 0z"/><circle cx="12" cy="10" r="2.5"/>',
    "phone":'<path d="M5 3h4l2 5-3 2c2 4 4 6 8 8l2-3 4 2v4c-1 2-5 1-9-1C7 17 3 13 2 7c0-2 1-4 3-4z"/>',
    "menu":'<path d="M3 6h18M3 12h18M3 18h18"/>',
    "printer":'<path d="M6 8V3h12v5M6 17H3V9h18v8h-3M6 14h12v7H6z"/>',
    "eye-off":'<path d="M3 3l18 18M10 5c7-1 12 7 12 7s-1 2-4 4M6 6C3 8 2 12 2 12s4 7 10 7c2 0 4-1 5-2"/>'
  };
  paths["settings-2"]=paths.settings;
  for (const icon of (root||document).querySelectorAll("i[data-lucide]")) {
    const path=paths[icon.dataset.lucide];
    if(path) icon.innerHTML='<svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">'+path+'</svg>';
  }
  if(typeof lucide!=="undefined" && lucide.createIcons) lucide.createIcons({attrs:{"stroke-width":1.75},nameAttr:"data-lucide"});
}
function simpleBarChart(bars, maxH) {
  const max = Math.max(...bars.map((b) => b.value), 1);
  return (
    '<div class="bar-chart" role="img" aria-label="Graphique">' +
    bars
      .map(
        (b) =>
          '<div class="bar-col"><div class="bar-fill" style="height:' +
          Math.round((b.value / max) * (maxH || 100)) +
          '%"></div><span>' +
          escapeHtml(b.label) +
          "</span></div>"
      )
      .join("") +
    "</div>"
  );
}