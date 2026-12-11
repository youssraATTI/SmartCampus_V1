(function () {
  function initEnsaLogoFallback(root) {
    if (!root) return;
    const img = root.querySelector(".logo-ensa-img");
    if (!img) return;
    const onFail = () => root.classList.add("logo-ensa--fallback");
    img.addEventListener("error", onFail);
    if (img.complete && img.naturalWidth === 0) onFail();
  }

  function initNavToggle() {
    const nav = document.getElementById("site-nav");
    const toggle = document.getElementById("nav-toggle");
    if (!nav || !toggle) return;
    toggle.addEventListener("click", () => {
      const open = nav.classList.toggle("landing-nav-open");
      toggle.setAttribute("aria-expanded", open ? "true" : "false");
    });
    nav.querySelectorAll(".landing-links a").forEach((a) => {
      a.addEventListener("click", () => nav.classList.remove("landing-nav-open"));
    });
  }

  document.addEventListener("DOMContentLoaded", () => {
    initEnsaLogoFallback(document.getElementById("ensa-logo"));
    initEnsaLogoFallback(document.getElementById("ensa-logo-footer"));
    initNavToggle();
    try {
      if (window.lucide) lucide.createIcons();
    } catch (_) {}
  });
})();