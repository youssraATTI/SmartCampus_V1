"""Regression check for a disposable local Compose project only."""
import datetime as dt
import json
import os
import re
import secrets
from pathlib import Path
import subprocess
import urllib.error
import urllib.request

if not os.environ.get("COMPOSE_PROJECT_NAME", "").startswith("scverify"):
    raise SystemExit("Use bash ops/smoke.sh")

base = "http://127.0.0.1:18090"
def api(path, data=None, token=None, expected=200, method=None):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    body = None if data is None else json.dumps(data).encode()
    try:
        result = urllib.request.urlopen(urllib.request.Request(base+path, body, headers, method=method), timeout=15)
    except urllib.error.HTTPError as error:
        result = error
    with result:
        if result.status != expected:
            raise RuntimeError(f"{path}: {result.status} (expected {expected})")
        return json.load(result)

with urllib.request.urlopen(base+"/index.html", timeout=10) as page:
    assert b"SmartCampus" in page.read()
# Read the existing disposable demo fixture rather than duplicating its passwords.
catalog = (Path(__file__).resolve().parents[1]/"src/main/java/com/smartcampus/config/DemoCatalog.java").read_text()
fixture = dict(re.findall(r'login\.registerUser\("([^"]+)",\s*"([^"]+)",',catalog))
def demo_account(email):
    return dict(email=email,password=fixture[email])
def random_password():
    return secrets.token_urlsafe(24)
account = demo_account("samira.bennani@ensa.ma")
token = api("/api/auth/login", account)["token"]
start = dt.datetime.now().replace(hour=10, minute=0, second=0, microsecond=0) + dt.timedelta(days=7)
booking = dict(roomId="AMPHI-A", start=start.isoformat(),
               end=(start+dt.timedelta(hours=1)).isoformat(), recurring=False,reason="Travail de groupe")
created = api("/api/bookings", booking, token, 201)["bookings"][0]
api("/api/bookings", booking, token, 409)
admin = api("/api/auth/login", demo_account("admin@ensa.ma"))["token"]
api("/api/bookings/" + created["id"] + "/validate", {}, admin)
def notifications(jwt):
    return api("/api/profile/notifications", token=jwt)["items"]
confirmation = next(n for n in notifications(token)
                    if n["subject"] == "Réservation confirmée" and "AMPHI-A" in n["body"])
assert confirmation not in notifications(admin)
def audit(jwt):
    return api("/api/admin/audit", token=jwt)["events"]

event = next(e for e in audit(admin) if e["type"] == "BOOKING_VALIDATE" and e["details"] == created["id"])
api("/api/admin/audit", token=token, expected=403)
api("/api/auth/forgot-password", {"email": account["email"]})
code = subprocess.check_output(["docker","compose","exec","-T","api","cat","/dev/shm/campus-reset"], text=True).strip()
assert len(code) == 43
api("/api/profile",dict(notificationsEnabled=True),token,method="PUT")
subprocess.run(["docker","compose","restart","api"], check=True)
subprocess.run(["docker","compose","up","-d","--wait","--wait-timeout","210"], check=True)
token = api("/api/auth/login", account)["token"]
rows = api("/api/bookings", token=token)["bookings"]
assert any(r["roomId"] == "AMPHI-A" and dt.datetime.fromisoformat(r["start"]) == start for r in rows)
assert api("/api/profile",token=token)["notificationsEnabled"] is True
assert confirmation in notifications(token)
assert any(r["id"] == created["id"] and r["status"] == "CONFIRMED" for r in rows)
assert event in audit(admin)
reset = {"token":code,"newPassword":random_password()}
api("/api/auth/reset-password", reset)
api("/api/auth/reset-password", reset, expected=400)
api("/api/auth/login", dict(account, password=reset["newPassword"]))
print("Audit and single-use reset after restart OK")
print("UI, login, booking, conflict, confirmation and notification after restart OK")

assert any(n["subject"] == "Mot de passe réinitialisé" for n in notifications(token))
prof = api("/api/auth/login", demo_account("dr.elamine.hajji@ensa.ma"))["token"]
who = dict(first="Nora", last="Exemple", track="MGSI", year=3)
api("/api/auth/register",dict(email="libre@ensa.ma",password=random_password()),expected=403)
ref = api("/api/school/requests", dict(student=who,contact="demo@example.org",problem="Accès"),expected=201)["reference"]
api("/api/school/requests",token=token,expected=403)
decision = dict(email="nora.exemple@ensa.ma",verified=True)
api("/api/school/requests/"+ref,dict(decision,verified=False),admin,400)
issued = api("/api/school/requests/"+ref,decision,admin)
api("/api/school/requests/"+ref,decision,admin,409)
enrolled_password=random_password()
api("/api/auth/reset-password",dict(token=issued["code"],newPassword=enrolled_password))
newjwt=api("/api/auth/login",dict(email=decision["email"],password=enrolled_password))["token"]
session_start=start.replace(hour=19)
session=dict(booking,room="A-204",group="MGSI3",module="DevOps",type="TP",semester="5",
             start=session_start.isoformat(),end=(session_start+dt.timedelta(hours=1)).isoformat())
proposal=api("/api/school/sessions",session,prof)["id"]
assert not any(dt.datetime.fromisoformat(s["start"])==session_start and s["module"]=="DevOps" for s in api("/api/school/me",token=newjwt)["sessions"])
api("/api/school/proposals/"+proposal,{"approve":True},prof,403)
personnel=api("/api/auth/login",demo_account("youssra.atti@ensa.ma"))["token"]
api("/api/school/proposals/"+proposal,{"approve":True},personnel)
lesson=next(s for s in api("/api/school/me",token=newjwt)["sessions"] if dt.datetime.fromisoformat(s["start"])==session_start and s["module"]=="DevOps")
conflict=api("/api/school/sessions",dict(session,room="B-LAB1"),prof)["id"]
api("/api/school/proposals/"+conflict,{"approve":True},personnel,409)
api("/api/school/proposals/"+conflict,{"approve":False},personnel)
api("/api/bookings/courses",token=prof)
assert any(n["subject"]=="Nouvelle séance" for n in notifications(newjwt))
api("/api/bookings/"+lesson["id"],token=prof,expected=403,method="DELETE")
cancel=api("/api/school/sessions",dict(session,action="CANCEL",target=lesson["id"]),prof)["id"]
api("/api/school/proposals/"+cancel,{"approve":True},admin)
assert not any(s["id"]==lesson["id"] for s in api("/api/school/me",token=newjwt)["sessions"])
assert any(n["subject"]=="Séance annulée" for n in notifications(newjwt))
assert any(s["semester"]=="5" for s in api("/api/school/me",token=newjwt)["sessions"])
print("Enrolment, activation, lessons, collision and cancellation OK")
assert "/api/bookings/{id}" in api("/v3/api-docs")["paths"]
with urllib.request.urlopen(base+"/swagger-ui/index.html") as page:
    assert b"Swagger UI" in page.read()
api("/api/admin/dashboard", token=admin)
api("/api/admin/export", token=token, expected=403)
assert "AMPHI-A" in api("/api/admin/export", token=admin)["byRoom"]
api("/api/admin/announcements", {"title":"Test","message":"Session ouverte"}, admin)
assert any(n["subject"] == "Annonce · Test" for n in notifications(token))
path = "/api/bookings/" + created["id"]
later = dict(booking, start=(start+dt.timedelta(hours=3)).isoformat(),
             end=(start+dt.timedelta(hours=4)).isoformat())
api("/api/bookings", later, token, 201)
api(path, later, token, 409, "PUT")
updated = api(path, dict(booking, end=(start+dt.timedelta(hours=2)).isoformat()), token, method="PUT")
assert updated["booking"]["status"] == "PENDING"
target = {"email":account["email"]}
api("/api/admin/users/lock", target, admin)
def locked():
    return next(x["locked"] for x in api("/api/admin/users",token=admin)["users"] if x["email"] == target["email"])
assert str(locked()).lower() == "true"
api("/api/auth/admin-reset",target,admin)
api("/api/admin/users/unlock",target,admin)
assert str(locked()).lower() == "false"
api("/api/auth/login",dict(account,password=reset["newPassword"]))
assert {"BOOKING_EDIT","STATS_EXPORT","DASHBOARD_VIEW","ANNOUNCEMENT","USER_UNLOCK","ADMIN_RESET"} <= {e["type"] for e in audit(admin)}
print("SC-25/36/38/40/44/52 and account recovery OK")
api("/api/profile/notifications/read-all", {}, token)
assert notifications(token) and all(n["read"] for n in notifications(token))
assert any(not n["read"] for n in notifications(admin))

# SC-21/30/35/39: actual PostgreSQL and role isolation, in a disposable Compose stack.
wait="/api/bookings/waitlist"
api(wait,booking,admin,403)
api(wait,booking,token,422)
authz="/api/admin/users/booking-authorization"
grant=dict(email=decision["email"],bookingResponsibility="CLUB_LEADER")
assert not api("/api/bookings/eligibility",token=newjwt)["canRequest"]
api("/api/bookings",booking,newjwt,403)
api(wait,booking,newjwt,403)
api(authz,grant,newjwt,403,"PUT")
api(authz,grant,admin,200,"PUT")
assert api("/api/bookings/eligibility",token=newjwt)["canRequest"]
api(wait,dict(booking,roomId="inconnue"),newjwt,400)
api(wait,dict(booking,start="2020-01-01T12:00"),newjwt,400)
api(wait,booking,newjwt,201)
api(wait,booking,newjwt,200)
entries=api(wait,token=newjwt)["waitlist"]
assert len(entries)==1 and "owner" not in entries[0]
assert api(wait,token=token)["waitlist"]==[]
api(wait+"/"+entries[0]["id"],token=token,expected=404,method="DELETE")
api(wait+"/"+entries[0]["id"],token=newjwt,method="DELETE")
api(wait,booking,newjwt,201)
users_url="/api/admin/users"
sample=dict(email="test.crud@ensa.ma",password=random_password(),role="PERSONNEL",first="Amal",last="Test")
api(users_url,sample,admin,201)
api(users_url,sample,admin,409)
edit=dict(email=sample["email"],first="Salma",last="Test",role="PROFESSEUR")
api(users_url,edit,token,403,"PUT")
api(users_url,dict(edit,first=" "),admin,400,"PUT")
api(users_url,edit,admin,method="PUT")
api(users_url+"?email=admin@ensa.ma",token=admin,expected=403,method="DELETE")
api(users_url+"?email="+account["email"],token=admin,expected=409,method="DELETE")
subprocess.run(["docker","compose","restart","api"], check=True)
subprocess.run(["docker","compose","up","-d","--wait","--wait-timeout","210"], check=True)
assert api("/api/bookings/eligibility",token=newjwt)["bookingResponsibility"]=="CLUB_LEADER"
assert len(api(wait,token=newjwt)["waitlist"])==1
api(path,token=admin,method="DELETE")
assert not api(wait,token=newjwt)["waitlist"]
assert any(n["subject"]=="Créneau libéré" for n in notifications(newjwt))
assert any(n["subject"]=="Réservation annulée" for n in notifications(token))
api("/api/admin/rooms/catalog-export",token=newjwt,expected=403)
assert api("/api/admin/rooms/catalog-export",token=admin)["rooms"]
rooms=api("/api/rooms?minCapacity=100&equipment=videoprojecteur",token=token)["rooms"]
assert rooms and all(x["capacity"]>=100 and any("videoprojecteur" in e.lower() for e in x["equipment"]) for x in rooms)
api("/api/admin/users/role",dict(email=decision["email"],role="PERSONNEL"),admin,method="PUT")
api(wait,token=newjwt,expected=401)
changed=api("/api/auth/login",dict(email=decision["email"],password=enrolled_password))["token"]
assert any(n["subject"]=="Changement de rôle" for n in notifications(changed))
assert api("/api/admin/rooms/catalog-export",token=changed)["rooms"]
assert {"ROOM_EXPORT","ROLE_CHANGE","WAIT_JOIN","WAIT_NOTIFY","WAIT_LEAVE"} <= {e["type"] for e in audit(admin)}
print("SC-21 SC-30 SC-35 SC-39: waitlist persistence, privacy, export and notifications OK")

pending=api("/api/bookings",booking,token,201)["bookings"][0]
api("/api/bookings/review",token=prof,expected=403)
assert pending["id"] in [b["id"] for b in api("/api/bookings/review",token=admin)["bookings"]]
api("/api/bookings/"+pending["id"]+"/validate",{},prof,403)
api("/api/bookings/"+pending["id"]+"/validate",{},admin)
series=api("/api/bookings",dict(booking,roomId="A-204",recurring=True,start=start.replace(hour=20).isoformat(),end=start.replace(hour=21).isoformat()),changed,201)
assert len(series["bookings"])==4
print("SC-27 and SC-28 OK")

def current_users():
    return {u["email"]:u for u in api(users_url,token=admin)["users"]}
stored=current_users()[sample["email"]]
assert stored["first"]=="Salma" and stored["role"]=="PROFESSEUR"
active=api("/api/auth/login",dict(email=sample["email"],password=sample["password"]))["token"]
remove=users_url+"?email="+sample["email"]
api(remove,token=changed,expected=403,method="DELETE")
api(remove,token=admin,method="DELETE")
assert sample["email"] not in current_users()
api("/api/profile",token=active,expected=401)
api(users_url,sample,admin,409)
assert {"USER_CREATE","USER_UPDATE","USER_DELETE"} <= {e["type"] for e in audit(admin)}
print("Admin CRUD OK")

# Inventory access, persistence-compatible records and catalog coherence.
api("/api/admin/equipment",token=token,expected=403)
equipment=api("/api/admin/equipment",dict(name="Projecteur test",roomId="AMPHI-A",status="FUNCTIONAL",notes=""),admin)["equipment"]
assert "Projecteur test" in api("/api/rooms/AMPHI-A",token=token)["equipment"]
api("/api/admin/equipment/"+equipment["id"],dict(equipment,status="BROKEN",notes="Panne"),admin,method="PUT")
assert "Projecteur test" not in api("/api/rooms/AMPHI-A",token=token)["equipment"]
assert any(e["id"]==equipment["id"] and e["status"]=="BROKEN" for e in api("/api/admin/equipment",token=personnel)["equipment"])
test_booking=dict(booking,start=start.replace(hour=22).isoformat(),end=start.replace(hour=23).isoformat())
api("/api/bookings",dict(test_booking,reason=""),token,400)
refused=api("/api/bookings",test_booking,prof,201)["bookings"][0]
assert refused["status"]=="PENDING" and refused["reason"]==test_booking["reason"]
api("/api/bookings/"+refused["id"]+"/reject",{},prof,403)
api("/api/bookings/"+refused["id"]+"/reject",{},admin)
assert any(r["id"]==refused["id"] and r["status"]=="REJECTED" for r in api("/api/bookings?period=cancelled",token=prof)["bookings"])
print("Booking reasons, review rights and equipment catalog OK")

# Priority does not overwrite a confirmed reservation; only concurrent pending student requests.
priority_slot=dict(booking,start=start.replace(hour=23).isoformat(),end=start.replace(hour=23,minute=45).isoformat())
student_request=api("/api/bookings",priority_slot,token,201)["bookings"][0]
prof_request=api("/api/bookings",priority_slot,prof,201)["bookings"][0]
review={r["id"]:r for r in api("/api/bookings/review",token=personnel)["bookings"]}
assert review[prof_request["id"]]["priority"] and review[student_request["id"]]["priorityConflict"]
api("/api/bookings/"+student_request["id"]+"/validate",{},admin,409)
api("/api/bookings/"+prof_request["id"]+"/validate",{},personnel)
assert any(r["id"]==student_request["id"] and r["status"]=="REJECTED" for r in api("/api/bookings?period=cancelled",token=token)["bookings"])
assert any("priorité pédagogique" in n["subject"] for n in notifications(token))
api("/api/bookings",booking,prof,409)
print("Professor priority, administrator review and student notification OK")

# Direct enrolment: a provisional password never returned or exposed, correct promotion rendered.
direct=dict(student=dict(first="Imane",last="Exemple",track="MGSI",year=3),
            email="imane.planning@ensa.ma",verified=True,temporaryPassword=random_password())
api("/api/school/requests/direct",direct,personnel,403)
api("/api/school/requests/direct",dict(direct,temporaryPassword="short"),admin,400)
result=api("/api/school/requests/direct",direct,admin)
assert result["temporaryPasswordSet"] is True and result["code"]=="" and direct["temporaryPassword"] not in json.dumps(result)
student_jwt=api("/api/auth/login",dict(email=direct["email"],password=direct["temporaryPassword"]))["token"]
planning=api("/api/school/me",token=student_jwt)
assert planning["group"]=="MGSI3" and planning["sessions"]
api("/api/school/requests/direct",dict(direct,existing=True),admin,400)
linked=api("/api/school/requests/direct",dict(direct,existing=True,temporaryPassword=""),admin)
assert linked["temporaryPasswordSet"] is False and linked["code"]==""
changed_password=random_password()
api("/api/profile/password",dict(currentPassword=direct["temporaryPassword"],newPassword=changed_password),student_jwt,method="PUT")
api("/api/auth/login",dict(email=direct["email"],password=changed_password))
assert direct["temporaryPassword"] not in json.dumps(audit(admin))

# Occupancy decomposition: same live database and access constraints for both charts.
occ=api("/api/admin/occupancy",token=personnel)
api("/api/admin/occupancy",token=token,expected=403)
open_ids={r["id"] for r in api("/api/rooms?availableOnly=true",token=personnel)["rooms"]}
assert {r["roomId"] for r in occ["occupancyByRoom"]}==open_ids
assert len(occ["occupancyByDay"])==5
for dimension in ("occupancyByRoom","occupancyByDay"):
    rows=occ[dimension]
    for row in rows:
        assert row["confirmedMinutes"]+row["pendingMinutes"]+row["freeMinutes"]==row["capacityMinutes"]
        assert all(row[k]>=0 for k in ("confirmedMinutes","pendingMinutes","freeMinutes"))
        assert 0<=row["occupancyRate"]<=100
    for key,hours in (("capacityMinutes","availableHours"),("confirmedMinutes","occupiedHours"),("pendingMinutes","pendingHours"),("freeMinutes","freeHours")):
        assert abs(sum(r[key] for r in rows)/60-occ[hours])<1e-6
print("Direct student enrolment, password change and occupancy chart totals OK")
