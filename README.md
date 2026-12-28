# Elite Book

Bengali + English free legal book library. No ads.

## Features

- 1,209 books: novel, story, poetry, Islamic, history, biography, science, self-help, thriller, children
- Search, language and category filters, book details
- Download on tap, read offline; pause/resume downloads
- Import your own PDF / EPUB
- PDF reader: continuous scrolling, zoom, highlight, bookmark, night mode
- EPUB reader: continuous chapters, font size, night mode, bookmark, progress
- Continue reading, reading dashboard, daily goal and streak
- App language বাংলা / English
- Book list updates from `catalog.tsv` in this repository — no app update needed for new books
- In-app update check and APK download

## Updating the book list

Edit `catalog.tsv`, increase `# elite-catalog-version:` by 1, and push to `main`. The app checks on open and from Profile → Check for updates, validates the new list, then keeps it for offline use. Keep existing rows unchanged so downloads and progress stay attached. Catalog limit is 25 MB; rows must use `bn`/`en`, `pdf`/`epub`, and https links.

## Sources & attribution

- Bengali classics — Wikisource (public domain) and public-domain editions on Google Drive
- English classics — Project Gutenberg
- Islamic books — IslamHouse free distribution

Books download from their source; this repository does not host the books.

## Build

`bash build.sh` — binary assets are stored base64 under `assets-base64/` and `res-base64/` in the public source and decoded by the build script.

## Licence

GNU General Public License v3.0 — see [LICENSE](LICENSE).

Built with Muse
