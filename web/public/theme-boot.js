// The chosen theme before the first paint (src/lib/theme.ts), so a dark theme does not flash light.
// Not inline: the CSP allows scripts from this origin only.
(function () {
  try {
    var d = document.documentElement;
    var t = localStorage.getItem("nyam.theme") || "mint";
    var m = localStorage.getItem("nyam.mode") || "system";
    var dark = m === "dark" || (m === "system" && matchMedia("(prefers-color-scheme: dark)").matches);
    d.setAttribute("data-theme", /^[a-z]+$/.test(t) ? t : "mint");
    if (dark) d.setAttribute("data-dark", "");
    if (localStorage.getItem("nyam.glass") === "0") d.removeAttribute("data-glass");
  } catch (e) {
    /* private mode: defaults */
  }
})();
