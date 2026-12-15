# Adaptive NEET CBT

PDF se questions apne aap crop karke NEET-style adaptive mock test.
Black box = Medium, green = Easy, red = Hard. Medium sahi → Hard, galat → Easy.

Ye ek installable web app (PWA) hai. Ek baar khulne ke baad bina internet chalta hai.
Saara data (PDF, answer key, attempts) aapke phone ke browser mein hi rehta hai.

## GitHub Pages par lagana
1. Is folder ki saari files ek GitHub repo ki root mein daalo.
2. Repo → Settings → Pages → Source: "Deploy from a branch", Branch: `main`, folder `/ (root)` → Save.
3. 1–2 minute baad link milega: `https://<username>.github.io/<repo>/`

## Phone par install
Chrome mein link kholo → menu (⋮) → "Install app" / "Add to Home screen".

## Update karna
`index.html` badlo to `sw.js` mein `VERSION` bhi badlo (jaise `cbt-v2`), taaki phone naya version le.

PDF reading: pdf.js 3.11.174 (Apache-2.0, LICENSE-pdfjs.txt).
