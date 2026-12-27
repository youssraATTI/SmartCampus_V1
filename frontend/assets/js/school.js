mountApp("school","Cours et planning","ENSA Khouribga · Cycle ingénieur",async main=>{
 const r=await apiGet("/api/school/me");
 if(!r.ok){main.textContent=r.data?.message||"Accès indisponible";return;}
 const {modules,sessions,group}=r.data, esc=escapeHtml;
 if(!modules.length){main.textContent="Aucun enseignement attribué à ce compte pour le moment.";return;}
 const tracks={MGSI:"Management et gouvernance des systèmes d’information",GI:"Génie informatique",IID:"Informatique et ingénierie des données"};
 const label=g=>g.slice(0,-1)+" · "+g.slice(-1)+"A";
 const groups=[...new Set(modules.map(m=>m.group))];
 const professor=getRole()==="PROFESSEUR";
 const allowed=["ADMIN","PERSONNEL","PROFESSEUR"].includes(getRole());
 main.innerHTML=`<section class="sheet school-form">
 <label>Promotion<select id="promotion">${groups.map(g=>'<option value="'+g+'">'+label(g)+'</option>').join("")}</select></label>
 <h3 id="track"></h3>
 <details><summary>Modules de la promotion</summary><div id="programme"></div></details></section>
 <section class="sheet"><div class="week-tools"><h3>Emploi du temps</h3><button class="btn btn-outline" id="prev" aria-label="Semaine précédente">‹</button><strong id="range"></strong><button class="btn btn-outline" id="next" aria-label="Semaine suivante">›</button><button id="today" class="btn btn-outline">Aujourd’hui</button></div>
 <div id="schedule" class="week-board"></div><div id="changes"></div><a href="bookings.html">Mes réservations</a></section>
 <section class="sheet school-form" id="editor" hidden><h3>${professor?"Proposer une séance":"Programmer une séance"}</h3>
 <form><label>Module<select required name="module"></select></label><div class="school-grid">
 <label>Format<select name="type"><option>Cours</option><option>TD</option><option>TP</option><option>Rattrapage</option></select></label>
 <label>Salle<select name="room" required></select></label>
 <label>Début<input name="start" type="datetime-local" required></label>
 <label>Fin<input name="end" type="datetime-local" required></label></div>
 <button class="btn btn-primary">${professor?"Envoyer pour validation":"Réserver et publier"}</button><div role="status" id="result" class="school-result"></div></form></section>`;
 const el=id=>main.querySelector("#"+id), select=el("promotion"), form=main.querySelector("form");
 select.value=group||groups[groups.length>3?2:0];
 const midnight=d=>new Date(d.getFullYear(),d.getMonth(),d.getDate());
 const plus=(d,n)=>new Date(d.getFullYear(),d.getMonth(),d.getDate()+n);
 const monday=d=>plus(d,-((d.getDay()+6)%7));
 let week;
 function resetWeek(){
   const next=sessions.find(s=>(professor||s.group===select.value)&&new Date(s.end)>new Date());
   week=monday(next?new Date(next.start):new Date());
 }
 function draw(){
   const date=d=>d.toLocaleDateString("fr-FR",{day:"numeric",month:"short"});
   el("range").textContent=date(week)+" – "+date(plus(week,6));
   const rows=sessions.filter(s=>professor||s.group===select.value);
   el("schedule").innerHTML=Array.from({length:7},(_,i)=>{
     const d=plus(week,i);
     const day=rows.filter(s=>+midnight(new Date(s.start))===+d);
     if(i>4&&!day.length)return "";
     return '<div class="day-col"><b>'+d.toLocaleDateString("fr-FR",{weekday:"short",day:"numeric"})+'</b>'+
       (day.map(s=>'<div class="slot"><small>'+s.start.slice(11,16)+' – '+s.end.slice(11,16)+'</small><strong>'+esc(s.module)+'</strong>'+esc(s.type+" · "+s.room)+'<br>'+esc(professor?label(s.group):s.teacher)+'</div>').join("")||'<p class="muted">Libre</p>')+'</div>';
   }).join("");
 }
 el("prev").onclick=()=>{week=plus(week,-7);draw()};
 el("next").onclick=()=>{week=plus(week,7);draw()};
 el("today").onclick=()=>{week=monday(new Date());draw()};
 if(professor) el("schedule").insertAdjacentHTML("beforebegin","<p class='muted'>Toutes vos promotions · Le choix de promotion filtre les modules et la proposition.</p>");
 apiGet("/api/profile/notifications").then(res=>{
   const updates=(res.data?.items||[]).filter(n=>/séance|cours|absence|rattrapage/i.test(n.title||n.subject)).slice(0,3);
   if(updates.length)el("changes").innerHTML="<h4>Actualités des cours</h4>"+updates.map(n=>"<p><b>"+esc(n.title||n.subject)+"</b> · "+esc(n.body||n.message||"")+"</p>").join("");
 });
 function show(){
   const g=select.value, list=modules.filter(m=>m.group===g);
   el("track").textContent=tracks[g.slice(0,-1)];
   el("programme").innerHTML=[...new Set(list.map(m=>m.semester))].map(n=>
    '<details open><summary>Semestre '+n+'</summary><ul>'+list.filter(m=>m.semester===n).map(m=>
    '<li>'+esc(m.name)+(m.teacher?' · '+esc(m.teacher):'')+'</li>').join("")+'</ul></details>').join("");
   resetWeek();draw();
   form.elements.module.innerHTML=list.filter(m=>m.email).map(m=>'<option value="'+esc(m.name)+'">'+esc(m.name+" · "+m.teacher)+'</option>').join("");
   el("result").textContent="";
 }
 select.onchange=show;show();
 if(!allowed)return;
 const rooms=await apiGet("/api/rooms?availableOnly=true");
 if(!rooms.ok)return;
 el("editor").hidden=false;
 form.elements.room.innerHTML=rooms.data.rooms.map(room=>'<option value="'+esc(room.id)+'">'+esc(room.id+" · "+room.name)+'</option>').join("");
 form.onsubmit=async e=>{
   e.preventDefault();
   const button=form.querySelector("button");button.disabled=true;
   try{
     const res=await apiPost("/api/school/sessions",{group:select.value,...Object.fromEntries(new FormData(form))},true);
     if(res.ok){
       const updated=await apiGet("/api/school/me");
       if(updated.ok)sessions.splice(0,sessions.length,...updated.data.sessions);
       show();
     }
     el("result").dataset.error=!res.ok;el("result").textContent=apiMessage(res);
   }finally{button.disabled=false;}
 };
});