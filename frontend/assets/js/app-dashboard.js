/** Tableaux de bord par rôle */

async function renderRoleDashboard(main) {
  const role = getRole();
  const name = displayNameFromEmail(getEmail());
  main.innerHTML =
    '<div class="dash-welcome">' +
    "<h2>Bonjour, " +
    escapeHtml(name) +
    "</h2>" +
    '<a class="dash-planning" href="school.html">Consulter l’emploi du temps →</a></div>' +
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
      { label: "Demandes actives", value: occN, href: "occupancy.html" },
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
  if (role === "ADMIN" && allBk && allBk.ok && adminDash?.ok) {
    const occ=adminDash.data?.occupancy||{};
    const bars=Object.entries(occ.byRoom||{}).sort((a,b)=>b[1]-a[1]);
    const max=Math.max(1,...bars.map(b=>b[1]));
    extra.innerHTML=`<div class="dash-grid dash-grid-charts">
      <section class="panel"><div class="panel-head"><h3>Réservations par salle</h3></div>
      <p class="muted">Demandes non annulées ni refusées, toutes périodes.</p>
      <div class="room-bars">${bars.map(([name,count])=>`<div class="room-bar"><span>${escapeHtml(name)}</span><div><i style="width:${100*count/max}%"></i></div><strong>${count}</strong></div>`).join("")||"Aucune réservation"}</div></section>
      <section class="panel"><div class="panel-head"><h3>Occupation confirmée sur 7 jours</h3><a href="occupancy.html">Détails</a></div>
      <strong class="occupancy-value">${occ.availableHours>0?(occ.occupancyRate??0)+" %":"—"}</strong><progress value="${occ.occupancyRate??0}" max="100"></progress>
      <p class="muted">${occ.occupiedHours?.toFixed(1)??0} h confirmées sur ${occ.availableHours?.toFixed(1)??0} h d’ouverture. ${occ.pendingHours?.toFixed(1)??0} h en attente · ${occ.freeHours?.toFixed(1)??0} h libres. Salles ouvertes, du lundi au vendredi (8 h–18 h). Consultez les graphiques pour comparer les salles et les jours.</p></section></div>`;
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

  if (role === "PROFESSEUR") {
    const stats = await apiGet("/api/bookings/courses");
    if (stats.ok) {
      const {count, minutes, upcoming} = stats.data;
      extra.insertAdjacentHTML("afterbegin", `<section class="panel" style="margin-bottom:18px">
        <div class="panel-head"><h3>Mes cours</h3><a href="school.html">Planning</a></div>
        <p class="muted">Séances programmées dans Cours et planning, toutes périodes confondues.</p>
        <div class="kpi-grid">
          <div class="stat-card"><h3>${count}</h3><p>Séances confirmées</p></div>
          <div class="stat-card"><h3>${upcoming}</h3><p>À venir</p></div>
          <div class="stat-card"><h3>${Math.floor(minutes/60)} h ${String(minutes%60).padStart(2,"0")}</h3><p>Durée réservée</p></div>
        </div></section>`);
    }
  }
  if (["ADMIN","PERSONNEL"].includes(role)) {
    extra.insertAdjacentHTML("afterbegin", '<p><a class="btn btn-primary" href="notifications.html">Publier une annonce</a></p>');
  }
}
