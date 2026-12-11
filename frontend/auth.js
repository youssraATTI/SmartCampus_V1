/** @deprecated utilisez assets/js/api.js (logout global) */
function logout() {
  localStorage.removeItem("token");
  localStorage.removeItem("role");
  window.location.href = "login.html";
}