/*
 * settleup engine (browser + Node). A line-for-line port of the Python
 * package in src/settleup: integer cents, largest-remainder splits,
 * exact bitmask DP and greedy settlement. Results match the Python CLI.
 */
(function (root) {
  "use strict";

  const EXACT_LIMIT = 16;

  // Python's sorted() compares strings by code point; so does `<` in JS.
  const cmp = (a, b) => (a < b ? -1 : a > b ? 1 : 0);

  function parseAmount(text) {
    const raw = String(text).trim();
    if (raw.includes(",")) {
      throw new Error(`'${text}' contains a comma; use '.' as the decimal point`);
    }
    if (/^-\s*\d/.test(raw)) {
      throw new Error(`'${text}' is negative; amounts must be zero or more`);
    }
    const match = /^(\d*)(?:\.(\d*))?$/.exec(raw);
    if (!raw || !match || (match[1] === "" && !match[2])) {
      throw new Error(`'${text}' is not a valid amount`);
    }
    const whole = match[1] || "0";
    const frac = match[2] || "";
    if (frac.length > 2) throw new Error(`'${text}' has more than 2 decimal places`);
    if (whole.replace(/^0+/, "").length > 11) throw new Error(`'${text}' is too large`);
    return Number(whole) * 100 + Number((frac + "00").slice(0, 2));
  }

  function formatCents(cents, signed = false) {
    const sign = cents < 0 ? "-" : signed && cents > 0 ? "+" : "";
    const abs = Math.abs(cents);
    const whole = Math.floor(abs / 100).toLocaleString("en-US");
    return `${sign}${whole}.${String(abs % 100).padStart(2, "0")}`;
  }

  /** entries: [[name, weight], ...] in listed order -> Map name -> cents */
  function splitWeighted(amount, entries) {
    if (!entries.length) throw new Error("cannot split between zero participants");
    const total = entries.reduce((s, [, w]) => s + w, 0);
    const shares = new Map();
    const remainders = [];
    entries.forEach(([name, weight], index) => {
      const product = amount * weight;
      const quotient = Math.floor(product / total);
      shares.set(name, quotient);
      remainders.push([product - quotient * total, index, name]);
    });
    let leftover = amount - [...shares.values()].reduce((s, v) => s + v, 0);
    remainders.sort((a, b) => b[0] - a[0] || a[1] - b[1]);
    for (let k = 0; k < leftover; k++) {
      const name = remainders[k][2];
      shares.set(name, shares.get(name) + 1);
    }
    return shares;
  }

  function parseSplit(spec, amount) {
    const items = spec.split(";").map((s) => s.trim()).filter(Boolean);
    if (!items.length) throw new Error("Split between lists nobody");
    const exact = new Map();
    const weights = new Map();
    const checkName = (name) => {
      if (!name) throw new Error("a participant name is empty");
      if (exact.has(name) || weights.has(name)) throw new Error(`'${name}' is listed twice`);
      return name;
    };
    for (const item of items) {
      if (item.includes("=")) {
        const [name, value] = item.split(/=(.*)/s).map((p) => (p || "").trim());
        let cents;
        try {
          cents = parseAmount(value);
        } catch (e) {
          throw new Error(`share for '${name}': ${e.message}`);
        }
        exact.set(checkName(name), cents);
      } else if (item.includes("*")) {
        const [name, value] = item.split(/\*(.*)/s).map((p) => (p || "").trim());
        if (!/^\d+$/.test(value) || Number(value) === 0) {
          throw new Error(`weight for '${name}' must be a positive whole number, got '${value}'`);
        }
        weights.set(checkName(name), Number(value));
      } else {
        weights.set(checkName(item), 1);
      }
    }
    if (exact.size && weights.size) {
      throw new Error("can't mix exact amounts (Name=12.00) with equal or weighted shares in one row");
    }
    if (exact.size) {
      const sum = [...exact.values()].reduce((s, v) => s + v, 0);
      if (sum !== amount) {
        throw new Error(
          `exact shares add up to ${formatCents(sum)}, but the amount is ${formatCents(amount)}`
        );
      }
      return exact;
    }
    return splitWeighted(amount, [...weights.entries()]);
  }

  /**
   * rows: [{description, paid_by, amount, split_between}] (strings)
   * -> {expenses, errors: [{index, message}]}
   * Bad rows are reported and left out; the rest still settle.
   */
  function parseRows(rows) {
    const expenses = [];
    const errors = [];
    const spellings = new Map();
    rows.forEach((row, index) => {
      try {
        const field = (key, label) => {
          const value = String(row[key] ?? "").trim();
          if (!value) throw new Error(`${label} is empty`);
          return value;
        };
        const description = field("description", "Description");
        const paidBy = field("paid_by", "Paid by");
        let amount;
        try {
          amount = parseAmount(field("amount", "Amount"));
        } catch (e) {
          throw new Error(e.message.endsWith("is empty") ? e.message : `amount ${e.message}`);
        }
        const shares = parseSplit(field("split_between", "Split between"), amount);
        for (const name of [paidBy, ...shares.keys()]) {
          const key = name.toLocaleLowerCase();
          const known = spellings.get(key);
          if (known === undefined) spellings.set(key, name);
          else if (known !== name) {
            throw new Error(`'${name}' looks like a typo of '${known}' (names are case-sensitive)`);
          }
        }
        expenses.push({ description, paidBy, amount, shares, index });
      } catch (e) {
        errors.push({ index, message: e.message });
      }
    });
    return { expenses, errors };
  }

  function computeBalances(expenses) {
    const balances = new Map();
    const add = (name, v) => balances.set(name, (balances.get(name) || 0) + v);
    for (const e of expenses) {
      add(e.paidBy, e.amount);
      for (const [name, share] of e.shares) add(name, -share);
    }
    return new Map([...balances.entries()].sort((a, b) => cmp(a[0], b[0])));
  }

  function countPairwiseDebts(expenses) {
    const owed = new Map();
    for (const e of expenses) {
      for (const [person, share] of e.shares) {
        if (person === e.paidBy || share === 0) continue;
        const [a, b] = [person, e.paidBy].sort(cmp);
        const key = JSON.stringify([a, b]);
        owed.set(key, (owed.get(key) || 0) + (person === a ? share : -share));
      }
    }
    return [...owed.values()].filter((v) => v !== 0).length;
  }

  function greedy(entries) {
    const creditors = entries.filter(([, v]) => v > 0).map(([name, v]) => ({ name, v }));
    const debtors = entries.filter(([, v]) => v < 0).map(([name, v]) => ({ name, v: -v }));
    // Same choice as the Python heaps: largest amount first, then name.
    const pick = (list) => {
      let best = 0;
      for (let i = 1; i < list.length; i++) {
        const a = list[i], b = list[best];
        if (a.v > b.v || (a.v === b.v && a.name < b.name)) best = i;
      }
      return list.splice(best, 1)[0];
    };
    const transfers = [];
    while (creditors.length && debtors.length) {
      const c = pick(creditors);
      const d = pick(debtors);
      const amount = Math.min(c.v, d.v);
      transfers.push({ debtor: d.name, creditor: c.name, amount });
      if (c.v > amount) creditors.push({ name: c.name, v: c.v - amount });
      if (d.v > amount) debtors.push({ name: d.name, v: d.v - amount });
    }
    return transfers;
  }

  function exact(entries) {
    const sorted = [...entries].sort((a, b) => cmp(a[0], b[0]));
    const names = sorted.map(([n]) => n);
    const values = sorted.map(([, v]) => v);
    const n = names.length;
    if (!n) return { transfers: [], groups: [] };

    const size = 1 << n;
    const sums = new Float64Array(size);
    for (let mask = 1; mask < size; mask++) {
      const low = mask & -mask;
      sums[mask] = sums[mask ^ low] + values[31 - Math.clz32(low)];
    }
    const groups = new Int8Array(size);
    const via = new Int32Array(size);
    for (let mask = 1; mask < size; mask++) {
      let best = -1, bestBit = 0;
      for (let rest = mask; rest; ) {
        const bit = rest & -rest;
        if (groups[mask ^ bit] > best) {
          best = groups[mask ^ bit];
          bestBit = bit;
        }
        rest ^= bit;
      }
      groups[mask] = best + (sums[mask] === 0 ? 1 : 0);
      via[mask] = bestBit;
    }

    const cuts = [];
    for (let mask = size - 1; mask; mask ^= via[mask]) {
      if (sums[mask] === 0) cuts.push(mask);
    }
    cuts.push(0);

    const transfers = [];
    const groupList = [];
    for (let k = 0; k + 1 < cuts.length; k++) {
      const group = cuts[k] ^ cuts[k + 1];
      const members = [];
      for (let i = 0; i < n; i++) if ((group >> i) & 1) members.push([names[i], values[i]]);
      const groupTransfers = greedy(members);
      transfers.push(...groupTransfers);
      groupList.push({ members: members.map(([m]) => m), transfers: groupTransfers });
    }
    return { transfers, groups: groupList };
  }

  const sortTransfers = (list) =>
    [...list].sort((a, b) => cmp(a.debtor, b.debtor) || cmp(a.creditor, b.creditor) || a.amount - b.amount);

  /** balances: Map name -> cents. strategy: "auto" | "exact" | "greedy" */
  function settle(balances, strategy = "auto") {
    const entries = [...balances.entries()].filter(([, v]) => v !== 0);
    const total = entries.reduce((s, [, v]) => s + v, 0);
    if (total !== 0) throw new Error(`balances must sum to zero, got ${total} cents`);
    const used =
      strategy === "greedy" || (strategy === "auto" && entries.length > EXACT_LIMIT) ? "greedy" : "exact";
    if (used === "greedy") {
      return { used, transfers: sortTransfers(greedy(entries)), groups: null };
    }
    const result = exact(entries);
    result.groups.forEach((g) => (g.transfers = sortTransfers(g.transfers)));
    return { used, transfers: sortTransfers(result.transfers), groups: result.groups };
  }

  /** Minimal RFC 4180 CSV reader -> array of rows (arrays of strings). */
  function parseCsv(text) {
    const rows = [];
    let row = [], field = "", quoted = false;
    text = text.replace(/^﻿/, "");
    for (let i = 0; i < text.length; i++) {
      const ch = text[i];
      if (quoted) {
        if (ch === '"' && text[i + 1] === '"') { field += '"'; i++; }
        else if (ch === '"') quoted = false;
        else field += ch;
      } else if (ch === '"') quoted = true;
      else if (ch === ",") { row.push(field); field = ""; }
      else if (ch === "\n" || ch === "\r") {
        if (ch === "\r" && text[i + 1] === "\n") i++;
        row.push(field); rows.push(row); row = []; field = "";
      } else field += ch;
    }
    if (field || row.length) { row.push(field); rows.push(row); }
    return rows.filter((r) => r.some((c) => c.trim() !== ""));
  }

  const COLUMNS = ["description", "paid_by", "amount", "split_between"];

  /** CSV text -> rows for parseRows. Throws on a bad header. */
  function rowsFromCsv(text) {
    const table = parseCsv(text);
    if (!table.length) throw new Error("The CSV is empty. It needs a header row.");
    const header = table[0].map((h) => h.trim().toLowerCase());
    const missing = COLUMNS.filter((c) => !header.includes(c));
    if (missing.length) throw new Error(`The CSV is missing column(s): ${missing.join(", ")}`);
    return table.slice(1).map((cells) => {
      const row = {};
      COLUMNS.forEach((c) => (row[c] = (cells[header.indexOf(c)] || "").trim()));
      return row;
    });
  }

  function rowsToCsv(rows) {
    const quote = (v) => (/[",\n\r]/.test(v) ? `"${v.replace(/"/g, '""')}"` : v);
    return [COLUMNS.join(","), ...rows.map((r) => COLUMNS.map((c) => quote(String(r[c] ?? ""))).join(","))].join("\n") + "\n";
  }

  const api = {
    EXACT_LIMIT, parseAmount, formatCents, splitWeighted, parseRows, computeBalances,
    countPairwiseDebts, settle, parseCsv, rowsFromCsv, rowsToCsv,
  };
  if (typeof module !== "undefined" && module.exports) module.exports = api;
  else root.SettleUp = api;
})(typeof self !== "undefined" ? self : this);
