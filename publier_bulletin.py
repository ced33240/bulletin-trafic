#!/usr/bin/env python3
"""Ajoute (ou remplace) un bulletin dans bulletins/index.json, lu par l'application Android.

Usage : python3 publier_bulletin.py bulletin.json [image.jpg]

bulletin.json contient au minimum date_iso (AAAA-MM-JJ) et moment ("matin" ou "soir"),
plus date_label, sens, tmin, tmax, meteo_texte, trajet, trafic, trafic_texte, conseil,
texte, sources [{titre, url}] et cree_le (ISO avec fuseau).
"""
import json
import os
import shutil
import sys

GARDER = 60
racine = os.path.dirname(os.path.abspath(__file__))
dossier = os.path.join(racine, "bulletins")
dossier_img = os.path.join(dossier, "img")
os.makedirs(dossier_img, exist_ok=True)

with open(sys.argv[1], encoding="utf-8") as f:
    b = json.load(f)
if not b.get("date_iso") or b.get("moment") not in ("matin", "soir"):
    sys.exit("bulletin.json doit contenir date_iso et moment (matin ou soir)")

bid = f"{b['date_iso']}-{b['moment']}"
b["id"] = bid
if len(sys.argv) > 2 and sys.argv[2]:
    shutil.copyfile(sys.argv[2], os.path.join(dossier_img, bid + ".jpg"))
    b["image"] = f"img/{bid}.jpg"

chemin = os.path.join(dossier, "index.json")
index = []
if os.path.exists(chemin):
    with open(chemin, encoding="utf-8") as f:
        index = json.load(f)
index = [x for x in index if x.get("id") != bid]
index.append(b)
index.sort(key=lambda x: (x.get("date_iso", ""), x.get("moment") == "soir"), reverse=True)

for vieux in index[GARDER:]:
    img = vieux.get("image")
    if img:
        p = os.path.join(dossier, img)
        if os.path.exists(p):
            os.remove(p)
index = index[:GARDER]

with open(chemin, "w", encoding="utf-8") as f:
    json.dump(index, f, ensure_ascii=False, indent=1)
print(f"Bulletin {bid} publié ({len(index)} dans l'historique).")
