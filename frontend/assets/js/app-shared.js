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
  if (!window.lucide) {
    const paths={
      bell:"M5 17h14l-2-4V9a5 5 0 0 0-10 0v4zM10 20h4",
      search:"M17 10a7 7 0 1 1-14 0 7 7 0 1 1 14 0M15 15l6 6",
      "layout-dashboard":"M3 3h7v9H3zM14 3h7v5h-7zM3 16h7v5H3zM14 12h7v9h-7z",
      "calendar-days":"M3 5h18v16H3zM3 10h18M8 3v4M16 3v4M7 14h2M12 14h2M7 17h2",
      "building-2":"M5 21V3h14v18zM9 7h1m4 0h1M9 12h1m4 0h1M11 21v-5h2v5",
      "user-round":"M16 7a4 4 0 1 1-8 0 4 4 0 0 1 8 0M4 21a8 7 0 0 1 16 0",
      "bar-chart-3":"M3 3v18h18M8 16V9m5 7V5m5 11v-4",
      "pie-chart":"M10 3a9 9 0 1 0 11 11H10zM14 3v7h7a8 8 0 0 0-7-7",
      shield:"M12 2l8 4v6q0 6-8 10-8-4-8-10V6z",
      "graduation-cap":"M2 9l10-5 10 5-10 5zM6 12v5q6 4 12 0v-5M22 9v8",
      library:"M4 4v16M9 4v16m5-16 6 16",
      users:"M13 8a4 4 0 1 1-8 0 4 4 0 0 1 8 0M2 20a7 6 0 0 1 14 0M16 5q6 3 0 6m2 3q4 2 4 6",
      settings:"M4 7h5m4 0h7M4 17h9m4 0h3M9 5h4v4H9zM13 15h4v4h-4z"
    };
    paths["settings-2"]=paths.settings;
    (root||document).querySelectorAll("i[data-lucide]").forEach(node=>{
      const d=paths[node.dataset.lucide];
      if(d)node.innerHTML='<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linejoin="round" aria-hidden="true"><path d="'+d+'"/></svg>';
    });
  }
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
