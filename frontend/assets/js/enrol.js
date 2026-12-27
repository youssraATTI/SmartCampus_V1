mountApp("enrol","Scolarité","Attribution des accès étudiants",async main=>{
  const esc=escapeHtml;
  const fields=(direct=false)=>`<label>Adresse attribuée par la scolarité<input required name="email" type="email" placeholder="prenom.nom@ensa.ma"></label>
  <label><input type="checkbox" name="existing">Cette adresse possède déjà un compte étudiant</label>
  <label><input type="checkbox" name="verified" required>J’ai vérifié l’identité et l’inscription dans cette promotion au guichet.</label>
  ${direct?`<div id="initial-password"><label>Mot de passe provisoire (facultatif)<input name="temporaryPassword" type="password" minlength="8" maxlength="72" autocomplete="new-password"></label>
<p class="muted">Si renseigné, remettez-le à l’étudiant en personne. Il pourra le modifier dans Mon profil. Sinon, un code d’activation sera généré.</p></div>`:""}
  <button class="btn btn-primary">Valider le dossier</button>`;
  main.innerHTML=`<section id="enrol-direct" class="sheet school-form"><details open><summary>Inscrire un étudiant depuis le registre de l’école</summary>
    <form data-id="direct"><div class="school-grid">
<label>Nom<input name="last" required maxlength="60" autocomplete="family-name"></label>
<label>Prénom<input name="first" required maxlength="60" autocomplete="given-name"></label>
<label>Filière<select name="track" required><option value="">Choisir</option><option>MGSI</option><option>GI</option><option>IID</option></select></label>
<label>Année du cycle ingénieur<select name="year" required><option value="">Choisir</option><option value="1">1re année</option><option value="2">2e année</option><option value="3">3e année</option></select></label>
</div>${fields(true)}</form></details></section>
    <div id="status" class="school-result" role="status"></div>
    <section class="sheet school-form"><h3>Demandes à vérifier</h3><div id="pending"></div></section>
    <section class="sheet"><details><summary>Dossiers traités</summary><div id="done"></div></details></section>`;
  const status=main.querySelector("#status");
  const directForm=main.querySelector('[data-id="direct"]');
  const initial=directForm.elements.temporaryPassword;
  function syncPassword(){
    const existing=directForm.elements.existing.checked;
    initial.disabled=existing;
    main.querySelector("#initial-password").hidden=existing;
    if(existing) initial.value="";
  }
  directForm.elements.existing.addEventListener("change",syncPassword);
  syncPassword();
  async function refresh(){
    const r=await apiGet("/api/school/requests");
    if(!r.ok){main.textContent=apiMessage(r);return;}
    const rows=r.data.requests;
    const title=t=>esc(t.id+" · "+t.student.first+" "+t.student.last+" · "+t.student.track+" "+t.student.year+"A");
    main.querySelector("#pending").innerHTML=rows.filter(t=>t.status==="NEW").map(t=>
      `<article><details><summary>${title(t)}</summary><p>${esc(t.contact)}</p><p>${esc(t.problem)}</p>
      <form data-id="${esc(t.id)}">${fields()}<button class="btn btn-outline" formnovalidate name="reject">Refuser</button></form></details></article>`
    ).join("")||"Aucune demande en attente.";
    main.querySelector("#done").innerHTML=rows.filter(t=>t.status!=="NEW").map(t=>"<p>"+title(t)+" · "+(t.status==="DONE"?esc(t.address):"Refusé")+"</p>").join("")||"Aucun dossier traité.";
  }
  main.onsubmit=async e=>{
    e.preventDefault();
    const form=e.target,id=form.dataset.id,reject=e.submitter?.name==="reject";
    if(!confirm(reject?"Refuser cette demande ?":"Confirmer l’adresse après vérification au guichet ?"))return;
    const {first,last,track,year,email,verified,existing,temporaryPassword}=Object.fromEntries(new FormData(form));
    const student=id==="direct"?{first,last,track,year:Number(year)}:null;
    const r=await apiPost("/api/school/requests/"+id,{student,email,verified:!!verified,existing:!!existing,reject,temporaryPassword:id==="direct"&&!existing?temporaryPassword:undefined},true);
    status.dataset.error=!r.ok;
    status.textContent=apiMessage(r);
    if(r.ok){
      form.reset();
      if(form===directForm)syncPassword();
      if(!reject){
        status.innerHTML="<strong>"+esc(r.data.email)+"</strong>"+(r.data.code?
          "<p>Remettez ce code à l’étudiant en personne. Il dispose de 15 minutes pour choisir son mot de passe depuis Connexion → Activer mon accès.</p><code>"+esc(r.data.code)+"</code><button class='btn btn-outline'>Masquer le code</button>":
          r.data.temporaryPasswordSet?
          "<p>Compte créé et rattaché. L’étudiant peut se connecter avec le mot de passe provisoire saisi. Invitez-le à le modifier dans Mon profil.</p>":
          "<p>Compte existant rattaché. Son mot de passe est inchangé.</p>");
        const hide=status.querySelector("button");
        if(hide)hide.onclick=()=>status.textContent="Code masqué.";
      }
      await refresh();
    }
    status.scrollIntoView({block:"center"});
  };
  await refresh();
});