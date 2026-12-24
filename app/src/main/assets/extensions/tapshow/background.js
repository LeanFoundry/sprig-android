"use strict";
// Relays taps and sent messages from content scripts to the app. Only the visible tab can receive taps.
browser.runtime.onMessage.addListener((message) => {
  if (message && message.type === "tap") {
    browser.runtime.sendNativeMessage("sprig", { type: "toggleToolbar", url: message.url });
  } else if (message && message.type === "sent") {
    browser.runtime.sendNativeMessage("sprig", { type: "hideKeyboard" });
  }
});
