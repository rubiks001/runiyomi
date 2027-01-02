#!/usr/bin/env python3
"""Writes the website's pages in every language: python3 site/build.py

The texts are in site/words, one file per language, those of the questions and answers in site/faq, and the pages in site/*.html. The version, its notes and its files come
from website/updates.json. This script writes index.html, 404.html, privacy/, terms/, donate/, originals/, faq/, account/, authors/, code/, offline.html, releases.json,
sitemap.xml, the kept files' version in sw.js, and what the app shows about Rubiks and donations (more/, also in the app itself). The
other things by Rubiks are in site/rubiks.json, and the ways to donate come from the server, see site/donations.js. The rest of website/ is
edited by hand.

A new version's notes need translating too: until a language has them, --english-news shows them in English there.
"""
import datetime, hashlib, html, json, pathlib, re, sys, urllib.parse

HERE = pathlib.Path(__file__).parent
WEB = HERE.parent / "website"
ASSETS = HERE.parent / "android/app/src/main/assets"
APP_TEXTS = HERE.parent / "android/i18n/src/commonMain/moko-resources"
SITE = "https://runiyomi.rubiks.website"
CODE = "https://github.com/rubiks001/runiyomi"
# In the order of the menu. The value is the Open Graph locale.
LANGUAGES = {"en": "en_GB", "es": "es_ES", "pt": "pt_BR", "fr": "fr_FR", "de": "de_DE", "id": "id_ID",
             "ru": "ru_RU", "ar": "ar_AR", "ja": "ja_JP", "ko": "ko_KR", "zh": "zh_CN"}
CONTACT = "https://rubiks.website/contact?app=runiyomi"  # The form on the Rubiks website, with Runiyomi already chosen.
CODES = {"zh": "zh-Hans"}  # Where the page's language code says more than its address.
# Opens the page in the app, and the form for whoever doesn’t have it (or an older one, which doesn’t know this address).
APP_LINK = f"intent://problem#Intent;scheme=runiyomi;package=website.rubiks.runiyomi;S.browser_fallback_url={urllib.parse.quote(CONTACT, safe='')};end"
PRIVACY_CHANGED = "2027-01-02"  # Change it together with what the privacy page says.
PAGES_CHANGED = "2027-01-02"  # The pages for donations, for what authors publish and with the questions.
TERMS = re.search(r'TERMS = "([\d-]+)"', (HERE / "terms.js").read_text(encoding="utf-8"))[1]  # When the terms changed, also their version.
RUBIKS = json.loads((HERE / "rubiks.json").read_text(encoding="utf-8"))
PLAIN = ["privacy", "terms", "donate", "originals", "report", "faq"]  # The pages with little more than text.
QUESTIONS = json.loads((HERE / "faq/order.json").read_text(encoding="utf-8"))
# Where the app keeps its texts in each language, the first that has one counts, like on a phone.
FOLDERS = {"en": ["base"], "pt": ["pt-rBR", "pt", "base"], "id": ["in", "base"], "zh": ["zh-rCN", "base"]}
SHOTS = ["spotlight", "classic", "panels", "shelf", "poster", "index", "deck", "glass", "bookcase", "mosaic", "magazine", "page", "history-panels", "history-poster", "history-deck", "history-glass"]
# These are laid over the first picture, to move in pieces (style.css).
MOVING = ["panels", "poster", "deck", "history-panels", "history-poster", "history-deck"]
WORKS = {"bj": "Give My Regards to Black Jack", "pc": "Pepper&Carrot", "cam": "Caminandes", "nemo": "Little Nemo",
         "hok": "Hokusai Manga", "tago": "Tagosaku to Mokube"}
# The titles they were published under, where there are any, and the names Pepper&Carrot goes by on its own website.
WORKS_IN = {
    "ja": {"bj": "『ブラックジャックによろしく』", "pc": "『ペッパー＆キャロット』", "cam": "『Caminandes』", "nemo": "『リトル・ニモ』", "hok": "『北斎漫画』", "tago": "『田吾作と杢兵衛の東京見物』"},
    "ko": {"bj": "《헬로우 블랙잭》", "pc": "《후추와 당근》", "cam": "《Caminandes》", "nemo": "《리틀 니모》", "hok": "《호쿠사이 만화》", "tago": "《다고사쿠와 모쿠베》"},
    "zh": {"bj": "《医界风云》", "pc": "《小辣椒与萝卜头》", "cam": "《Caminandes》", "nemo": "《小尼莫梦乡历险记》", "hok": "《北斋漫画》", "tago": "《田吾作与杢兵卫》"},
    "ru": {"nemo": "«Малыш Немо»", "hok": "«Манга Хокусая»", "tago": "«Тагосаку и Мокубэ»"},
    "ar": {"nemo": "نيمو الصغير", "hok": "مانغا هوكوساي", "tago": "تاغوساكو وموكوبي"},
    "es": {"pc": "Pimienta y Zanahoria"},
}
# Opens with the answer to a question.
CUBE = ('<svg class="half" viewBox="0 0 40 50" aria-hidden="true"><path class="in" d="M20 17.500L37 27L20 36.500L3 27Z"/><path class="side" d="M3 27L20 36.500V48L3 38.500Z"/>'
        '<path class="front" d="M37 27L20 36.500V48L37 38.500Z"/><g><path class="side" d="M3 15.500L20 25V36.500L3 27Z"/><path class="front" d="M37 15.500L20 25V36.500L37 27Z"/>'
        '<path class="top" d="M20 6L37 15.500L20 25L3 15.500Z"/></g></svg>')
LARGER = '<svg class="larger" viewBox="0 0 24 24" aria-hidden="true"><path d="M14 4H20V10M20 4L13 11M10 20H4V14M4 20L11 13"/></svg>'
# So many news are there at once. The others unfold.
SHORT = 3
MODULES = ["bar", "arrive", "cube", "box", "get", "hero", "signal", "stage", "viewer"]
# A drawing for each feature, in the order of the texts. Under the pointer it acts out what the feature does (style.css).
# p is purple, l lilac, w paper, and s only a line.
ACTS = {
    "translate": '<path class="w" d="M6 5H42V33H25L15 43V33H6Z"/><path class="s a" d="M24 10V14M14 14.500H34M30.500 14.500C28.500 21 22.500 26 16 28M17.500 14.500C19.500 21 25.500 26 32 28"/><path class="s b" d="M16.500 28L24 10.500L31.500 28M19.500 22H28.500"/>',
    "files": '<path class="l" d="M5 11H18L22 16H43V40H5Z"/><rect class="w a" x="13" y="13" width="22" height="22"/><path class="p b" d="M5 22H43V40H5Z"/>',
    "trash": '<rect class="w a" x="17" y="19" width="14" height="18"/><path class="p" d="M11 18H37L35 43H13Z"/><g class="b"><path class="s" d="M8 13H40M19 13V8H29V13"/></g>',
    "video": '<rect class="p" x="5" y="7" width="38" height="26" rx="3"/><path class="w a" d="M20 13.500V26.500L31 20Z"/><path class="s rest" d="M5 41H43"/><path class="s b" d="M5 41H43"/>',
    "extensions": '<path class="p a" d="M4 13H20V19.500a4.500 4.500 0 1 1 0 9V35H4Z"/><path class="l b" d="M28 13H44V35H28V28.500a4.500 4.500 0 1 0 0-9Z"/>',
    "read": '<rect class="l b" x="11" y="5" width="26" height="38" rx="2"/><path class="s a" d="M24 14V33M16.500 26L24 33.500L31.500 26"/>',
    "saved": '<rect class="w" x="9" y="5" width="30" height="38" rx="2"/><path class="s rest" d="M15 33H33M15 27H33"/><path class="p a" d="M20 5H32V25L26 20L20 25Z"/>',
    "layouts": '<rect class="l d" x="26" y="26" width="17" height="17"/><rect class="l b" x="26" y="5" width="17" height="17"/><rect class="w" x="5" y="26" width="17" height="17"/><rect class="p a" x="5" y="5" width="17" height="17"/>',
    "sources": '<rect class="l a" x="14" y="9" width="20" height="30" rx="2"/><rect class="w b" x="14" y="9" width="20" height="30" rx="2"/><rect class="p" x="14" y="9" width="20" height="30" rx="2"/>',
    "library": '<rect class="p a" x="6" y="10" width="9" height="30"/><rect class="w b" x="17" y="16" width="8" height="24"/><rect class="l d" x="27" y="10" width="9" height="30"/><path class="s" d="M3 42H45"/>',
    "tracking": '<circle class="w" cx="24" cy="24" r="18"/><circle class="s b" cx="24" cy="24" r="18" pathLength="1"/><path class="s a" d="M15 25L22 32L34 17" pathLength="1"/>',
    "night": '<path class="s b" d="M24 3V8M24 40V45M3 24H8M40 24H45M9.200 9.200L12.700 12.700M35.300 35.300L38.800 38.800M9.200 38.800L12.700 35.300M35.300 12.700L38.800 9.200"/><circle class="p d" cx="24" cy="24" r="11"/><circle class="a" cx="24" cy="24" r="11"/>',
    "updates": '<rect class="w" x="12" y="4" width="24" height="40" rx="4"/><path class="s a" d="M24 11V27M17.500 21L24 27.500L30.500 21"/><path class="s b" d="M17 36H31"/>',
    "help": '<path class="p" d="M5 6H43V35H26L15 44V35H5Z"/><path class="s a" d="M18.500 17a5.500 5.500 0 1 1 7.500 5.100C24.500 22.800 24 23.700 24 25.200M24 30.200V30.300"/><path class="s b" d="M15 20.500L21.500 27L33.500 14" pathLength="1"/>',
    "originals": '<rect class="w" x="6" y="5" width="28" height="38" rx="2"/><path class="s rest" d="M12 13H28M12 20H28"/><path class="s b" d="M12 34H28" pathLength="1"/><path class="p a" d="M12 34L14 27L33 8L38 13L19 32Z"/>',
}

safe = lambda text: html.escape(text, quote=False)
data = lambda value: json.dumps(value, ensure_ascii=False, separators=(",", ":")).replace("</", "<\\/")
link = lambda url, text: f'<a href="{url}">{text}</a>'
home = lambda lang: "/" if lang == "en" else f"/{lang}/"
code = lambda lang: CODES.get(lang, lang)
write = lambda path, text: (path.parent.mkdir(parents=True, exist_ok=True), path.write_text(text, encoding="utf-8"))
write_bytes = lambda path, content: (path.parent.mkdir(parents=True, exist_ok=True), path.write_bytes(content))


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


def addresses(at):
    """A page's address in every language, as search engines want it."""
    return [(code(lang), SITE + home(lang) + at[1:]) for lang in LANGUAGES] + [("x-default", SITE + at)]


alternates = lambda at: "\n".join(f'<link rel="alternate" hreflang="{key}" href="{url}">' for key, url in addresses(at))


def around(at, lang, everyone, texts):
    """The top and the bottom that the pages have in common. at is the page's address in English."""
    values = texts | {
        "home": home(lang), "home_label": texts["home"], "at": "" if at == "/" else home(lang),
        # The address with ?lang= also remembers the choice, see worker.js.
        "languages": "".join(f'<a href="{at}?lang={other}" lang="{code(other)}" hreflang="{code(other)}"{" aria-current=true" if other == lang else ""}>{safe(everyone[other]["name"])}</a>' for other in LANGUAGES),
        "report_link": f"{home(lang)}report/", "disclaimer": safe(everyone[lang]["disclaimer"]).format(mihon=link("https://github.com/mihonapp/mihon", "Mihon")),
    }
    return {"header": fill("header.html", values), "footer": fill("footer.html", values), "report_link": values["report_link"]}


def app_names(lang):
    """What the buttons are called in the app, so that the answers say the same."""
    files = [dict(re.findall(r'<string name="([\w.]+)"[^>]*>(.*?)</string>', (APP_TEXTS / folder / "strings.xml").read_text(encoding="utf-8"), re.S)) for folder in FOLDERS.get(lang, [lang, "base"])]
    found = {name: next((file[key] for file in files if key in file), None) for name, key in QUESTIONS["names"].items()}
    missing = [name for name, text in found.items() if not text or re.search(r"%|\\n", text)]
    if missing:
        sys.exit(f"The app has no name for {', '.join(missing)}, see faq/order.json.")
    return {name: html.unescape(text).replace("\\'", "’").replace('\\"', '"') for name, text in found.items()}


def asked(lang, everyone, faq):
    """All questions with their answers and the words people search them by. Those of the home page are only written there."""
    def one(of, key):
        return [*everyone[of]["questions"][QUESTIONS["home"].index(key)], faq[of]["more"][key]] if key in QUESTIONS["home"] else faq[of][key]
    found = {}
    for key in (key for _, keys in QUESTIONS["groups"] for key in keys):
        question, answer, words = one(lang, key)
        if lang != "en":  # Many know the English names of things.
            words = " ".join([words, one("en", key)[0], one("en", key)[2]])
        found[key] = (question, answer, words)
    return found


def faq_page(lang, everyone, faq, texts):
    """The topics on the side, every question under its topic, and what the search needs."""
    words, own, names, every = everyone[lang], faq[lang], app_names(lang), asked(lang, everyone, faq)
    titles = {"#downloads": words["nav"][2], "originals/": words["originals"]["title"], "account/": words["account"]["h1"], "privacy/": words["privacy"]["h1"], "authors/": words["authors"]["footer"],
              "terms/": words["terms"]["h1"], "report/": own["ask"], "donate/": words["donate"]["h1"], "https://transight.rubiks.website": "Transight"}
    def answer(text, mark):
        text = re.sub(r"\{(\w+)\}", lambda name: mark(names[name[1]]), text)
        return text.replace("→", "←") if lang == "ar" else text
    def ask(key):
        question, text, _ = every[key]
        to = QUESTIONS["links"].get(key)
        on = f'<p class="on"><a href="{to if to.startswith("https:") else home(lang) + to}">{safe(titles[to])}</a></p>' if to else ""
        return f'        <details class="ask" id="{key}"><summary><h3>{safe(question)}</h3>{CUBE}</summary><p>{answer(safe(text), lambda name: f"<b>{safe(name)}</b>")}</p>{on}</details>'
    groups = [(key, safe(own["groups"][key]), keys) for key, keys in QUESTIONS["groups"]]
    search = {"@context": "https://schema.org", "@type": "FAQPage", "inLanguage": code(lang), "mainEntity": [
        {"@type": "Question", "name": question, "acceptedAnswer": {"@type": "Answer", "text": answer(text, str)}} for question, text, _ in every.values()]}
    return {
        "topics": "".join(f'<a href="#about-{key}">{title}</a>' for key, title, _ in groups),
        "asks": "\n".join(f'      <section id="about-{key}"><h2>{title}</h2>\n' + "\n".join(map(ask, keys)) + "\n      </section>" for key, title, keys in groups),
        "faq": escaped({key: own[key] for key in ("seek", "topics", "none_text", "ask")}),
    }, {"k": {key: words for key, (_, _, words) in every.items()}, "found": own["found"], "none": own["none"]}, search


def plain(name, lang, everyone, faq):
    """The privacy page, the terms, the pages for donations and for what authors publish, the account page, and the one that copies the code from an email."""
    words, at = everyone[lang], f"/{name}/"
    words = words | {"faq": {key: faq[lang][key] for key in ("title", "h1", "intro")}}
    texts, own = escaped(words), words["account" if name == "code" else name]
    values = texts | around(at, lang, everyone, texts) | {
        "lang": code(lang), "home": home(lang), "dir": ' dir="rtl"' if lang == "ar" else "",
        "title": texts["account"]["code_title"] if name == "code" else texts[name]["title"], "h1": texts["account"]["code_h1"] if name == "code" else texts[name].get("h1", texts[name]["title"]), "page_words": {"dark": words["js"]["dark"], "light": words["js"]["light"]},
    }
    # These open next to the page, so that nobody loses what they have filled in.
    aside = lambda page, text: f'<a href="{home(lang)}{page}/" target="_blank">{safe(text)}</a>'
    terms, rules = words["terms"], aside("terms", words["terms"]["link"])
    values |= {"agree": safe(terms["agree"]).format(terms=rules), "agree_text": safe(terms["agree_text"]).format(privacy=aside("privacy", terms["privacy"])), "mine": safe(words["authors"]["mine"]).format(terms=rules)}
    asked = {"terms": TERMS, "terms_first": terms["first"], "terms_old": terms["old"]}
    if name == "originals":
        said = own | {key: words["works"][key] for key in ("genres", "language", "status", "ongoing", "complete", "paused", "direction", "rtl", "ltr", "strip", "ai", "adult", "chapters", "retry")} | {"error": words["account"]["error"], "get": words["js"]["download"]}
        values |= {"title": "Runiyomi Originals", "intro": texts[name]["intro"], "script": "originals", "find": f'<link rel="canonical" href="{SITE}{home(lang)}{name}/">\n{alternates(at)}',
                   "page_words": values["page_words"] | said, "content": fill("originals.html", values).rstrip()}
    elif name == "faq":
        shown, said, search = faq_page(lang, everyone, faq, texts)
        values |= shown | {"intro": texts[name]["intro"], "script": "faq", "page_words": values["page_words"] | said,
                           "find": f'<link rel="canonical" href="{SITE}{home(lang)}{name}/">\n{alternates(at)}\n<script type="application/ld+json">{data(search)}</script>'}
        values["content"] = fill("faq.html", values).rstrip()
    elif name in PLAIN:
        links = {"account": link(f"{home(lang)}account/", safe(terms["account"])), "contact": link(CONTACT, safe(own["contact"])), "privacy": link(f"{home(lang)}privacy/", texts["terms"]["privacy"]),
                 "rubiks": link("https://rubiks.website", "rubiks.website"), "site": link(f"{SITE}/", "runiyomi.rubiks.website")}
        day = TERMS if name == "terms" else PRIVACY_CHANGED
        changed = f"""\n  <p class="note">{safe(own['changed']).format(date=f'<time datetime="{day}">{day}</time>')}</p>""" if "changed" in own else ""
        ways = fill(f"{name}.html", values | {"app_link": APP_LINK}) if name in ("donate", "report") else ""
        if name == "donate":
            values["page_words"] |= {"empty": own["empty"], "failed": own["failed"], "retry": words["works"]["retry"]}
        values |= {"intro": texts[name]["intro"], "script": {"donate": "donate", "report": "problem"}.get(name, "plain"), "find": f'<link rel="canonical" href="{SITE}{home(lang)}{name}/">\n{alternates(at)}',
                   "content": ways + "\n".join(f"  <section><h2>{safe(head)}</h2><p>{safe(text).format(**links)}</p></section>" for head, text in own["parts"]) + changed}
    elif name == "code":
        values |= {"intro": texts["account"]["code_text"], "script": "code", "find": '<meta name="robots" content="noindex">',
                   "page_words": values["page_words"] | {"copied": own["copied"]}, "content": fill("code.html", values).rstrip()}
    elif name == "authors":
        # What both ways of signing in say comes from the account page.
        shared = {key: words["account"][key] for key in ("sent", "off", "everywhere_done", "leaving", "make", "back_yes", "back_done", "deleted", "deleted_now") + tuple(key for key in words["account"] if key.startswith("error"))}
        said = {key: text for key, text in own.items() if key not in ("title", "text", "sure", "footer", "mine") and key not in ("link_hint", "about_hint", "pen_hint") and not key.startswith("rule")}
        values |= {"intro": texts[name]["text"], "script": "authors", "find": f'<link rel="canonical" href="{SITE}{home(lang)}authors/">\n{alternates(at)}',
                   "page_words": values["page_words"] | shared | said | {key: words["account"][key] for key in ("email_label", "code_label")} | asked | {"works": words["works"], "close": words["close"]}, "content": fill("authors.html", values).rstrip()}
    else:
        said = {key: own[key] for key in ("h1", "h1_in", "create", "sent", "off", "saved", "nothing", "leaving", "make", "back_yes", "back_done", "deleted", "deleted_now", "none", "none_google", "had", "made", "everywhere_done") + tuple(key for key in own if key.startswith("error"))}
        values |= {"intro": texts[name]["text"], "script": "account", "find": '<meta name="robots" content="noindex">', "page_words": values["page_words"] | said | asked | {"agree_title": terms["agree_title"]},
                   "content": fill("account.html", values).rstrip()}
    return fill("plain.html" if name in PLAIN else "door.html", values | {"page_words": data(values["page_words"])})


def admin(everyone):
    """Only in English, and no page leads to it."""
    words = everyone["en"]
    values = escaped(words) | around("/admin/", "en", everyone, escaped(words)) | {
        "lang": "en", "home": "/", "dir": "", "title": "Admin | Runiyomi", "h1": "Admin", "intro": "Only for addresses on the admin list.",
        "script": "admin", "find": '<meta name="robots" content="noindex">', "page_words": data({"dark": words["js"]["dark"], "light": words["js"]["light"], "terms": TERMS})}
    return fill("door.html", values | {"content": fill("admin.html", values).rstrip()})


def spoken(lang, text):
    """The app says "you" the way friends do, also where the website doesn't."""
    if lang == "zh":
        return text.replace("您", "你")
    return re.sub(r"(^|[.?!] )?\bAnda\b", lambda found: found[1] + "Kamu" if found[1] is not None else "kamu", text) if lang == "id" else text


def more(lang, everyone):
    """What the app shows about donations and the other things by Rubiks. It has a copy inside, and asks for this one now and then."""
    donate, rubiks = everyone[lang]["donate"], everyone[lang]["rubiks"]
    say = lambda text: spoken(lang, text)
    return json.dumps({
        "intro": say(donate["intro"]), "parts": [{"title": say(head), "text": say(text.format(contact=donate["contact"]))} for head, text in donate["parts"]], "contact": CONTACT,
        "empty": say(donate["empty"]), "failed": say(donate["failed"]),
        "apps": [app | {"icon": f"/brand/rubiks/{app['id']}.webp", "text": say(rubiks["apps"][app["id"]])} for app in RUBIKS["apps"]],
    }, ensure_ascii=False, indent=1) + "\n"


def picture(lang, name):
    """Every language has the app in its own language, and English is the one without a folder."""
    return f"/brand/{name}" if lang == "en" else f"/brand/{lang}/{name}"


def shown(lang, shot):
    return picture(lang, f"layout-{shot}.webp")


def beta(lang):
    """The mark of what is still being tried out: a side of the cube that rolls through the scripts manga is read in."""
    last = {"ar": "تجريبي", "zh": "测试版"}.get(lang, "БЕТА")
    return f' <span class="beta" role="img" aria-label="Beta"><span>{"".join(f"<i>{word}</i>" for word in ("BETA", "ベータ", "베타", last))}</span></span>'


def page(lang, words, android, files, everyone, faq):
    version, texts = android["version"], escaped(words)
    works = {key: f"<cite>{safe(name)}</cite>" for key, name in (WORKS | WORKS_IN.get(lang, {})).items()}
    credits = works | {"revoy": link("https://www.peppercarrot.com", "David Revoy"),
                       "cc4": link("https://creativecommons.org/licenses/by/4.0/", "CC BY 4.0"),
                       "cc3": link("https://creativecommons.org/licenses/by/3.0/", "CC BY 3.0")}
    news = android["notes"] if lang == "en" else words["news"] if words["news_version"] == version else None
    marked = "" if news else ' lang="en" dir="ltr"'
    lines = lambda items, mark="": "\n".join(f"    <li{mark}>{safe(item)}</li>" for item in items)
    folded = lambda items: f'  <details class="older"><summary>{texts["all_news"]}</summary>\n  <ul class="plain">\n{lines(items, marked)}\n  </ul></details>\n' if items else ""
    articles = lambda items: "\n".join(f'    <article class="{act}"><svg viewBox="0 0 48 48" aria-hidden="true">{drawing}</svg><div><h3>{safe(head)}{beta(lang) if act == "translate" else ""}</h3><p>{safe(text)}</p></div></article>'
                                       for (act, drawing), (head, text) in zip(ACTS.items(), items))
    questions = lambda items: "\n".join(f'    <details class="ask" name="ask"><summary><h3>{safe(head)}</h3>{CUBE}</summary><p>{safe(text)}</p></details>' for head, text in items)
    captions = [words["layouts_page"] if shot == "page" else words["layouts_history"].replace("{n}", shot[8:].capitalize()) if shot.startswith("history-") else shot.capitalize()
                for shot in SHOTS]
    search = {"@context": "https://schema.org", "@graph": [
        {"@type": "WebSite", "@id": f"{SITE}/#site", "url": f"{SITE}/", "name": "Runiyomi", "inLanguage": [code(other) for other in LANGUAGES]},
        {"@type": "WebPage", "@id": f"{SITE}{home(lang)}", "url": f"{SITE}{home(lang)}", "name": words["title"], "description": words["description"],
         "inLanguage": code(lang), "isPartOf": {"@id": f"{SITE}/#site"}, "about": {"@id": f"{SITE}/#app"}},
        {"@type": "MobileApplication", "@id": f"{SITE}/#app", "name": "Runiyomi", "url": f"{SITE}/", "description": words["app_text"],
         "applicationCategory": "EntertainmentApplication", "operatingSystem": "Android 8.0 or later", "softwareVersion": version,
         "downloadUrl": SITE + files[0]["url"], "image": SITE + picture(lang, "share.png"), "screenshot": [SITE + shown(lang, shot) for shot in SHOTS],
         "isAccessibleForFree": True, "offers": {"@type": "Offer", "price": "0", "priceCurrency": "USD"}, "license": "https://www.apache.org/licenses/LICENSE-2.0",
         "sameAs": [CODE], "author": {"@type": "Organization", "name": "Rubiks", "url": "https://rubiks.website/"}}]}
    return texts | around("/", lang, everyone, texts) | {
        "lang": code(lang), "dir": ' dir="rtl"' if lang == "ar" else "", "site": SITE, "home": home(lang), "home_label": texts["home"], "locale": LANGUAGES[lang],
        "alternates": alternates("/"), "share": SITE + picture(lang, "share.png"),
        "search": data(search),
        # Fetched at once instead of one after the other.
        "modules": "\n".join(f'<link rel="modulepreload" href="/{name}.js" fetchpriority="low">' for name in MODULES),
        "js_words": data(words["js"] | {"signal": words["signal"] | {"close": words["close"]}, "viewer": words["viewer"] | {"close": words["close"], "title": words["layouts_title"]}, "get": words["get"] | {"close": words["close"], "download": words["js"]["download"]}}),
        "lost_words": data(words["lost"]),
        "current": texts["js"]["version"].replace("{v}", version), "newest": texts["js"]["latest"].replace("{v}", version), "new": texts["new"].replace("{v}", version), "news": lines((news or android["notes"])[:SHORT], marked), "old_news": folded((news or android["notes"])[SHORT:]),
        "transight_link": next(app["url"] for app in RUBIKS["apps"] if app["id"] == "transight"),
        "features": articles(words["features"]), "questions": questions([words["questions"][QUESTIONS["home"].index(key)] for key in QUESTIONS["first"]]), "all_questions": safe(faq["all"]), "planned": lines(words["planned"]),
        "shots": "\n".join(f'    <figure><a class="shot {shot.replace("-", " ")}" href="{shown(lang, shot)}"><img src="{shown(lang, shot)}" width="540" height="1140" loading="lazy" alt="{alt}">{LARGER}</a><figcaption>{safe(name)}</figcaption></figure>'
                           for shot, alt, name in zip(SHOTS, texts["layouts_alt"], captions)),
        "credits": safe(words["credits"]).format(**credits), "source": safe(words["source"]).format(github=link(CODE, "GitHub")),
        "plain_downloads": "".join(f'<p><a href="{file["url"]}">{texts["js"][file["arch"]].replace("{mb}", file["mb"])}</a></p>' for file in files),
    }


def shape(value):
    return {key: shape(item) for key, item in value.items()} if isinstance(value, dict) else [shape(item) for item in value] if isinstance(value, list) else None


def main():
    android = json.loads((WEB / "updates.json").read_text(encoding="utf-8"))["android"]
    words = {lang: json.loads((HERE / "words" / f"{lang}.json").read_text(encoding="utf-8")) for lang in LANGUAGES}
    faq = {lang: json.loads((HERE / "faq" / f"{lang}.json").read_text(encoding="utf-8")) for lang in LANGUAGES}
    for lang in LANGUAGES:
        if shape(faq[lang]) != shape(faq["en"]):
            sys.exit(f"faq/{lang}.json doesn't have the same texts as faq/en.json.")
    if len(words["en"]["features"]) != len(ACTS):
        sys.exit(f"{len(words['en']['features'])} features have {len(ACTS)} drawings, see ACTS.")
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
        values, folder = page(lang, words[lang], android, files, words, faq[lang]), WEB if lang == "en" else WEB / lang
        write(folder / "index.html", fill("page.html", values))
        write(folder / "404.html", fill("lost.html", values))
        for name in (*PLAIN, "account", "authors", "code"):
            write(folder / name / "index.html", plain(name, lang, words, faq))
        for place in (WEB / "more", ASSETS / "more"):
            write(place / f"{lang}.json", more(lang, words))
    for app in RUBIKS["apps"]:
        write_bytes(ASSETS / "more" / f"{app['id']}.webp", (WEB / "brand" / "rubiks" / f"{app['id']}.webp").read_bytes())
    write(WEB / "admin" / "index.html", admin(words))
    write(WEB / "offline.html", fill("offline.html", {"offline_words": data({lang: words[lang]["offline"] | {"code": code(lang)} for lang in LANGUAGES})}))

    pictures = lambda lang: "".join(f"\n    <image:image><image:loc>{SITE}{shown(lang, shot)}</image:loc></image:image>" for shot in SHOTS)
    others = lambda at: "".join(f'\n    <xhtml:link rel="alternate" hreflang="{key}" href="{url}"/>' for key, url in addresses(at))
    entries = "\n".join(f"  <url>\n    <loc>{SITE}{home(lang)}{at[1:]}</loc>\n    <lastmod>{day}</lastmod>{others(at)}{pictures(lang) if at == '/' else ''}\n  </url>"
                        for at, day in (("/", datetime.date.today()), ("/privacy/", PRIVACY_CHANGED), ("/terms/", TERMS), ("/donate/", PAGES_CHANGED), ("/report/", PAGES_CHANGED), ("/originals/", PAGES_CHANGED), ("/faq/", PAGES_CHANGED), ("/authors/", PRIVACY_CHANGED)) for lang in LANGUAGES)
    write(WEB / "sitemap.xml", '<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9" '
          'xmlns:image="http://www.google.com/schemas/sitemap-image/1.1" xmlns:xhtml="http://www.w3.org/1999/xhtml">\n' + entries + "\n</urlset>\n")

    # The pages allow no styles of their own, so the pieces that move in each language are in the one for all.
    style = (WEB / "style.css").read_text(encoding="utf-8")
    moving = "\n".join("  " + " ".join(f":lang({lang}) .{shot.replace('-', '.')} {{ --shot: url({shown(lang, shot)}); }}" for shot in MOVING)
                       for lang in LANGUAGES if lang != "en")
    write(WEB / "style.css", re.sub(r"(  /\* Pictures by language, from build\.py\. \*/\n).*?(  /\* End\. \*/)", lambda found: f"{found[1]}{moving}\n{found[2]}", style, flags=re.S))

    # Phones only fetch the offline page again when sw.js itself has changed.
    worker = (WEB / "sw.js").read_text(encoding="utf-8")
    kept = [name[1:] + ("" if "." in name else ".html") for name in json.loads(re.search(r"FILES = (\[.*?\])", worker)[1])]
    digest = hashlib.sha256(b"".join((WEB / name).read_bytes() for name in kept)).hexdigest()[:10]
    write(WEB / "sw.js", re.sub(r'"offline-\w+"', f'"offline-{digest}"', worker))
    print(f"{len(LANGUAGES)} languages, version {android['version']}, offline page {digest}")


main()
