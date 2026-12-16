(function () {
  var key = "ghh-theme";

  function current() {
    return document.documentElement.dataset.theme === "dark" ? "dark" : "light";
  }

  function apply(theme) {
    if (theme === "dark") document.documentElement.dataset.theme = "dark";
    else delete document.documentElement.dataset.theme;
    try { localStorage.setItem(key, theme); } catch (e) {}
    var dark = theme === "dark";
    var label = dark ? "Светлая тема" : "Тёмная тема";
    document.querySelectorAll("[data-theme-toggle]").forEach(function (node) {
      node.setAttribute("aria-pressed", dark ? "true" : "false");
      node.setAttribute("aria-label", label);
      node.setAttribute("title", label);
    });
  }

  document.addEventListener("click", function (event) {
    var node = event.target.closest("[data-theme-toggle]");
    if (!node) return;
    apply(current() === "dark" ? "light" : "dark");
  });

  apply(current());
})();
