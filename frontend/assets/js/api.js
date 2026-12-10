const API_BASE = "http://localhost:8080";



/** Comptes demo ENSA Khouribga (recharges a chaque demarrage API). */

const DEMO_ACCOUNTS = {

  ETUDIANT: { email: "samira.bennani@ensa.ma", password: "Samira2026!", label: "Etudiant" },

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

  const res = await fetch(API_BASE + path, { headers: authHeaders(false) });

  return parse(res);

}



async function apiPost(path, body, auth) {

  const headers = authHeaders(true);

  if (!auth) delete headers.Authorization;

  const res = await fetch(API_BASE + path, { method: "POST", headers, body: JSON.stringify(body) });

  return parse(res);

}



async function apiPut(path, body) {

  const res = await fetch(API_BASE + path, { method: "PUT", headers: authHeaders(true), body: JSON.stringify(body) });

  return parse(res);

}



async function apiDelete(path) {

  const res = await fetch(API_BASE + path, { method: "DELETE", headers: authHeaders(false) });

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

  window.location.href = "login.html";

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



function navItems() {

  const role = getRole();

  const items = [

    { href: "dashboard.html", label: "Tableau de bord", id: "dashboard", roles: "ALL" },

    { href: "rooms.html", label: "Salles", id: "rooms", roles: "ALL" },

    { href: "bookings.html", label: "Reservations", id: "bookings", roles: "ALL" },

    { href: "manage-rooms.html", label: "Gestion des salles", id: "manage", roles: "PERSONNEL,ADMIN" },

    { href: "admin.html", label: "Administration", id: "admin", roles: "ADMIN" },

    { href: "profile.html", label: "Mon profil", id: "profile", roles: "ALL" },

    { href: "notifications.html", label: "Notifications", id: "notif", roles: "ALL" },

  ];

  return items.filter((it) => {

    if (it.roles === "ALL") return true;

    return it.roles.split(",").includes(role);

  });

}



function renderSidebar(activeId) {

  const links = navItems()

    .map((it) => `<a href="${it.href}" class="${activeId === it.id ? "active" : ""}">${it.label}</a>`)

    .join("");

  return `<aside class="sidebar">

    <div class="logo">Smart<span>Campus</span></div>

    <div class="user-chip"><strong>${roleLabel(getRole())}</strong>${getEmail()}</div>

    <nav class="side-nav">${links}</nav>

    <button type="button" class="btn btn-outline" style="margin:12px;color:#0c3d6e" onclick="logout()">Deconnexion</button>

  </aside>`;

}



function mountApp(activeId, title, subtitle, buildMain) {

  if (!requireAuth()) return;

  const root = document.getElementById("root");

  root.innerHTML = `<div class="app-wrap">${renderSidebar(activeId)}<main class="app-main">

    <header class="page-head"><h1>${title}</h1>${subtitle ? `<p>${subtitle}</p>` : ""}</header>

    <div id="main"></div></main></div>`;

  buildMain(document.getElementById("main"));

}



function guardRoles(allowed, redirect) {

  const role = getRole();

  if (!allowed.includes(role)) {

    window.location.href = redirect || "dashboard.html";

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
