let apiBaseCached = null;

function getApiBase() {
  if (apiBaseCached) return apiBaseCached;
  if (typeof window !== "undefined" && window.SMARTCAMPUS_API_BASE) {
    apiBaseCached = window.SMARTCAMPUS_API_BASE;
    return apiBaseCached;
  }
  apiBaseCached = "http://127.0.0.1:8081";
  return apiBaseCached;
}

/** Detecte le port API (health puis login). */
async function ensureApiReachable() {
  // Bundled UI: stay on the current origin, including behind Nginx.
  if (window.SMARTCAMPUS_API_BASE === window.location.origin) {
    if (!window.__smartCampusApiOnline) {
      const response = await fetchApi(getApiBase() + "/api/health", { cache: "no-store" });
      window.__smartCampusApiOnline = response.ok;
    }
    return getApiBase();
  }
  if (window.__smartCampusApiProbed) return getApiBase();
  const tryPorts = [];
  const cfg = typeof window !== "undefined" && window.SMARTCAMPUS_API_BASE;
  if (cfg) tryPorts.push(parseInt(cfg.replace(/.*:(\d+).*/, "$1"), 10));
  [8080, 8081, 8082].forEach((p) => {
    if (p && !tryPorts.includes(p)) tryPorts.push(p);
  });

  async function probe(base) {
    const ctrl = new AbortController();
    const timer = setTimeout(() => ctrl.abort(), 2500);
    try {
      const health = await fetch(base + "/api/health", { signal: ctrl.signal });
      clearTimeout(timer);
      if (health.ok) return true;
    } catch (_) {
      clearTimeout(timer);
    }
    const ctrl2 = new AbortController();
    const timer2 = setTimeout(() => ctrl2.abort(), 2500);
    try {
      const res = await fetch(base + "/api/auth/login", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: '{"email":"probe@ensa.ma","password":"probe"}',
        signal: ctrl2.signal,
      });
      clearTimeout(timer2);
      return res.status === 401 || res.ok;
    } catch (_) {
      clearTimeout(timer2);
      return false;
    }
  }

  for (const port of tryPorts) {
    const base = "http://127.0.0.1:" + port;
    if (await probe(base)) {
      apiBaseCached = base;
      window.SMARTCAMPUS_API_BASE = base;
      window.__smartCampusApiProbed = true;
      window.__smartCampusApiOnline = true;
      return base;
    }
  }
  window.__smartCampusApiProbed = true;
  window.__smartCampusApiOnline = false;
  return getApiBase();
}

async function checkApiOnline() {
  await ensureApiReachable();
  return !!window.__smartCampusApiOnline;
}

async function fetchApi(url, options) {
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), 12000);
  try {
    return await fetch(url, { ...options, signal: ctrl.signal });
  } catch (_) {
    window.__smartCampusApiOnline = false;
    return new Response(JSON.stringify({ message: "API inaccessible. Demarrez START-SMARTCAMPUS.ps1." }), {
      status: 503,
      headers: { "Content-Type": "application/json" },
    });
  } finally {
    clearTimeout(timer);
  }
}

const DEMO_ACCOUNTS = {
  ETUDIANT: { email: "samira.bennani@ensa.ma", password: "Samira2026!", label: "\u00c9tudiant" },
  PROFESSEUR: { email: "dr.elamine.hajji@ensa.ma", password: "Prof2026!", label: "Professeur" },
  PERSONNEL: { email: "youssra.atti@ensa.ma", password: "Youssra2026!", label: "Personnel" },
  ADMIN: { email: "admin@ensa.ma", password: "admin12345", label: "Administrateur" },
};

function getToken() { return localStorage.getItem("token"); }
function getRole() { return localStorage.getItem("role"); }
function getEmail() { return localStorage.getItem("email") || ""; }

function setSession(token, role, email) {
  localStorage.setItem("token", token);
  localStorage.setItem("role", role);
  if (email) localStorage.setItem("email", email);
}

function clearSession() {
  localStorage.removeItem("token");
  localStorage.removeItem("role");
  localStorage.removeItem("email");
}

function requireAuth() {
  if (!getToken()) {
    window.location.href = "login.html";
    return false;
  }
  return true;
}

function authHeaders(json) {
  const headers = {};
  if (json) headers["Content-Type"] = "application/json";
  const token = getToken();
  if (token) headers.Authorization = "Bearer " + token;
  return headers;
}

async function apiGet(path) {
  await ensureApiReachable();
  const res = await fetchApi(getApiBase() + path, { headers: authHeaders(false) });
  return parse(res);
}

async function apiPost(path, body, auth) {
  await ensureApiReachable();
  const headers = authHeaders(true);
  if (!auth) delete headers.Authorization;
  const res = await fetchApi(getApiBase() + path, { method: "POST", headers, body: JSON.stringify(body) });
  return parse(res);
}

async function apiPut(path, body) {
  await ensureApiReachable();
  const res = await fetchApi(getApiBase() + path, { method: "PUT", headers: authHeaders(true), body: JSON.stringify(body) });
  return parse(res);
}

async function apiDelete(path) {
  await ensureApiReachable();
  const res = await fetchApi(getApiBase() + path, { method: "DELETE", headers: authHeaders(false) });
  return parse(res);
}

async function apiPatch(path, body) {
  await ensureApiReachable();
  const res = await fetchApi(getApiBase() + path, {
    method: "PATCH",
    headers: authHeaders(true),
    body: JSON.stringify(body),
  });
  return parse(res);
}

async function parse(res) {
  const text = await res.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch (e) { data = { message: text }; }
  return { ok: res.ok, status: res.status, data };
}

function logout() {
  clearSession();
  window.location.href = "index.html";
}

function roleLabel(role) {
  return (DEMO_ACCOUNTS[role] && DEMO_ACCOUNTS[role].label) || role || "-";
}

function canManageRooms() {
  const r = getRole();
  return r === "PERSONNEL" || r === "ADMIN";
}

function canAdmin() {
  return getRole() === "ADMIN";
}

/** Validation des demandes etudiantes : administration uniquement. */
function canValidateBookings() {
  return getRole() === "ADMIN";
}

function canAssignBookingToUser() {
  const r = getRole();
  return r === "ADMIN" || r === "PERSONNEL";
}

function mustAssignBookingUser() {
  return getRole() === "ADMIN";
}

const NAV_BY_ROLE = {
  ETUDIANT: [
    { id: "dashboard", href: "dashboard.html", label: "Tableau de bord", icon: "layout-dashboard" },
    { id: "rooms", href: "rooms.html", label: "Explorer les salles", icon: "building-2" },
    { id: "bookings", href: "bookings.html", label: "Mes r\u00e9servations", icon: "calendar-days" },
    { id: "notif", href: "notifications.html", label: "Notifications", icon: "bell" },
    { id: "profile", href: "profile.html", label: "Mon profil", icon: "user-round" },
  ],
  PROFESSEUR: [
    { id: "dashboard", href: "dashboard.html", label: "Tableau de bord", icon: "layout-dashboard" },
    { id: "rooms", href: "rooms.html", label: "Explorer les salles", icon: "building-2" },
    { id: "bookings", href: "bookings.html", label: "R\u00e9servations", icon: "calendar-days" },
    { id: "notif", href: "notifications.html", label: "Notifications", icon: "bell" },
    { id: "profile", href: "profile.html", label: "Mon profil", icon: "user-round" },
  ],
  PERSONNEL: [
    { id: "dashboard", href: "dashboard.html", label: "Tableau de bord", icon: "layout-dashboard" },
    { id: "manage", href: "manage-rooms.html", label: "Gestion des salles", icon: "settings" },
    { id: "rooms", href: "rooms.html", label: "Catalogue des salles", icon: "library" },
    { id: "bookings", href: "bookings.html", label: "R\u00e9servations", icon: "calendar-days" },
    { id: "occupancy", href: "occupancy.html", label: "Statistiques d\u2019occupation", icon: "bar-chart-3" },
    { id: "notif", href: "notifications.html", label: "Notifications", icon: "bell" },
    { id: "profile", href: "profile.html", label: "Mon profil", icon: "user-round" },
  ],
  ADMIN: [
    { id: "dashboard", href: "dashboard.html", label: "Vue d\u2019ensemble", icon: "layout-dashboard" },
    { id: "admin", href: "admin.html", label: "Utilisateurs & r\u00f4les", icon: "users" },
    { id: "manage", href: "manage-rooms.html", label: "Gestion des salles", icon: "building-2" },
    { id: "bookings", href: "bookings.html", label: "R\u00e9servations", icon: "calendar-days" },
    { id: "occupancy", href: "occupancy.html", label: "Statistiques", icon: "pie-chart" },
    { id: "audit", href: "admin.html#audit", label: "Journal d\u2019audit", icon: "shield" },
    { id: "profile", href: "profile.html", label: "Param\u00e8tres", icon: "settings-2" },
  ],
};

function navItems() {
  const role = getRole();
  const list = [...(NAV_BY_ROLE[role] || NAV_BY_ROLE.ETUDIANT)];
  list.splice(1,0,{id:"school",href:"school.html",label:"Cours et planning",icon:"calendar-days"});
  if(["ADMIN","PERSONNEL"].includes(role)) list.splice(2,0,{id:"equipment",href:"equipment.html",label:"Équipements",icon:"box"});
  if(role==="ADMIN") list.splice(2,0,{id:"enrol",href:"enrol.html",label:"Scolarité",icon:"graduation-cap"});
  const unread = window.__scNotifUnread || 0;
  return list.map((it) => {
    if (it.id !== "notif") return it;
    return {
      ...it,
      label: unread > 0 ? "Notifications (" + unread + ")" : "Notifications",
    };
  });
}

function pageDateLabel() {
  return new Date().toLocaleDateString("fr-FR", {
    weekday: "long",
    day: "numeric",
    month: "long",
    year: "numeric",
  });
}

function renderSidebar(activeId) {
  const links = navItems()
    .map((it) => {
      const aid = it.id === "audit" ? "admin" : it.id;
      const cls = activeId === aid || activeId === it.id ? "active" : "";
      return (
        '<a href="' +
        it.href +
        '" class="' +
        cls +
        '"><i data-lucide="' +
        it.icon +
        '"></i><span>' +
        it.label +
        "</span></a>"
      );
    })
    .join("");
  const email = getEmail();
  return (
    '<aside class="sc-sidebar">' +
    '<a class="sc-brand" href="dashboard.html">' +
    '<img src="assets/images/ensa.webp" width="146" height="82" style="object-fit:contain;margin:auto" alt="ENSA Khouribga · SmartCampus"></a>' +
    '<div class="sc-profile">' +
    '<span class="sc-avatar">' +
    escapeHtml(userInitials(email)) +
    "</span>" +
    '<div><strong>' +
    escapeHtml(displayNameFromEmail(email)) +
    "</strong><small>" +
    escapeHtml(roleLabel(getRole())) +
    "</small></div></div>" +
    '<nav class="sc-nav">' +
    links +
    "</nav>" +
  '</aside>'
  );
}

function renderTopbar(title, subtitle) {
  return (
    '<header class="sc-topbar">' +
    "<div><h1>" +
    title +
    "</h1>" +
    (subtitle ? '<p class="sc-subtitle">' + subtitle + "</p>" : "") +
    "</div>" +
    '<div class="sc-topbar-actions"><time class="sc-date">' + pageDateLabel() + '</time>' +
    '<a href="rooms.html" class="sc-icon-btn" title="Rechercher une salle"><i data-lucide="search"></i></a>' +
    '<a href="notifications.html" class="sc-icon-btn" title="Notifications"><i data-lucide="bell"></i></a>' +
    '<button type="button" class="btn btn-outline btn-sm" onclick="logout()">D\u00e9connexion</button>' +
    "</div></header>"
  );
}

async function refreshNotifUnread() {
  window.__scNotifUnread = 0;
  try {
    const r = await apiGet("/api/profile/notifications");
    if (r.ok && r.data.items) {
      window.__scNotifUnread = r.data.items.filter((n) => n.read === false || n.unread === true).length;
      if (r.data.unreadCount != null) window.__scNotifUnread = r.data.unreadCount;
    }
  } catch (_) {
    /* API pas encore disponible */
  }
}

function mountApp(activeId, title, subtitle, buildMain) {
  if (!requireAuth()) return;
  (async () => {
    await ensureApiReachable();
    await refreshNotifUnread();
    const root = document.getElementById("root");
    root.innerHTML =
      '<div class="sc-layout">' +
      renderSidebar(activeId) +
      '<div class="sc-main-wrap">' +
      renderTopbar(title, subtitle || "") +
      '<div id="main" class="sc-content"></div>' +
      '<footer class="sc-footer">SmartCampus \u00b7 ENSA Khouribga \u00b7 USMS</footer></div></div>';
    initIcons(root);
    const main = document.getElementById("main");
    if (main) main.innerHTML = '<p class="muted" style="padding:12px 0">Chargement…</p>';
    try {
      const out = buildMain(main);
      if (out && typeof out.then === "function") await out;
    } catch (e) {
      const msg = (e && e.message) || String(e || "erreur");
      if (main) {
        main.innerHTML =
          '<div class="alert alert-error"><strong>Page indisponible.</strong> ' +
          escapeHtml(msg) +
          '<p class="muted" style="margin-top:8px">Actualisez la page ou réessayez dans quelques instants.</p></div>';
      }
    }
    initIcons(root);
  })();
}

function guardRoles(allowed, redirect) {
  const role = getRole();
  if (!allowed.includes(role)) {
    window.location.href = redirect || "forbidden.html";
    return false;
  }
  return true;
}

function showAlert(el, text, type) {
  if (!el) return;
  if (!text) { el.hidden = true; return; }
  el.hidden = false;
  el.className = "alert alert-" + (type || "error");
  el.textContent = text;
}

function defaultDateTimeLocal(offsetHours) {
  const d = new Date();
  d.setHours(d.getHours() + offsetHours, 0, 0, 0);
  const pad = (n) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:00`;
}

async function quickLogin(roleKey) {
  const acc = DEMO_ACCOUNTS[roleKey];
  if (!acc) return;
  const r = await apiPost("/api/auth/login", { email: acc.email, password: acc.password }, false);
  if (r.ok && r.data.token) {
    setSession(r.data.token, r.data.role, acc.email);
    location.href = "dashboard.html";
  }
  return r;
}
