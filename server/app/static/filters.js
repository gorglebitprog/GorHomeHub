(function () {
  var form = document.getElementById("task-filters");
  if (!form) return;

  form.querySelectorAll("input[type=checkbox]").forEach(function (box) {
    box.addEventListener("change", function () {
      form.submit();
    });
  });

  form.querySelectorAll("details.combo").forEach(function (node) {
    node.addEventListener("toggle", function () {
      if (!node.open) return;
      form.querySelectorAll("details.combo").forEach(function (other) {
        if (other !== node) other.removeAttribute("open");
      });
    });
  });

  document.addEventListener("click", function (event) {
    form.querySelectorAll("details.combo[open]").forEach(function (node) {
      if (!node.contains(event.target)) node.removeAttribute("open");
    });
  });
})();
