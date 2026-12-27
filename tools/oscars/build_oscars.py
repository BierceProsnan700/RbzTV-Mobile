"""Writes app/src/main/assets/oscars.tsv: every feature nominated for an Oscar, by its number on TMDB.

    git clone https://github.com/DLu/oscar_data
    TMDB_API_KEY=... python3 tools/oscars/build_oscars.py oscar_data/oscars.csv

Once a year, after the nominations. The answers are kept in the file named by --cache, so a second run only asks TMDB
for the films that are new. Shorts, and the few titles TMDB does not list as films, are left out.
"""
import argparse, collections, concurrent.futures, csv, json, os, pathlib, time, urllib.parse, urllib.request

FAMILY = 10751
NOTICE = """\
# Nominations: https://github.com/DLu/oscar_data
# Copyright (c) 2022, David V. Lu!! All rights reserved.
# Redistribution and use in source and binary forms, with or without modification, are permitted provided that the
# following conditions are met: 1. Redistributions of source code must retain the above copyright notice, this list of
# conditions and the following disclaimer. 2. Redistributions in binary form must reproduce the above copyright notice,
# this list of conditions and the following disclaimer in the documentation and/or other materials provided with the
# distribution. THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND ANY EXPRESS OR IMPLIED
# WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR
# PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT,
# INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE
# GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
# LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT
# OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
# Titles: TMDB. Columns: number on TMDB, ceremony, year it was held, won (1), family film (1), year, title in Brazil, original title.
"""
# Before the sixth, the ceremonies were not one a year.
FIRST_HELD = {1: 1929, 2: 1930, 3: 1930, 4: 1931, 5: 1932}


def nominated(path):
    films = {}
    with open(path, encoding="utf-8") as rows:
        for row in csv.DictReader(rows, delimiter="\t"):
            if row["Class"] in ("SciTech", "Special"):
                continue
            for imdb in (row["FilmId"] or "").split("|"):
                if imdb.startswith("tt"):
                    film = films.setdefault(imdb, {"ceremony": int(row["Ceremony"]), "won": False, "feature": False, "picture": False})
                    film["won"] |= bool(row["Winner"])
                    film["feature"] |= "SHORT" not in row["CanonicalCategory"].upper()
                    film["picture"] |= row["CanonicalCategory"] == "BEST PICTURE"
    return {imdb: film for imdb, film in films.items() if film["feature"]}


def on_tmdb(imdb):
    query = {"external_source": "imdb_id", "language": "pt-BR"}
    if os.environ.get("TMDB_API_KEY"):
        query["api_key"] = os.environ["TMDB_API_KEY"]
    for attempt in range(4):
        try:
            with urllib.request.urlopen(f"https://api.themoviedb.org/3/find/{imdb}?{urllib.parse.urlencode(query)}", timeout=30) as answer:
                found = json.load(answer)["movie_results"]
                return imdb, found[0] if found else {}
        except OSError:
            time.sleep(1 + attempt)
    raise SystemExit(f"TMDB did not answer for {imdb}")


def main():
    options = argparse.ArgumentParser()
    options.add_argument("csv")
    options.add_argument("--cache", type=pathlib.Path, default=pathlib.Path("oscars_tmdb.json"))
    options.add_argument("--out", type=pathlib.Path, default=pathlib.Path(__file__).parents[2] / "app/src/main/assets/oscars.tsv")
    args = options.parse_args()
    films = nominated(args.csv)
    known = json.loads(args.cache.read_text()) if args.cache.exists() else {}
    with concurrent.futures.ThreadPoolExecutor(16) as pool:
        known.update(pool.map(on_tmdb, [imdb for imdb in films if imdb not in known]))
    args.cache.write_text(json.dumps(known))
    lines = {}
    for imdb, film in sorted(films.items(), key=lambda f: (-f[1]["ceremony"], not f[1]["picture"], not f[1]["won"], -known[f[0]].get("vote_count", 0))):
        hit = known[imdb]
        if not hit.get("title"):
            continue
        held = FIRST_HELD.get(film["ceremony"], 1928 + film["ceremony"])
        year = (hit.get("release_date") or "0")[:4]
        names = [" ".join(hit[field].split()) for field in ("title", "original_title")]
        lines.setdefault(hit["id"], [hit["id"], film["ceremony"], held, int(film["won"]), int(FAMILY in hit["genre_ids"]), year, *names])
    args.out.write_text(NOTICE + "".join("\t".join(map(str, line)) + "\n" for line in lines.values()), encoding="utf-8")
    print(len(lines), "films,", collections.Counter(line[3] for line in lines.values())[1], "with an award")


if __name__ == "__main__":
    main()
