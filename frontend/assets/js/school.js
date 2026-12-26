mountApp("school","Cours et planning","ENSA Khouribga · Cycle ingénieur",async main=>{
 const r=await apiGet("/api/school/me");
 if(!r.ok){main.textContent=r.data?.message||"Accès indisponible";return;}
 const {modules,sessions,group}=r.data, esc=escapeHtml;
 if(!modules.length){main.textContent="Aucun enseignement attribué à ce compte pour le moment.";return;}
 const tracks={MGSI:"Management et gouvernance des systèmes d’information",GI:"Génie informatique",IID:"Informatique et ingénierie des données"};
 const label=g=>g.slice(0,-1)+" · "+g.slice(-1)+"A";
 const groups=[...new Set(modules.map(m=>m.group))];
 const allowed=["ADMIN","PERSONNEL","PROFESSEUR"].includes(getRole());
 main.innerHTML=`<section class="sheet school-form">
 <label>Promotion<select id="promotion">${groups.map(g=>'<option value="'+g+'">'+label(g)+'</option>').join("")}</select></label>
 <h3 id="track"></h3><p class="muted">Sélection issue des dépliants 2025/2026. Les enseignants et affectations sont fictifs. Les options de GI sont regroupées.</p>
 <div id="programme"></div></section>
 <section class="sheet"><h3>Emploi du temps</h3><div id="schedule"></div><a href="bookings.html">Mes réservations</a></section>
 <section class="sheet school-form" id="editor" hidden><h3>Programmer une séance</h3>
 <form><label>Module<select required name="module"></select></label><div class="school-grid">
 <label>Format<select name="type"><option>Cours</option><option>TD</option><option>TP</option></select></label>
 <label>Salle<select name="room" required></select></label>
 <label>Début<input name="start" type="datetime-local" required></label>
 <label>Fin<input name="end" type="datetime-local" required></label></div>
 <button class="btn btn-primary">Réserver et publier</button><div role="status" id="result" class="school-result"></div></form></section>`;
 const el=id=>main.querySelector("#"+id), select=el("promotion"), form=main.querySelector("form");
 select.value=group||groups[groups.length>3?2:0];
 function show(){
   const g=select.value, list=modules.filter(m=>m.group===g);
   el("track").textContent=tracks[g.slice(0,-1)];
   el("programme").innerHTML=[...new Set(list.map(m=>m.semester))].map(n=>
    '<details open><summary>Semestre '+n+'</summary><ul>'+list.filter(m=>m.semester===n).map(m=>
    '<li>'+esc(m.name)+(m.teacher?' · '+esc(m.teacher):'')+'</li>').join("")+'</ul></details>').join("");
   const fmt=s=>new Date(s).toLocaleString("fr-FR",{dateStyle:"medium",timeStyle:"short"});
   el("schedule").innerHTML=sessions.filter(s=>s.group===g && new Date(s.end)>new Date()).map(s=>
    '<article><strong>'+esc(s.type+" · "+s.module)+'</strong><p>'+fmt(s.start)+' – '+s.end.slice(11,16)+'</p>'+esc(s.room+" · "+s.teacher)+'</article>').join("")||"<p>Aucune séance à venir pour cette promotion.</p>";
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