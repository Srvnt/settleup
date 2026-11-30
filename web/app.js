(() => {
  "use strict";

  const S = window.SettleUp;
  const $ = (id) => document.getElementById(id);
  const esc = (s) => String(s).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
  const plural = (n, one, many) => `${n} ${n === 1 ? one : many}`;
  const money = (cents) => `<span class="num">${S.formatCents(cents)}</span>`;

  const STORE = "settleup:draft:v1";
  const CONFIG = {
    supabaseUrl: "https://eeothatnzyrjtunxwsnd.supabase.co",
    supabaseKey: "sb_publishable_f_D5Aa_1rLisp3bTU_uImA_Xw4fFGPK",
    productionApi: "https://settleup-api-izza.onrender.com",
    contact: ["petri.malmstrom", "gmail.com"].join("@"),
  };
  const DEMO_MAILTO = `mailto:${CONFIG.contact}?subject=${encodeURIComponent("settleup: full demo request")}` +
    `&body=${encodeURIComponent("Hi Petri,\n\nI'd like to try the full settleup demo with sign-in and saved trips. Could you start the backend?\n\nThanks,\n")}`;

  const EXAMPLES = {
    flat: [
      ["Internet (October)", "Aino", "150.00", "Aino;Ben;Chloe;Dev;Emil"],
      ["Cleaning supplies", "Dev", "150.00", "Aino;Ben;Chloe;Dev;Emil"],
      ["Concert ticket", "Aino", "30.00", "Ben"],
      ["Pizza night", "Emil", "40.00", "Chloe;Emil"],
    ],
    ski: [
      ["Cabin rental (4 nights)", "Aino", "960.00", "Aino;Ben;Chloe;Dev;Emil;Fatima"],
      ["Groceries", "Ben", "142.37", "Aino;Ben;Chloe;Dev;Emil;Fatima"],
      ["Fuel, car 1", "Chloe", "86.40", "Aino;Chloe;Dev"],
      ["Fuel, car 2", "Emil", "91.10", "Ben;Emil;Fatima"],
      ["Lift passes", "Dev", "624.00", "Aino=104;Ben=104;Chloe=104;Dev=104;Emil=104;Fatima=104"],
      ["Ski rental", "Fatima", "210.00", "Ben;Chloe;Fatima"],
      ["Dinner at the lodge", "Ben", "318.60", "Aino;Ben*2;Chloe;Dev;Emil;Fatima*2"],
      ["Sauna booking", "Aino", "75.00", "Aino;Chloe;Emil"],
      ["Breakfast run", "Chloe", "48.25", "Aino;Ben;Chloe;Dev;Emil;Fatima"],
      ["Parking", "Dev", "36.00", "Chloe;Dev"],
      ["Coffee and pulla", "Ben", "5.96", "Aino;Ben"],
    ],
  };
  const row = (description = "", paid_by = "", amount = "", split_between = "") => ({ description, paid_by, amount, split_between });
  const exampleRows = (key) => (EXAMPLES[key] || [[]]).map((r) => row(...r));
  const isFilled = (r) => Object.values(r).some((v) => String(v).trim());

  const state = {
    rows: exampleRows("flat"), strategy: "exact", currency: "EUR", example: "flat",
    trip: null, tripName: "", dirty: false,
  };
  try {
    const saved = JSON.parse(localStorage.getItem(STORE) || "null");
    if (saved && Array.isArray(saved.rows) && saved.rows.length) Object.assign(state, saved);
  } catch (_) {}
  const save = () => { try { localStorage.setItem(STORE, JSON.stringify(state)); } catch (_) {} };

  function copyText(button, text, fallback) {
    const label = button.textContent;
    const flash = (message) => { button.textContent = message; setTimeout(() => (button.textContent = label), 1600); };
    const onFail = () => flash(fallback());
    if (navigator.clipboard && navigator.clipboard.writeText) navigator.clipboard.writeText(text).then(() => flash("Copied"), onFail);
    else onFail();
  }

  function loadDocument({ rows, trip = null, tripName = "", currency = state.currency, example = "", dirty = false }) {
    Object.assign(state, { rows: rows.length ? rows : [row()], trip, tripName, currency, example, dirty });
    $("trip-name").value = tripName;
    $("currency").value = currency;
    $("example").value = example;
    renderRows();
    update();
    renderTripBar();
  }

  function setDirty(value) {
    if (state.dirty === value) return;
    state.dirty = value;
    if (session && value) setStatus(state.trip ? "Unsaved changes" : "Not saved yet");
  }

  function markEdited() {
    state.example = "";
    $("example").value = "";
    setDirty(true);
  }

  const rowsEl = $("rows");
  let uid = 0;

  function rowHtml(r, i) {
    const id = `r${uid++}`;
    const input = (key, cls, label, extra) =>
      `<label class="l-${cls}" for="${id}-${cls}"><span>${label}</span>` +
      `<input id="${id}-${cls}" class="${cls}" data-key="${key}" value="${esc(r[key])}" autocomplete="off" spellcheck="false" ${extra}></label>`;
    return `<div class="row" data-i="${i}">` +
      input("description", "desc", "Description", 'placeholder="What was it?"') +
      input("paid_by", "paid", "Paid by", 'list="people" placeholder="Name"') +
      input("amount", "amt", "Amount", 'inputmode="decimal" placeholder="0.00"') +
      input("split_between", "split", "Split between", 'placeholder="Aino;Ben"') +
      `<button class="del" type="button" aria-label="Remove ${esc(r.description || "this expense")}">×</button>` +
      `<p class="err" hidden></p></div>`;
  }

  function renderRows() {
    rowsEl.innerHTML = state.rows.map(rowHtml).join("");
  }

  let timer = 0;
  function scheduleUpdate() {
    markEdited();
    clearTimeout(timer);
    timer = setTimeout(update, 120);
  }

  function update() {
    save();
    const filled = state.rows.map((r, index) => ({ r, index })).filter(({ r }) => isFilled(r));
    const parsed = S.parseRows(filled.map(({ r }) => r));
    renderRowErrors(new Map(parsed.errors.map((e) => [filled[e.index].index, e.message])));

    const expenses = parsed.expenses;
    const balances = S.computeBalances(expenses);
    const names = [...balances.keys()];
    $("people").innerHTML = names.map((n) => `<option value="${esc(n)}"></option>`).join("");

    const active = names.filter((n) => balances.get(n) !== 0).length;
    const exactAllowed = active <= S.EXACT_LIMIT;
    const strategy = exactAllowed ? state.strategy : "greedy";
    $("s-exact").disabled = !exactAllowed;
    $("s-exact").setAttribute("aria-pressed", String(strategy === "exact"));
    $("s-greedy").setAttribute("aria-pressed", String(strategy === "greedy"));

    const runs = { greedy: S.settle(balances, "greedy"), exact: exactAllowed ? S.settle(balances, "exact") : null };
    const result = runs[strategy];
    const counts = {
      naive: S.countPairwiseDebts(expenses),
      greedy: runs.greedy.transfers.length,
      exact: runs.exact && runs.exact.transfers.length,
    };
    const total = expenses.reduce((s, e) => s + e.amount, 0);
    const currency = esc(state.currency);

    renderHeadline(expenses.length, total, result.transfers.length, counts.naive, currency);
    renderNotices(parsed.errors.length, active, exactAllowed, strategy, counts);
    renderTransfers(result, expenses.length, currency);
    renderComparison(counts, strategy);
    renderBalances(balances);
  }

  function renderRowErrors(errorsByRow) {
    rowsEl.querySelectorAll(".row").forEach((el) => {
      const message = errorsByRow.get(Number(el.dataset.i));
      const p = el.querySelector(".err");
      el.classList.toggle("bad", Boolean(message));
      p.hidden = !message;
      p.innerHTML = message ? `<b>Left out:</b> ${esc(message)}` : "";
    });
  }

  function renderHeadline(expenseCount, total, transferCount, naive, currency) {
    const summary = `${plural(expenseCount, "expense", "expenses")}, ${money(total)} ${currency} in total.`;
    if (!expenseCount) {
      $("headline").textContent = "Add an expense to get started";
      $("subline").textContent = "Each row is one purchase: who paid, how much, and who shares it.";
    } else if (!transferCount) {
      $("headline").textContent = "Everyone is already even";
      $("subline").innerHTML = `${summary} Nobody needs to pay anyone.`;
    } else {
      $("headline").innerHTML = `<span class="num">${transferCount}</span> ${transferCount === 1 ? "transfer settles" : "transfers settle"} everything`;
      $("subline").innerHTML = summary + (naive > transferCount ? ` If everyone paid back each payer directly, it would take ${naive}.` : "");
    }
  }

  function renderNotices(errorCount, active, exactAllowed, strategy, counts) {
    const notes = [];
    if (errorCount) notes.push(`${plural(errorCount, "row has a problem and is", "rows have problems and are")} left out until fixed.`);
    if (!exactAllowed) {
      notes.push(`${active} people have non-zero balances, more than the exact solver's limit of ${S.EXACT_LIMIT}, so greedy is used.`);
    } else if (strategy === "greedy" && counts.greedy > counts.exact) {
      notes.push(`Greedy needs ${counts.greedy} transfers here, but the exact solver finds ${counts.exact}. Switch to Exact to see the shorter plan.`);
    }
    $("notice").hidden = !notes.length;
    $("notice").textContent = notes.join(" ");
  }

  function renderTransfers(result, expenseCount, currency) {
    const line = (t) => `<div class="transfer"><span class="who">${esc(t.debtor)}</span><span class="arrow" aria-label="pays">→</span>` +
      `<span class="who">${esc(t.creditor)}</span><span class="amt">${money(t.amount)}<small>${currency}</small></span></div>`;
    const group = (g, k) => `<div class="group"><div class="group-head">` +
      `<b><i class="dot" style="background:var(--g${(k % 4) + 1})"></i>${g.members.map(esc).join(", ")}</b>` +
      `<span>sums to zero · ${plural(g.members.length - 1, "transfer", "transfers")}</span></div>` +
      g.transfers.map(line).join("") + `</div>`;
    $("transfers").innerHTML = !result.transfers.length
      ? `<p class="empty">${expenseCount ? "No transfers needed." : "Transfers will appear here."}</p>`
      : result.groups ? result.groups.map(group).join("") : `<div class="group">${result.transfers.map(line).join("")}</div>`;
  }

  function renderComparison(counts, strategy) {
    const max = Math.max(1, counts.naive, counts.greedy, counts.exact || 0);
    const bars = [
      ["Pay each payer back", counts.naive, false],
      ["Greedy", counts.greedy, strategy === "greedy"],
      ["Exact (minimum)", counts.exact, strategy === "exact"],
    ];
    $("compare").innerHTML = bars.map(([label, v, current]) =>
      `<div class="cmp${current ? " me" : ""}"><span>${label}</span>` +
      `<div class="track"><div class="fill" style="width:${((v || 0) / max) * 100}%"></div></div>` +
      `<span class="num">${v === null ? "–" : v}</span></div>`).join("");
  }

  function renderBalances(balances) {
    if (!balances.size) {
      $("balances").innerHTML = `<p class="empty" style="grid-column:1/-1">Balances will appear here.</p>`;
      return;
    }
    const peak = Math.max(1, ...[...balances.values()].map(Math.abs));
    $("balances").innerHTML = [...balances].map(([name, v]) => {
      const width = (Math.abs(v) / peak) * 50;
      const cls = v > 0 ? "pos" : v < 0 ? "neg" : "";
      const bar = v ? `<div class="bar ${cls}" style="left:${v > 0 ? 50 : 50 - width}%;width:${width}%"></div>` : "";
      return `<span class="name">${esc(name)}</span><div class="axis" aria-hidden="true">${bar}</div>` +
        `<span class="val num ${cls}">${S.formatCents(v, true)}</span>`;
    }).join("");
  }

  rowsEl.addEventListener("input", (e) => {
    const input = e.target.closest("input[data-key]");
    if (!input) return;
    state.rows[Number(input.closest(".row").dataset.i)][input.dataset.key] = input.value;
    scheduleUpdate();
  });
  rowsEl.addEventListener("click", (e) => {
    const del = e.target.closest(".del");
    if (!del) return;
    const i = Number(del.closest(".row").dataset.i);
    state.rows.splice(i, 1);
    if (!state.rows.length) state.rows = [row()];
    setDirty(true);
    renderRows();
    update();
    rowsEl.querySelectorAll(".row")[Math.min(i, state.rows.length - 1)].querySelector("input").focus();
  });
  $("add").addEventListener("click", () => {
    const last = state.rows[state.rows.length - 1];
    state.rows.push(row("", "", "", last ? last.split_between : ""));
    setDirty(true);
    renderRows();
    update();
    rowsEl.lastElementChild.querySelector("input").focus();
  });
  $("example").addEventListener("change", (e) => loadDocument({ rows: exampleRows(e.target.value), example: e.target.value }));
  $("currency").addEventListener("input", (e) => {
    state.currency = e.target.value.trim().toUpperCase() || "EUR";
    scheduleUpdate();
  });
  ["exact", "greedy"].forEach((strategy) => $(`s-${strategy}`).addEventListener("click", () => {
    state.strategy = strategy;
    update();
  }));

  const drawer = $("drawer");
  const csvMsg = $("csv-msg");
  function openDrawer(open) {
    drawer.hidden = !open;
    $("import-toggle").setAttribute("aria-expanded", String(open));
    csvMsg.hidden = true;
    if (open) $("csv-text").focus();
  }
  $("import-toggle").addEventListener("click", () => openDrawer(drawer.hidden));
  $("import-cancel").addEventListener("click", () => openDrawer(false));
  $("csv-file").addEventListener("change", (e) => {
    const file = e.target.files[0];
    if (file) file.text().then((text) => ($("csv-text").value = text));
  });
  $("import-load").addEventListener("click", () => {
    try {
      const rows = S.rowsFromCsv($("csv-text").value);
      if (!rows.length) throw new Error("The CSV has a header but no expenses below it.");
      loadDocument({ rows, trip: state.trip, tripName: state.tripName, dirty: true });
      openDrawer(false);
    } catch (e) {
      csvMsg.textContent = e.message;
      csvMsg.hidden = false;
    }
  });
  $("copy-csv").addEventListener("click", (e) => {
    const csv = S.rowsToCsv(state.rows);
    copyText(e.currentTarget, csv, () => {
      openDrawer(true);
      $("csv-text").value = csv;
      $("csv-text").select();
      return "Select and copy";
    });
  });

  document.querySelectorAll(".demo-link").forEach((a) => (a.href = DEMO_MAILTO));
  $("contact-email").textContent = CONFIG.contact;
  $("copy-email").addEventListener("click", (e) => copyText(e.currentTarget, CONFIG.contact, () => {
    getSelection().selectAllChildren($("contact-email"));
    return "Press Ctrl+C";
  }));

  const isLocal = ["localhost", "127.0.0.1"].includes(location.hostname);
  const apiBase = isLocal ? "http://localhost:8080" : CONFIG.productionApi;
  const sb = apiBase && window.supabase ? window.supabase.createClient(CONFIG.supabaseUrl, CONFIG.supabaseKey) : null;
  let session = null;
  let trips = [];

  function setStatus(text, kind = "", actions = []) {
    const el = $("trip-status");
    el.className = `status ${kind}`;
    el.replaceChildren(text);
    for (const { label, run, danger } of actions) {
      const b = document.createElement("button");
      b.type = "button";
      b.className = danger ? "btn danger" : "btn";
      b.textContent = label;
      b.addEventListener("click", run);
      el.append(b);
    }
  }

  function confirmInline(question, yesLabel, onYes) {
    setStatus(question, "error", [
      { label: yesLabel, danger: true, run: onYes },
      { label: "Cancel", run: () => { setStatus(""); renderTripBar(); } },
    ]);
  }

  function setSigninMessage(text, kind = "") {
    $("signin-msg").className = `hint ${kind}`;
    $("signin-msg").textContent = text;
  }

  class ApiError extends Error {
    constructor(message, status, problem) {
      super(message);
      this.status = status;
      this.problem = problem;
    }
  }

  async function api(method, path, body) {
    if (!session) throw new ApiError("Sign in first.", 401);
    const slow = setTimeout(() => setStatus("Waking up the server. The first request after a quiet spell can take up to a minute."), 3000);
    let res;
    try {
      res = await fetch(apiBase + path, {
        method,
        headers: { Authorization: `Bearer ${session.access_token}`, ...(body && { "Content-Type": "application/json" }) },
        body: body && JSON.stringify(body),
      });
    } catch (_) {
      throw new ApiError("Can't reach the server. Check your connection and try again.", 0);
    } finally {
      clearTimeout(slow);
    }
    if (res.status === 204) return null;
    const json = await res.json().catch(() => null);
    if (!res.ok) throw new ApiError((json && json.detail) || `The server answered ${res.status}.`, res.status, json);
    return json;
  }

  function showApiError(e) {
    if (e.status === 401) return setStatus("Your sign-in has expired. Sign in again to keep saving.", "error");
    if (e.status === 0 || e.status >= 500) {
      return setStatus("The demo backend isn't available right now. The calculator still works.", "error",
        [{ label: "Request full demo", run: () => (location.href = DEMO_MAILTO) }]);
    }
    if (e.status === 409) {
      return setStatus(e.message, "error", [{ label: "Load latest", run: () => openTrip(state.trip.id, true) }]);
    }
    const details = Array.isArray(e.problem && e.problem.errors) ? e.problem.errors.map((x) => x.message).join(" · ") : "";
    setStatus(details ? `${e.message}: ${details}` : e.message, "error");
  }

  async function withBusy(task) {
    const controls = ["trip-save", "trip-new", "trip-delete", "trip-list"].map($);
    controls.forEach((c) => (c.disabled = true));
    try {
      await task();
    } catch (e) {
      showApiError(e);
      renderTripBar();
    } finally {
      controls.forEach((c) => (c.disabled = false));
    }
  }

  function renderAccount() {
    const signedIn = Boolean(session);
    $("who").hidden = !signedIn;
    $("who").textContent = signedIn ? session.user.email : "";
    $("signout").hidden = !signedIn;
    $("signin-toggle").hidden = signedIn;
    $("tripbar").hidden = !signedIn;
    $("save-hint").hidden = signedIn;
    if (signedIn) $("signin").hidden = true;
    renderTripBar();
  }

  function renderTripBar() {
    $("trip-delete").hidden = !state.trip;
    const label = trips.length ? `My trips (${trips.length})` : "No saved trips yet";
    $("trip-list").innerHTML = `<option value="" disabled>${label}</option>` + trips.map((t) =>
      `<option value="${esc(t.id)}">${esc(t.name)} · ${t.expenseCount} · ${esc(t.totalSpent)} ${esc(t.currency)}</option>`).join("");
    $("trip-list").value = state.trip && trips.some((t) => t.id === state.trip.id) ? state.trip.id : "";
  }

  async function refreshTrips() {
    try {
      trips = await api("GET", "/api/trips");
      if (state.trip && !trips.some((t) => t.id === state.trip.id)) state.trip = null;
      renderTripBar();
      if (!state.dirty) {
        setStatus(state.trip ? "All changes saved" : trips.length ? "Open a saved trip or start a new one." : "Name this trip and save it.");
      }
    } catch (e) {
      showApiError(e);
    }
  }

  function saveTrip() {
    const name = $("trip-name").value.trim();
    const rows = state.rows.filter(isFilled);
    if (!name) {
      setStatus("Give the trip a name before saving.", "error");
      return $("trip-name").focus();
    }
    if (S.parseRows(rows).errors.length) return setStatus("Fix the rows marked in red before saving.", "error");
    const body = {
      name,
      currency: state.currency,
      version: state.trip ? state.trip.version : null,
      expenses: rows.map((r) => ({
        description: r.description.trim(), paidBy: r.paid_by.trim(), amount: r.amount.trim(), splitBetween: r.split_between.trim(),
      })),
    };
    return withBusy(async () => {
      const saved = state.trip ? await api("PUT", `/api/trips/${state.trip.id}`, body) : await api("POST", "/api/trips", body);
      Object.assign(state, { trip: { id: saved.id, version: saved.version }, tripName: saved.name, dirty: false });
      save();
      await refreshTrips();
      setStatus(`Saved at ${new Date().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" })}`, "ok");
    });
  }

  function guardUnsaved(question, proceed) {
    if (!state.dirty) return proceed();
    confirmInline(`You have unsaved changes. Discard them and ${question}?`, "Discard", proceed);
  }

  function openTrip(id, force = false) {
    const open = () => withBusy(async () => {
      const trip = await api("GET", `/api/trips/${id}`);
      loadDocument({
        rows: trip.expenses.map((e) => row(e.description, e.paidBy, e.amount, e.splitBetween)),
        trip: { id: trip.id, version: trip.version },
        tripName: trip.name,
        currency: trip.currency,
      });
      setStatus(`Opened “${trip.name}”`, "ok");
    });
    return force ? open() : guardUnsaved("open the other trip", open);
  }

  function newTrip() {
    guardUnsaved("start a new trip", () => {
      loadDocument({ rows: [] });
      setStatus("New trip. Add expenses, name it and save.");
      $("trip-name").focus();
    });
  }

  function deleteTrip() {
    if (!state.trip) return;
    const name = state.tripName || "this trip";
    confirmInline(`Delete “${name}”? This can't be undone.`, "Delete", () => withBusy(async () => {
      await api("DELETE", `/api/trips/${state.trip.id}`);
      loadDocument({ rows: [] });
      await refreshTrips();
      setStatus(`Deleted “${name}”`, "ok");
    }));
  }

  function toggleSignin(open) {
    $("signin").hidden = !open;
    $("signin-toggle").setAttribute("aria-expanded", String(open));
    if (open) $("signin-email").focus();
  }

  function showReturnedAuthError() {
    const query = new URLSearchParams(location.search);
    const hash = new URLSearchParams(location.hash.slice(1));
    const error = query.get("error_description") || hash.get("error_description");
    if (!error) return;
    toggleSignin(true);
    setSigninMessage(/exchange external code/i.test(error)
      ? "GitHub sign-in failed: Supabase couldn't confirm the login with GitHub. Please try again in a moment, or use an email link."
      : `Sign-in failed: ${error}`, "error");
    history.replaceState(null, "", location.pathname);
  }

  function setUpAccount() {
    const redirectTo = location.origin + location.pathname;
    $("account").hidden = false;
    $("save-hint").hidden = false;

    $("signin-toggle").addEventListener("click", () => toggleSignin($("signin").hidden));
    $("save-hint-link").addEventListener("click", (e) => { e.preventDefault(); toggleSignin(true); });
    $("signin-form").addEventListener("submit", async (e) => {
      e.preventDefault();
      const email = $("signin-email").value.trim();
      $("signin-send").disabled = true;
      const { error } = await sb.auth.signInWithOtp({ email, options: { emailRedirectTo: redirectTo } });
      $("signin-send").disabled = false;
      if (!error) return setSigninMessage(`Check your inbox at ${email} and open the link on this device. Your current expenses stay here.`, "ok");
      const rateLimited = error.code === "over_email_send_rate_limit" || /rate limit/i.test(error.message || "");
      setSigninMessage(rateLimited
        ? `Too many sign-in emails were sent recently. Try again in about an hour${$("oauth").hidden ? "." : ", or continue with GitHub."}`
        : `Couldn't send the link: ${error.message}`, "error");
    });
    $("signin-github").addEventListener("click", async () => {
      const { error } = await sb.auth.signInWithOAuth({ provider: "github", options: { redirectTo } });
      if (error) setSigninMessage(`Couldn't start GitHub sign-in: ${error.message}`, "error");
    });
    $("signout").addEventListener("click", async () => {
      await sb.auth.signOut();
      Object.assign(state, { trip: null, dirty: false });
      trips = [];
      save();
      renderTripBar();
    });
    $("trip-save").addEventListener("click", saveTrip);
    $("trip-new").addEventListener("click", newTrip);
    $("trip-delete").addEventListener("click", deleteTrip);
    $("trip-list").addEventListener("change", (e) => e.target.value && openTrip(e.target.value));
    $("trip-name").addEventListener("input", (e) => {
      state.tripName = e.target.value;
      setDirty(true);
      save();
    });

    showReturnedAuthError();
    fetch(`${CONFIG.supabaseUrl}/auth/v1/settings`, { headers: { apikey: CONFIG.supabaseKey } })
      .then((r) => (r.ok ? r.json() : null))
      .then((s) => { if (s && s.external && s.external.github) $("oauth").hidden = false; })
      .catch(() => {});

    sb.auth.onAuthStateChange((event, s) => {
      session = s;
      renderAccount();
      if (s && (event === "INITIAL_SESSION" || event === "SIGNED_IN")) setTimeout(refreshTrips, 0);
    });
  }

  $("trip-name").value = state.tripName;
  $("currency").value = state.currency;
  $("example").value = state.example;
  if (sb) setUpAccount();
  renderRows();
  update();
})();
