"use strict";
// Reports when a message was sent from a text box, so the app can hide the keyboard: chat pages empty the box but
// keep it focused, which keeps the keyboard up. "Sent" = the box empties right after a button tap or Enter.
(() => {
  const CHECK_MS = 100;
  const CHECKS = 20;
  const BUTTON = "button, [role=button], input[type=submit], input[type=image]";
  // Search boxes have a clear button that also empties the box; the user goes on typing after that.
  const SEARCH = "[type=search], [role=searchbox], [role=combobox], [role=search], [enterkeyhint=search]";

  let timer = 0;

  /** The focused multi-line text box, also inside open shadow roots. Single-line fields are not message boxes. */
  function messageBox() {
    let el = document.activeElement;
    while (el && el.shadowRoot && el.shadowRoot.activeElement) el = el.shadowRoot.activeElement;
    if (!el || !(el.tagName === "TEXTAREA" || el.isContentEditable) || el.closest(SEARCH)) return null;
    return el;
  }

  function isEmpty(box) {
    const text = box.tagName === "TEXTAREA" ? box.value : box.textContent;
    return text.replace(/[\s\u200B\uFEFF]/g, "") === "";
  }

  /** Runs before the page handles the event, while the box still has its text. */
  function watch() {
    const box = messageBox();
    if (!box || isEmpty(box)) return;
    clearInterval(timer);
    let left = CHECKS;
    timer = setInterval(() => {
      // A page may also replace the box, e.g. when the first message opens a new chat.
      if (!box.isConnected || isEmpty(box)) {
        clearInterval(timer);
        browser.runtime.sendMessage({ type: "sent" }).catch(() => {});
      } else if (--left === 0) {
        clearInterval(timer);
      }
    }, CHECK_MS);
  }

  window.addEventListener("click", (e) => {
    const target = e.composedPath()[0];
    if (e.isTrusted && target.closest && target.closest(BUTTON)) watch();
  }, { capture: true, passive: true });

  window.addEventListener("keydown", (e) => {
    if (e.isTrusted && e.key === "Enter" && !e.shiftKey && !e.isComposing) watch();
  }, { capture: true, passive: true });

  // A box the user empties by deleting was not sent.
  window.addEventListener("beforeinput", (e) => {
    if (e.isTrusted && e.inputType.startsWith("delete")) clearInterval(timer);
  }, { capture: true, passive: true });
})();
