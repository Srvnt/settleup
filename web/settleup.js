(function (root) {
  "use strict";

  const EXACT_LIMIT = 16;
  const COLUMNS = ["description", "paid_by", "amount", "split_between"];

  const cmp = (a, b) => (a < b ? -1 : a > b ? 1 : 0);
  const sum = (values) => values.reduce((s, v) => s + v, 0);

  function parseAmount(text) {
    const raw = String(text).trim();
    if (raw.includes(",")) throw new Error(`'${text}' contains a comma; use '.' as the decimal point`);
    if (/^-\s*\d/.test(raw)) throw new Error(`'${text}' is negative; amounts must be zero or more`);
    const match = /^(\d*)(?:\.(\d*))?$/.exec(raw);
    if (!match || (!match[1] && !match[2])) throw new Error(`'${text}' is not a valid amount`);
    const [, whole = "", frac = ""] = match;
    if (frac.length > 2) throw new Error(`'${text}' has more than 2 decimal places`);
    if (whole.replace(/^0+/, "").length > 11) throw new Error(`'${text}' is too large`);
    return Number(whole || "0") * 100 + Number(frac.padEnd(2, "0"));
  }

  function formatCents(cents, signed = false) {
    const sign = cents < 0 ? "-" : signed && cents > 0 ? "+" : "";
    const abs = Math.abs(cents);
    return `${sign}${Math.floor(abs / 100).toLocaleString("en-US")}.${String(abs % 100).padStart(2, "0")}`;
  }

  function splitWeighted(amount, entries) {
    if (!entries.length) throw new Error("cannot split between zero participants");
    const total = sum(entries.map(([, w]) => w));
    const shares = new Map();
    const remainders = entries.map(([name, weight], index) => {
      const product = amount * weight;
      const quotient = Math.floor(product / total);
      shares.set(name, quotient);
      return [product - quotient * total, index, name];
    });
    remainders.sort((a, b) => b[0] - a[0] || a[1] - b[1]);
    const leftover = amount - sum([...shares.values()]);
    for (const [, , name] of remainders.slice(0, leftover)) shares.set(name, shares.get(name) + 1);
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
    const split = (item, sep) => {
      const at = item.indexOf(sep);
      return at < 0 ? [item, null] : [item.slice(0, at).trim(), item.slice(at + 1).trim()];
    };
    for (const item of items) {
      if (item.includes("=")) {
        const [name, value] = split(item, "=");
        let cents;
        try {
          cents = parseAmount(value);
        } catch (e) {
          throw new Error(`share for '${name}': ${e.message}`);
        }
        exact.set(checkName(name), cents);
      } else {
        const [name, value] = split(item, "*");
        if (value !== null && (!/^\d+$/.test(value) || Number(value) === 0)) {
          throw new Error(`weight for '${name}' must be a positive whole number, got '${value}'`);
        }
        weights.set(checkName(name), value === null ? 1 : Number(value));
      }
    }
    if (exact.size && weights.size) {
      throw new Error("can't mix exact amounts (Name=12.00) with equal or weighted shares in one row");
    }
    if (!exact.size) return splitWeighted(amount, [...weights]);
    const total = sum([...exact.values()]);
    if (total !== amount) {
      throw new Error(`exact shares add up to ${formatCents(total)}, but the amount is ${formatCents(amount)}`);
    }
    return exact;
  }

  function parseRow(row) {
    const field = (key, label) => {
      const value = String(row[key] ?? "").trim();
      if (!value) throw new Error(`${label} is empty`);
      return value;
    };
    const description = field("description", "Description");
    const paidBy = field("paid_by", "Paid by");
    const amountText = field("amount", "Amount");
    let amount;
    try {
      amount = parseAmount(amountText);
    } catch (e) {
      throw new Error(`amount ${e.message}`);
    }
    return { description, paidBy, amount, shares: parseSplit(field("split_between", "Split between"), amount) };
  }

  function parseRows(rows) {
    const expenses = [];
    const errors = [];
    const spellings = new Map();
    rows.forEach((row, index) => {
      try {
        const expense = parseRow(row);
        for (const name of [expense.paidBy, ...expense.shares.keys()]) {
          const key = name.toLocaleLowerCase();
          if (!spellings.has(key)) spellings.set(key, name);
          else if (spellings.get(key) !== name) {
            throw new Error(`'${name}' looks like a typo of '${spellings.get(key)}' (names are case-sensitive)`);
          }
        }
        expenses.push({ ...expense, index });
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
    return new Map([...balances].sort((a, b) => cmp(a[0], b[0])));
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
    return [...owed.values()].filter(Boolean).length;
  }

  function takeLargest(list) {
    let best = 0;
    list.forEach((item, i) => {
      if (item.v > list[best].v || (item.v === list[best].v && item.name < list[best].name)) best = i;
    });
    return list.splice(best, 1)[0];
  }

  function greedy(entries) {
    const creditors = entries.filter(([, v]) => v > 0).map(([name, v]) => ({ name, v }));
    const debtors = entries.filter(([, v]) => v < 0).map(([name, v]) => ({ name, v: -v }));
    const transfers = [];
    while (creditors.length && debtors.length) {
      const c = takeLargest(creditors);
      const d = takeLargest(debtors);
      const amount = Math.min(c.v, d.v);
      transfers.push({ debtor: d.name, creditor: c.name, amount });
      if (c.v > amount) creditors.push({ name: c.name, v: c.v - amount });
      if (d.v > amount) debtors.push({ name: d.name, v: d.v - amount });
    }
    return transfers;
  }

  function exactGroups(entries) {
    const sorted = [...entries].sort((a, b) => cmp(a[0], b[0]));
    const n = sorted.length;
    const size = 1 << n;
    const sums = new Float64Array(size);
    for (let mask = 1; mask < size; mask++) {
      const low = mask & -mask;
      sums[mask] = sums[mask ^ low] + sorted[31 - Math.clz32(low)][1];
    }
    const groups = new Int8Array(size);
    const via = new Int32Array(size);
    for (let mask = 1; mask < size; mask++) {
      let best = -1;
      for (let rest = mask; rest; rest &= rest - 1) {
        const bit = rest & -rest;
        if (groups[mask ^ bit] > best) {
          best = groups[mask ^ bit];
          via[mask] = bit;
        }
      }
      groups[mask] = best + (sums[mask] === 0 ? 1 : 0);
    }
    const cuts = [];
    for (let mask = size - 1; mask; mask ^= via[mask]) if (sums[mask] === 0) cuts.push(mask);
    cuts.push(0);
    return cuts.slice(1).map((inner, k) => {
      const group = cuts[k] ^ inner;
      const members = sorted.filter((_, i) => (group >> i) & 1);
      return { members: members.map(([name]) => name), transfers: sortTransfers(greedy(members)) };
    });
  }

  const sortTransfers = (list) =>
    [...list].sort((a, b) => cmp(a.debtor, b.debtor) || cmp(a.creditor, b.creditor) || a.amount - b.amount);

  function settle(balances, strategy = "auto") {
    const entries = [...balances].filter(([, v]) => v !== 0);
    const total = sum(entries.map(([, v]) => v));
    if (total !== 0) throw new Error(`balances must sum to zero, got ${total} cents`);
    const useGreedy = strategy === "greedy" || (strategy === "auto" && entries.length > EXACT_LIMIT);
    if (useGreedy) return { used: "greedy", transfers: sortTransfers(greedy(entries)), groups: null };
    const groups = exactGroups(entries);
    return { used: "exact", transfers: sortTransfers(groups.flatMap((g) => g.transfers)), groups };
  }

  function parseCsv(text) {
    const rows = [];
    let row = [];
    let field = "";
    let quoted = false;
    const endField = () => { row.push(field); field = ""; };
    const endRow = () => { endField(); rows.push(row); row = []; };
    text = text.replace(/^﻿/, "");
    for (let i = 0; i < text.length; i++) {
      const ch = text[i];
      if (quoted) {
        if (ch === '"' && text[i + 1] === '"') { field += '"'; i++; }
        else if (ch === '"') quoted = false;
        else field += ch;
      } else if (ch === '"') quoted = true;
      else if (ch === ",") endField();
      else if (ch === "\n" || ch === "\r") {
        if (ch === "\r" && text[i + 1] === "\n") i++;
        endRow();
      } else field += ch;
    }
    if (field || row.length) endRow();
    return rows.filter((r) => r.some((c) => c.trim() !== ""));
  }

  function rowsFromCsv(text) {
    const [head, ...body] = parseCsv(text);
    if (!head) throw new Error("The CSV is empty. It needs a header row.");
    const header = head.map((h) => h.trim().toLowerCase());
    const missing = COLUMNS.filter((c) => !header.includes(c));
    if (missing.length) throw new Error(`The CSV is missing column(s): ${missing.join(", ")}`);
    return body.map((cells) => Object.fromEntries(COLUMNS.map((c) => [c, (cells[header.indexOf(c)] || "").trim()])));
  }

  function rowsToCsv(rows) {
    const quote = (v) => (/[",\n\r]/.test(v) ? `"${v.replace(/"/g, '""')}"` : v);
    const lines = rows.map((r) => COLUMNS.map((c) => quote(String(r[c] ?? ""))).join(","));
    return [COLUMNS.join(","), ...lines].join("\n") + "\n";
  }

  const api = {
    EXACT_LIMIT, parseAmount, formatCents, splitWeighted, parseRows, computeBalances,
    countPairwiseDebts, settle, parseCsv, rowsFromCsv, rowsToCsv,
  };
  if (typeof module !== "undefined" && module.exports) module.exports = api;
  else root.SettleUp = api;
})(typeof self !== "undefined" ? self : this);
