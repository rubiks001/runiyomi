#!/usr/bin/env python3
"""Writes the website's pages in every language: python3 site/build.py

The texts are in site/words, one file per language, and the pages in site/*.html. The version, its notes and its files come
from website/updates.json. This script writes index.html, 404.html, offline.html, releases.json, sitemap.xml and the kept
files' version in sw.js. The rest of website/ is edited by hand.

A new version's notes need translating too: until a language has them, --english-news shows them in English there.
"""
import datetime, hashlib, html, json, pathlib, re, sys

HERE = pathlib.Path(__file__).parent
WEB = HERE.parent / "website"
SITE = "https://runiyomi.rubiks.website"
CODE = "https://github.com/rubiks001/runiyomi"
# In the order of the menu. The value is the Open Graph locale.
LANGUAGES = {"en": "en_GB", "es": "es_ES", "pt": "pt_BR", "fr": "fr_FR", "de": "de_DE", "id": "id_ID",
             "ru": "ru_RU", "ar": "ar_AR", "ja": "ja_JP", "ko": "ko_KR", "zh": "zh_CN"}
CODES = {"zh": "zh-Hans"}  # Where the page's language code says more than its address.
SHOTS = ["classic", "panels", "shelf", "poster", "index", "deck", "glass", "page"]
WORKS = {"bj": "Give My Regards to Black Jack", "pc": "Pepper&Carrot", "cam": "Caminandes", "nemo": "Little Nemo",
         "hok": "Hokusai Manga", "tago": "Tagosaku to Mokube"}
WORKS_IN = {"ja": {"bj": "『ブラックジャックによろしく』", "pc": "『Pepper&Carrot』", "cam": "『Caminandes』", "nemo": "『リトル・ニモ』",
                   "hok": "『北斎漫画』", "tago": "『田吾作と杢兵衛の東京見物』"}}
# Opens with the answer to a question.
CUBE = ('<svg class="half" viewBox="0 0 40 50" aria-hidden="true"><path class="in" d="M20 17.500L37 27L20 36.500L3 27Z"/><path class="side" d="M3 27L20 36.500V48L3 38.500Z"/>'
        '<path class="front" d="M37 27L20 36.500V48L37 38.500Z"/><g><path class="side" d="M3 15.500L20 25V36.500L3 27Z"/><path class="front" d="M37 15.500L20 25V36.500L37 27Z"/>'
        '<path class="top" d="M20 6L37 15.500L20 25L3 15.500Z"/></g></svg>')
LARGER = '<svg class="larger" viewBox="0 0 24 24" aria-hidden="true"><path d="M14 4H20V10M20 4L13 11M10 20H4V14M4 20L11 13"/></svg>'

safe = lambda text: html.escape(text, quote=False)
data = lambda value: json.dumps(value, ensure_ascii=False, separators=(",", ":")).replace("</", "<\\/")
link = lambda url, text: f'<a href="{url}">{text}</a>'
home = lambda lang: "/" if lang == "en" else f"/{lang}/"
code = lambda lang: CODES.get(lang, lang)
write = lambda path, text: (path.parent.mkdir(exist_ok=True), path.write_text(text, encoding="utf-8"))


def fill(name, values):
    """Puts the values in a page. "lost.title" and "nav.0" look inside a value."""
    def one(match):
        value = values
        for part in match[1].split("."):
            value = value[int(part) if part.isdigit() else part]
        return value
    page = re.sub(r"\{\{([\w.]+)\}\}", one, (HERE / name).read_text(encoding="utf-8"))
    return page


def escaped(value):
    if isinstance(value, dict):
        return {key: escaped(item) for key, item in value.items()}
    return [escaped(item) for item in value] if isinstance(value, list) else html.escape(value).replace("&#x27;", "'")


def releases(android):
    """The download list. Sizes come from the files, which aren't in the repository, so without them the last ones stay."""
    path = WEB / "releases.json"
    old = json.loads(path.read_text(encoding="utf-8"))
    known = {file["url"]: file.get("mb") for platform in old["platforms"] for file in platform["files"]}
    files = []
    for abi, arch in (("arm64-v8a", "arm64"), ("armeabi-v7a", "arm32")):
        url = android["files"][abi]
        apk = WEB / url[1:]
        size = f"{apk.stat().st_size / 1e6:.1f}" if apk.exists() else known.get(url)
        if not size:
            sys.exit(f"{url} isn't in website/, and its size isn't known.")
        files.append({"arch": arch, "url": url, "mb": size} | ({"usual": True} if arch == "arm64" else {}))
    names = {"android": "Android", "ios": "iPhone and iPad", "mac": "Mac", "windows": "Windows", "linux": "Linux"}
    platforms = [{"id": key, "name": name, "files": files if key == "android" else []} for key, name in names.items()]
    write(path, json.dumps({"version": android["version"], "platforms": platforms}, indent=2) + "\n")
    return files


def page(lang, words, android, files, everyone):
    version, texts = android["version"], escaped(words)
    works = {key: f"<cite>{safe(name)}</cite>" for key, name in (WORKS | WORKS_IN.get(lang, {})).items()}
    credits = works | {"revoy": link("https://www.peppercarrot.com", "David Revoy"),
                       "cc4": link("https://creativecommons.org/licenses/by/4.0/", "CC BY 4.0"),
                       "cc3": link("https://creativecommons.org/licenses/by/3.0/", "CC BY 3.0")}
    news = android["notes"] if lang == "en" else words["news"] if words["news_version"] == version else None
    marked = "" if news else ' lang="en" dir="ltr"'
    lines = lambda items, mark="": "\n".join(f"    <li{mark}>{safe(item)}</li>" for item in items)
    articles = lambda items: "\n".join(f"    <article><h3>{safe(head)}</h3><p>{safe(text)}</p></article>" for head, text in items)
    questions = lambda items: "\n".join(f'    <details class="ask"><summary><h3>{safe(head)}</h3>{CUBE}</summary><p>{safe(text)}</p></details>' for head, text in items)
    captions = [name.capitalize() for name in SHOTS[:-1]] + [words["layouts_page"]]
    alternates = [(code(other), SITE + home(other)) for other in LANGUAGES] + [("x-default", SITE + "/")]
    search = {"@context": "https://schema.org", "@graph": [
        {"@type": "WebSite", "@id": f"{SITE}/#site", "url": f"{SITE}/", "name": "Runiyomi", "inLanguage": [code(other) for other in LANGUAGES]},
        {"@type": "WebPage", "@id": f"{SITE}{home(lang)}", "url": f"{SITE}{home(lang)}", "name": words["title"], "description": words["description"],
         "inLanguage": code(lang), "isPartOf": {"@id": f"{SITE}/#site"}, "about": {"@id": f"{SITE}/#app"}},
        {"@type": "MobileApplication", "@id": f"{SITE}/#app", "name": "Runiyomi", "url": f"{SITE}/", "description": words["app_text"],
         "applicationCategory": "EntertainmentApplication", "operatingSystem": "Android 8.0 or later", "softwareVersion": version,
         "downloadUrl": SITE + files[0]["url"], "image": f"{SITE}/brand/share.png", "screenshot": [f"{SITE}/brand/layout-{shot}.webp" for shot in SHOTS],
         "isAccessibleForFree": True, "offers": {"@type": "Offer", "price": "0", "priceCurrency": "USD"}, "license": "https://www.apache.org/licenses/LICENSE-2.0",
         "sameAs": [CODE], "author": {"@type": "Organization", "name": "Rubiks", "url": "https://rubiks.website/"}}]}
    return texts | {
        "lang": code(lang), "dir": ' dir="rtl"' if lang == "ar" else "", "site": SITE, "home": home(lang), "home_label": texts["home"], "locale": LANGUAGES[lang],
        "alternates": "\n".join(f'<link rel="alternate" hreflang="{key}" href="{url}">' for key, url in alternates),
        "search": data(search),
        "js_words": data(words["js"] | {"signal": words["signal"] | {"close": words["close"]}, "viewer": words["viewer"] | {"close": words["close"], "title": words["layouts_title"]}}),
        "lost_words": data(words["lost"]),
        # The address with ?lang= also remembers the choice, see worker.js.
        "languages": "".join(f'<a href="/?lang={other}" lang="{code(other)}" hreflang="{code(other)}"{" aria-current=true" if other == lang else ""}>{safe(everyone[other]["name"])}</a>' for other in LANGUAGES),
        "new": texts["new"].replace("{v}", version), "news": lines(news or android["notes"], marked),
        "features": articles(words["features"]), "questions": questions(words["questions"]), "planned": lines(words["planned"]),
        "shots": "\n".join(f'    <figure><a class="shot {shot}" href="/brand/layout-{shot}.webp"><img src="/brand/layout-{shot}.webp" width="540" height="1140" loading="lazy" alt="{alt}">{LARGER}</a><figcaption>{safe(name)}</figcaption></figure>'
                           for shot, alt, name in zip(SHOTS, texts["layouts_alt"], captions)),
        "credits": safe(words["credits"]).format(**credits), "source": safe(words["source"]).format(github=link(CODE, "GitHub")),
        "disclaimer": safe(words["disclaimer"]).format(mihon=link("https://github.com/mihonapp/mihon", "Mihon")),
        "plain_downloads": "".join(f'<p><a href="{file["url"]}">{texts["js"][file["arch"]].replace("{mb}", file["mb"])}</a></p>' for file in files),
    }


def shape(value):
    return {key: shape(item) for key, item in value.items()} if isinstance(value, dict) else [shape(item) for item in value] if isinstance(value, list) else None


def main():
    android = json.loads((WEB / "updates.json").read_text(encoding="utf-8"))["android"]
    words = {lang: json.loads((HERE / "words" / f"{lang}.json").read_text(encoding="utf-8")) for lang in LANGUAGES}
    for lang in LANGUAGES:
        if shape({key: item for key, item in words[lang].items() if key not in ("news", "news_version")}) != shape(words["en"]):
            sys.exit(f"words/{lang}.json doesn't have the same texts as words/en.json.")
        if lang != "en" and words[lang]["news_version"] == android["version"] and len(words[lang]["news"]) != len(android["notes"]):
            sys.exit(f"words/{lang}.json has {len(words[lang]['news'])} news items, not {len(android['notes'])}.")
    old = [lang for lang in LANGUAGES if lang != "en" and words[lang]["news_version"] != android["version"]]
    if old and "--english-news" not in sys.argv:
        sys.exit(f"The notes of {android['version']} aren't translated yet in: {', '.join(old)}. Add them, or use --english-news.")

    files = releases(android)
    for lang in LANGUAGES:
        values, folder = page(lang, words[lang], android, files, words), WEB if lang == "en" else WEB / lang
        write(folder / "index.html", fill("page.html", values))
        write(folder / "404.html", fill("lost.html", values))
    write(WEB / "offline.html", fill("offline.html", {"offline_words": data({lang: words[lang]["offline"] | {"code": code(lang)} for lang in LANGUAGES})}))

    pictures = "".join(f"\n    <image:image><image:loc>{SITE}/brand/layout-{shot}.webp</image:loc></image:image>" for shot in SHOTS)
    others = "".join(f'\n    <xhtml:link rel="alternate" hreflang="{key}" href="{url}"/>' for key, url in [(code(lang), SITE + home(lang)) for lang in LANGUAGES] + [("x-default", SITE + "/")])
    entries = "\n".join(f"  <url>\n    <loc>{SITE}{home(lang)}</loc>\n    <lastmod>{datetime.date.today()}</lastmod>{others}{pictures if lang == 'en' else ''}\n  </url>" for lang in LANGUAGES)
    write(WEB / "sitemap.xml", '<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9" '
          'xmlns:image="http://www.google.com/schemas/sitemap-image/1.1" xmlns:xhtml="http://www.w3.org/1999/xhtml">\n' + entries + "\n</urlset>\n")

    # Phones only fetch the offline page again when sw.js itself has changed.
    worker = (WEB / "sw.js").read_text(encoding="utf-8")
    kept = [name[1:] + ("" if "." in name else ".html") for name in json.loads(re.search(r"FILES = (\[.*?\])", worker)[1])]
    digest = hashlib.sha256(b"".join((WEB / name).read_bytes() for name in kept)).hexdigest()[:10]
    write(WEB / "sw.js", re.sub(r'"offline-\w+"', f'"offline-{digest}"', worker))
    print(f"{len(LANGUAGES)} languages, version {android['version']}, offline page {digest}")


main()
