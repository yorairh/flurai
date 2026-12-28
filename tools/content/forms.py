"""Real sentences for the Word forms exercise (Grammar -> Word forms), mined from Tatoeba.

A sentence qualifies when one of its words is a JLPT verb or adjective standing in a form the app teaches, and
when the learner can work that form out from the English translation. Nothing is written or changed here: a
sentence is taken as it is or left out.

``conjugations`` mirrors the app's own engine (app/src/main/java/com/flurai/app/core/forms/Conjugator.kt), which
checks what the learner types. ``FormSentencesTest`` in the app asks that engine about every row built here, so the
two cannot drift apart unnoticed.
"""

from __future__ import annotations

import itertools
import re
from dataclasses import dataclass

# The ids of the app's Form enum. They are stored in content.db and in learners' progress: never rename one.
POLITE, NEGATIVE, PAST, TE = "polite", "negative", "past", "te"
WANT, POTENTIAL, VOLITIONAL, TARA, BA, ONGOING = "want", "potential", "volitional", "tara", "ba", "ongoing"
PASSIVE, CAUSATIVE, CAUSATIVE_PASSIVE, COMMAND = "passive", "causative", "causative_passive", "command"
ORDER = [
    POLITE, NEGATIVE, PAST, TE, WANT, POTENTIAL, VOLITIONAL, TARA, BA, ONGOING,
    PASSIVE, CAUSATIVE, CAUSATIVE_PASSIVE, COMMAND,
]

MAX_FORMS = 3
LENGTH = (6, 28)
PER_WORD_AND_FORMS = 3
PER_FORMS_AND_LEVEL = 90

#: Words the list writes with a kanji nobody uses; the app shows them in kana (FormWord.kt has the same list).
KANA_WORDS = {"有る", "居る"}
#: Left out: doubles of a word above, and words whose forms are special or are not really used.
SKIPPED_WORDS = {"在る", "為る", "無い", "ない", "如何", "おいでになる", "為さる"}

_ROWS = {
    "う": "わいえお", "く": "かきけこ", "ぐ": "がぎげご", "す": "さしせそ", "つ": "たちてと",
    "ぬ": "なにねの", "ぶ": "ばびべぼ", "む": "まみめも", "る": "らりれろ",
}
_TE = {"う": "って", "つ": "って", "る": "って", "く": "いて", "ぐ": "いで", "す": "して", "ぬ": "んで", "ぶ": "んで", "む": "んで"}


def kind_of(expression: str, codes: str | None) -> str | None:
    """How a word of the list conjugates, or None when the exercise leaves it out."""
    if not codes or "～" in expression or expression in SKIPPED_WORDS:
        return None
    parts = [c.strip() for c in codes.split(",")]
    first = parts[0]
    if "vk" in parts:
        return "kuru"
    if "vs-i" in parts:
        return "suru" if expression.endswith("する") else None
    if first == "v1-s":
        return "kureru"
    if first == "v1":
        return "ichidan"
    if first == "v5r-i":
        return "aru"
    if first == "v5k-s":
        return "iku"
    if re.fullmatch(r"v5[bgkmnrstu]", first):
        return "godan"
    if first == "adj-ix":
        return "ii"
    if first == "adj-i":
        return "adjective" if expression.endswith("い") else None
    if first == "adj-na":
        return "na"
    if "vs" in parts and first in ("n", "vs"):
        return "suru_noun"
    return None


def _verb_stems(text: str, kind: str, kana: bool) -> dict[str, str]:
    """The stems of a verb. ``kana``: ``text`` is the reading (来る changes its reading, not its spelling)."""
    if kind in ("ichidan", "kureru"):
        s = text[:-1]
        return {"neg": s, "masu": s, "te": s + "て", "ta": s + "た", "ba": s + "れば", "vol": s + "よう", "cmd": s if kind == "kureru" else s + "ろ"}
    if kind == "suru":
        s = text[:-2]
        return {"neg": s + "し", "masu": s + "し", "te": s + "して", "ta": s + "した", "ba": s + "すれば", "vol": s + "しよう", "cmd": s + "しろ"}
    if kind == "kuru":
        s = text[:-2]
        ko, ki, ku = (s + "こ", s + "き", s + "く") if kana else (text[:-1],) * 3
        return {"neg": ko, "masu": ki, "te": ki + "て", "ta": ki + "た", "ba": ku + "れば", "vol": ko + "よう", "cmd": ko + "い"}
    last, s = text[-1], text[:-1]
    a, i, e, o = _ROWS[last]
    te = "って" if kind == "iku" else _TE[last]
    return {
        "neg": s + a, "masu": s + i, "te": s + te, "ta": s + te[:-1] + ("だ" if te.endswith("で") else "た"),
        "ba": s + e + "ば", "vol": s + o + "う", "cmd": s + e,
    }


def _endings(text: str, kind: str, kana: bool) -> dict[frozenset, list[str]]:
    """The last part of a form: polite, negative, and what the word ends in. The usual form comes first."""
    f = frozenset
    if kind in ("adjective", "ii"):
        s = text[:-1]
        if kind == "ii":  # いい goes through よい
            s = text[:-2] + "よ" if text.endswith("いい") else s
        plain = {f([NEGATIVE]): "くない", f([PAST]): "かった", f([NEGATIVE, PAST]): "くなかった", f([TE]): "くて", f([NEGATIVE, TE]): "くなくて",
                 f([TARA]): "かったら", f([NEGATIVE, TARA]): "くなかったら", f([BA]): "ければ", f([NEGATIVE, BA]): "くなければ"}
        out = {k: [s + v] for k, v in plain.items()}
        out[f([POLITE])] = [text + "です"]
        out[f([POLITE, NEGATIVE])] = [s + "くないです", s + "くありません"]
        out[f([POLITE, PAST])] = [s + "かったです"]
        out[f([POLITE, NEGATIVE, PAST])] = [s + "くなかったです", s + "くありませんでした"]
        return out
    if kind == "na":
        def both(*ends: str) -> list[str]:
            return [text + e for e in ends]
        return {
            f([NEGATIVE]): both("じゃない", "ではない"), f([PAST]): both("だった"), f([NEGATIVE, PAST]): both("じゃなかった", "ではなかった"),
            f([TE]): both("で"), f([NEGATIVE, TE]): both("じゃなくて", "ではなくて"), f([TARA]): both("だったら"),
            f([NEGATIVE, TARA]): both("じゃなかったら", "ではなかったら"), f([BA]): both("なら", "ならば", "であれば"),
            f([NEGATIVE, BA]): both("じゃなければ", "ではなければ", "でなければ"), f([POLITE]): both("です"),
            f([POLITE, NEGATIVE]): both("じゃないです", "ではないです", "じゃありません", "ではありません"), f([POLITE, PAST]): both("でした"),
            f([POLITE, NEGATIVE, PAST]): both("じゃなかったです", "ではなかったです", "じゃありませんでした", "ではありませんでした"),
        }
    v = _verb_stems(text, "godan" if kind == "aru" else kind, kana)
    nai = text[:-2] if kind == "aru" else v["neg"]  # ある: ない, not あらない
    out = {
        f([NEGATIVE]): [nai + "ない"], f([PAST]): [v["ta"]], f([NEGATIVE, PAST]): [nai + "なかった"], f([TE]): [v["te"]],
        f([NEGATIVE, TE]): [nai + "なくて"] + ([] if kind == "aru" else [nai + "ないで"]), f([TARA]): [v["ta"] + "ら"],
        f([NEGATIVE, TARA]): [nai + "なかったら"], f([BA]): [v["ba"]], f([NEGATIVE, BA]): [nai + "なければ"],
        f([POLITE]): [v["masu"] + "ます"], f([POLITE, NEGATIVE]): [v["masu"] + "ません", nai + "ないです"],
        f([POLITE, PAST]): [v["masu"] + "ました"], f([POLITE, NEGATIVE, PAST]): [v["masu"] + "ませんでした", nai + "なかったです"],
    }
    if kind != "aru":
        out[f([VOLITIONAL])] = [v["vol"]]
        out[f([POLITE, VOLITIONAL])] = [v["masu"] + "ましょう"]
        out[f([COMMAND])] = [v["cmd"]]
    return out


def _voices(text: str, kind: str, kana: bool) -> dict[str, list[str]]:
    """Potential, passive and causative: each a new ichidan verb."""
    if kind == "aru":
        return {}
    v = _verb_stems(text, kind, kana)["neg"]
    if kind in ("ichidan", "kureru", "kuru"):
        return {POTENTIAL: [v + "られる", v + "れる"], PASSIVE: [v + "られる"], CAUSATIVE: [v + "させる"], CAUSATIVE_PASSIVE: [v + "させられる"]}
    if kind == "suru":
        s = text[:-2]
        return {POTENTIAL: [s + "できる", s + "出来る"], PASSIVE: [s + "される"], CAUSATIVE: [s + "させる"], CAUSATIVE_PASSIVE: [s + "させられる"]}
    e = text[:-1] + _ROWS[text[-1]][2]
    short = [] if text.endswith("す") else [v + "される"]
    return {POTENTIAL: [e + "る"], PASSIVE: [v + "れる"], CAUSATIVE: [v + "せる"], CAUSATIVE_PASSIVE: short + [v + "せられる"]}


def conjugations(text: str, kind: str, kana: bool = False) -> dict[frozenset, list[str]]:
    """Every set of up to MAX_FORMS forms of a word, with the ways to write it (the usual one first)."""
    out: dict[frozenset, list[str]] = {}

    def add(forms: frozenset, texts: list[str]) -> None:
        if 0 < len(forms) <= MAX_FORMS:
            out.setdefault(forms, []).extend(t for t in texts if t not in out.get(forms, []))

    def finish(start: frozenset, stage: str, stage_kind: str, stage_kana: bool, banned: frozenset = frozenset()) -> None:
        if start:
            add(start, [stage])
        for forms, texts in _endings(stage, stage_kind, stage_kana).items():
            if not forms & banned:
                add(start | forms, texts)

    finish(frozenset(), text, kind, kana)
    if kind in ("adjective", "ii", "na"):
        return out

    bases: list[tuple[frozenset, str, str, bool]] = [(frozenset(), text, kind, kana)]
    for voice, texts in _voices(text, kind, kana).items():
        for t in texts:
            bases.append((frozenset([voice]), t, "ichidan", True))
            closed = frozenset([VOLITIONAL, COMMAND]) if voice != CAUSATIVE else frozenset([COMMAND])
            finish(frozenset([voice]), t, "ichidan", True, closed)
    for start, stage, stage_kind, stage_kana in bases:
        if stage_kind == "aru":
            continue
        stems = _verb_stems(stage, stage_kind, stage_kana)
        if POTENTIAL not in start:
            finish(start | {ONGOING}, stems["te"] + "いる", "ichidan", True, frozenset([VOLITIONAL, COMMAND]))
            finish(start | {WANT}, stems["masu"] + "たい", "adjective", True)
    return out


# ---------------------------------------------------------------------------------------------------------------
# Can the form be worked out from the English?

_IRREGULAR = """
be am is are was were been being|have has had having|do does did done doing|go goes went gone|come came|get got gotten|give gave given
take took taken|make made|see saw seen|say said|tell told|know knew known|think thought|eat ate eaten|drink drank drunk|read|write wrote written
buy bought|sell sold|bring brought|catch caught|teach taught|fight fought|seek sought|find found|lose lost|win won|leave left|feel felt|keep kept
sleep slept|meet met|sit sat|stand stood|understand understood|hear heard|hold held|run ran|begin began begun|swim swam swum|sing sang sung
ring rang rung|speak spoke spoken|break broke broken|wake woke woken|choose chose chosen|steal stole stolen|forget forgot forgotten
freeze froze frozen|drive drove driven|ride rode ridden|rise rose risen|fall fell fallen|fly flew flown|grow grew grown|throw threw thrown
blow blew blown|draw drew drawn|show showed shown|wear wore worn|tear tore torn|bear bore born borne|swear swore sworn|put|cut|hit|hurt|let|set|shut
cost|quit|spread|send sent|spend spent|lend lent|bend bent|build built|burn burnt|learn learnt|mean meant|deal dealt|lie lay lain lying|lay laid
pay paid|die died dying|hide hid hidden|bite bit bitten|shake shook shaken|strike struck|stick stuck|dig dug|hang hung|shine shone|shoot shot
lead led|feed fed|become became|sink sank sunk|tie tied tying|sew sewed sewn|bind bound|wind wound|forgive forgave forgiven|swing swung|dream dreamt
""".replace("\n", "|")
_BASE: dict[str, str] = {}
_PAST_WORDS: set[str] = {"was", "were", "did", "had", "been", "would", "could", "ago", "used"}
for _family in filter(None, (g.strip() for g in _IRREGULAR.split("|"))):
    _base, *_others = _family.split()
    for _w in _others:
        _BASE.setdefault(_w, _base)
        if not _w.endswith(("s", "ing")) and _w not in ("am", "are"):
            _PAST_WORDS.add(_w)
_PAST_WORDS |= {"read", "put", "cut", "hit", "hurt", "let", "set", "shut", "cost", "quit", "spread"}

_NEGATIVE = re.compile(r"\b(not|no|never|none|nothing|nobody|nowhere|neither|nor|without|unless|cannot|hardly)\b|n't\b", re.I)
_NEEDS: dict[str, re.Pattern] = {
    WANT: re.compile(r"\b(want|wants|wanted|wanna|like to|hope|hoping|wish|love to|feel like)\b", re.I),
    POTENTIAL: re.compile(r"\b(can|can't|cannot|could|couldn't|able|unable|possible|impossible)\b", re.I),
    VOLITIONAL: re.compile(r"\b(let's|let us|shall|about to|going to|tried to|try to|trying to|will|i'll|we'll|thinking of|why don't we|intend)\b", re.I),
    TARA: re.compile(r"\b(if|when|once|after|unless|should you)\b", re.I),
    BA: re.compile(r"\b(if|unless|as long as|the more)\b", re.I),
    ONGOING: re.compile(r"\b(am|is|are|was|were|been|be|\w+'(?:m|s|re|ve))\s+(?:\w+\s+){0,2}?\w{2,}ing\b", re.I),
    PASSIVE: re.compile(r"\b(am|is|are|was|were|been|be|being|got|get|gets)\b(?:\s+\w+){0,2}?\s+\w+(?:ed|en|wn|t|de|ne|ld|ck|ng|id|ot)\b", re.I),
    CAUSATIVE: re.compile(r"\b(make|makes|made|making|let|lets|letting|have|had|force|forced|allow|allowed)\b", re.I),
    CAUSATIVE_PASSIVE: re.compile(r"\b(made|forced|had) to\b|\b(was|were|been|got) (made|forced)\b", re.I),
}
_UNSUITABLE = re.compile(r"\b(sex\w*|fuck\w*|shit\w*|bitch\w*|rap(?:e|ed|ist)|suicid\w*|whore\w*|porn\w*|nigg\w*|naked|breasts?|penis|vagina\w*|murder\w*|kill\w*|damn|bastard|drugs?)\b", re.I)

_LINKED = frozenset("is are was were am be been being".split())


def _lemma(word: str) -> set[str]:
    out = {word, _BASE.get(word, word)}
    for end, repl in (("ies", "y"), ("ied", "y"), ("es", ""), ("s", ""), ("ed", ""), ("ed", "e"), ("ing", ""), ("ing", "e"), ("er", ""), ("est", ""), ("ly", "")):
        if word.endswith(end) and len(word) - len(end) >= 2:
            base = word[: -len(end)] + repl
            out.add(base)
            if len(base) > 3 and base[-1] == base[-2]:
                out.add(base[:-1])
    return out


_GLOSS_STOP = frozenset("a an the to of in on at or and be is for with by as it one oneself something someone up out off down over etc not from into e g i esp very".split())


def gloss_words(meanings: str) -> set[str]:
    text = re.sub(r"\([^)]*\)", " ", meanings.lower())
    return {w for w in re.findall(r"[a-z]+", text) if w not in _GLOSS_STOP and len(w) > 1}


def translation_fits(meanings: str, forms: frozenset, english: str) -> bool:
    """Whether the translation uses the word's meaning as the app shows it, and shows the form to be found."""
    if _UNSUITABLE.search(english):
        return False
    words = re.findall(r"[a-z]+(?:'[a-z]+)?", english.lower().replace("’", "'"))
    plain = {l for w in words for l in _lemma(w)}
    gloss = gloss_words(meanings)
    if gloss and not gloss & plain:
        return False
    if not gloss and not _LINKED & set(words):
        return False
    if (NEGATIVE in forms) != bool(_NEGATIVE.search(english.replace("’", "'"))):
        return False
    past = any(w in _PAST_WORDS or (w.endswith("ed") and len(w) > 3) for w in words)
    if PAST in forms and not past:
        return False
    # A plain or polite present under a past translation: the learner would rightly write the past.
    if not forms & {PAST, TE, TARA, BA, VOLITIONAL, PASSIVE, CAUSATIVE_PASSIVE, NEGATIVE} and past:
        return False
    if any(form in forms and not need.search(english.replace("’", "'")) for form, need in _NEEDS.items()):
        return False
    # "is doing" for a form that is not the ongoing one: the learner would rightly write ている.
    if ONGOING not in forms and not forms & {TE, TARA, BA, WANT, VOLITIONAL} and _NEEDS[ONGOING].search(english):
        return False
    if not forms & {WANT, VOLITIONAL} and _NEEDS[WANT].search(english):
        return False
    if POTENTIAL not in forms and _NEEDS[POTENTIAL].search(english):
        return False
    if COMMAND in forms and re.search(r"\b(please|i|he|she|they|we)\b", english, re.I):
        return False
    return True


# ---------------------------------------------------------------------------------------------------------------
# Finding the form in the sentence

_END = "。！？!?」"
_TE_NEXT = re.compile(r"^(、|くださ|下さ|しま|みた|みる|みて|みよ|みま|から|ほし|欲し|くれ|もら|あげ|おい|おく|おき|き[たま]|いっ|いけ|は(いけ|なら|だめ)|も(い|よ|か))")
_AFTER = "、とがのかよねしわぞさけはもだで" + _END


def follows_well(forms: frozenset, kind: str, rest: str) -> bool:
    """Whether what comes after the word leaves its form as it is (書け in 書けそう is not a command)."""
    if not rest:
        return TE not in forms and not forms & {TARA, BA}
    c = rest[0]
    if TE in forms:
        if kind == "na":
            return c == "、"
        if NEGATIVE in forms or kind in ("adjective", "ii"):
            return c == "、"
        return bool(_TE_NEXT.match(rest))
    if COMMAND in forms:
        return c in _END or rest.startswith(("よ。", "よ！", "と言", "と命"))
    if VOLITIONAL in forms:
        return c in _END + "かよね" or rest.startswith(("と思", "とし", "とおも"))
    if BA in forms and kind == "na" and c in "なばい":
        return False
    if PAST in forms and c in "りらっ":
        return False
    if rest.startswith(("でし", "しい")):  # ありません|でした, 貧しかったら|しい: the word goes on
        return False
    if TARA in forms or BA in forms:
        return c == "、" or not rest.startswith(("いい", "良い", "よい", "よかった", "どう", "なら", "なり"))
    return c in _AFTER or not ("ぁ" <= c <= "ん")


@dataclass
class FormSentence:
    id: int
    word_id: int
    jlpt: int
    forms: str
    before: str
    answer: str
    after: str
    english: str
    before_ruby: str = ""
    after_ruby: str = ""


def forms_text(forms: frozenset) -> str:
    return ",".join(f for f in ORDER if f in forms)


def _cut(parts: list[tuple[str, str | None]], start: int, end: int, markup) -> tuple[str, str] | None:
    """The furigana of a sentence before and after [start, end); None when a reading reaches over the edge."""
    before, after, at = [], [], 0
    for text, reading in parts:
        stop = at + len(text)
        if reading is None:
            if at < start:
                before.append((text[: start - at], None))
            if stop > end:
                after.append((text[max(0, end - at):], None))
        elif stop <= start:
            before.append((text, reading))
        elif at >= end:
            after.append((text, reading))
        elif at < start or stop > end:
            return None
        at = stop
    return markup(before), markup(after)


def pick(words: list, indexed: list, japanese: dict[int, str], english: dict[int, str], matches, grade, sentence_ruby, parse, markup) -> list[FormSentence]:
    """The sentences for the exercise. ``matches(word, token)`` says whether an index token is the word,
    ``grade(text, tokens)`` gives the level of the sentence around the gap, ``sentence_ruby(id, text)`` its furigana."""
    table: dict[str, list[tuple]] = {}
    for word in words:
        kind = kind_of(word.expression, word.parts_of_speech)
        if kind is None:
            continue
        surfaces: dict[str, frozenset | None] = {}
        real = "suru" if kind == "suru_noun" else kind
        tail = "する" if kind == "suru_noun" else ""
        for text, kana in {(word.expression, False), (word.reading, True)}:
            for forms, texts in conjugations(text + tail, real, kana).items():
                for t in texts:
                    # One spelling for two forms (食べられる: can eat, is eaten): the sentence cannot say which.
                    surfaces[t] = forms if surfaces.get(t, forms) == forms else None
        entry = (word, kind, surfaces, max(map(len, surfaces)))
        for key in word.spellings | {word.reading}:
            table.setdefault(key, []).append(entry)

    found: dict[tuple[int, str], list[tuple]] = {}
    for sentence in indexed:
        text = japanese.get(sentence.japanese_id)
        translation = english.get(sentence.english_id)
        if text is None or translation is None or not LENGTH[0] <= len(text) <= LENGTH[1]:
            continue
        spans, position = [], 0
        for token in sentence.tokens:
            surface = token.form or token.headword
            at = text.find(surface, position)
            if at < 0:
                spans.append(None)
                continue
            position = at + len(surface)
            spans.append((at, position))
        ends = {s[1] for s in spans if s}
        for token, span in zip(sentence.tokens, spans):
            if span is None:
                continue
            for word, kind, surfaces, longest in table.get(token.headword, ()):
                start = span[0]
                end = next((start + n for n in range(min(longest, len(text) - start), 0, -1) if text[start:start + n] in surfaces), None)
                if end is None or not matches(word, token):
                    continue
                answer, rest = text[start:end], text[end:]
                forms = surfaces[answer]
                if forms is None or text.count(answer) != 1 or end < span[1]:
                    continue
                before = text[:start]
                if before.endswith(("て", "で")) and kind in ("ichidan", "aru", "iku", "kuru", "godan") and word.reading in ("いる", "ある", "いく", "くる", "みる", "おく"):
                    continue  # a helper after a て-form, not the word itself
                if word.reading == "する" and not before.endswith("を"):
                    continue
                if not (end in ends or not rest or rest[0] in _AFTER) or not follows_well(forms, kind, rest):
                    continue
                if not translation_fits(word.meanings, forms, translation):
                    continue
                outside = [t for t, s in zip(sentence.tokens, spans) if s is None or s[1] <= start or s[0] >= end]
                level = grade(before + "、" + rest, outside)
                if level is None:
                    continue
                verified = any(t.good_example for t in sentence.tokens)
                scatter = (sentence.japanese_id * 2654435761) % 1000003
                found.setdefault((word.id, forms_text(forms)), []).append(
                    ((not verified, abs(len(text) - 14) // 4, scatter),
                     FormSentence(sentence.japanese_id, word.id, min(level, word.jlpt), forms_text(forms), before, answer, rest, translation))
                )

    used: set[int] = set()
    texts: set[str] = set()
    ranked: list[tuple] = []
    for (_, forms), items in sorted(found.items()):
        kept = 0
        for score, row in sorted(items, key=lambda i: i[0]):
            if kept == PER_WORD_AND_FORMS:
                break
            whole = row.before + row.answer + row.after
            if row.id in used or whole in texts:
                continue
            used.add(row.id)
            texts.add(whole)
            ranked.append(((kept, *score), row))  # every word's best sentence comes before any word's second
            kept += 1
    out: list[FormSentence] = []
    taken: dict[tuple[str, int], int] = {}
    for _, row in sorted(ranked, key=lambda r: (r[0], r[1].id)):
        key = (row.forms, row.jlpt)
        if taken.get(key, 0) == PER_FORMS_AND_LEVEL:
            continue
        marked = sentence_ruby(row.id, row.before + row.answer + row.after)
        if marked:
            cut = _cut(parse(marked), len(row.before), len(row.before) + len(row.answer), markup)
            if cut is None:
                continue
            row.before_ruby, row.after_ruby = cut
        else:
            row.before_ruby, row.after_ruby = row.before, row.after
        taken[key] = taken.get(key, 0) + 1
        out.append(row)
    return sorted(out, key=lambda r: r.id)


def possible_sets() -> list[frozenset]:
    """Every set of forms some word can take (for the tests)."""
    seen = set(itertools.chain(conjugations("書く", "godan"), conjugations("静か", "na")))
    return sorted(seen, key=forms_text)
