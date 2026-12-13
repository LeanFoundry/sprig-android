"use strict";
// Detects taps on non-interactive parts of the page. Rules: local/android-browser-plan.html, "Tap to show".
(() => {
  const DRAG_PX = 10;
  const SETTLE_MS = 250;
  const INTERACTIVE_TAGS = new Set([
    "A", "BUTTON", "INPUT", "SELECT", "TEXTAREA", "LABEL", "SUMMARY", "VIDEO", "AUDIO", "CANVAS", "IFRAME",
    "OPTION", "EMBED", "OBJECT", "svg"
  ]);
  const INTERACTIVE_ROLES = new Set([
    "button", "link", "tab", "menuitem", "checkbox", "switch", "slider", "option", "radio", "textbox",
    "combobox", "menuitemcheckbox", "menuitemradio", "treeitem", "gridcell", "spinbutton", "scrollbar"
  ]);

  let down = null;

  function isInteractive(start) {
    for (let el = start; el && el.nodeType === 1; el = el.parentElement || (el.getRootNode() && el.getRootNode().host)) {
      if (INTERACTIVE_TAGS.has(el.tagName) || INTERACTIVE_TAGS.has(el.tagName.toUpperCase())) {
        // An inline svg icon is only interactive when something around it is; keep walking for svg.
        if (el.tagName !== "svg") return true;
      }
      if (el.isContentEditable) return true;
      const role = el.getAttribute("role");
      if (role && INTERACTIVE_ROLES.has(role)) return true;
      if (el.hasAttribute("onclick") || el.hasAttribute("tabindex") && el.getAttribute("tabindex") !== "-1") return true;
      if (el.tagName === "MAP" || el.tagName === "AREA") return true;
      try {
        if (getComputedStyle(el).cursor === "pointer") return true;
      } catch (e) { /* detached */ }
      if (el === document.body || el === document.documentElement) break;
    }
    return false;
  }

  window.addEventListener("pointerdown", (e) => {
    down = e.isPrimary ? { x: e.clientX, y: e.clientY, t: e.timeStamp } : null;
  }, { capture: true, passive: true });

  window.addEventListener("click", (e) => {
    const start = down;
    down = null;
    if (!e.isTrusted || e.defaultPrevented || e.button !== 0) return;
    if (start && Math.hypot(e.clientX - start.x, e.clientY - start.y) > DRAG_PX) return;
    const sel = window.getSelection && window.getSelection();
    if (sel && !sel.isCollapsed && String(sel).length > 0) return;
    const target = e.composedPath ? e.composedPath()[0] : e.target;
    if (!target || target.nodeType !== 1 && !(target.parentElement)) return;
    const el = target.nodeType === 1 ? target : target.parentElement;
    if (isInteractive(el)) return;

    // Watch whether a page script reacts to the tap before deciding.
    const url = location.href;
    const focused = document.activeElement;
    let mutated = false;
    const scope = (el.closest && el.closest("section,article,main,div")) || el;
    const observer = new MutationObserver((records) => {
      for (const r of records) {
        if (r.type === "attributes" && r.attributeName === "style" && r.target === document.documentElement) continue;
        mutated = true;
        break;
      }
    });
    try {
      observer.observe(scope, { subtree: true, childList: true, attributes: true, characterData: true });
      if (scope !== document.body && document.body) observer.observe(document.body, { childList: true });
    } catch (err) { /* ignore */ }

    setTimeout(() => {
      observer.disconnect();
      if (mutated || location.href !== url || document.activeElement !== focused) return;
      browser.runtime.sendMessage({ type: "tap", url: url }).catch(() => {});
    }, SETTLE_MS);
  }, false);
})();
