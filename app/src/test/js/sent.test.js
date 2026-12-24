"use strict";
// Run: node --test app/src/test/js/sent.test.js
const test = require("node:test");
const assert = require("node:assert");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

const source = fs.readFileSync(
  path.join(__dirname, "../../main/assets/extensions/tapshow/sent.js"), "utf8");

/** Loads sent.js into a fake page with [box] focused. */
function load(t, box) {
  t.mock.timers.enable({ apis: ["setInterval"] });
  const listeners = {};
  const sent = [];
  vm.runInNewContext(source, {
    window: { addEventListener: (type, fn) => { listeners[type] = fn; } },
    document: { activeElement: box },
    browser: { runtime: { sendMessage: (m) => { sent.push(m.type); return Promise.resolve(); } } },
    setInterval: globalThis.setInterval,
    clearInterval: globalThis.clearInterval
  });
  const button = { closest: () => button };
  const plain = { closest: () => null };
  return {
    sent,
    tapButton: () => listeners.click({ isTrusted: true, composedPath: () => [button] }),
    tapPage: () => listeners.click({ isTrusted: true, composedPath: () => [plain] }),
    enter: (extra) => listeners.keydown({ isTrusted: true, key: "Enter", ...extra }),
    backspace: () => listeners.beforeinput({ isTrusted: true, inputType: "deleteContentBackward" }),
    wait: (ms) => t.mock.timers.tick(ms)
  };
}
const textarea = (value, search = false) =>
  ({ tagName: "TEXTAREA", value, isConnected: true, closest: () => (search ? {} : null) });
const editable = (textContent) =>
  ({ tagName: "DIV", isContentEditable: true, textContent, isConnected: true, closest: () => null });

test("a button that empties the box counts as sent, once", (t) => {
  const box = editable("hello");
  const page = load(t, box);
  page.tapButton();
  page.wait(300);
  assert.deepStrictEqual(page.sent, []);
  box.textContent = "\n";
  page.wait(3000);
  assert.deepStrictEqual(page.sent, ["sent"]);
});

test("Enter that empties the box counts as sent, Shift+Enter does not", (t) => {
  const box = textarea("hello");
  const page = load(t, box);
  page.enter({ shiftKey: true });
  box.value = "";
  page.wait(3000);
  assert.deepStrictEqual(page.sent, []);
  box.value = "hello";
  page.enter();
  box.value = "";
  page.wait(100);
  assert.deepStrictEqual(page.sent, ["sent"]);
});

test("a box the page replaces counts as sent", (t) => {
  const box = editable("hello");
  const page = load(t, box);
  page.tapButton();
  box.isConnected = false;
  page.wait(100);
  assert.deepStrictEqual(page.sent, ["sent"]);
});

test("a button that keeps the text is not a send", (t) => {
  const box = editable("hello");
  const page = load(t, box);
  page.tapButton();
  page.wait(5000);
  box.textContent = "";
  page.wait(5000);
  assert.deepStrictEqual(page.sent, []);
});

const ignored = {
  "an empty box": [editable(""), (p) => p.tapButton()],
  "a tap beside the buttons": [textarea("hello"), (p) => p.tapPage()],
  "text the user deletes": [textarea("hello"), (p) => { p.tapButton(); p.backspace(); }],
  "a search box": [textarea("hello", true), (p) => p.tapButton()],
  "a single-line field": [{ ...textarea("hello"), tagName: "INPUT" }, (p) => p.tapButton()]
};
for (const [name, [box, act]] of Object.entries(ignored)) {
  test(`${name} is ignored`, (t) => {
    const page = load(t, box);
    act(page);
    box.value = box.textContent = "";
    page.wait(3000);
    assert.deepStrictEqual(page.sent, []);
  });
}
