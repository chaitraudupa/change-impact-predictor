const TRIP_ID = 'nyc-holiday-2026';
const state = { trip: null, report: null, selected: 0 };

const $ = (id) => document.getElementById(id);
const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const money = (n) => Number(n).toLocaleString('en-US', { style: 'currency', currency: 'USD' });
const signed = (n) => (n > 0 ? '+' : n < 0 ? '−' : '') + money(Math.abs(n));
const when = (iso) => new Date(iso).toLocaleString('en-US', { weekday: 'short', month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit', hour12: false });
const day = (iso) => new Date(iso).toLocaleDateString('en-US', { weekday: 'short', month: 'short', day: 'numeric' });
const TYPE_LABEL = { FLIGHT: 'Flight', AIRPORT_TRANSFER: 'Transfer', HOTEL: 'Hotel', CAR_RENTAL: 'Rental car', RESTAURANT: 'Dinner', ACTIVITY: 'Activity' };
const STATUS_LABEL = { RESCHEDULED: 'Moved', ALTERNATIVE: 'Alternative', UNRESOLVED: 'Needs decision', UNAFFECTED: 'No change' };

async function api(path, options) {
    const res = await fetch(path, options);
    const body = await res.json().catch(() => ({}));
    if (!res.ok) {
        const details = body.errors ? ': ' + Object.entries(body.errors).map(([k, v]) => `${k} ${v}`).join(', ') : '';
        throw new Error((body.detail || body.title || res.statusText) + details);
    }
    return body;
}

async function init() {
    const [trip, types, ai] = await Promise.all([
        api(`/api/itineraries/${TRIP_ID}`), api('/api/change-types'), api('/api/ai/status')]);
    state.trip = trip;
    $('ai-status').textContent = ai.mode === 'LLM' ? `AI: Claude (${ai.model})` : 'AI: rule-based fallback (no ANTHROPIC_API_KEY)';
    $('change-type').innerHTML = types.map((t) => `<option value="${t.code}">${esc(t.label)}</option>`).join('');
    renderTrip(trip);
    updatePreview();

    document.querySelectorAll('.chip').forEach((chip) => chip.addEventListener('click', () => {
        document.querySelectorAll('.chip').forEach((c) => c.classList.remove('active'));
        chip.classList.add('active');
        $('change-type').value = chip.dataset.type;
        $('days').value = chip.dataset.days;
        updatePreview();
        analyze();
    }));
    $('change-type').addEventListener('change', updatePreview);
    $('days').addEventListener('input', updatePreview);
    $('change-form').addEventListener('submit', (e) => { e.preventDefault(); analyze(); });
    analyze();
}

function renderTrip(trip) {
    const out = trip.bookings.find((b) => b.id === trip.outboundFlightId);
    const ret = trip.bookings.find((b) => b.id === trip.returnFlightId);
    $('trip-title').textContent = trip.title;
    $('trip-sub').textContent = `${trip.destination} · ${day(out.start)} → ${day(ret.start)} · ${trip.bookings.length} bookings, ${trip.dependencies.length} dependencies`;
    $('timeline').innerHTML = [...trip.bookings].sort((a, b) => a.start.localeCompare(b.start)).map((b) => `
        <li><div class="type">${TYPE_LABEL[b.type]}</div>
            <strong>${esc(b.name)}</strong>
            <div class="when">${when(b.start)} → ${when(b.end)} · ${money(b.price)}</div></li>`).join('');
}

function updatePreview() {
    const type = $('change-type').value;
    const days = Number($('days').value) || 0;
    const out = state.trip.bookings.find((b) => b.id === state.trip.outboundFlightId);
    const ret = state.trip.bookings.find((b) => b.id === state.trip.returnFlightId);
    const shift = (iso, d) => { const t = new Date(iso); t.setDate(t.getDate() + d); return t.toISOString(); };
    const text = {
        DELAY_DEPARTURE: `Leave on ${day(shift(out.start, days))} instead of ${day(out.start)}, come home ${day(ret.start)} as planned`,
        ADVANCE_DEPARTURE: `Leave on ${day(shift(out.start, -days))} instead of ${day(out.start)}`,
        DELAY_RETURN: `Fly home ${day(shift(ret.start, days))} instead of ${day(ret.start)}`,
        ADVANCE_RETURN: `Fly home ${day(shift(ret.start, -days))} instead of ${day(ret.start)}`,
        SHIFT_TRIP: `Leave ${day(shift(out.start, days))} and fly home ${day(shift(ret.start, days))}`,
    }[type];
    $('change-preview').textContent = text ? `“${text}”` : '';
}

async function analyze() {
    $('error').hidden = true;
    $('go').disabled = true;
    $('go').textContent = 'Predicting…';
    try {
        state.report = await api('/api/impact', {
            method: 'POST', headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ itineraryId: TRIP_ID, changeType: $('change-type').value, days: Number($('days').value) }),
        });
        state.selected = 0;
        renderReport();
    } catch (e) {
        $('error').textContent = e.message;
        $('error').hidden = false;
    } finally {
        $('go').disabled = false;
        $('go').textContent = 'Predict impact';
    }
}

function scenarios() {
    return [state.report.requested, ...state.report.alternatives];
}

function renderReport() {
    const a = state.report.advice;
    const source = a.source === 'LLM' ? `Explained by Claude · ${esc(a.model)}` : 'Rule-based explanation' + (a.fallbackReason ? ` (${esc(a.fallbackReason)})` : '');
    $('advice').innerHTML = `
        <div class="src">${source}</div>
        <h3>${esc(a.headline)}</h3>
        <p>${esc(a.summary)}</p>
        <div class="rec"><strong>Recommendation.</strong> ${esc(a.recommendation)}</div>
        <strong>Watch out for</strong>
        <ul>${(a.watchOuts || []).map((w) => `<li>${esc(w)}</li>`).join('')}</ul>`;

    $('scenarios').innerHTML = scenarios().map((s, i) => `
        <div class="scenario ${i === state.selected ? 'selected' : ''}" data-i="${i}">
            ${i === 0 ? '<span class="tag">You asked</span>' : ''}
            <h3>${esc(s.name)}</h3>
            <p class="desc">${esc(s.description)}</p>
            <div class="big">${signed(s.totalExtraCost)}</div>
            <div class="muted small">extra cost overall</div>
            <div class="stats">
                <span>Bookings affected</span><span>${s.affectedCount} of ${s.impacts.length}</span>
                <span>Change fees</span><span>${money(s.totalChangeFees)}</span>
                <span>Price difference</span><span>${signed(s.totalPriceDifference)}</span>
                <span>Hotel nights</span><span>${s.hotelNightsChange === 0 ? 'same' : (s.hotelNightsChange > 0 ? '+' : '') + s.hotelNightsChange}</span>
                <span>Clashes avoided</span><span>${s.clashesAvoided}</span>
                <span>Unresolved</span><span>${s.unresolvedCount}</span>
            </div>
        </div>`).join('');
    document.querySelectorAll('.scenario').forEach((el) => el.addEventListener('click', () => {
        state.selected = Number(el.dataset.i);
        renderReport();
    }));

    const s = scenarios()[state.selected];
    renderRipple(s);
    renderImpacts(s);
    $('results').hidden = false;
}

function renderImpacts(s) {
    const affected = s.impacts.filter((i) => i.status !== 'UNAFFECTED');
    const unaffected = s.impacts.filter((i) => i.status === 'UNAFFECTED');
    $('impacts-title').textContent = `Affected bookings (${affected.length})`;
    $('impacts').innerHTML = affected.map((i) => {
        const costClass = i.totalCost > 0 ? 'up' : i.totalCost < 0 ? 'down' : '';
        const moved = i.status === 'UNRESOLVED'
            ? `<s>${when(i.originalStart)}</s> → no workable slot`
            : `<s>${when(i.originalStart)}</s> → <strong>${when(i.newStart)}</strong>${i.type === 'HOTEL' || i.type === 'CAR_RENTAL' ? ` until ${when(i.newEnd)}` : ''}`;
        return `
        <article class="impact ${i.status}">
            <div class="impact-head">
                <div><span class="pill ${i.status}">${STATUS_LABEL[i.status]}</span>
                    <span class="type">${TYPE_LABEL[i.type]}</span>
                    <h3>${esc(i.name)}</h3></div>
                <div class="cost ${costClass}">${signed(i.totalCost)}</div>
            </div>
            <div class="move">${moved}${i.chosenOption ? `<br><span class="muted">${esc(i.chosenOption)}</span>` : ''}</div>
            <ul class="why">${i.reasons.map((r) => `<li>${esc(r)}</li>`).join('')}</ul>
            ${i.rejectedOptions.length ? `<div class="skipped"><strong>Considered and skipped</strong>${i.rejectedOptions.map((r) =>
                `<div>${esc(r.label)} — ${esc(r.reason)}</div>`).join('')}</div>` : ''}
            ${i.costNotes.length ? `<div class="notes">${i.costNotes.map(esc).join('<br>')}</div>` : ''}
            ${i.otherOptions.length ? `<div class="others">Other options: ${i.otherOptions.map((o) => `${esc(o.label)} (${money(o.price)})`).join('; ')}</div>` : ''}
        </article>`;
    }).join('');
    $('unaffected-title').textContent = `Unaffected bookings (${unaffected.length})`;
    $('unaffected').innerHTML = unaffected.map((i) => `<li><strong>${esc(i.name)}</strong> — ${esc(i.reasons.join(' '))}</li>`).join('');
}

function renderRipple(s) {
    const byId = Object.fromEntries(s.impacts.map((i) => [i.bookingId, i]));
    const roots = [state.trip.outboundFlightId, state.trip.returnFlightId];
    const right = s.impacts.filter((i) => !roots.includes(i.bookingId));
    const rowH = 46, nodeW = 300, nodeH = 34, leftX = 20, rightX = 520, width = 840;
    const height = Math.max(right.length, 2) * rowH + 20;
    const pos = {};
    roots.forEach((id, k) => { pos[id] = { x: leftX, y: k === 0 ? 20 + rowH : height - rowH * 2 }; });
    right.forEach((i, k) => { pos[i.bookingId] = { x: rightX, y: 10 + k * rowH }; });
    const color = (st) => getComputedStyle(document.documentElement).getPropertyValue(`--${st}`).trim();

    const edges = state.trip.dependencies.map((d) => {
        const a = pos[d.source], b = pos[d.target];
        const live = byId[d.source].status !== 'UNAFFECTED' && byId[d.target].status !== 'UNAFFECTED';
        const x1 = a.x + nodeW, y1 = a.y + nodeH / 2, x2 = b.x, y2 = b.y + nodeH / 2;
        return `<path d="M${x1},${y1} C${x1 + 90},${y1} ${x2 - 90},${y2} ${x2},${y2}" fill="none"
                stroke="${live ? color(byId[d.target].status) : '#d0d5dd'}" stroke-width="${live ? 2.2 : 1}"
                ${live ? '' : 'stroke-dasharray="4 4"'} marker-end="url(#arrow)"><title>${esc(d.description)}</title></path>`;
    }).join('');
    const nodes = s.impacts.map((i) => {
        const p = pos[i.bookingId];
        const fill = color(i.status);
        const label = i.name.length > 38 ? i.name.slice(0, 36) + '…' : i.name;
        return `<g><rect x="${p.x}" y="${p.y}" width="${nodeW}" height="${nodeH}" rx="8" fill="${i.status === 'UNAFFECTED' ? '#f1f3f5' : fill}" stroke="${fill}"/>
            <text x="${p.x + 12}" y="${p.y + 22}" font-size="13" fill="${i.status === 'UNAFFECTED' ? '#495057' : '#fff'}">${esc(label)}</text>
            <title>${esc(i.name)}: ${STATUS_LABEL[i.status]}</title></g>`;
    }).join('');
    $('ripple').innerHTML = `<svg viewBox="0 0 ${width} ${height}" role="img" aria-label="Booking dependency ripple map">
        <defs><marker id="arrow" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto-start-reverse">
            <path d="M0,0 L10,5 L0,10 z" fill="#98a2b3"/></marker></defs>
        <text x="${leftX}" y="${14}" font-size="11" fill="#667085">FLIGHTS (WHAT YOU CHANGE)</text>
        ${edges}${nodes}</svg>`;
}

init().catch((e) => { $('error').textContent = 'Could not load the app: ' + e.message; $('error').hidden = false; });
