'use strict';
const $ = selector => document.querySelector(selector);
const root = $('#root');
const money = paise => '₹' + (paise / 100).toLocaleString('en-IN', {
  minimumFractionDigits: paise % 100 ? 2 : 0, maximumFractionDigits: 2
});
const clock = new Intl.DateTimeFormat('en-IN', {timeZone:'Asia/Kolkata',hour:'2-digit',minute:'2-digit',second:'2-digit',hour12:false});
const label = word => word.replaceAll('_', ' ').toLowerCase().replace(/^./, c => c.toUpperCase());
const routeName = r => r === 'BANK_ASBA' ? 'Bank ASBA' : 'Broker UPI';
const bySymbol = symbol => state.issues.find(i => i.symbol === symbol);
const existing = symbol => state.applications.find(a => a.form.symbol === symbol);
let state, symbol = 'SAHYADRI', busy = false, timer;
let lots = 2, route = 'BANK_ASBA', cutoff = true, limit = null;
let pendingRequest;

const paths = {
  wallet:'<rect x="3" y="6" width="18" height="15" rx="3"/><path d="M4 7V5c0-1 1-2 2-2h12v3m3 6h-6v4h6"/>',
  lock:'<rect x="4.5" y="10" width="15" height="11" rx="2"/><path d="M8 10V7a4 4 0 1 1 8 0v3m-4 5v2"/>',
  bank:'<path d="M2 9h20L12 3zM3 21h18M6 12v6m6-6v6m6-6v6"/>',
  phone:'<rect x="6" y="2" width="12" height="20" rx="2"/><path d="M11 18h2"/>',
  arrow:'<path d="M4 12h16m-6-6 6 6-6 6"/>',
  tick:'<path d="M4 12l5 5L20 6"/>',
  info:'<circle cx="12" cy="12" r="9"/><path d="M12 11v5m0-9v.1"/>',
  history:'<path d="M3 5v5h5M3 10a9 9 0 1 1 1 7M12 7v5l4 2"/>',
  doc:'<path d="M6 2h9l4 4v16H5V2zm3 9h6m-6 5h5m0-14v5h5"/>',
  more:'<path d="M6 9l6 6 6-6"/>'
};
const icon = n => `<svg viewBox="0 0 24 24" aria-hidden="true" class="icon" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">${paths[n]}</svg>`;
const logos = {
  SAHYADRI:'<rect width="48" height="48" rx="13" fill="#fff2d7"/><g fill="#ee8b0b"><path d="M8 30a16 16 0 0 1 32 0z"/><path d="M11 34h26v3H11z"/></g><path stroke="#fff2d7" stroke-width="2.5" d="m9 30 27-15M13 33l28-15"/>',
  NILA:'<rect width="48" height="48" rx="13" fill="#e2f0ff"/><path d="M9 28 24 9h8L17 28zm8 9 15-19h8L25 37z" fill="#2361c7"/><path d="m22 21-7 9h8l7-9z" fill="#47b8e1"/>',
  KORA:'<rect width="48" height="48" rx="13" fill="#dff7f0"/><rect x="19" y="8" width="10" height="32" rx="5" fill="#148678" transform="rotate(30 24 24)"/><rect x="8" y="19" width="32" height="10" rx="5" fill="#20b993" transform="rotate(30 24 24)"/>',
  TARU:'<rect width="48" height="48" rx="13" fill="#f1eaff"/><path d="M9 10h30v8H29v20H19V18H9z" fill="#8e62d9"/>'
};
const logo = s => `<svg aria-hidden="true" class="logo" viewBox="0 0 48 48">${logos[s]}</svg>`;
function notice(message) {
  clearTimeout(timer);
  $('#alert').textContent = message;
  $('#alert').hidden = false;
  timer = setTimeout(() => $('#alert').hidden = true, 5200);
}
async function api(path, data) {
  const options = {cache:'no-store'};
  if (data) {
    const body = JSON.stringify(data);
    const fingerprint = path + body;
    if (pendingRequest?.fingerprint !== fingerprint) pendingRequest = {fingerprint, key:crypto.randomUUID()};
    options.method = 'POST';
    options.headers = {'Content-Type':'application/json', 'Idempotency-Key':pendingRequest.key, 'X-Lab-Reset':'new'};
    options.body = body;
  }
  const res = await fetch('/api/' + path, options);
  const payload = await res.json();
  if (data && res.status < 500) pendingRequest = undefined;
  if (!res.ok) throw new Error(payload.message || 'Request failed. Refresh and check the latest state.');
  return payload;
}
async function send(path, data, after) {
  if (busy) return;
  busy = true;
  root.setAttribute('aria-busy','true');
  try {
    state = await api(path, data);
    after?.();
    render();
  } catch (error) {
    notice(error.message);
    try { state = await api('desk'); render(); } catch { /* Keep the last confirmed state. */ }
  } finally {
    busy = false;
    root.removeAttribute('aria-busy');
  }
}
function balances() {
  const blocked = state.blockedPaise / state.openingPaise * 100;
  const available = state.availablePaise / state.openingPaise * 100;
  return `<section class="balance" aria-label="Practice account">
    <div class="funds"><div><span>${icon('wallet')}Available balance</span><b>${money(state.availablePaise)}</b></div>
    <div><span>${icon('lock')}Lien marked</span><b>${money(state.blockedPaise)}</b></div>
    <div><span>${icon('bank')}Ledger balance</span><b>${money(state.ledgerPaise)}</b></div></div>
    <div class="meter" aria-hidden="true"><i style="width:${available}%"></i><i style="width:${blocked}%"></i></div>
    <div class="meterKey">${icon('info')}Available funds equal the ledger balance minus active liens.${state.ledgerPaise < state.openingPaise ? ` Debited so far · ${money(state.openingPaise-state.ledgerPaise)}` : ''}</div>
  </section>`;
}
function market() {
  const rows = state.issues.map(i => {
    const a = existing(i.symbol);
    const selected = i.symbol === symbol;
    return `<button type="button" class="marketRow ${selected ? 'selected':''}" data-symbol="${i.symbol}"
      aria-pressed="${selected}" ${i.open ? '' : 'disabled'}>
      <span class="issuer">${logo(i.symbol)}<span><strong>${i.name}</strong><small>${i.industry}</small></span></span>
      <span class="band">${money(i.floorPaise)}–${money(i.capPaise)}<small>${i.lotSize} shares / lot</small></span>
      <span class="marketStatus ${a?'applied':i.open?'open':'soon'}">${a?'Applied':i.open?'Open':'Upcoming'}</span>
      <span class="radio">${selected ? icon('tick'):''}</span></button>`;
  }).join('');
  return `<div><section class="panel market">
    <div class="panelTitle"><h2>IPO listings</h2><span class="minor">Mainboard · Retail</span></div>
    <div class="marketRow heading"><span>Company</span><span>Price band</span><span>Status</span><span></span></div>
    ${rows}</section><div class="lesson">${icon('info')}<div><strong>Try a partial allotment</strong>
      <p>Choose two lots of Sahyadri Solar at cut-off. After the issue closes, simulate 150 shares at ₹98 and track the unused funds.</p>
      <a href="#guide">Learn how ASBA works ${icon('arrow')}</a></div></div></div>`;
}
function ticket() {
  const i = bySymbol(symbol), a = existing(symbol);
  if (a) return `<section id="ticket" class="panel ticket"><h2>${i.name}</h2><p>You have already applied in this practice account.</p>
    <a class="primary" href="#applications/${a.id}">View application ${icon('arrow')}</a></section>`;
  return `<form class="panel ticket" id="ticket">
    <div class="panelTitle"><h2>Apply for shares</h2>${icon('doc')}</div>
    <div class="chosen">${i.name}<span>${i.symbol}</span></div>
    <fieldset><legend>Application route</legend>
    <div class="toggle">
      ${['BANK_ASBA','BROKER_UPI'].map(r=>`<label><input type="radio" name="route" value="${r}" ${route===r?'checked':''}><span>${icon(r==='BANK_ASBA'?'bank':'phone')}${routeName(r)}</span></label>`).join('')}
    </div></fieldset>
    <p class="explain" id="routeNote"></p>
    <div class="field"><div><label for="lots">Lots</label><small id="qty"></small></div>
      <div class="stepper"><button type="button" aria-label="Remove lot" data-delta="-1">−</button>
        <input id="lots" type="number" required min="1" max="1000" value="${lots}" step="1">
        <button type="button" aria-label="Add lot" data-delta="1">+</button></div>
    </div>
    <div class="field"><div><label for="limit">Price per share</label><small>${money(i.floorPaise)}–${money(i.capPaise)}</small></div>
      <div class="price"><label><input id="cutoff" type="checkbox" ${cutoff?'checked':''}>Cut-off</label>
        <input id="limit" type="number" required min="${i.floorPaise/100}" max="${i.capPaise/100}" step=".01" value="${limit??i.capPaise/100}" ${cutoff?'disabled':''}></div>
    </div>
    <div class="total" aria-live="polite"><span>Amount to block</span><b id="total"></b></div>
    <div class="warn" id="warn" hidden></div>
    <label class="consent"><input type="checkbox" required id="consent">I authorise the simulated block on my practice account.</label>
    <button class="primary full" id="apply">Apply in demo ${icon('arrow')}</button>
  </form>`;
}
function updateQuote() {
  if (!$('#lots')) return;
  const i=bySymbol(symbol);
  const qty=Number($('#lots').value)*i.lotSize;
  cutoff=$('#cutoff').checked;
  $('#limit').disabled=cutoff;
  if (cutoff) $('#limit').value=i.capPaise/100;
  limit=Number($('#limit').value);
  lots=Number($('#lots').value);
  route=$('input[name=route]:checked').value;
  const total=qty*Math.round(limit*100);
  const valid=$('#lots').checkValidity() && $('#limit').checkValidity();
  $('#routeNote').textContent=route==='BANK_ASBA'?'Your bank marks the lien before uploading the bid.':'Your broker submits the bid first. Approve the mandate in the simulated UPI app.';
  $('#qty').textContent=Number.isInteger(lots)&&lots>0 ? qty+' shares' : 'Enter whole lots';
  $('[data-delta="-1"]').disabled=lots<=1;
  $('#total').textContent=valid ? money(total) : '—';
  const warning= !valid?'Enter whole lots and a price within the band.':total>state.retailLimitPaise?'Retail bids in this demo are capped at ₹2,00,000.':total>state.availablePaise?'This exceeds the available balance. You can simulate a failed block.':'';
  $('#warn').hidden=!warning;
  $('#warn').textContent=warning;
  $('#apply').disabled=!valid||total>state.retailLimitPaise;
}


const actions = {
  CONFIRM_BLOCK:'Confirm bank lien', FAIL_BLOCK:'Block failed', ACK_BID:'Confirm exchange bid',
  REJECT_BID:'Reject bid', BID_TIMEOUT:'Simulate timeout', RECONCILE_ACCEPTED:'Reconcile as accepted',
  RECONCILE_REJECTED:'Reconcile as rejected', APPROVE_MANDATE:'Approve demo mandate',
  DECLINE_MANDATE:'Decline mandate', EXPIRE_MANDATE:'Expire mandate', REQUEST_WITHDRAWAL:'Request withdrawal',
  CONFIRM_WITHDRAWAL:'Confirm withdrawal', DENY_WITHDRAWAL:'Deny withdrawal', CLOSE_BIDDING:'Close bidding',
  ALLOT:'Record allotment result', REJECT_APPLICATION:'Reject application', ISSUE_FAILED:'Issue failed',
  CONFIRM_DEBIT:'Confirm bank debit', DEBIT_TIMEOUT:'Debit timeout', RECONCILE_DEBIT:'Verify posted debit',
  CONFIRM_RELEASE:'Confirm lien release', RELEASE_TIMEOUT:'Release timeout', RECONCILE_RELEASE:'Verify completed release',
  CONFIRM_CREDIT:'Confirm demat credit'
};
function nextStep(a) {
  const direct=a.form.route==='BANK_ASBA';
  const due=money((a.allottedShares||0)*(a.finalPricePaise||0));
  const hold=money(a.blockedPaise);
  const map={
    BLOCK_PENDING:['Investor bank','Awaiting bank block',`Confirm a hold of ${money(a.amountPaise)}. Available funds will fall by that amount. The ledger balance stays the same.`],
    UPLOAD_PENDING:['Exchange','Awaiting bid receipt',direct?'The bank has marked a lien. Simulate the exchange response and demat verification next.':'The broker sends the bid to the exchange. On verification, the sponsor bank can request the mandate.'],
    BID_UNKNOWN:['Exchange','Bid status unknown','The exchange did not respond. Check the original bid reference and simulate its confirmed status. Do not place a second order.'],
    MANDATE_PENDING:['UPI app','Mandate requested','Review the amount in the UPI app. This demo never asks for a PIN. An approval still needs a bank confirmation.'],
    READY:['Exchange','Bid and lien confirmed','The bid is ready for reconciliation. You can simulate issue closure, a withdrawal or a failed issue. Allotment is still pending.'],
    WITHDRAWAL_PENDING:['Exchange','Withdrawal requested','Keep the hold until the exchange confirms the outcome. A successful withdrawal requires a separate bank release.'],
    AWAITING_ALLOTMENT:['Registrar','Record the approved result','In a live issue the registrar supplies the result after exchange approval. Choose a test case to see the effect on funds.'],
    DEBIT_PENDING:['Investor bank','Payment due',`Debit ${due} for ${a.allottedShares} shares from the reserved amount. ${money(a.blockedPaise-(a.allottedShares||0)*(a.finalPricePaise||0))} will remain to release.`],
    DEBIT_UNKNOWN:['Investor bank','Check the bank statement','The debit response timed out. Confirm the original debit only when the settlement record shows it was posted.'],
    RELEASE_PENDING:['Investor bank','Lien release due',`The bank still holds ${hold}. Confirm the unblock to restore that amount to the available balance.`],
    RELEASE_UNKNOWN:['Investor bank','Check the lien record',`The release acknowledgement is missing. The last confirmed hold is ${hold}. Simulate finding a successful release.`],
    CREDIT_PENDING:['Depository','Awaiting demat credit',`Funds are settled. Confirm that ${a.allottedShares} shares reached the demo demat account.`],
    COMPLETE:['Completed','Application closed',a.creditedShares?`${a.creditedShares} shares credited. ${money(a.debitedPaise)} paid and ${money(a.releasedPaise)} released. No remaining lien.`:`${label(a.result)}. No shares credited. ${money(a.releasedPaise)} released and no remaining lien.`]
  };
  return map[a.phase];
}
function resultControls(a,i) {
  const defaultPrice=i.capPaise-200;
  const qty=a.shares>i.lotSize?i.lotSize:a.shares;
  return `<div class="resultFields">
    <label>Final price (₹)<input type="number" id="finalPrice" required min="${i.floorPaise/100}" max="${i.capPaise/100}" step=".01" value="${defaultPrice/100}"></label>
    <label>Allotted shares<select id="shares">
      <option value="0" ${a.bidPaise<defaultPrice?'selected':''}>0 · None</option>
      ${a.shares>i.lotSize?`<option value="${qty}" ${a.bidPaise>=defaultPrice?'selected':''}>${qty} · Partial</option>`:''}
      <option value="${a.shares}" ${a.shares===i.lotSize&&a.bidPaise>=defaultPrice?'selected':''}>${a.shares} · Full</option>
    </select></label>
    <div class="preview" id="preview"></div></div>`;
}
function updateResult() {
  if (!$('#shares')) return;
  const a=current();
  const price=Math.round(Number($('#finalPrice').value)*100);
  const qty=Number($('#shares').value);
  const invalid=!$('#finalPrice').checkValidity()?'Choose a final price within the band.':
    qty>0&&price>a.bidPaise?'Your bid was below the final price. Select zero shares.':'';
  $('#preview').textContent=invalid||`Debit ${money(qty*price)}  ·  Release ${money(a.blockedPaise-qty*price)}`;
  $('[data-action="ALLOT"]').disabled=!!invalid;
}
function current() {
  const id=location.hash.split('/')[1];
  return state.applications.find(a=>a.id===id) || state.applications.at(-1);
}
function tracker() {
  const a=current();
  if (!a) return `<div class="panel empty"><h2>No applications yet</h2><p>Select a fictional issue to try the complete process.</p><a class="primary" href="#explore">Explore IPOs ${icon('arrow')}</a></div>`;
  const i=bySymbol(a.form.symbol);
  const [who,title,detail]=nextStep(a);
  const items=state.applications.map(x=>`<a class="tab ${x===a?'on':''}" href="#applications/${x.id}">${bySymbol(x.form.symbol).name}</a>`).join('');
  const timeline=a.history.slice().reverse().map(e=>`<li>
    <div><strong>${e.actor}</strong><time>${clock.format(new Date(e.at))} IST</time></div>
    <p>${e.detail}</p><small>Available ${money(e.availablePaise)} <span>·</span> Total held ${money(e.blockedPaise)}</small>
    </li>`).join('');
  const controls=a.allowed.map((op,k)=>`<button type="button" class="${k===0?'primary full':'secondary'}" data-action="${op}">${actions[op]}${k===0?icon('arrow'):''}</button>`).join('');
  const facts=[
    ['Route',routeName(a.form.route)],['Applied',a.shares+' shares × '+money(a.bidPaise)+(a.form.limitPaise==null?' (cut-off)':'')],
    ['Exchange',a.exchangeRef?label(a.bidStatus)+' · '+a.exchangeRef:label(a.bidStatus)],
    ...(a.form.route==='BROKER_UPI'?[['UPI mandate',label(a.mandateStatus)]]:[]),
    ['Hold reference',a.blockRef||'—'],['Allotment',a.allottedShares!=null?`${label(a.result)} · ${a.allottedShares} at ${money(a.finalPricePaise)}`:label(a.result)],
    ['Demat credit',a.creditedShares+' shares']
  ];
  return `${state.applications.length>1?`<div class="tabs">${items}</div>`:''}
    <div class="columns track">
      <div>
        <section class="panel step">
          <div class="panelTitle"><div class="issuer">${logo(i.symbol)}<div><h2>${i.name}</h2><small>${routeName(a.form.route)} · ${a.shares} shares · ${money(a.amountPaise)}</small></div></div></div>
          <div class="stepBody">
            <div class="eyebrow">${a.phase==='COMPLETE'?'Final position':'Simulate · '+who}</div><h2>${title}</h2><p>${detail}</p>
            ${a.phase==='AWAITING_ALLOTMENT'?resultControls(a,i):''}
            <div class="buttons">${controls||`<a class="primary" href="#explore">Explore another IPO ${icon('arrow')}</a>`}</div>
          </div>
        </section>
        <section class="panel facts"><h2>Application details</h2>
          <dl>${facts.map(([k,v])=>`<div><dt>${k}</dt><dd>${v}</dd></div>`).join('')}</dl>
          <div class="summary">${[['Blocked',a.blockedPaise],['Debited',a.debitedPaise],['Released',a.releasedPaise]].map(([k,v])=>`<div><small>${k}</small><b>${money(v)}</b></div>`).join('')}</div>
        </section>
      </div>
      <section class="panel timeline"><div class="panelTitle"><h2>Activity log</h2>${icon('history')}</div><ol>${timeline}</ol></section>
    </div>`;
}
function guide() {
  return `<article class="panel guide">
    <h2>What happens after you apply?</h2>
    <p>An IPO lets a company offer its shares to the public. In India, an Application Supported by Blocked Amount (ASBA) reserves money in your bank account while your bid is considered. A lien reduces what you can spend.</p>
    <div class="guideGrid">
    <div><h3>Bank ASBA</h3><ol><li>Choose a lot quantity and price, then authorise the bank.</li><li>The self-certified syndicate bank (SCSB) blocks the funds in your account.</li><li>The bank uploads the bid. The exchange checks PAN and demat details with the depository.</li></ol></div>
    <div><h3>Broker UPI</h3><ol><li>The broker sends the bid and UPI ID to the exchange.</li><li>After verification, the sponsor bank sends a mandate through the UPI network.</li><li>Approve in the UPI app. Your own bank confirms the block.</li></ol></div>
    </div>
    <h3>What cut-off means</h3><p>You accept the final issue price anywhere in the band. The demo reserves funds at the upper price. With a specific price, a bid below the final price receives no shares.</p>
    <h3>Who allocates the shares?</h3><p>The registrar reconciles valid bids and confirmed blocks. The designated exchange approves the basis of allotment. If valid applications outnumber the available minimum lots, a draw may be needed. This demo lets you practise each result.</p>
    <h3>Follow ₹30,000 through settlement</h3><p>Two lots of 150 shares at ₹100 reserve ₹30,000. With one lot allotted at ₹98, the debit is ₹14,700. Releasing the remaining ₹15,300 leaves ₹85,300 available from the starting ₹1,00,000. The depository separately confirms 150 shares.</p>
    <p>Each scenario advances on button clicks. Real deadlines come from the issue and partner schedule. No real PAN, demat ID, bank information or UPI PIN is needed here.</p>
    <a href="#explore" class="primary">Try an application ${icon('arrow')}</a>
  </article>`;
}
function render() {
  if (!state) return;
  const page=location.hash.startsWith('#applications')?'applications':location.hash==='#guide'?'guide':'explore';
  $('#count').textContent=state.applications.length;
  document.querySelectorAll('nav a').forEach(el=> {
    if (el.hash==='#'+page) el.setAttribute('aria-current','page'); else el.removeAttribute('aria-current');
  });
  const titles={
    explore:['Explore IPOs','Select a company and practise a mainboard retail bid.'],
    applications:['My applications','Simulate partner responses and track the money at each step.'],
    guide:['How it works','Follow an Indian IPO from the first bid to demat credit.']
  };
  root.innerHTML=`<div class="intro"><div><h1>${titles[page][0]}</h1><p>${titles[page][1]}</p></div><span class="account">${icon('bank')}Practice account · 0426</span></div>
    ${page==='guide'?guide():balances()+(page==='applications'?tracker():`<div class="columns">${market()}${ticket()}</div>`)}`;
  updateQuote();
  updateResult();
}
root.addEventListener('input', e=>{
  if (e.target.closest('#ticket')) { if (e.target.id!=='consent') $('#consent').checked=false; updateQuote(); }
  if (e.target.closest('.resultFields')) updateResult();
});
root.addEventListener('click',e=>{
  const btn=e.target.closest('button');
  if (!btn || busy) return;
  const {symbol:s,delta,action}=btn.dataset;
  if (s) {
    symbol=s; limit=null; cutoff=true; lots=2;
    render();
    if (innerWidth<850) $('#ticket').scrollIntoView({block:'nearest',behavior:'smooth'});
  } else if (delta) {
    $('#lots').value=Math.max(1,Math.min(1000, Math.floor(lots||0)+Number(delta)));
    $('#consent').checked=false;
    updateQuote();
  } else if (action) {
    const id=current().id;
    const body={action};
    if (action==='ALLOT') {
      body.allottedShares=Number($('#shares').value);
      body.finalPricePaise=Math.round(Number($('#finalPrice').value)*100);
    }
    const withdrawal=action==='REQUEST_WITHDRAWAL';
    send(withdrawal?`applications/${id}/withdraw`:`demo/applications/${id}/events`,withdrawal?{}:body,
      ()=>window.scrollTo({top:0,behavior:'instant'}));
  }
});
root.addEventListener('submit', e=>{
  e.preventDefault();
  if (e.target.id!=='ticket') return;
  updateQuote();
  send('applications',{symbol,route,lots,limitPaise:cutoff?null:Math.round(limit*100),consent:$('#consent').checked},
    ()=>{const a=existing(symbol);if(a) location.hash='applications/'+a.id;});
});
$('#new').onclick=()=>{ $('#reset').returnValue=''; $('#reset').showModal(); };
$('#reset').onclose=()=>{
  if ($('#reset').returnValue==='ok') send('demo/new',{},()=>{
    symbol='SAHYADRI'; lots=2; route='BANK_ASBA'; cutoff=true; limit=null; location.hash='explore';
  });
};
window.addEventListener('hashchange',()=>{ render(); window.scrollTo(0,0); });
api('desk').then(data=>{state=data;render();}).catch(()=>{
  root.innerHTML='<h1>Cannot reach IPO Lab</h1><p>Start the Spring Boot server, then refresh this page.</p>';
});

