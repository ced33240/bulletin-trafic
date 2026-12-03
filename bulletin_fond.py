#!/usr/bin/env python3
"""Écrit le bulletin du matin à la main sur un fond aquarelle.
Usage : python3 bulletin_fond.py fond.png params.json sortie.jpg police.ttf
params.json : titre (option), sens (option), date, tmin, tmax, meteo_texte, trajet, trafic (fluide|perturbe|difficile), trafic_texte, conseil
"""
import json, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

TRAFIC = {"fluide": ((70, 160, 95), "Trafic fluide"),
          "perturbe": ((235, 150, 45), "Trafic perturbé"),
          "difficile": ((205, 60, 50), "Trafic difficile")}


def main(fond, params, out, police):
    p = json.load(open(params, encoding="utf-8"))
    img = Image.open(fond).convert("RGB")
    W, H = img.size
    k = W / 1122  # échelle

    def F(t):
        try:
            return ImageFont.truetype(police, int(t * k))
        except OSError:
            return ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", int(t * k))

    encre = Image.new("L", (W, H), 0)  # couche « crayon »
    d = ImageDraw.Draw(encre)
    couleur = Image.new("RGBA", (W, H), (0, 0, 0, 0))  # pastille aquarelle
    dc = ImageDraw.Draw(couleur)

    def couper(txt, f, larg):
        res, cur = [], ""
        for m in txt.split():
            e = (cur + " " + m).strip()
            if d.textlength(e, font=f) <= larg:
                cur = e
            else:
                res.append(cur); cur = m
        return res + ([cur] if cur else [])

    def fleche(x, y, l=44):
        d.line([(x, y), (x + l * k, y)], fill=255, width=max(3, int(3 * k)))
        d.line([(x + (l - 12) * k, y - 9 * k), (x + l * k, y), (x + (l - 12) * k, y + 9 * k)], fill=255, width=max(3, int(3 * k)))

    x = 90 * k
    y = 70 * k
    d.text((x, y), p.get("titre", "Météo & trafic du matin"), font=F(64), fill=255, stroke_width=max(1, int(2 * k)), stroke_fill=255)
    d.line([(x - 15 * k, y + 85 * k), (x + 700 * k, y + 80 * k)], fill=170, width=max(2, int(2 * k)))
    d.line([(x + 20 * k, y + 92 * k), (x + 520 * k, y + 90 * k)], fill=90, width=1)
    d.text((x, y + 100 * k), p.get("date", ""), font=F(44), fill=240, stroke_width=max(1, int(1 * k)), stroke_fill=240)

    larg = W - x - 140 * k
    y += 195 * k
    f = F(40)
    lignes = [(f"{p.get('tmin', '?')}° / {p.get('tmax', '?')}°  -  {p.get('meteo_texte', '')}", None)]
    tc, tl = TRAFIC.get(p.get("trafic", "fluide"), TRAFIC["fluide"])
    if p.get("trajet"):
        lignes.append((f"Trajet : {p['trajet']}", None))
    lignes.append((f"{tl}  -  {p.get('trafic_texte', '')}", tc))
    if p.get("conseil"):
        lignes.append((p["conseil"], None))
    for txt, pastille in lignes:
        fleche(x, y + 25 * k)
        morceaux = couper(txt, f, larg)[:2]
        for i, l in enumerate(morceaux):
            d.text((x + 62 * k, y + i * 48 * k), l, font=f, fill=255, stroke_width=max(1, int(1.5 * k)), stroke_fill=255)
        if pastille:
            r = 17 * k
            cx, cy = x - 32 * k, y + 25 * k
            dc.ellipse([cx - r, cy - r, cx + r, cy + r], fill=pastille + (210,))
        y += (48 * len(morceaux) + 26) * k

    d.text((W - 70 * k, 40 * k), p.get("sens", "Saint-Gervais  >  Floirac"), font=F(28), fill=200, anchor="ra", stroke_width=1, stroke_fill=200)

    # pastille : bord doux façon aquarelle
    couleur = couleur.filter(ImageFilter.GaussianBlur(1.5 * k))
    img = Image.alpha_composite(img.convert("RGBA"), couleur).convert("RGB")
    # crayon : léger flou + multiplication sur le papier
    e = np.asarray(encre.filter(ImageFilter.GaussianBlur(0.4 * k)), dtype=np.float32)[..., None] / 255.0
    a = np.asarray(img, dtype=np.float32) / 255.0
    # halo couleur papier derrière l'écriture (lisible même sur les nuages)
    halo = encre.point(lambda v: 255 if v > 40 else 0).filter(ImageFilter.MaxFilter(int(15 * k) | 1))
    halo = np.asarray(halo.filter(ImageFilter.GaussianBlur(14 * k)), dtype=np.float32)[..., None] / 255.0
    papier = np.array([0.95, 0.92, 0.86], dtype=np.float32)[None, None, :]
    a = a * (1 - halo * 0.6) + papier * halo * 0.6
    graphite = np.array([0.12, 0.12, 0.15], dtype=np.float32)[None, None, :]
    res = a * (1 - e * 0.95) + graphite * e * 0.95
    Image.fromarray((np.clip(res, 0, 1) * 255).astype(np.uint8)).save(out, quality=90)


if __name__ == "__main__":
    main(*sys.argv[1:5])
