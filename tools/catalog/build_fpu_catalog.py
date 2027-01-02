#!/usr/bin/env python3
"""Build Nastavnik's FPU textbook catalog TSV and Labirint cover URL index.

Source of bibliographic data:
  Official Federal List of Textbooks (ФПУ Минпросвещения РФ), public API:
  https://fpu.edu.ru/public/api/v1/textbooks?perPage=2000

Cover URL lookup (opt-in, default enabled unless --no-covers):
  Queries https://www.labirint.ru/search/<urlencoded>/ (no query string per robots.txt)
  with a polite 2s delay and disk caching in tools/catalog/.cache/labirint/.
  Aborts immediately if HTTP 403/429 or any CAPTCHA/Qrator challenge is encountered.
"""

from __future__ import annotations

import argparse
import hashlib
import html
import json
import os
import random
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from collections import Counter
from pathlib import Path
from typing import Dict, List, Optional, Tuple

ROOT = Path(__file__).resolve().parents[2]
CACHE_DIR = Path(__file__).resolve().parent / ".cache"
LABIRINT_CACHE = CACHE_DIR / "labirint"
FPU_CACHE = CACHE_DIR / "fpu_raw.json"
OUT_FPU_TSV = ROOT / "core/src/main/resources/catalog/fpu_textbooks.tsv"
OUT_LEGACY_TSV = ROOT / "core/src/main/resources/catalog/legacy_covers.tsv"

FPU_URL = "https://fpu.edu.ru/public/api/v1/textbooks?perPage=2000"
USER_AGENT = "NastavnikCatalogBuilder/1.0 (+https://github.com/eelevch/Nastavnik)"

# Curated textbooks from ProgramCatalog.kt (44 entries) for legacy_covers.tsv
LEGACY_QUERIES: List[Tuple[str, str, int, int, str, str, str]] = [
    # (id, subject, gradeFrom, gradeTo, query, author, publisher)
    ("math5_vilenkin", "math", 5, 5, "Математика 5 класс Виленкин", "Виленкин", "Просвещение"),
    ("math5_merzlyak", "math", 5, 5, "Математика 5 класс Мерзляк", "Мерзляк", "Просвещение"),
    ("math5_nikolsky", "math", 5, 5, "Математика 5 класс Никольский", "Никольский", "Просвещение"),
    ("math6_vilenkin", "math", 6, 6, "Математика 6 класс Виленкин", "Виленкин", "Просвещение"),
    ("math6_merzlyak", "math", 6, 6, "Математика 6 класс Мерзляк", "Мерзляк", "Просвещение"),
    ("alg7_makarychev", "algebra", 7, 7, "Алгебра 7 класс Макарычев", "Макарычев", "Просвещение"),
    ("alg7_merzlyak", "algebra", 7, 7, "Алгебра 7 класс Мерзляк", "Мерзляк", "Просвещение"),
    ("alg7_mordkovich", "algebra", 7, 7, "Алгебра 7 класс Мордкович", "Мордкович", "Просвещение"),
    ("alg8_makarychev", "algebra", 8, 8, "Алгебра 8 класс Макарычев", "Макарычев", "Просвещение"),
    ("alg8_merzlyak", "algebra", 8, 8, "Алгебра 8 класс Мерзляк", "Мерзляк", "Просвещение"),
    ("alg8_mordkovich", "algebra", 8, 8, "Алгебра 8 класс Мордкович", "Мордкович", "Просвещение"),
    ("alg9_makarychev", "algebra", 9, 9, "Алгебра 9 класс Макарычев", "Макарычев", "Просвещение"),
    ("alg9_merzlyak", "algebra", 9, 9, "Алгебра 9 класс Мерзляк", "Мерзляк", "Просвещение"),
    ("alg10_11_alimov", "algebra", 10, 11, "Алгебра 10-11 класс Алимов", "Алимов", "Просвещение"),
    ("alg10_11_mordkovich", "algebra", 10, 11, "Алгебра 10-11 класс Мордкович", "Мордкович", "Просвещение"),
    ("geom7_9_atanasyan", "geometry", 7, 9, "Геометрия 7-9 класс Атанасян", "Атанасян", "Просвещение"),
    ("geom7_9_merzlyak", "geometry", 7, 9, "Геометрия 7-9 класс Мерзляк", "Мерзляк", "Просвещение"),
    ("geom7_9_pogorelov", "geometry", 7, 9, "Геометрия 7-9 класс Погорелов", "Погорелов", "Просвещение"),
    ("geom10_11_atanasyan", "geometry", 10, 11, "Геометрия 10-11 класс Атанасян", "Атанасян", "Просвещение"),
    ("prob7_9_vysotsky", "probability", 7, 9, "Вероятность и статистика 7-9 класс Высоцкий Ященко", "Высоцкий", "Просвещение"),
    ("prob10_11_vysotsky", "probability", 10, 11, "Вероятность и статистика 10-11 класс Высоцкий Ященко", "Высоцкий", "Просвещение"),
    ("phys7_peryshkin", "physics", 7, 7, "Физика 7 класс Перышкин", "Перышкин", "Просвещение"),
    ("phys8_peryshkin", "physics", 8, 8, "Физика 8 класс Перышкин", "Перышкин", "Просвещение"),
    ("phys9_peryshkin", "physics", 9, 9, "Физика 9 класс Перышкин", "Перышкин", "Просвещение"),
    ("phys7_9_belaga", "physics", 7, 9, "Физика 7 класс Белага Сферы", "Белага", "Просвещение"),
    ("phys10_11_myakishev", "physics", 10, 11, "Физика 10 класс Мякишев", "Мякишев", "Просвещение"),
    ("inf5_6_bosova", "informatics", 5, 6, "Информатика 5 класс Босова", "Босова", "Просвещение"),
    ("inf7_9_bosova", "informatics", 7, 9, "Информатика 7 класс Босова", "Босова", "Просвещение"),
    ("inf7_11_polyakov", "informatics", 7, 11, "Информатика 10 класс Поляков", "Поляков", "Просвещение"),
    ("chem8_9_rudzitis", "chemistry", 8, 9, "Химия 8 класс Рудзитис", "Рудзитис", "Просвещение"),
    ("chem8_11_gabrielyan", "chemistry", 8, 11, "Химия 8 класс Габриелян", "Габриелян", "Просвещение"),
    ("bio5_9_pasechnik", "biology", 5, 9, "Биология 5 класс Пасечник Линия жизни", "Пасечник", "Просвещение"),
    ("bio10_11_pasechnik", "biology", 10, 11, "Биология 10 класс Пасечник", "Пасечник", "Просвещение"),
    ("rus5_9_ladyzhenskaya", "russian", 5, 9, "Русский язык 5 класс Ладыженская", "Ладыженская", "Просвещение"),
    ("rus10_11_rybchenkova", "russian", 10, 11, "Русский язык 10-11 класс Рыбченкова", "Рыбченкова", "Просвещение"),
    ("lit5_9_korovina", "literature", 5, 9, "Литература 5 класс Коровина", "Коровина", "Просвещение"),
    ("lit10_11_lebedev", "literature", 10, 11, "Литература 10 класс Лебедев", "Лебедев", "Просвещение"),
    ("hist5_9_torkunov", "history", 5, 9, "История России 6 класс Торкунов", "Торкунов", "Просвещение"),
    ("hist10_11_medinsky", "history", 10, 11, "История России 10 класс Мединский Торкунов", "Мединский", "Просвещение"),
    ("soc6_11_bogolyubov", "social", 6, 11, "Обществознание 8 класс Боголюбов", "Боголюбов", "Просвещение"),
    ("geo5_9_alekseev", "geography", 5, 9, "География 5-6 класс Алексеев Полярная звезда", "Алексеев", "Просвещение"),
    ("geo10_11_gladkiy", "geography", 10, 11, "География 10 класс Гладкий Николина", "Гладкий", "Просвещение"),
    ("eng5_9_spotlight", "english", 5, 9, "Английский в фокусе 7 класс Ваулина Spotlight", "Ваулина", "Просвещение"),
    ("eng10_11_spotlight", "english", 10, 11, "Английский в фокусе 10 класс Афанасьева Spotlight", "Афанасьева", "Просвещение"),
]

SUBJECT_STEMS: Dict[str, List[str]] = {
    "math": ["математик"],
    "algebra": ["алгебр", "математик"],
    "geometry": ["геометри", "математик"],
    "probability": ["вероятност", "статистик"],
    "informatics": ["информатик"],
    "russian": ["русск", "азбук", "буквар"],
    "lit_reading": ["литературн", "чтени"],
    "literature": ["литератур"],
    "english": ["английск", "немецк", "французск", "испанск", "китайск", "итальянск", "spotlight", "иностран"],
    "world": ["окружающ"],
    "orkse": ["религиозн", "светск", "этик", "православн", "ислам", "буддизм", "иудаизм"],
    "odnknr": ["духовно-нравствен", "народов россии"],
    "history": ["истори"],
    "social": ["обществознан"],
    "geography": ["географи"],
    "biology": ["биологи"],
    "physics": ["физик"],
    "chemistry": ["хими"],
    "astronomy": ["астроном"],
    "art": ["изобразительн"],
    "music": ["музык"],
    "tech": ["технолог", "труд", "черчени"],
    "pe": ["физическ", "культур"],
    "obzr": ["безопасност", "обж", "обзр"],
}

BAD_BOOK_RE = re.compile(
    r"рабочая\s+тетрадь|тетрадь|дидактическ|контрольн|самостоятельн|"
    r"проверочн|тренажер|тренажёр|тест(?:ы|овые|\b)|сборник|поурочн|"
    r"методическ|атлас|контурн|прописи|хрестомати|решебник|гдз|шпаргалк|"
    r"карточки|раздаточн|наглядн|диагностическ|впр|огэ|егэ",
    re.IGNORECASE,
)

GOOD_BOOK_RE = re.compile(r"учебник|учебное\s+пособие", re.IGNORECASE)


class BotBlockError(RuntimeError):
    """Raised when Labirint returns 403/429 or a CAPTCHA/Qrator gate."""


def clean_ws(text: str) -> str:
    return re.sub(r"\s+", " ", (text or "").replace("\t", " ").replace("\n", " ").replace("\r", " ")).strip()


def load_fpu_raw(refresh: bool = False) -> List[dict]:
    CACHE_DIR.mkdir(parents=True, exist_ok=True)
    if not FPU_CACHE.exists() and not refresh:
        tmp_seed = Path("/tmp/fpu_all.json")
        if tmp_seed.exists():
            FPU_CACHE.write_bytes(tmp_seed.read_bytes())
    if refresh or not FPU_CACHE.exists():
        req = urllib.request.Request(FPU_URL, headers={"User-Agent": USER_AGENT})
        with urllib.request.urlopen(req, timeout=30) as resp:
            raw = resp.read()
        FPU_CACHE.write_bytes(raw)
    data = json.loads(FPU_CACHE.read_text(encoding="utf-8"))
    if isinstance(data, dict) and "textbooks" in data:
        return data["textbooks"]
    raise RuntimeError(f"Unexpected FPU JSON structure: keys={list(data.keys()) if isinstance(data, dict) else type(data)}")


def parse_grades(raw_classes: str) -> Optional[Tuple[int, int]]:
    s = clean_ws(raw_classes)
    if not s:
        return None
    # Normalize "1 доп." / "1 доп" -> "1"
    s = re.sub(r"1\s*доп\.?", "1", s, flags=re.IGNORECASE)
    # Find all integers 1..11
    nums = [int(m) for m in re.findall(r"\d+", s) if 1 <= int(m) <= 11]
    if not nums:
        return None
    g_from, g_to = min(nums), max(nums)
    if g_from < 1 or g_to > 11 or g_from > g_to:
        return None
    return g_from, g_to


def classify_subject(title: str, language: str) -> str:
    t = clean_ws(title).lower()
    lang = clean_ws(language).lower()

    if lang not in ("", "русский язык") or any(k in t for k in ("родной", "родная литература", "на родном")):
        return "native_lit" if "литератур" in t else "native_lang"

    if "азбука" in t or "букварь" in t:
        return "russian"
    if "литературное чтение" in t:
        return "lit_reading"
    if "русский язык" in t:
        return "russian"

    other_keywords = (
        "мировая художественная",
        "дизайн",
        "шахмат",
        "индивидуальный проект",
        "финансов",
        "налогов",
        "военно-морск",
        "экологи",
        "естествознани",
        "введение в естественно",
    )
    if any(k in t for k in other_keywords):
        return "other"

    if "литература" in t:
        return "literature"

    if any(k in t for k in ("английск", "немецк", "французск", "испанск", "китайск", "итальянск", "иностранн")):
        return "english"

    if "вероятност" in t:
        return "probability"
    if "алгебр" in t:
        return "algebra"
    if "геометри" in t:
        return "geometry"
    if "математик" in t:
        return "math"
    if "информатик" in t or "кибербезопасност" in t:
        return "informatics"
    if "окружающий мир" in t or "ознакомление с окружающим" in t:
        return "world"
    if "основы религиозных" in t or "светской этики" in t:
        return "orkse"
    if "духовно-нравственной" in t:
        return "odnknr"
    if "физическая культура" in t:
        return "pe"
    if "астроном" in t:
        return "astronomy"
    if "физик" in t:
        return "physics"
    if "хими" in t:
        return "chemistry"
    if "биологи" in t:
        return "biology"
    if "история" in t:
        return "history"
    if "обществознани" in t or t.startswith("право") or t.startswith("экономик"):
        return "social"
    if "географи" in t:
        return "geography"
    if "изобразительное искусство" in t:
        return "art"
    if "музык" in t:
        return "music"
    if any(k in t for k in ("технолог", "труд", "черчение")):
        return "tech"
    if "основы безопасности" in t:
        return "obzr"

    return "other"


def extract_level(title: str, in_depth_flag: bool) -> str:
    t = title.lower()
    if "углубл" in t or in_depth_flag:
        return "углублённый"
    if "профильн" in t:
        return "профильный"
    if "базов" in t:
        return "базовый"
    return ""


def extract_parts(title: str) -> str:
    m = re.search(r"в\s+(\d+)\s*(?:-\s*х\s+)?(?:част(?:ях|и)|ч\.)", title, flags=re.IGNORECASE)
    if m:
        return m.group(1)
    return ""


def clean_title(raw_title: str) -> str:
    t = clean_ws(raw_title)
    # Strip trailing ": учебник..." or "учебник для..."
    t = re.sub(r"\s*:\s*учебник\b.*$", "", t, flags=re.IGNORECASE)
    t = re.sub(r"\s*:\s*учебное\s+пособие\b.*$", "", t, flags=re.IGNORECASE)
    t = re.sub(r"\s+учебник\s+для\b.*$", "", t, flags=re.IGNORECASE)
    t = re.sub(r"\s*:\s*в\s+\d+\s*(?:-\s*х\s+)?(?:част(?:ях|и)|ч\.).*$", "", t, flags=re.IGNORECASE)
    t = re.sub(r"\s+в\s+\d+\s*(?:-\s*х\s+)?(?:част(?:ях|и)|ч\.).*$", "", t, flags=re.IGNORECASE)
    t = re.sub(r"[\s.:;,-]+$", "", t)
    return clean_ws(t) or clean_ws(raw_title)


def clean_publisher(raw_pub: str) -> str:
    p = clean_ws(raw_pub)
    prefixes = [
        r"^Акционерное\s+общество\s+",
        r"^Общество\s+с\s+ограниченной\s+ответственностью\s+",
        r"^Государственное\s+унитарное\s+предприятие\s+",
        r"^Федеральное\s+государственное\s+бюджетное\s+учреждение\s+",
        r"^Издательство\s+",
        r"^ООО\s+",
        r"^АО\s+",
        r"^ЗАО\s+",
        r"^ПАО\s+",
        r"^ГУП\s+",
    ]
    changed = True
    while changed:
        changed = False
        for pat in prefixes:
            new_p = re.sub(pat, "", p, flags=re.IGNORECASE).strip()
            if new_p != p:
                p = new_p
                changed = True
        if (p.startswith("«") and p.endswith("»")) or (p.startswith('"') and p.endswith('"')):
            p = p[1:-1].strip()
            changed = True
    # Remove leading "Издательство " again if it was inside quotes
    p = re.sub(r"^Издательство\s+", "", p, flags=re.IGNORECASE).strip()
    if (p.startswith("«") and p.endswith("»")) or (p.startswith('"') and p.endswith('"')):
        p = p[1:-1].strip()
    return clean_ws(p)


def first_author_surname(authors: str) -> str:
    a = clean_ws(authors)
    if not a:
        return ""
    # Strip leading "Под ред." / "Под редакцией"
    a = re.sub(r"^под\s+ред(?:акцией|\.)\s*", "", a, flags=re.IGNORECASE).strip()
    # Take first token that looks like a surname (>= 3 cyrillic/latin letters)
    for tok in re.split(r"[\s,;()]+", a):
        tok_clean = re.sub(r"[^А-Яа-яЁёA-Za-z-]", "", tok)
        if len(tok_clean) >= 3 and not tok_clean.lower() in ("под", "ред", "др", "сост"):
            return tok_clean
    return ""


def build_labirint_query(subject: str, title: str, authors: str, grade_from: int, grade_to: int) -> str:
    # Keep concise search query: short title + grade + first author surname
    short_t = re.sub(r"\b\d+\s*[–-]\s*\d+\s*класс\w*", "", title, flags=re.IGNORECASE)
    short_t = re.sub(r"\b\d+\s*класс\w*", "", short_t, flags=re.IGNORECASE)
    short_t = re.sub(r"\([^)]*\)", " ", short_t)
    short_t = re.sub(r"[«»\"':;,.]+", " ", short_t)
    words = [w for w in short_t.split() if len(w) > 1][:4]
    grade_str = f"{grade_from} класс" if grade_from == grade_to else f"{grade_from}-{grade_to} класс"
    surname = first_author_surname(authors)
    parts = words + [grade_str]
    if surname and surname.lower() not in " ".join(words).lower():
        parts.append(surname)
    return clean_ws(" ".join(parts))


def fetch_labirint_html(query: str, state: dict) -> Optional[str]:
    LABIRINT_CACHE.mkdir(parents=True, exist_ok=True)
    key = hashlib.sha1(query.encode("utf-8")).hexdigest()
    cache_file = LABIRINT_CACHE / f"{key}.html"
    if cache_file.exists():
        text = cache_file.read_text(encoding="utf-8", errors="replace")
        if _is_bot_block(text):
            raise BotBlockError(f"Cached CAPTCHA/Qrator page for query={query!r}")
        return text

    # Polite 2.0s delay between actual network calls
    now = time.monotonic()
    elapsed = now - state.get("last_net", 0.0)
    if state.get("last_net", 0.0) > 0 and elapsed < 2.0:
        time.sleep(2.0 - elapsed)

    encoded = urllib.parse.quote(query, safe="")
    url = f"https://www.labirint.ru/search/{encoded}/"
    req = urllib.request.Request(
        url,
        headers={
            "User-Agent": USER_AGENT,
            "Accept": "text/html,application/xhtml+xml",
            "Accept-Language": "ru-RU,ru;q=0.9",
        },
    )
    state["last_net"] = time.monotonic()
    state["net_calls"] = state.get("net_calls", 0) + 1
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            status = getattr(resp, "status", 200)
            if status in (403, 429):
                raise BotBlockError(f"HTTP {status} from Labirint for query={query!r}")
            body = resp.read().decode("utf-8", errors="replace")
    except urllib.error.HTTPError as e:
        if e.code in (403, 429):
            raise BotBlockError(f"HTTP {e.code} from Labirint for query={query!r}") from e
        print(f"  [warn] HTTP {e.code} for query={query!r}", file=sys.stderr)
        return None
    except Exception as e:
        print(f"  [warn] Network error for query={query!r}: {e}", file=sys.stderr)
        return None

    if _is_bot_block(body):
        raise BotBlockError(f"CAPTCHA/Qrator challenge detected in HTML for query={query!r}")

    cache_file.write_text(body, encoding="utf-8")
    return body


def _is_bot_block(body: str) -> bool:
    low = body.lower()
    if "qrator" in low and "data-product-id" not in low:
        return True
    if ("captcha" in low or "smartcaptcha" in low or "проверка, что вы не робот" in low) and "data-product-id" not in low:
        return True
    return False


def pick_best_labirint_cover(
    page_html: str,
    subject: str,
    grade_from: int,
    grade_to: int,
    authors: str,
    publisher: str,
) -> Optional[Tuple[str, str, int]]:
    """Return (cover_url, matched_name, score) or None."""
    # Map product_id -> actual image URL seen in HTML (preserving imoNN host and /363-0 suffix)
    img_by_id: Dict[str, str] = {}
    for m in re.finditer(r"https://(imo\d+\.labirint\.ru/books/(\d+)/cover\.jpg(?:/363-0)?)", page_html):
        full = "https://" + m.group(1)
        pid = m.group(2)
        if pid not in img_by_id or full.endswith("/363-0"):
            img_by_id[pid] = full

    surname = first_author_surname(authors).lower()
    pub_low = clean_publisher(publisher).lower()
    stems = SUBJECT_STEMS.get(subject, [])

    best: Optional[Tuple[int, str, str]] = None

    seen_pids = set()
    for m in re.finditer(r"<div[^>]+data-product-id=\"(\d+)\"[^>]*>", page_html):
        pid = m.group(1)
        if pid in seen_pids:
            continue
        seen_pids.add(pid)
        tag = m.group(0)
        name_m = re.search(r'data-name="([^"]*)"', tag)
        pub_m = re.search(r'data-pubhouse="([^"]*)"', tag)
        if not name_m:
            continue
        name = html.unescape(name_m.group(1))
        pub = html.unescape(pub_m.group(1)) if pub_m else ""
        name_low = name.lower()
        pub_card_low = pub.lower()

        score = 0
        if GOOD_BOOK_RE.search(name):
            score += 3
        if BAD_BOOK_RE.search(name):
            score -= 10

        # Grade matching
        if grade_from == grade_to:
            if re.search(rf"(?<!\d){grade_from}\s*класс", name_low):
                score += 3
            elif re.search(rf"(?<!\d){grade_from}\s*[–-]\s*\d+\s*класс", name_low) or re.search(rf"\d+\s*[–-]\s*{grade_from}\s*класс", name_low):
                score += 2
        else:
            if re.search(rf"(?<!\d){grade_from}\s*[–-]\s*{grade_to}\s*класс", name_low):
                score += 3
            elif re.search(rf"(?<!\d)({grade_from}|{grade_to})\s*класс", name_low):
                score += 2

        # Subject stems (+2 per match, capped at +4 to avoid double-counting)
        stem_hits = sum(1 for st in stems if st in name_low)
        score += min(stem_hits, 2) * 2

        # Publisher match
        if pub_low and pub_card_low and (pub_low in pub_card_low or pub_card_low in pub_low):
            score += 2

        # Penalize adaptive / OVZ covers for non-adaptive books
        if re.search(r"адаптирован|овз|интеллектуальн\w*\s+наруш|слабослышащ|глух", name_low):
            score -= 8

        # Strict author check when first-author surname is known (>= 4 chars)
        if surname and len(surname) >= 4:
            norm_surname = surname.replace("ё", "е")
            name_norm = name_low.replace("ё", "е")
            if norm_surname in name_norm:
                score += 3
            else:
                snippet = page_html[m.start():m.start() + 1800].lower().replace("ё", "е")
                if norm_surname in snippet:
                    score += 3
                else:
                    continue

        # Prefer Part 1 over Part 2/3 when tied
        if re.search(r"часть\s*1\b|ч\.\s*1\b", name_low):
            score += 1

        if score >= 5:
            cover_url = img_by_id.get(pid, f"https://imo10.labirint.ru/books/{pid}/cover.jpg/363-0")
            if not cover_url.endswith("/363-0"):
                cover_url = cover_url.rstrip("/") + "/363-0"
            if best is None or score > best[0]:
                best = (score, cover_url, name)

    if best is None:
        return None
    return best[1], best[2], best[0]


def main() -> int:
    parser = argparse.ArgumentParser(description="Build FPU textbook catalog TSVs for Nastavnik.")
    parser.add_argument("--refresh-fpu", action="store_true", help="Re-download FPU JSON from fpu.edu.ru")
    parser.add_argument("--no-covers", action="store_true", help="Skip Labirint cover lookup (dry-run FPU stats)")
    parser.add_argument("--max-net", type=int, default=0, help="Optional cap on live network calls (0 = unlimited)")
    args = parser.parse_args()

    raw_items = load_fpu_raw(refresh=args.refresh_fpu)
    print(f"Loaded {len(raw_items)} raw FPU records.")

    rows: List[dict] = []
    skipped = 0
    by_subject = Counter()
    ru_non_adaptive_by_subject = Counter()
    other_ru_examples: List[str] = []

    for rec in raw_items:
        fpu_id = rec.get("id")
        raw_title = clean_ws(rec.get("title", ""))
        raw_author = clean_ws(rec.get("author", ""))
        raw_classes = clean_ws(rec.get("school_classes", ""))
        raw_pub = clean_ws(rec.get("publisher", ""))
        raw_num = clean_ws(rec.get("number", ""))
        raw_lang = clean_ws(rec.get("language", ""))
        adaptive = bool(rec.get("adaptive", False))
        in_depth = bool(rec.get("in_depth_study", False))

        grades = parse_grades(raw_classes)
        if not grades or not raw_title:
            skipped += 1
            continue

        g_from, g_to = grades
        subj = classify_subject(raw_title, raw_lang)
        level = extract_level(raw_title, in_depth)
        parts = extract_parts(raw_title)
        title = clean_title(raw_title)
        publisher = clean_publisher(raw_pub)
        lang_clean = "" if raw_lang.lower() in ("", "русский язык") else raw_lang

        by_subject[subj] += 1
        is_main_ru = (not adaptive) and (lang_clean == "")
        if is_main_ru:
            ru_non_adaptive_by_subject[subj] += 1
            if subj == "other":
                other_ru_examples.append(f"{raw_num} | {raw_classes} | {raw_title}")

        rows.append({
            "id": f"fpu_{fpu_id}",
            "subject": subj,
            "gradeFrom": g_from,
            "gradeTo": g_to,
            "title": title,
            "authors": raw_author,
            "publisher": publisher,
            "number": raw_num,
            "language": lang_clean,
            "adaptive": "1" if adaptive else "0",
            "level": level,
            "parts": parts,
            "coverUrl": "",
            "is_main_ru": is_main_ru,
        })

    ru_total = sum(ru_non_adaptive_by_subject.values())
    other_ru_pct = (ru_non_adaptive_by_subject["other"] / ru_total * 100.0) if ru_total else 0.0
    print(f"Parsed {len(rows)} textbooks (skipped {skipped} with invalid/empty classes).")
    print(f"Russian non-adaptive total: {ru_total}; 'other': {ru_non_adaptive_by_subject['other']} ({other_ru_pct:.1f}%).")
    print("By subject (all):", dict(by_subject.most_common()))
    if other_ru_examples:
        print(f"Sample 'other' Russian non-adaptive ({len(other_ru_examples)}):")
        for ex in other_ru_examples[:20]:
            print("  -", ex)

    # Labirint cover lookup
    net_state = {"last_net": 0.0, "net_calls": 0}
    matched_samples: List[Tuple[str, str, str, int]] = []
    main_ru_with_cover = 0
    legacy_rows: List[Tuple[str, str]] = []

    if not args.no_covers:
        # 1) Main Russian non-adaptive FPU books
        main_rows = [r for r in rows if r["is_main_ru"]]
        print(f"\nFetching Labirint covers for {len(main_rows)} Russian non-adaptive FPU books + {len(LEGACY_QUERIES)} legacy books...")
        for idx, r in enumerate(main_rows, 1):
            if args.max_net and net_state["net_calls"] >= args.max_net:
                break
            q = build_labirint_query(r["subject"], r["title"], r["authors"], r["gradeFrom"], r["gradeTo"])
            try:
                page = fetch_labirint_html(q, net_state)
            except BotBlockError as err:
                print(f"\n[ABORT] Bot/rate-limit block detected: {err}", file=sys.stderr)
                return 42
            if page:
                picked = pick_best_labirint_cover(
                    page, r["subject"], r["gradeFrom"], r["gradeTo"], r["authors"], r["publisher"]
                )
                if picked:
                    url, matched_name, sc = picked
                    r["coverUrl"] = url
                    main_ru_with_cover += 1
                    matched_samples.append((f"{r['title']} ({r['gradeFrom']}-{r['gradeTo']} кл., {first_author_surname(r['authors'])})", matched_name, url, sc))
            if idx % 25 == 0 or idx == len(main_rows):
                print(f"  FPU progress: {idx}/{len(main_rows)} (found {main_ru_with_cover}, net calls {net_state['net_calls']})", flush=True)

        # 2) Legacy curated books
        legacy_found = 0
        for book_id, subj, g_from, g_to, q, auth, pub in LEGACY_QUERIES:
            if args.max_net and net_state["net_calls"] >= args.max_net:
                break
            try:
                page = fetch_labirint_html(q, net_state)
            except BotBlockError as err:
                print(f"\n[ABORT] Bot/rate-limit block detected on legacy {book_id}: {err}", file=sys.stderr)
                return 42
            url = ""
            if page:
                picked = pick_best_labirint_cover(page, subj, g_from, g_to, auth, pub)
                if picked:
                    url, matched_name, sc = picked
                    legacy_found += 1
                    matched_samples.append((f"[legacy] {book_id}: {q}", matched_name, url, sc))
            if url:
                legacy_rows.append((book_id, url))
        print(f"  Legacy progress: {legacy_found}/{len(LEGACY_QUERIES)} covers found (total net calls {net_state['net_calls']})")

        hit_pct = (main_ru_with_cover / len(main_rows) * 100.0) if main_rows else 0.0
        print(f"\nMain Russian non-adaptive cover hit rate: {main_ru_with_cover}/{len(main_rows)} ({hit_pct:.1f}%)")
        if matched_samples:
            print("\n15 random matched covers for accuracy inspection:")
            sample = random.Random(42).sample(matched_samples, min(15, len(matched_samples)))
            for src_label, lab_name, url, sc in sample:
                print(f"  [score={sc}] {src_label}  ==>  {lab_name}  ({url})")

    # Write TSVs
    OUT_FPU_TSV.parent.mkdir(parents=True, exist_ok=True)
    cols = ["id", "subject", "gradeFrom", "gradeTo", "title", "authors", "publisher", "number", "language", "adaptive", "level", "parts", "coverUrl"]
    with OUT_FPU_TSV.open("w", encoding="utf-8", newline="\n") as f:
        f.write("\t".join(cols) + "\n")
        for r in rows:
            vals = [clean_ws(str(r[c])) for c in cols]
            f.write("\t".join(vals) + "\n")

    if not args.no_covers:
        with OUT_LEGACY_TSV.open("w", encoding="utf-8", newline="\n") as f:
            f.write("id\tcoverUrl\n")
            for bid, url in legacy_rows:
                f.write(f"{bid}\t{url}\n")
        print(f"\nWrote {OUT_FPU_TSV} ({len(rows)} rows) and {OUT_LEGACY_TSV} ({len(legacy_rows)} rows).")
    else:
        print(f"\nWrote {OUT_FPU_TSV} ({len(rows)} rows, no-covers dry run).")

    return 0


if __name__ == "__main__":
    sys.exit(main())
