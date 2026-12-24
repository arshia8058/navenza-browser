"use strict";
// Navenza Shield cosmetic filtering: hide ad placeholders matched by
// generic element-hiding rules downloaded from the filter lists.
(async () => {
  try {
    const stored = await browser.storage.local.get(["shieldCosmetic", "shieldWhitelist"]);
    const host = location.hostname.toLowerCase();
    if ((stored.shieldWhitelist || []).some((d) => host === d || host.endsWith("." + d))) return;
    const selectors = (stored.shieldCosmetic || []).filter(
      (sel) => /^[.#][a-zA-Z0-9_-]+$/.test(sel)
    );
    if (!selectors.length) return;
    const style = document.createElement("style");
    style.textContent = selectors.join(",") + "{display:none!important;}";
    (document.head || document.documentElement).appendChild(style);
  } catch (e) { /* never break the page */ }
})();
