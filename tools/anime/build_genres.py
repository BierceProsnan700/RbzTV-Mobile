#!/usr/bin/env python3
"""Builds app/src/main/assets/anime_genres.bin: which genres MyAnimeList gives each anime name.

    python3 tools/anime/build_genres.py [folder that keeps the answers]

Reads the TV, web and video series of Tenrai's catalogue (https://tenrai.org), about 180 requests within its 120 a
minute. The file holds a hash of each name and a bit per genre, never the names: a big-endian count, the sorted
64-bit hashes, then one 32-bit mask each. Names are folded as AnimePicker.fold does; the bits are AnimeGenre's order.
"""
import json
import os
import re
import struct
import sys
import time
import unicodedata
import urllib.request

# In the order of the enum AnimeGenre.
GENRES = ["Action", "Adventure", "Comedy", "Drama", "Fantasy", "Horror", "Mystery", "Romance", "Sci-Fi",
          "Slice of Life", "Sports", "Supernatural", "Suspense", "Isekai", "Mecha"]
LEFT_OUT = {"Hentai", "Erotica"}
TYPES = ("tv", "ona", "ova")
OUT = os.path.join(os.path.dirname(__file__), "../../app/src/main/assets/anime_genres.bin")
BRACKETS = re.compile(r"[(（][^()（）]*[)）]")


def pages(kind, folder):
    page = 1
    while True:
        path = os.path.join(folder, f"{kind}-{page}.json")
        if not os.path.exists(path):
            url = f"https://api.tenrai.org/v1/anime?type={kind}&limit=100&page={page}&order_by=mal_id&sort=asc"
            request = urllib.request.Request(url, headers={"User-Agent": "RbzTV"})
            for attempt in range(6):
                try:
                    answer = json.load(urllib.request.urlopen(request, timeout=60))
                    break
                except OSError:
                    time.sleep(20)
            else:
                sys.exit(f"no answer: {url}")
            with open(path, "w") as f:
                json.dump({"next": answer["pagination"]["has_next_page"], "data": answer["data"]}, f)
            time.sleep(0.7)
        with open(path) as f:
            answer = json.load(f)
        yield from answer["data"]
        if not answer["next"]:
            return
        page += 1


def fold(title):
    plain = "".join(c for c in unicodedata.normalize("NFKD", title) if unicodedata.category(c)[0] != "M").lower()
    return "".join(c for c in plain if unicodedata.category(c)[0] in "LN")


def fnv(text):
    h = 0xCBF29CE484222325
    for b in text.encode():
        h = ((h ^ b) * 0x100000001B3) & 0xFFFFFFFFFFFFFFFF
    return h - (1 << 64) if h >> 63 else h


def main():
    folder = sys.argv[1] if len(sys.argv) > 1 else "/tmp/anime_genres"
    os.makedirs(folder, exist_ok=True)
    names = {}
    for kind in TYPES:
        for anime in pages(kind, folder):
            tags = {g["name"] for field in ("genres", "themes", "explicit_genres") for g in anime.get(field) or []}
            if tags & LEFT_OUT:
                continue
            mask = sum(1 << i for i, g in enumerate(GENRES) if g in tags)
            for n, title in enumerate(t["title"] for t in anime["titles"]):
                for spelling in {fold(title), fold(BRACKETS.sub(" ", title))} - {""}:
                    # Two anime of one name: a series before a video, a main title before a synonym, then the better known.
                    rank = (kind == "ova", anime["titles"][n]["type"] == "Synonym", -(anime["members"] or 0))
                    if spelling not in names or rank < names[spelling][0]:
                        names[spelling] = (rank, mask)
    rows = sorted((fnv(name), mask) for name, (_, mask) in names.items())
    with open(OUT, "wb") as f:
        f.write(struct.pack(">i", len(rows)))
        f.write(struct.pack(f">{len(rows)}q", *(h for h, _ in rows)))
        f.write(struct.pack(f">{len(rows)}i", *(m for _, m in rows)))
    print(len(rows), "names,", os.path.getsize(OUT), "bytes")


main()
