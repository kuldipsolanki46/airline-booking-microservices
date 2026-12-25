'use strict';
const $=id=>document.getElementById(id), base='/api/v1';
let tokens=null,user=null,refreshing=null,view='flights',selected=null,editId=null,key=null,keyPayload=null,register=false,route=null;
const money=n=>new Intl.NumberFormat('en-IN',{style:'currency',currency:'INR'}).format(n);
const date=s=>String(s??'').replace('T',' ').slice(0,16);
const esc=s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
function notice(s='',error=false){$('notice').textContent=s;$('notice').classList.toggle('error',error);if(s)window.scrollTo({top:0,behavior:'smooth'});}
async function raw(path,method='GET',body,headers={}){const r=await fetch(base+path,{method,headers:{Accept:'application/json',...(body!==undefined?{'Content-Type':'application/json'}:{}),...headers},body:body===undefined?undefined:JSON.stringify(body)});const text=await r.text();let data;try{data=JSON.parse(text)}catch{data=text}if(!r.ok){const e=new Error(data?.failureReason||data?.message||data?.detail||data?.error||`Request failed (${r.status})`);e.status=r.status;throw e}return data;}
async function api(path,method='GET',body,headers={}){const old=tokens?.accessToken;const auth=()=>({...headers,...(tokens?{Authorization:'Bearer '+tokens.accessToken}:{})});try{return await raw(path,method,body,auth())}catch(e){if(e.status!==401||!tokens)throw e;if(tokens.accessToken===old){if(!refreshing)refreshing=raw('/auth/refresh','POST',{refreshToken:tokens.refreshToken}).then(t=>tokens=t).catch(err=>{tokens=null;user=null;sync();show('flights');throw err}).finally(()=>refreshing=null);await refreshing;}return raw(path,method,body,auth());}}
function sync(){$('account').textContent=user?'Sign out · '+user.name:'Sign in';$('bookNav').hidden=user?.role!=='USER';$('adminNav').hidden=user?.role!=='ADMIN';}
function show(v){view=v;for(const s of ['flights','bookings','admin'])$(s).hidden=s!==v;notice();if(v==='flights')loadFlights();if(v==='bookings')loadBookings();if(v==='admin'){loadFlights(0,true)}}
async function safe(fn){try{await fn()}catch(e){notice(e.message,true)}}
function bindForm(id,fn){$(id).addEventListener('submit',async e=>{e.preventDefault();const b=e.target.querySelector('button:not([type="button"])');b.disabled=true;try{await fn(Object.fromEntries(new FormData(e.target)))}catch(err){const d=e.target.closest('dialog');if(d?.open){let p=d.querySelector('.formError');if(!p){p=document.createElement('p');p.className='formError';p.style.color='#b91c1c';p.setAttribute('role','alert');e.target.prepend(p)}p.textContent=err.message}else notice(err.message,true)}finally{b.disabled=false}})}
function pages(id,data,fn){const el=$(id);el.replaceChildren();if(!data||Array.isArray(data))return;const p=data.number??0,t=data.totalPages??0;for(const [label,n,disabled] of [['Previous',p-1,p===0],['Next',p+1,p+1>=t]]){const b=document.createElement('button');b.textContent=label;b.disabled=disabled;b.className='secondary';b.onclick=()=>fn(n);el.append(b);if(label==='Previous'){const s=document.createElement('span');s.textContent=`Page ${t?p+1:0} of ${t}`;el.append(s)}}}
function action(parent,label,fn){const b=document.createElement('button');b.textContent=label;b.onclick=async()=>{b.disabled=true;await safe(fn);b.disabled=false};parent.append(b)}
async function loadFlights(page=0,admin=false){await safe(async()=>{const data=await api(!admin&&route?'/flights/search?'+new URLSearchParams(route):`/flights?page=${page}&size=10&sortBy=departure&sortDir=asc`);const list=$(admin?'adminFlights':'flightList');list.replaceChildren();const rows=Array.isArray(data)?data:data.content??[];if(!rows.length)list.textContent='No flights found.';for(const f of rows){const c=document.createElement('article');c.className='card';c.innerHTML=`<div><small>${esc(f.flightNumber)}</small><h3>${esc(f.source)} → ${esc(f.destination)}</h3><div class="muted">${esc(date(f.departure))} — ${esc(date(f.arrival))}</div><small>${esc(f.availableSeats)} seats available / ${esc(f.totalSeats)}</small></div><div><div class="price">${esc(money(f.price))}</div><div class="actions"></div></div>`;const a=c.querySelector('.actions');if(admin){action(a,'Edit',()=>openEdit(f));action(a,'Delete',async()=>{if(confirm('Delete this flight?')){await api('/flights/'+f.id,'DELETE');await loadFlights(page,true);notice('Flight deleted.')}})}else if(f.availableSeats>0&&user?.role!=='ADMIN')action(a,'Reserve',()=>{if(!user){openAuth();return}selected=f;key=null;keyPayload=null;$('reserveForm').reset();$('reserveForm').elements.seats.max=Math.min(10,f.availableSeats);$('reserveDetails').textContent=`${f.flightNumber}: ${f.source} → ${f.destination}`;estimate();openDialog('reserve')});list.append(c)}pages(admin?'adminPages':'flightPages',data,p=>loadFlights(p,admin))})}

async function loadBookings(page = 0) {
    await safe(async () => {
        const data = await api(
            `/bookings?page=${page}&size=10`
        );

        const list = $('bookingList');

        list.replaceChildren();

        for (const b of data.content ?? []) {

            const card = document.createElement('article');

            card.className = 'card';

            const price = b.totalPrice == null
                ? 'Price pending'
                : money(b.totalPrice);

            card.innerHTML = `
                <div>
                    <small>Reservation #${esc(b.id)}</small>

                    <h3>Flight #${esc(b.flightId)}</h3>

                    <span class="status ${
                        b.status === 'CANCELLED'
                        || b.status === 'REJECTED'
                            ? 'cancelled'
                            : ''
                    }">
                        ${esc(b.status)}
                    </span>

                    <p>
                        ${esc(b.seatCount)} seat(s)
                        · ${esc(price)}
                    </p>

                    <small>${esc(date(b.createdAt))}</small>

                    ${b.failureReason
                        ? `<p class="muted">
                            ${esc(b.failureReason)}
                           </p>`
                        : ''
                    }
                </div>

                <div class="actions"></div>
            `;

            if (
                b.status === 'CONFIRMED'
                || b.status === 'PENDING'
            ) {
                action(
                    card.querySelector('.actions'),
                    'Cancel booking',
                    async () => {

                        if (!confirm('Cancel this reservation?')) {
                            return;
                        }

                        const result = await api(
                            '/bookings/' + b.id,
                            'DELETE'
                        );

                        await loadBookings(page);

                        notice(
                            result.status === 'CANCELLED'
                                ? 'Booking cancelled.'
                                : 'Cancellation requested. Refresh to check status.'
                        );
                    }
                );
            }

            list.append(card);
        }

        if (!list.children.length) {
            list.textContent = 'No bookings yet.';
        }

        pages('bookingPages', data, loadBookings);
    });
}

$('reloadBookings').onclick = () => loadBookings();

function openDialog(id){const d=$(id);d.querySelector('.formError')?.remove();d.showModal()}
function openAuth(){register=false;authMode();$('authForm').reset();openDialog('auth')}
function authMode(){$('authTitle').textContent=register?'Create account':'Sign in';$('authSubmit').textContent=$('authTitle').textContent;$('switchAuth').textContent=register?'Already registered? Sign in':'Create account';$('nameField').hidden=!register;$('authForm').elements.name.required=register;$('authForm').elements.password.minLength=register?12:0;$('authForm').elements.password.autocomplete=register?'new-password':'current-password'}
$('switchAuth').onclick=()=>{register=!register;authMode()};$('account').onclick=()=>safe(async()=>{if(!user){openAuth();return}try{await raw('/auth/logout','POST',{refreshToken:tokens.refreshToken})}finally{tokens=null;user=null;sync();show('flights')}});
bindForm('authForm',async d=>{if(register)await raw('/auth/register','POST',d);tokens=await raw('/auth/login','POST',{email:d.email,password:d.password});try{user=await api('/auth/me')}catch(e){tokens=null;throw e}$('auth').close();sync();show(user.role==='ADMIN'?'admin':'flights');notice('Signed in successfully.')});
function estimate(){$('estimate').textContent='Estimated total: '+money(selected.price*Number($('reserveForm').elements.seats.value))}$('reserveForm').elements.seats.oninput=estimate;
bindForm('reserveForm',async d=>{const payload={flightId:selected.id,seatCount:Number(d.seats)};const serialized=JSON.stringify(payload);if(keyPayload!==serialized){key=crypto.randomUUID();keyPayload=serialized}const b=await api('/bookings','POST',payload,{'Idempotency-Key':key});$('reserve').close();show('bookings');notice(
        b.status === 'CONFIRMED'
            ? 'Reservation #' + b.id + ' confirmed.'
            : 'Reservation submitted. Current status: ' + b.status
    )});
function openEdit(f){editId=f?.id??null;const form=$('editForm');form.reset();if(f)for(const n of ['flightNumber','source','destination','departure','arrival','totalSeats','price'])form.elements[n].value=f[n];openDialog('edit')}
$('newFlight').onclick=()=>openEdit();bindForm('editForm',async d=>{await api('/flights'+(editId?'/'+editId:''),editId?'PUT':'POST',{...d,totalSeats:Number(d.totalSeats),price:Number(d.price)});$('edit').close();loadFlights(0,true);notice('Flight saved.')});
bindForm('search',async d=>{if(!d.source.trim()||!d.destination.trim())throw new Error('Enter both source and destination.');route=d;await loadFlights()});$('reset').onclick=()=>{route=null;$('search').reset();loadFlights()};$('reload').onclick=()=>loadFlights();document.querySelectorAll('[data-view]').forEach(b=>b.onclick=()=>show(b.dataset.view));document.querySelectorAll('.close').forEach(b=>b.onclick=()=>b.closest('dialog').close());sync();show('flights');