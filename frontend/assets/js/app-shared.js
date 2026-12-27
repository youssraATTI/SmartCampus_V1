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

function bookingStatusLabel(st) {
  if (st === "PENDING") return "En attente";
  if (st === "CONFIRMED") return "Confirmée";
  if (st === "REJECTED") return "Refusée";
  if (st === "CANCELLED") return "Annulée";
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
  if (typeof lucide !== "undefined" && lucide.createIcons) {
    lucide.createIcons({ attrs: { "stroke-width": 1.75 }, nameAttr: "data-lucide" });
  }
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
document.addEventListener("DOMContentLoaded",()=>initIcons(document));
window.addEventListener("pageshow",()=>initIcons(document));
