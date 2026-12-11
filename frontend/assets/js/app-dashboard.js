/** Tableaux de bord par rôle */

async function renderRoleDashboard(main) {
  const role = getRole();
  const name = displayNameFromEmail(getEmail());
  main.innerHTML =
    '<div class="dash-welcome">' +
    "<h2>Bonjour, " +
    escapeHtml(name) +
    "</h2>" +
    '<p class="muted">Résumé de votre activité sur le campus.</p></div>' +
    '<div id="dashStats" class="kpi-grid"></div>' +
    '<div class="dash-grid">' +
    '<section class="panel"><div class="panel-head"><h3>Prochaines réservations</h3><a href="bookings.html">Tout voir</a></div><div id="dashBookings"></div></section>' +
    '<section class="panel"><div class="panel-head"><h3>Notifications récentes</h3><a href="notifications.html">Tout voir</a></div><div id="dashNotif"></div></section>' +
    "</div>" +
    '<div id="dashExtra" class="dash-extra"></div>';

  const [up, past, canc, allBk, notif, adminDash] = await Promise.all([
    apiGet("/api/bookings?period=upcoming"),
    apiGet("/api/bookings?period=past"),
    apiGet("/api/bookings?period=cancelled"),
    role === "ADMIN" ? apiGet("/api/bookings?period=all") : Promise.resolve(null),
    apiGet("/api/profile/notifications"),
    role === "ADMIN" ? apiGet("/api/admin/dashboard") : Promise.resolve(null),
  ]);

  const upN = up.ok ? (up.data.bookings || []).length : 0;
  const pastN = past.ok ? (past.data.bookings || []).length : 0;
  const cancN = canc.ok ? (canc.data.bookings || []).length : 0;
  const pendingN =
    allBk && allBk.ok
      ? (allBk.data.bookings || []).filter((b) => b.status === "PENDING").length
      : 0;

  let kpis = [];
  if (role === "ADMIN" && adminDash.ok) {
    kpis = [
      { label: "Utilisateurs", value: adminDash.data.users, href: "admin.html" },
      { label: "Salles", value: adminDash.data.rooms, href: "manage-rooms.html" },
      { label: "Réservations actives", value: adminDash.data.activeBookings, href: "bookings.html" },
      { label: "En attente", value: pendingN, href: "bookings.html?focus=pending", accent: true },
    ];
  } else if (role === "PERSONNEL") {
    const occ = await apiGet("/api/admin/occupancy");
    const occN = occ.ok ? occ.data.totalActiveBookings ?? occ.data.total ?? 0 : 0;
    kpis = [
      { label: "Occupation campus", value: occN, href: "occupancy.html" },
      { label: "À venir", value: upN, href: "bookings.html" },
      { label: "Terminées", value: pastN, href: "bookings.html" },
      { label: "Annulées", value: cancN, href: "bookings.html" },
    ];
  } else {
    kpis = [
      { label: "À venir", value: upN, href: "bookings.html" },
      { label: "Terminées", value: pastN, href: "bookings.html" },
      { label: "Annulées", value: cancN, href: "bookings.html" },
      { label: "Explorer les salles", value: "→", href: "rooms.html", text: true },
    ];
  }

  document.getElementById("dashStats").innerHTML = kpis
    .map(
      (k) =>
        '<a class="kpi-card' +
        (k.accent ? " kpi-accent" : "") +
        '" href="' +
        escapeHtml(k.href) +
        '"><span>' +
        (k.text ? k.value : escapeHtml(String(k.value))) +
        "</span><small>" +
        escapeHtml(k.label) +
        "</small></a>"
    )
    .join("");

  const bookings = up.ok ? (up.data.bookings || []).slice(0, 5) : [];
  document.getElementById("dashBookings").innerHTML = bookings.length
    ? '<ul class="feed-list">' +
      bookings
        .map(
          (b) =>
            '<li><div class="feed-row"><strong>' +
            escapeHtml(b.roomId) +
            '</strong><span class="tag ' +
            bookingStatusClass(b.status) +
            '">' +
            bookingStatusLabel(b.status) +
            "</span></div><p class=\"muted\">" +
            formatDateTime(b.start) +
            "</p></li>"
        )
        .join("") +
      "</ul>"
    : emptyState("Aucune réservation", "Explorez les salles pour réserver un créneau.");

  const items = notif.ok && notif.data.items ? notif.data.items.slice(0, 4) : [];
  document.getElementById("dashNotif").innerHTML = items.length
    ? '<ul class="feed-list feed-compact">' +
      items
        .map(
          (n) =>
            "<li><strong>" +
            escapeHtml(n.title || n.subject || "Notification") +
            "</strong><p class=\"muted\">" +
            escapeHtml((n.body || n.message || "").slice(0, 100)) +
            "</p></li>"
        )
        .join("") +
      "</ul>"
    : emptyState("Aucune notification", "Vous serez informé des changements de réservation.");

  const extra = document.getElementById("dashExtra");
  if (role === "ADMIN" && allBk && allBk.ok) {
    const byMonth = {};
    (allBk.data.bookings || []).forEach((b) => {
      if (!b.start) return;
      const m = b.start.slice(0, 7);
      byMonth[m] = (byMonth[m] || 0) + 1;
    });
    const keys = Object.keys(byMonth).sort().slice(-6);
    const bars = keys.map((k) => ({
      label: k.slice(5) + "/" + k.slice(2, 4),
      value: byMonth[k],
    }));
    extra.innerHTML =
      '<div class="dash-grid dash-grid-charts">' +
      '<section class="panel"><div class="panel-head"><h3>Volume des réservations</h3></div>' +
      simpleBarChart(bars, 120) +
      "</section>" +
      '<section class="panel"><div class="panel-head"><h3>Occupation</h3><a href="occupancy.html">Ouvrir</a></div>' +
      '<p class="muted">Vue détaillée par salle et créneau.</p></section></div>';
  } else {
    extra.innerHTML =
      '<section class="panel panel-wide quick-search">' +
      "<h3>Recherche rapide de salle</h3>" +
      '<div class="quick-search-row">' +
      '<input id="dashQuickSearch" type="search" placeholder="Bâtiment, capacité, équipement…" />' +
      '<a class="btn btn-primary" href="rooms.html" id="dashQuickBtn">Explorer</a></div></section>';
    const inp = document.getElementById("dashQuickSearch");
    const btn = document.getElementById("dashQuickBtn");
    inp.addEventListener("keydown", (e) => {
      if (e.key === "Enter") {
        location.href = "rooms.html?q=" + encodeURIComponent(inp.value.trim());
      }
    });
    inp.addEventListener("input", () => {
      btn.href = "rooms.html?q=" + encodeURIComponent(inp.value.trim());
    });
  }
}