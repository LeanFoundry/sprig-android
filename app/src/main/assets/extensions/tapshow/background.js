"use strict";
// Relays taps from content scripts to the app. Only the visible tab can receive taps.
browser.runtime.onMessage.addListener((message) => {
  if (message && message.type === "tap") {
    browser.runtime.sendNativeMessage("sprig", { type: "toggleToolbar", url: message.url });
  }
});
