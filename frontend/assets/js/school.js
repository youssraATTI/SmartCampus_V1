mountApp("school","Cours et planning","Emploi du temps des promotions",async main=>{
 const role=getRole(),staff=["ADMIN","PERSONNEL"].includes(role),allowed=staff||role==="PROFESSEUR",esc=escapeHtml;
 let data,proposals=[],rooms=[],notifications=[];
 async function fetchAll(){
   const requests=[apiGet("/api/school/me")];
   if(allowed) requests.push(apiGet("/api/school/proposals"),apiGet("/api/rooms?availableOnly=true"));
   else requests.push(apiGet("/api/profile/notifications"));
   const [r,p,rr]=await Promise.all(requests);
   if(!r.ok){main.textContent=apiMessage(r);return false;}
   data=r.data; proposals=allowed&&p?.ok?p.data.proposals:[]; rooms=rr?.ok?rr.data.rooms:[];
   notifications=!allowed&&p?.ok?p.data.items||[]:[];
   return true;
 }
 if(!await fetchAll())return;
 const {modules,group}=data;
 if(!modules.length){main.textContent="Aucun enseignement attribué à ce compte.";return;}
 const groups=[...new Set(modules.map(m=>m.group))], label=g=>g.slice(0,-1)+" · "+g.slice(-1)+"A";
 const days=["Lundi","Mardi","Mercredi","Jeudi","Vendredi","Samedi","Dimanche"];
 const dayString=d=>[d.getFullYear(),String(d.getMonth()+1).padStart(2,"0"),String(d.getDate()).padStart(2,"0")].join("-");
 const monday=s=>{const d=new Date(s.slice(0,10)+"T12:00");d.setDate(d.getDate()-(d.getDay()+6)%7);return dayString(d);};
 const fmt=d=>new Date(d+"T12:00").toLocaleDateString("fr-FR",{day:"numeric",month:"long",year:"numeric"});
 main.innerHTML=`<section class="sheet school-form plan-tools"><div class="school-grid">
 <label>Promotion<select id="promotion">${groups.map(g=>'<option value="'+g+'">'+label(g)+'</option>').join("")}</select></label>
 <label>Semestre<select id="semester"></select></label><label>Semaine<select id="week"></select></label>
 </div><div id="plan-status" class="school-result" role="status"></div>
 <div id="schedule" class="schedule-scroll"></div>
 <details class="module-list"><summary>Modules du semestre</summary><div id="programme"></div></details></section>
 ${role==="ETUDIANT"?`<section class="sheet"><div class="panel-head"><h3>Informations sur mes cours</h3><a href="notifications.html">Toutes les notifications</a></div><div>${notifications.filter(n=>["Nouvelle séance","Séance modifiée","Séance annulée"].includes(n.subject||n.title)).slice(0,6).map(n=>`<article><strong>${esc(n.subject||n.title)}</strong><p>${esc(n.body||n.message)}</p></article>`).join("")||"<p>Aucun changement de planning signalé.</p>"}</div></section>`:""}
 ${allowed?`<section class="sheet school-form" id="editor"><h3 id="editor-title">${staff?"Programmer une séance":"Proposer une séance"}</h3>
 <form><input type="hidden" name="action" value="ADD"><input type="hidden" name="target">
 <label>Module<select required name="module"></select></label><div class="school-grid">
 <label>Format<select name="type"><option>Cours</option><option>TD</option><option>TP</option></select></label>
 <label>Salle<select name="room" required>${rooms.map(room=>'<option value="'+esc(room.id)+'">'+esc(room.id+" · "+room.name)+'</option>').join("")}</select></label>
 <label>Début<input name="start" type="datetime-local" required></label>
 <label>Fin<input name="end" type="datetime-local" required></label></div>
 <label>Motif<textarea name="reason" rows="2" maxlength="500" ${staff?"":"required"} placeholder="Séance supplémentaire, rattrapage, absence…"></textarea></label>
 <button class="btn btn-primary">${staff?"Publier":"Envoyer au personnel"}</button><button type="button" id="clear" class="btn btn-outline">Nouvelle séance</button>
 <div role="status" id="result" class="school-result"></div></form></section>
 <section class="sheet"><h3>${staff?"Demandes de modification du planning":"Mes demandes de planning"}</h3><div id="proposals"></div></section>`:""}
 `;
 const el=id=>main.querySelector("#"+id), select=el("promotion"), semester=el("semester"), week=el("week"), form=main.querySelector("form");
 select.value=group||groups.find(g=>g==="MGSI3")||groups[0];
 function selection(){return data.sessions.filter(s=>s.group===select.value&&Number(s.semester)===Number(semester.value));}
 function setSemester(){
   const sems=[...new Set(modules.filter(m=>m.group===select.value).map(m=>m.semester))].sort((a,b)=>a-b);
   semester.innerHTML=sems.map(n=>'<option>'+n+'</option>').join("");
   const even=new Date().getMonth()>=1&&new Date().getMonth()<=6;
   semester.value=sems.find(n=>n%2===(even?0:1))??sems[0];setWeek();
 }
 function setWeek(preferred){
   const weeks=[...new Set(selection().map(s=>monday(s.start)))].sort();
   week.innerHTML=weeks.map(w=>'<option value="'+w+'">Du '+fmt(w)+'</option>').join("");
   if(preferred&&weeks.includes(preferred)) week.value=preferred;
   else week.value=weeks.find(w=>w>=monday(dayString(new Date())))||weeks.at(-1)||"";
   show();
 }
 function resetEditor(){
   if(!form)return;form.reset();form.elements.action.value="ADD";form.elements.target.value="";
   form.elements.module.disabled=false;form.elements.type.disabled=false;
   for(const key of ["room","start","end"])form.elements[key].disabled=false;
   el("editor-title").textContent=staff?"Programmer une séance":"Proposer une séance";
   form.elements.module.innerHTML=modules.filter(m=>m.group===select.value&&m.semester===Number(semester.value)&&m.email)
     .map(m=>'<option value="'+esc(m.name)+'">'+esc(m.name+" · "+m.teacher)+'</option>').join("");
 }
 function show(){
   const list=modules.filter(m=>m.group===select.value&&m.semester===Number(semester.value));
   el("programme").innerHTML="<ul>"+list.map(m=>"<li>"+esc(m.name)+(m.teacher?" · "+esc(m.teacher):"")+"</li>").join("")+"</ul>";
   const selected=selection().filter(s=>monday(s.start)===week.value);
   const cols=days.map((day,i)=>{
     const sessions=selected.filter(s=>(new Date(s.start).getDay()+6)%7===i).sort((a,b)=>a.start.localeCompare(b.start));
     if(i>=5&&!sessions.length)return "";
     return `<div class="schedule-day"><h4>${day}</h4>${sessions.map(s=>`<div class="schedule-slot"><time>${esc(s.start.slice(11,16))} – ${esc(s.end.slice(11,16))}</time><strong>${esc(s.module)}</strong><small>${esc(s.type+" · "+s.room)}</small><small>${esc(s.teacher)}</small>${allowed&&new Date(s.start)>new Date()?`<div class="slot-actions"><button class="btn btn-outline btn-sm" data-move="${esc(s.id)}">${staff?"Modifier":"Déplacer"}</button><button class="btn btn-outline btn-sm" data-cancel="${esc(s.id)}">${staff?"Annuler":"Signaler absence"}</button></div>`:""}</div>`).join("")||'<span class="muted">—</span>'}</div>`;
   }).join("");
   el("schedule").innerHTML=selected.length?'<div class="schedule-grid">'+cols+'</div>':Number(semester.value)===6?"<p>Semestre consacré au projet de fin d’études.</p>":"<p>Aucune séance programmée pour cette semaine.</p>";
   el("schedule").querySelectorAll("[data-move]").forEach(b=>b.onclick=()=>edit(selected.find(s=>s.id===b.dataset.move),"MOVE"));
   el("schedule").querySelectorAll("[data-cancel]").forEach(b=>b.onclick=()=>edit(selected.find(s=>s.id===b.dataset.cancel),"CANCEL"));
   if(form){resetEditor();el("editor").hidden=!list.some(m=>m.email);}
 }
 function edit(s,action){
   if(!form||!s)return;
   form.elements.action.value=action;form.elements.target.value=s.id;
   form.elements.module.value=s.module;form.elements.module.disabled=true;
   form.elements.type.value=s.type;form.elements.type.disabled=true;
   form.elements.room.value=s.room;form.elements.start.value=s.start.slice(0,16);form.elements.end.value=s.end.slice(0,16);
   for(const key of ["room","start","end"])form.elements[key].disabled=action==="CANCEL";
   el("editor-title").textContent=action==="CANCEL"?(staff?"Annuler la séance":"Signaler une absence"):(staff?"Modifier la séance":"Proposer un déplacement");
   el("editor").scrollIntoView({behavior:"smooth",block:"start"});
 }
 function renderProposals(){
   if(!allowed)return;
   const names={ADD:"Nouvelle séance",MOVE:"Déplacement",CANCEL:"Annulation / absence"};
   el("proposals").innerHTML=proposals.map(p=>`<article><strong>${esc(names[p.action]+" · "+p.module+" · "+p.group)}</strong>
   <span class="tag ${bookingStatusClass(p.status)}">${bookingStatusLabel(p.status)}</span><p>${formatDateTime(p.start)} · ${esc(p.room)}</p><p>${esc(p.owner)} · ${esc(p.reason||"")}</p>
   ${staff&&p.status==="PENDING"?`<button class="btn btn-primary btn-sm" data-decision="true" data-id="${esc(p.id)}">Accepter</button><button class="btn btn-outline btn-sm" data-decision="false" data-id="${esc(p.id)}">Refuser</button>`:""}</article>`).join("")||"<p>Aucune demande.</p>";
   el("proposals").querySelectorAll("[data-decision]").forEach(b=>b.onclick=async()=>{
     const res=await apiPost("/api/school/proposals/"+b.dataset.id,{approve:b.dataset.decision==="true"},true);
     el("plan-status").dataset.error=!res.ok;el("plan-status").textContent=apiMessage(res);
     if(res.ok&&await fetchAll()){setWeek(week.value);renderProposals();}
   });
 }
 select.onchange=setSemester;semester.onchange=()=>setWeek();week.onchange=show;
 setSemester();renderProposals();
 if(!allowed)return;
 el("clear").onclick=resetEditor;
 form.onsubmit=async e=>{
   e.preventDefault();const button=form.querySelector("button");button.disabled=true;
   try{
     const body={group:select.value,semester:semester.value,...Object.fromEntries(new FormData(form))};
     if(body.action==="CANCEL"&&!confirm("Confirmer l’annulation de cette séance ?"))return;
     const res=await apiPost("/api/school/sessions",body,true);
     if(res.ok&&await fetchAll()){setWeek(body.start?monday(body.start):week.value);renderProposals();}
     el("result").dataset.error=!res.ok;el("result").textContent=apiMessage(res);
   }finally{button.disabled=false;}
 };
});
