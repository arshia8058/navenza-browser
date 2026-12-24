"use strict";
// Navenza Shield: real network blocking via blocking webRequest.
// Filter lists are downloaded from their publishers and only the domain-rule
// subset we can enforce honestly is compiled. Cosmetic rules are not claimed.
const LISTS = [
  "https://easylist.to/easylist/easylist.txt",
  "https://easylist.to/easylist/easyprivacy.txt"
];
let blockedDomains = new Set();
let exceptionDomains = new Set();
let whitelist = new Set();
let blockedTotal = 0;
let ruleCount = 0;
let lastUpdated = 0;
let lastError = null;

function parseList(text) {
  for (const raw of text.split("\n")) {
    const line = raw.trim();
    if (!line || line.startsWith("!") || line.startsWith("[")) continue;
    if (line.includes("##") || line.includes("#@#")) continue; // cosmetic: not enforced
    let exception = false;
    let rule = line;
    if (rule.startsWith("@@")) { exception = true; rule = rule.slice(2); }
    if (!rule.startsWith("||")) continue;
    let rest = rule.slice(2);
    const end = rest.search(/[\^\/$*]/);
    if (end >= 0) rest = rest.slice(0, end);
    const domain = rest.toLowerCase().replace(/^\*\./, "");
    if (!/^[a-z0-9.-]+\.[a-z]{2,}$/.test(domain)) continue;
    (exception ? exceptionDomains : blockedDomains).add(domain);
  }
}

async function updateLists() {
  const nextBlocked = new Set();
  const nextExceptions = new Set();
  const keepBlocked = blockedDomains, keepExceptions = exceptionDomains;
  blockedDomains = nextBlocked; exceptionDomains = nextExceptions;
  try {
    for (const url of LISTS) {
      const res = await fetch(url, { cache: "no-store" });
      if (!res.ok) throw new Error(url + " HTTP " + res.status);
      parseList(await res.text());
    }
    ruleCount = blockedDomains.size;
    lastUpdated = Date.now();
    lastError = null;
  } catch (e) {
    blockedDomains = keepBlocked; exceptionDomains = keepExceptions;
    ruleCount = blockedDomains.size;
    lastError = String(e && e.message || e);
  }
  await browser.storage.local.set({
    shieldStats: { blockedTotal, ruleCount, lastUpdated, lastError }
  });
}

function hostMatches(host, set) {
  let h = host.toLowerCase();
  while (h.includes(".")) {
    if (set.has(h)) return true;
    h = h.slice(h.indexOf(".") + 1);
  }
  return false;
}

browser.webRequest.onBeforeRequest.addListener(
  (details) => {
    if (details.type === "main_frame") return {};
    let url;
    try { url = new URL(details.url); } catch (e) { return {}; }
    if (details.originUrl) {
      try {
        const originHost = new URL(details.originUrl).hostname;
        if (hostMatches(originHost, whitelist)) return {};
      } catch (e) { /* ignore */ }
    }
    if (hostMatches(url.hostname, exceptionDomains)) return {};
    if (hostMatches(url.hostname, blockedDomains)) {
      blockedTotal++;
      if (blockedTotal % 20 === 0) {
        browser.storage.local.set({
          shieldStats: { blockedTotal, ruleCount, lastUpdated, lastError }
        });
      }
      return { cancel: true };
    }
    return {};
  },
  { urls: ["<all_urls>"] },
  ["blocking"]
);

async function init() {
  const stored = await browser.storage.local.get(["shieldWhitelist", "shieldStats"]);
  whitelist = new Set(stored.shieldWhitelist || []);
  if (stored.shieldStats) blockedTotal = stored.shieldStats.blockedTotal || 0;
  await updateLists();
  browser.alarms.create("shield-update", { periodInMinutes: 24 * 60 });
}
browser.alarms.onAlarm.addListener((a) => { if (a.name === "shield-update") updateLists(); });
browser.storage.onChanged.addListener((changes) => {
  if (changes.shieldWhitelist) whitelist = new Set(changes.shieldWhitelist.newValue || []);
});
init();
