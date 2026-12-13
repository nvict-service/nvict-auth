"""Maak de pagina's in web/ (privacyverklaring en disclaimer, Nederlands en Engels) uit legal/*.txt.

In de stijl van www.nvict.nl: de pagina "info/disclaimer.html" van de website is het sjabloon (kop, menu, voet en
opmaak); alleen de titel en de tekst worden vervangen. De website staat op de pc van Neil; daar draait dit script
bij elke build (build.py). Is de website er niet (GitHub), dan blijven de pagina's in web/ zoals ze zijn.

    python web/make_pages.py                              # website op de standaardplek
    python web/make_pages.py --site "D:\\pad\\nvict-web"     # website ergens anders
    python web/make_pages.py --simple                     # eenvoudige opmaak zonder de website


Zo staat dezelfde tekst in de app, in de installer en op de website.
De pagina's horen op https://www.nvict.nl/software/NVict_Auth/ (de Store en
Google Play verwijzen naar .../privacy). Draai opnieuw na een wijziging in legal/:

    python web/make_pages.py
"""
import argparse
import os
import re
import sys
from html import escape
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

PAGE = """<!doctype html>
<html lang="{lang}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>{title}</title>
<style>
  :root {{ --text:#1f2430; --muted:#5b6475; --accent:#0d7fb0; --bg:#f6f7fb; --card:#fff; }}
  @media (prefers-color-scheme: dark) {{
    :root {{ --text:#e8ecf4; --muted:#a2abbd; --accent:#10a2dd; --bg:#0c0f16; --card:#151a24; }}
  }}
  body {{ margin:0; background:var(--bg); color:var(--text);
         font:16px/1.6 "Segoe UI", system-ui, sans-serif; }}
  main {{ max-width:760px; margin:0 auto; padding:40px 16px 64px; }}
  .card {{ background:var(--card); border-radius:14px; padding:28px 32px;
          box-shadow:0 1px 3px rgba(0,0,0,.08); }}
  h1 {{ font-size:28px; margin:0 0 6px; }}
  .sub {{ color:var(--muted); margin:0 0 24px; font-size:14px; }}
  h2 {{ font-size:18px; margin:28px 0 6px; color:var(--accent); }}
  p, li {{ color:var(--muted); }}
  ul {{ padding-left:20px; }}
  a {{ color:var(--accent); }}
  footer {{ text-align:center; color:var(--muted); font-size:13px; margin-top:24px; }}
</style>
</head>
<body>
<main>
  <div class="card">
    <h1>{title}</h1>
    <p class="sub">NVict Service Sluis &middot; NVict Auth</p>
{body}
  </div>
  <footer>&copy; NVict Service Sluis &middot; <a href="https://www.nvict.nl">www.nvict.nl</a></footer>
</main>
</body>
</html>
"""


def _is_heading(line):
    # Een korte regel zonder punt of dubbele punt aan het eind is een tussenkop
    return len(line) <= 40 and not line.endswith((".", ":")) and not line.startswith("- ")


def _blocks(text):
    """Titel en de rest als lijst van (soort, tekst): 'h' tussenkop, 'p' alinea, 'li' opsomming."""
    lines = [line.strip() for line in text.splitlines() if line.strip()]
    out = []
    for line in lines[1:]:
        if line.startswith("- "):
            out.append(("li", line[2:]))
        elif _is_heading(line):
            out.append(("h", line))
        else:
            out.append(("p", line))
    return lines[0], out


def render(text, lang="nl"):
    """Eenvoudige opmaak, zonder de website."""
    title, blocks = _blocks(text)
    parts, in_list = [], False
    for kind, line in blocks:
        if kind == "li":
            if not in_list:
                parts.append("    <ul>")
                in_list = True
            parts.append(f"      <li>{escape(line)}</li>")
            continue
        if in_list:
            parts.append("    </ul>")
            in_list = False
        tag = "h2" if kind == "h" else "p"
        parts.append(f"    <{tag}>{escape(line)}</{tag}>")
    if in_list:
        parts.append("    </ul>")
    return PAGE.format(title=escape(title), body="\n".join(parts), lang=lang)


# ---- In de stijl van de website ----

SITE = "https://www.nvict.nl/"
PAGES_URL = SITE + "software/NVict_Auth/"
DEFAULT_SITE_DIR = Path(r"C:\Users\NVict Service\NVict\Website\nvict-web")
TEMPLATE = Path("info") / "disclaimer.html"
OTHER = {"privacy": ("privacy_en", "English version"), "disclaimer": ("disclaimer_en", "English version"),
         "privacy_en": ("privacy", "Nederlandse versie"), "disclaimer_en": ("disclaimer", "Nederlandse versie")}


class TemplateError(Exception):
    pass


def _replace_once(html, pattern, repl, what):
    new, count = re.subn(pattern, lambda m: repl(m) if callable(repl) else repl, html, count=1, flags=re.S)
    if count != 1:
        raise TemplateError(f"het sjabloon van de website is anders dan verwacht ({what} niet gevonden)")
    return new


def render_site(template, text, name):
    """De pagina van de website met onze titel en tekst. De verwijzingen in het sjabloon (opmaak, menu, plaatjes)
    blijven kloppen door <base>: de pagina gedraagt zich alsof hij in /info/ van de website staat."""
    lang = "en" if name.endswith("_en") else "nl"
    title, blocks = _blocks(text)
    other, other_label = OTHER[name]
    intro = next((line for kind, line in blocks if kind == "p"), title)

    body = [f'<a href="{PAGES_URL}{other}.html">{other_label}</a><br>', "<br>"]
    for kind, line in blocks:
        if kind == "h":
            body += ["<br>", f"<b>{escape(line)}</b>", "<br>"]
        elif kind == "li":
            body.append(f"&bull; {escape(line)}<br>")
        else:
            body.append(f"{escape(line)}<br>")
    content = "\n          ".join(body)

    html = template
    html = _replace_once(html, r"<head>", f'<head>\n    <base href="{SITE}info/">', "head")
    html = _replace_once(html, r"<title>.*?</title>", f"<title>{escape(title)} – NVict Service</title>", "titel")
    html = _replace_once(html, r'(<meta name="description" content=")[^"]*(")',
                         lambda m: m.group(1) + escape(intro, quote=True) + m.group(2), "omschrijving")
    html = _replace_once(html, r'(<link rel="canonical" href=")[^"]*(")',
                         lambda m: m.group(1) + f"{PAGES_URL}{name}.html" + m.group(2), "canonical")
    html = re.sub(r'(<meta property="og:title" content=")[^"]*(")',
                  lambda m: m.group(1) + escape(title, quote=True) + " – NVict Service" + m.group(2), html, count=1)
    html = re.sub(r'(<meta property="og:description" content=")[^"]*(")',
                  lambda m: m.group(1) + escape(intro, quote=True) + m.group(2), html, count=1)

    # De kop van de pagina (de enige h1) en de tekst eronder. De nieuwe elementen krijgen geen data-lang-nl:
    # daarmee zou het script van de website de oude tekst terugzetten.
    h1 = re.search(r"<h1\b([^>]*)>.*?</h1>", html, flags=re.S)
    if not h1:
        raise TemplateError("het sjabloon van de website is anders dan verwacht (kop niet gevonden)")
    h1_class = re.search(r'class="([^"]*)"', h1.group(1))
    new_h1 = f'<h1 class="{h1_class.group(1) if h1_class else ""}" lang="{lang}">{escape(title)}</h1>'
    after = html[h1.end():]
    para = re.search(r"<p\b([^>]*)>.*?</p>", after, flags=re.S)
    if not para:
        raise TemplateError("het sjabloon van de website is anders dan verwacht (tekst niet gevonden)")
    p_class = re.search(r'class="([^"]*)"', para.group(1))
    new_p = f'<p class="{p_class.group(1) if p_class else ""}" lang="{lang}">{content}\n        </p>'
    return html[:h1.start()] + new_h1 + after[:para.start()] + new_p + after[para.end():]


NAMES = ("privacy", "disclaimer", "privacy_en", "disclaimer_en")


def main():
    parser = argparse.ArgumentParser(description="Maak de pagina's in web/ uit legal/*.txt")
    parser.add_argument("--site", default=os.environ.get("NVICT_SITE_DIR", ""), help="map van de website (nvict-web)")
    parser.add_argument("--simple", action="store_true", help="eenvoudige opmaak, zonder de website")
    args = parser.parse_args()
    out = ROOT / "web"
    template = None
    if not args.simple:
        site = Path(args.site) if args.site else DEFAULT_SITE_DIR
        path = site / TEMPLATE
        if path.is_file():
            template = path.read_text(encoding="utf-8")
        elif args.site:
            print(f"[!] Sjabloon niet gevonden: {path}")
            return 1
        else:
            print(f"Website niet gevonden ({site}); de pagina's in web/ blijven zoals ze zijn.")
            return 0
    for name in NAMES:
        text = (ROOT / "legal" / f"{name}.txt").read_text(encoding="utf-8-sig")
        if template is None:
            html = render(text, "en" if name.endswith("_en") else "nl")
        else:
            html = render_site(template, text, name)
        (out / f"{name}.html").write_text(html, encoding="utf-8")
        print("Opgeslagen:", out / f"{name}.html")
    return 0


if __name__ == "__main__":
    sys.exit(main())
