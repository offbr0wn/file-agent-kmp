# File Agent website

The marketing site for the app. Plain HTML, CSS and JavaScript, no build step.

- `index.html`: the page and its styles.
- `app.js`: scroll effects and the 3D folder (Three.js r170, vendored in `vendor/`).
- `demo.js`: the working phone in "Try it yourself".
- `img/`: app screenshots. `og.png` is the link preview image.

Preview it locally with `python3 -m http.server` in this folder, then open http://localhost:8000.

The Google Play link is set in `index.html` (search for `play.google.com`).
