#!/usr/bin/env python3
"""Puts the app into the iPhone app's languages.

    python3 android/tools/strings.py            write the tables again, after code or translations changed
    python3 android/tools/strings.py --check    change nothing; fail when the tables don't match the code any more
    python3 android/tools/strings.py --missing  print the sentences without a translation, ready to fill in

Every sentence in the Kotlin code goes through tr() or trCount(), keyed by its English. This finds them all, and takes
their translations from
  1. the iPhone app's catalogs (Keepsky/ and KeepskyWidgets/Localizable.xcstrings), which always win,
  2. machine-translations.json beside this file, for what only Android says. No native speaker has checked those.
It writes
  core/src/main/resources/strings/<language>.tsv   for the code
  app/src/main/res/values-<language>/strings.xml   for the few strings that are Android resources
Both are generated: never edit them, change a translation where it comes from.

After a merge that brings new sentences: run it, translate what --missing prints into "sentences" of
machine-translations.json, run it again. A sentence without a translation shows in English, so nothing breaks in between.

--catalogs <git ref> reads the iPhone's catalogs from another branch than this one.
"""
import argparse
import collections
import functools
import json
import pathlib
import re
import subprocess
import sys

ANDROID = pathlib.Path(__file__).resolve().parent.parent
REPO = ANDROID.parent
CATALOGS = ["Keepsky/Localizable.xcstrings", "KeepskyWidgets/Localizable.xcstrings"]
MACHINE = ANDROID / "tools/machine-translations.json"
CODE = [ANDROID / "core/src/main/kotlin", ANDROID / "app/src/main/kotlin"]
TABLES = ANDROID / "core/src/main/resources/strings"
RES = ANDROID / "app/src/main/res"
# The language as the catalogs call it, and as Android's resource folders do.
LANGUAGES = {"es": "es", "fr": "fr", "de": "de", "ja": "ja", "hi": "hi", "zh-Hans": "zh-rCN"}
# Words and values put together for the pictures in the phone's list of widgets, from sentences the app has.
MADE_UP = {
    "preview_number": "VL 12 · {Sample}", "preview_trip": "{Today's trip} · {Sample}", "preview_flights": "{%@ flights|2}",
    "preview_on_time": "{On time}", "preview_departs_in": "{Departs in}", "preview_gate": "{Gate %@|B12}",
    "preview_second_gate": "{Gate %@|C18}", "preview_belt": "{Belt %@|4}", "preview_left": "{%@h %@m|8|00}",
}
# printf-style, as Swift has them. All that matters here is where an argument goes.
SPEC = re.compile(r"%(?:(\d+)\$)?[-+ #0']*(?:\d+|\*)?(?:\.(?:\d+|\*))?(?:hh|h|ll|l|q|z|t|j|L)?([@dDiuUxXoOfFeEgGcCsSpaA%])")


# --- Placeholders ------------------------------------------------------------------------------------------------------

def android(text):
    """Swift's "%lld of %1$@, 50%%" as the Kotlin code writes it: "%@ of %1$@, 50%"."""
    return SPEC.sub(lambda m: "%" if m[2] == "%" else f"%{m[1] + '$' if m[1] else ''}@", text)


SLOT = re.compile(r"%(?:(\d+)\$)?@")


def slots(text):
    """Which arguments a sentence uses, or None when it numbers only some of them."""
    found = [m[1] for m in SLOT.finditer(text)]
    if any(found) and not all(found):
        return None
    return sorted(int(n) for n in found) if any(found) else list(range(1, len(found) + 1))


def mismatch(english, text, plural=False):
    want, got = slots(english), slots(text)
    if got is None:
        return "numbers only some of its placeholders"
    # "a flight" may leave its number out. Using an argument twice is fine.
    if set(got) == set(want) or plural and set(got) < set(want):
        return None
    return f"has placeholders {got}, the English has {want}"


# --- The code ----------------------------------------------------------------------------------------------------------

def literal(s, i):
    """The Kotlin string that starts at s[i], with \\0 for each template in it, and where it ends."""
    if s.startswith('"""', i):
        end = s.index('"""', i + 3)
        return s[i + 3:end], end + 3
    out, i = [], i + 1
    while s[i] != '"':
        if s[i] == "\\":
            if s[i + 1] == "u":
                out.append(chr(int(s[i + 2:i + 6], 16)))
                i += 6
                continue
            out.append({"n": "\n", "t": "\t"}.get(s[i + 1], s[i + 1]))
            i += 2
        elif s[i] == "$" and (s[i + 1] == "{" or s[i + 1].isalpha() or s[i + 1] == "_"):
            out.append("\0")
            i += 1
            if s[i] != "{":
                while s[i].isalnum() or s[i] == "_":
                    i += 1
                continue
            depth = 0
            while True:
                if s[i] == '"':
                    _, i = literal(s, i)
                    continue
                depth += (s[i] == "{") - (s[i] == "}")
                i += 1
                if depth == 0:
                    break
        else:
            out.append(s[i])
            i += 1
    return "".join(out), i + 1


CHAR = re.compile(r"'(?:\\u....|\\.|[^'\\])'")
WORD = re.compile(r"[^\W\d]\w*")
Token = collections.namedtuple("Token", "kind text at")


def tokens(s, start=0, end=None):
    """Kotlin as words, strings and signs, without comments. The code inside a string's templates comes right after it."""
    i, end = start, len(s) if end is None else end
    while i < end:
        if s.startswith("//", i):
            i = s.find("\n", i)
            if i < 0:
                return
        elif s.startswith("/*", i):
            i = s.index("*/", i) + 2
        elif s[i] == '"':
            text, after = literal(s, i)
            yield Token("string", text, i)
            if "\0" in text and not s.startswith('"""', i):
                yield Token("inside", (i + 1, after - 1), i)
            i = after
        elif s[i] == "'":
            m = CHAR.match(s, i)
            i = m.end() if m else i + 1
        elif m := WORD.match(s, i):
            yield Token("word", m[0], i)
            i = m.end()
        else:
            if not s[i].isspace():
                yield Token("sign", s[i], i)
            i += 1


def templates(s, start, end):
    """The code in each ${...} between two places of a string."""
    i = start
    while i < end:
        if s[i] == "\\":
            i += 2
        elif s.startswith("${", i):
            depth, j = 0, i + 1
            while True:
                if s[j] == '"':
                    _, j = literal(s, j)
                    continue
                depth += (s[j] == "{") - (s[j] == "}")
                j += 1
                if depth == 0:
                    break
            yield i + 2, j - 1
            i = j
        else:
            i += 1


def arguments(t, k):
    """The arguments of the call whose "(" is t[k], each as its tokens."""
    depth, out = 0, [[]]
    for token in t[k:]:
        if token.kind == "sign" and token.text in "([{":
            depth += 1
            if depth == 1:
                continue
        elif token.kind == "sign" and token.text in ")]}":
            depth -= 1
            if depth == 0:
                return [a for a in out if a]
        if depth == 1 and token.kind == "sign" and token.text == ",":
            out.append([])
        else:
            out[-1].append(token)
    raise ValueError("a call without an end")


def sentences(argument, file_tokens, seen=()):
    """The texts an argument can be: "a" + "b", if (x) "a" else "b", or a val or const of the same file. None when it can't be told."""
    out, i, depth = [], 0, 0
    t = [x for x in argument if x.kind != "inside"]
    while i < len(t):
        if t[i].kind == "word" and t[i].text in ("if", "when") and i + 1 < len(t) and t[i + 1].text == "(":
            # What is asked is not what is said.
            depth, i = 0, i + 1
            while True:
                depth += (t[i].kind == "sign" and t[i].text == "(") - (t[i].kind == "sign" and t[i].text == ")")
                i += 1
                if depth == 0:
                    break
            continue
        if t[i].kind == "string":
            text = t[i].text
            while i + 2 < len(t) and t[i + 1].text == "+" and t[i + 2].kind == "string":
                text += t[i + 2].text
                i += 2
            if "\0" in text:
                return None
            out.append(text)
        i += 1
    if out:
        return out
    if len(t) == 1 and t[0].kind == "word" and t[0].text not in seen:
        name, f = t[0].text, file_tokens
        for i in range(len(f) - 3):
            if f[i].text == "val" and f[i + 1].text == name and f[i + 2].text == "=" and f[i + 3].kind == "string":
                j = i + 3
                text = f[j].text
                while f[j + 1].text == "+" and f[j + 2].kind == "string":
                    text += f[j + 2].text
                    j += 2
                out.append(text)
    return out or None


def scan():
    """Every sentence the code says, with where, and the pairs that trCount chooses between."""
    said, pairs, problems = collections.OrderedDict(), {}, []
    for root in CODE:
        for path in sorted(root.rglob("*.kt")):
            if path.name == "Tr.kt":
                continue
            s = path.read_text(encoding="utf-8")
            waiting = [(0, len(s))]
            whole = list(tokens(s))
            while waiting:
                t = list(tokens(s, *waiting.pop()))
                for token in t:
                    if token.kind == "inside":
                        waiting += templates(s, *token.text)
                for i in range(len(t) - 1):
                    if t[i].kind != "word" or t[i].text not in ("tr", "trCount") or t[i + 1].text != "(":
                        continue
                    where = f"{path.relative_to(ANDROID)}:{s.count(chr(10), 0, t[i].at) + 1}"
                    given = arguments(t, i + 1)
                    texts = [sentences(a, whole) for a in (given[:1] if t[i].text == "tr" else given[1:3])]
                    if not all(texts):
                        problems.append(f"{where}: {t[i].text}() is given something else than plain text, so it can't be translated")
                        continue
                    for text in (x for group in texts for x in group):
                        said.setdefault(text, where)
                    if t[i].text == "trCount":
                        one, many = texts[0][0], texts[1][0]
                        pairs[one] = many
                        if slots(one) != slots(many) or not slots(many):
                            problems.append(f'{where}: "{one}" and "{many}" both need %@, some languages say the first for 0 too')
    return said, pairs, problems


# --- The translations --------------------------------------------------------------------------------------------------

def catalog(ref, path):
    if ref is None:
        return json.loads((REPO / path).read_text(encoding="utf-8"))["strings"]
    return json.loads(subprocess.check_output(["git", "-C", str(REPO), "show", f"{ref}:{path}"]))["strings"]


@functools.cache
def iphone(ref):
    """{English: {language: text}} with the plural forms as sentences of their own, as trCount keys them."""
    out, problems = {}, []
    for path in CATALOGS:
        for key, entry in catalog(ref, path).items():
            places = entry.get("localizations", {})
            forms = lambda l: {n: f["stringUnit"]["value"] for n, f in places[l].get("variations", {}).get("plural", {}).items() if "stringUnit" in f}
            english = forms("en") if "en" in places else {}
            for name, text in (english or {"other": key}).items():
                known = out.setdefault(android(text), {})
                for l in LANGUAGES:
                    if l not in places:
                        continue
                    given = forms(l)
                    said = given.get(name) or given.get("other") if given else places[l]["stringUnit"]["value"]
                    # The first that has it wins: the app before its widgets, words before a number of the same shape.
                    known.setdefault(l, android(said))
    return out, problems


@functools.cache
def machine():
    """What only Android says; the few words the iPhone uses in another sense; and what stays English on purpose."""
    given = json.loads(MACHINE.read_text(encoding="utf-8"))
    return given["sentences"], given["_instead"]["sentences"], set(given["_english"]["sentences"])


def tables(said, pairs, ref):
    (ours, instead, english_only), theirs = machine(), iphone(ref)[0]
    before = {l: read_table(TABLES / f"{l}.tsv") for l in LANGUAGES}
    singular = set(pairs)
    out, problems, missing, kept, made = {l: {} for l in LANGUAGES}, [], {}, [], []
    for english, where in said.items():
        # Names, signs and numbers alone need no words.
        if not re.search(r"[^\W\d_]", SLOT.sub("", english)):
            if english not in theirs:
                continue
        if english in english_only:
            continue
        for l in LANGUAGES:
            text = instead.get(english, theirs.get(english, {})).get(l)
            if text is None and (text := ours.get(english, {}).get(l)) is not None and l == "es":
                made.append(english)
            if text is None and (text := before[l].get(english)) is not None:
                # This branch has older catalogs than the ones the tables were made from.
                kept.append(english)
            if text is None:
                missing.setdefault(english, where)
                continue
            if wrong := mismatch(english, text, english in singular):
                problems.append(f'{where}: [{l}] "{english}": "{text}" {wrong}')
                continue
            if re.search(r"[\t\\]", english + text):
                problems.append(f'{where}: [{l}] "{english}" has a tab or a backslash, which the tables can\'t hold')
                continue
            out[l][english] = text
    unused = [e for e in [*ours, *instead, *english_only] if e not in said and e not in resource_words()]
    double = [e for e in ours if e in said and set(LANGUAGES) <= set(theirs.get(e, {}))]
    return out, problems, missing, sorted(set(kept)), made, unused, double


def table_text(table):
    return "".join(f"{e}\t{t}\n".replace("\n", "\\n", e.count("\n") + t.count("\n")) for e, t in sorted(table.items()))


def read_table(path):
    if not path.exists():
        return {}
    return dict(tuple(x.replace("\\n", "\n") for x in line.split("\t")) for line in path.read_text(encoding="utf-8").split("\n") if line)


# --- Android's own resources -------------------------------------------------------------------------------------------

STRING = re.compile(r'<string name="(\w+)"([^>]*)>(.*?)</string>', re.S)


def resource_strings():
    for m in STRING.finditer((RES / "values/strings.xml").read_text(encoding="utf-8")):
        if 'translatable="false"' not in m[2]:
            yield m[1], re.sub(r"\\(.)", r"\1", m[3]).replace("&lt;", "<").replace("&amp;", "&")


def resource_words():
    return {text for name, text in resource_strings() if name not in MADE_UP}


def put_together(shape, say):
    def part(m):
        sentence, *values = m[1].split("|")
        rest = iter(values)
        text = say(sentence)
        return text and SLOT.sub(lambda s: values[int(s[1]) - 1] if s[1] else next(rest), text) or "\0"
    return re.sub(r"\{(.*?)\}", part, shape)


def resources(ref):
    ours, theirs = machine()[0], iphone(ref)[0]
    out, problems, missing = {}, [], {}
    before = {l: dict((n, re.sub(r"\\(.)", r"\1", t)) for n, _, t in STRING.findall(p.read_text(encoding="utf-8"))) if (p := RES / f"values-{f}/strings.xml").exists() else {} for l, f in LANGUAGES.items()}
    for l, folder in LANGUAGES.items():
        say = lambda english: theirs.get(english, {}).get(l) or ours.get(english, {}).get(l)
        lines = []
        for name, english in resource_strings():
            if name in MADE_UP and (made := put_together(MADE_UP[name], lambda x: x)) != english:
                problems.append(f'values/strings.xml: {name} is "{english}", MADE_UP in strings.py says "{made}"')
            text = put_together(MADE_UP[name], say) if name in MADE_UP else say(english)
            if not text or "\0" in text:
                text = before[l].get(name)
            if not text:
                missing.setdefault(english, f"values/strings.xml: {name}")
                continue
            safe = text.replace("&", "&amp;").replace("<", "&lt;").replace("'", "\\'").replace('"', '\\"')
            lines.append(f'    <string name="{name}">{safe}</string>\n')
        out[RES / f"values-{folder}/strings.xml"] = (
            '<?xml version="1.0" encoding="utf-8"?>\n<!-- Written by android/tools/strings.py from the app\'s translations. Don\'t edit. -->\n<resources>\n' + "".join(lines) + "</resources>\n")
    return out, problems, missing


# --- Together ----------------------------------------------------------------------------------------------------------

def main():
    ask = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ask.add_argument("--check", action="store_true", help="fail when the tables don't match the code")
    ask.add_argument("--missing", action="store_true", help="print what has no translation, as JSON")
    ask.add_argument("--catalogs", metavar="REF", help="read the iPhone's catalogs from this git branch")
    asked = ask.parse_args()

    said, pairs, problems = scan()
    table, wrong, missing, kept, made, unused, double = tables(said, pairs, asked.catalogs)
    files, odd, more = resources(asked.catalogs)
    problems += wrong + odd
    missing.update(more)
    if asked.missing:
        print(json.dumps({e: {l: "" for l in LANGUAGES} for e in missing}, ensure_ascii=False, indent=1))
        return 0
    files.update({TABLES / f"{l}.tsv": table_text(table[l]) for l in LANGUAGES})
    stale = [p for p, text in files.items() if not p.exists() or p.read_text(encoding="utf-8") != text]
    if not asked.check:
        for path, text in files.items():
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding="utf-8")

    def tell(title, lines, most=40):
        if lines:
            print(f"{title} ({len(lines)}):", *lines[:most], *([f"and {len(lines) - most} more"] if len(lines) > most else []), sep="\n  ")
    tell("Left out, because they are wrong", problems, 1000)
    tell("No translation yet, shown in English", [f"{where}: {e!r}" for e, where in missing.items()])
    tell("Not in the iPhone's catalogs here, kept from the last run (--catalogs <branch> reads newer ones)", kept, 5)
    tell("In machine-translations.json but used nowhere", unused)
    tell("In machine-translations.json, but the iPhone has them now, so these can go", double)
    if asked.check:
        tell("Out of date, run android/tools/strings.py", [str(p.relative_to(REPO)) for p in stale])
    count = len(table["es"])
    print(f"{len(said)} sentences in the code; {count} translated into {len(LANGUAGES)} languages, {count - len(made)} by the iPhone's words and {len(made)} by a machine")
    return 1 if problems or asked.check and stale else 0


if __name__ == "__main__":
    sys.exit(main())
