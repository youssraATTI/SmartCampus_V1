if (guardRoles(["PERSONNEL","ADMIN"])) mountApp("equipment","Équipements","Inventaire et maintenance des salles",async main=>{
  const esc=escapeHtml, states={FUNCTIONAL:"Fonctionnel",BROKEN:"En panne",MAINTENANCE:"En maintenance",REPLACE:"À remplacer",RETIRED:"Retiré"};
  const [rr,ir]=await Promise.all([apiGet("/api/rooms?availableOnly=false"),apiGet("/api/admin/equipment")]);
  if(!rr.ok||!ir.ok){main.textContent="Inventaire indisponible.";return;}
  const rooms=rr.data.rooms; let rows=ir.data.equipment, editing=null;
  main.innerHTML=`<section class="sheet school-form"><h3 id="equipment-title">Ajouter un équipement</h3><form id="equipment-form">
  <div class="school-grid"><label>Nom<input name="name" required maxlength="100" placeholder="Vidéoprojecteur"></label>
  <label>Salle<select name="roomId" required>${rooms.map(r=>`<option value="${esc(r.id)}">${esc(r.id+" · "+r.name)}</option>`).join("")}</select></label>
  <label>État<select name="status">${Object.entries(states).map(([k,v])=>`<option value="${k}">${v}</option>`).join("")}</select></label></div>
  <label>Observations<textarea name="notes" rows="2" maxlength="500" placeholder="Panne constatée, intervention, remplacement…"></textarea></label>
  <button class="btn btn-primary">Enregistrer</button><button type="button" class="btn btn-outline" id="new-item">Nouveau</button>
  <div id="status" role="status" class="school-result"></div></form></section>
  <section class="sheet"><div class="panel-head"><h3>Inventaire</h3><select id="filter"><option value="">Tous les états</option>${Object.entries(states).map(([k,v])=>`<option value="${k}">${v}</option>`).join("")}</select></div><div id="inventory" class="table-scroll"></div></section>`;
  const $=id=>main.querySelector("#"+id), form=$("equipment-form");
  function render(){
    const filtered=rows.filter(r=>!$("filter").value||r.status===$("filter").value);
    $("inventory").innerHTML='<table class="data"><thead><tr><th>Équipement</th><th>Salle</th><th>État</th><th>Observations</th><th>Action</th></tr></thead><tbody>'+filtered.map(r=>`<tr><td><strong>${esc(r.name)}</strong></td><td>${esc(r.roomId)}</td><td><span class="tag ${r.status==="FUNCTIONAL"?"tag-ok":r.status==="RETIRED"?"tag-busy":"tag-wait"}">${esc(states[r.status])}</span></td><td>${esc(r.notes||"—")}</td><td><button class="btn btn-outline btn-sm" data-edit="${esc(r.id)}">Modifier</button></td></tr>`).join("")+"</tbody></table>";
    $("inventory").querySelectorAll("[data-edit]").forEach(b=>b.onclick=()=>{
      const r=rows.find(x=>x.id===b.dataset.edit);editing=r.id;for(const k of ["name","roomId","status","notes"]) form.elements[k].value=r[k]||"";
      $("equipment-title").textContent="Modifier l’équipement";form.scrollIntoView({behavior:"smooth",block:"center"});
    });
  }
  $("filter").onchange=render;
  $("new-item").onclick=()=>{editing=null;form.reset();$("equipment-title").textContent="Ajouter un équipement";};
  form.onsubmit=async e=>{
    e.preventDefault();const data=Object.fromEntries(new FormData(form)),
      r=editing?await apiPut("/api/admin/equipment/"+editing,data):await apiPost("/api/admin/equipment",data,true);
    $("status").dataset.error=!r.ok;$("status").textContent=apiMessage(r);
    if(r.ok){const fresh=await apiGet("/api/admin/equipment"); if(fresh.ok)rows=fresh.data.equipment; $("new-item").click();render();}
  };
  render();
});
