(function () {
  async function doLogin(email, password) {
    const alertEl = document.getElementById("alert");
    const r = await apiPost("/api/auth/login", { email, password }, false);
    if (r.ok && r.data && r.data.token) {
      if (document.getElementById("remember").checked) {
        localStorage.setItem("sc_remember_email", email);
      } else {
        localStorage.removeItem("sc_remember_email");
      }
      setSession(r.data.token, r.data.role, email);
      location.href = "dashboard.html";
      return;
    }
    let msg = (r.data && r.data.message) || "E-mail ou mot de passe incorrect.";
    if (msg.indexOf("bloqu") >= 0) msg = "Compte verrouille. Contactez l administration.";
    showAlert(alertEl, msg, "error");
  }

  async function tryLogin() {
    const alertEl = document.getElementById("alert");
    const email = document.getElementById("email").value.trim();
    const password = document.getElementById("password").value;
    const btn = document.getElementById("loginBtn");
    if (!email.includes("@")) {
      showAlert(alertEl, "Adresse e-mail invalide.", "error");
      return;
    }
    if (!password) {
      showAlert(alertEl, "Mot de passe requis.", "error");
      return;
    }
    btn.disabled = true;
    const oldLabel = btn.textContent;
    btn.textContent = "Connexion...";
    try {
      await ensureApiReachable();
      if (!window.__smartCampusApiOnline) {
        showAlert(alertEl, "Service indisponible pour le moment. Reessayez plus tard.", "error");
        return;
      }
      await doLogin(email, password);
    } catch (_) {
      showAlert(alertEl, "Service indisponible pour le moment. Reessayez plus tard.", "error");
    } finally {
      btn.disabled = false;
      btn.textContent = oldLabel;
    }
  }

  document.addEventListener("DOMContentLoaded", () => {
    try {
      if (window.lucide) lucide.createIcons();
    } catch (_) {}

    const remembered = localStorage.getItem("sc_remember_email");
    if (remembered) {
      document.getElementById("email").value = remembered;
      document.getElementById("remember").checked = true;
    }

    document.getElementById("togglePwd").addEventListener("click", () => {
      const p = document.getElementById("password");
      p.type = p.type === "password" ? "text" : "password";
    });

    document.getElementById("loginForm").addEventListener("submit", (e) => {
      e.preventDefault();
      tryLogin();
    });
  });
})();